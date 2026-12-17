package org.lifting.admin.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.lifting.admin.domain.CDeviceInfo;
import org.lifting.admin.domain.DDeviceRiggingCalc;
import org.lifting.admin.domain.bo.CDeviceBodySetBo;
import org.lifting.admin.domain.bo.CDeviceInfoBo;
import org.lifting.admin.domain.bo.DDeviceComponentBo;
import org.lifting.admin.domain.bo.DDistributorBo;
import org.lifting.admin.domain.bo.DRiggingBo;
import org.lifting.admin.domain.bo.DeviceForceBo;
import org.lifting.admin.domain.bo.DeviceLugCalcBo;
import org.lifting.admin.domain.vo.CDeviceBodySetVo;
import org.lifting.admin.domain.vo.CDeviceLiftingConfigVo;
import org.lifting.admin.domain.vo.CDeviceInfoVo;
import org.lifting.admin.domain.vo.DDeviceComponentVo;
import org.lifting.admin.domain.vo.DeviceForceCalcResultVo;
import org.lifting.admin.domain.vo.DeviceForceCalcVo;
import org.lifting.admin.domain.vo.DDistributorVo;
import org.lifting.admin.domain.vo.DeviceLugCalcVo;
import org.lifting.admin.mapper.CDeviceBodySetMapper;
import org.lifting.admin.mapper.CDeviceInfoMapper;
import org.lifting.admin.mapper.DDeviceRiggingCalcMapper;
import org.lifting.admin.service.ICDeviceBodySetService;
import org.lifting.admin.service.ICDeviceInfoService;
import org.lifting.admin.service.ICraneBindingService;
import org.lifting.admin.service.IDeviceForceService;
import org.lifting.admin.service.IDeviceRiggingService;
import org.lifting.admin.service.IDDistributorService;
import org.lifting.admin.service.IDRiggingService;
import org.lifting.admin.service.IDDeviceComponentService;
import org.lifting.admin.service.rigging.LugRiggingCalcHandler;
import org.lifting.common.core.utils.MapstructUtils;
import org.lifting.common.mybatis.core.page.PageQuery;
import org.lifting.common.mybatis.core.page.TableDataInfo;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 设备信息Service业务层处理
 *
 * @author songliang
 * @date 2026-05-26
 */
@Slf4j
@RequiredArgsConstructor
@Service
public class CDeviceInfoServiceImpl implements ICDeviceInfoService {

    private final CDeviceInfoMapper baseMapper;
    private final ICDeviceBodySetService bodySetService;
    private final CDeviceBodySetMapper bodySetMapper;
    private final ICraneBindingService craneBindingService;
    private final IDeviceRiggingService deviceRiggingService;
    private final IDRiggingService riggingService;
    private final IDDeviceComponentService componentService;
    private final IDDistributorService distributorService;
    private final DDeviceRiggingCalcMapper riggingCalcMapper;
    private final org.lifting.admin.mapper.DLiftingEarMapper liftingEarMapper;
    private final LugRiggingCalcHandler lugRiggingCalcHandler;
    private final IDeviceForceService deviceForceService;
    private final ObjectMapper objectMapper;

    /**
     * 根据主键查询设备信息（含本体设置、吊耳校核）
     */
    @Override
    public CDeviceInfoVo queryById(Integer id) {
        CDeviceInfo device = baseMapper.selectById(id);
        if (device == null) {
            return null;
        }
        CDeviceInfoVo vo = MapstructUtils.convert(device, CDeviceInfoVo.class);
        if (device.getDeviceBodySetId() != null) {
            CDeviceBodySetVo bodySetVo = bodySetService.queryById(device.getDeviceBodySetId());
            vo.setDeviceBodySet(bodySetVo);
        }
        attachLugCalc(vo, id);
        vo.setDeviceForceCalc(loadDeviceForceCalc(id));
        return vo;
    }

    /**
     * 查询设备关联的完整吊装配置。
     *
     * <p>不使用多张子表直接 JOIN，避免索具、卸扣等一对多数据造成设备主记录重复。
     * 先查询设备主信息，再按同一 deviceId 查询各子模块，最后组合为一个 VO 返回。</p>
     */
    @Override
    public CDeviceLiftingConfigVo queryLiftingConfigById(Integer id) {
        CDeviceInfoVo device = queryById(id);
        if (device == null) {
            return null;
        }

        DRiggingBo riggingBo = new DRiggingBo();
        riggingBo.setDeviceId(id);

        DDeviceComponentBo componentBo = new DDeviceComponentBo();
        componentBo.setDeviceId(id);
        List<DDeviceComponentVo> components = componentService.queryList(componentBo);

        DDistributorBo distributorBo = new DDistributorBo();
        distributorBo.setDeviceId(id);
        List<DDistributorVo> distributors = distributorService.queryList(distributorBo);

        CDeviceLiftingConfigVo result = new CDeviceLiftingConfigVo();
        result.setDevice(device);
        result.setCraneConfig(craneBindingService.getCraneConfig(id));
        result.setRiggings(riggingService.queryList(riggingBo));
        result.setComponents(components);
        result.setDistributor(distributors.isEmpty() ? null : distributors.get(0));
        return result;
    }

    /**
     * 分页查询设备列表（含本体设置，批量回填避免 N+1）
     */
    @Override
    public TableDataInfo<CDeviceInfoVo> queryPageList(CDeviceInfoBo bo, PageQuery pageQuery) {
        LambdaQueryWrapper<CDeviceInfo> lqw = buildQueryWrapper(bo);
        Page<CDeviceInfo> entityPage = baseMapper.selectPage(pageQuery.build(), lqw);
        List<CDeviceInfoVo> voList = convertWithBodySet(entityPage.getRecords());
        Page<CDeviceInfoVo> voPage = new Page<>(entityPage.getCurrent(), entityPage.getSize(), entityPage.getTotal());
        voPage.setRecords(voList);
        return TableDataInfo.build(voPage);
    }

    /**
     * 列表查询设备（含本体设置，批量回填避免 N+1）
     */
    @Override
    public List<CDeviceInfoVo> queryList(CDeviceInfoBo bo) {
        LambdaQueryWrapper<CDeviceInfo> lqw = buildQueryWrapper(bo);
        List<CDeviceInfo> entityList = baseMapper.selectList(lqw);
        return convertWithBodySet(entityList);
    }

    /**
     * Entity 列表转 VO 列表，同时批量回填本体设置、吊耳校核
     */
    private List<CDeviceInfoVo> convertWithBodySet(List<CDeviceInfo> entityList) {
        if (entityList.isEmpty()) {
            return List.of();
        }
        // 批量查本体设置
        List<Long> bodySetIds = entityList.stream()
            .map(CDeviceInfo::getDeviceBodySetId)
            .filter(Objects::nonNull)
            .distinct()
            .toList();
        Map<Long, CDeviceBodySetVo> bodySetMap = bodySetIds.isEmpty()
            ? Map.of()
            : bodySetMapper.selectVoByIds(bodySetIds).stream()
                .collect(Collectors.toMap(CDeviceBodySetVo::getId, Function.identity()));

        // 批量查吊耳校核（避免 N+1）
        List<Integer> deviceIds = entityList.stream().map(CDeviceInfo::getId).toList();
        Map<Integer, Map<String, DeviceLugCalcVo>> lugCalcMap = batchLoadLugCalc(deviceIds);
        Map<Integer, DeviceForceCalcVo> deviceForceMap = batchLoadDeviceForceCalc(deviceIds);

        return entityList.stream().map(entity -> {
            CDeviceInfoVo vo = MapstructUtils.convert(entity, CDeviceInfoVo.class);
            if (entity.getDeviceBodySetId() != null) {
                vo.setDeviceBodySet(bodySetMap.get(entity.getDeviceBodySetId()));
            }
            Map<String, DeviceLugCalcVo> slotMap = lugCalcMap.getOrDefault(entity.getId(), Map.of());
            vo.setMainLugCalc(slotMap.get("main_lug"));
            vo.setTailLugCalc(slotMap.get("tail_lug"));
            vo.setDeviceForceCalc(deviceForceMap.get(entity.getId()));
            return vo;
        }).toList();
    }

    private LambdaQueryWrapper<CDeviceInfo> buildQueryWrapper(CDeviceInfoBo bo) {
        LambdaQueryWrapper<CDeviceInfo> lqw = Wrappers.lambdaQuery();
        lqw.orderByAsc(CDeviceInfo::getId);
        lqw.like(StringUtils.isNotBlank(bo.getDeviceName()), CDeviceInfo::getDeviceName, bo.getDeviceName());
        lqw.eq(StringUtils.isNotBlank(bo.getDeviceNo()), CDeviceInfo::getDeviceNo, bo.getDeviceNo());
        lqw.eq(bo.getHoistingType() != null, CDeviceInfo::getHoistingType, bo.getHoistingType());
        return lqw;
    }

    /**
     * 新增设备信息（级联保存本体设置、吊耳校核）
     * <p>
     * 先插入设备主表获取 ID，再插入本体设置，最后回写 bodySet ID 到设备表的 device_body_set 字段。
     * 吊耳校核（main_lug / tail_lug）单独走 LugRiggingCalcHandler 重算后写入 d_device_rigging_calc。
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public Boolean insertByBo(CDeviceInfoBo bo) {
        CDeviceInfo add = MapstructUtils.convert(bo, CDeviceInfo.class);
        boolean flag = baseMapper.insert(add) > 0;
        if (flag) {
            bo.setId(add.getId());
            CDeviceBodySetBo bodySetBo = bo.getDeviceBodySet();
            if (bodySetBo != null) {
                bodySetBo.setDeviceId(add.getId());
                bodySetService.insertByBo(bodySetBo);
                // 回写 bodySet ID 到设备表
                add.setDeviceBodySetId(bodySetBo.getId());
                baseMapper.updateById(add);
            }
            // 吊耳校核（新增场景不存在旧记录，无需先删）
            persistLugCalc(add.getId(), "main_lug", bo.getMainLugCalc());
            persistLugCalc(add.getId(), "tail_lug", bo.getTailLugCalc());
            // 设备受力计算
            persistDeviceForceCalc(add.getId(), bo.getDeviceForceCalc());
        }
        return flag;
    }

    /**
     * 修改设备信息（级联保存本体设置）
     * <p>
     * 以设备表 device_body_set 字段是否为 NULL 决定本体设置的新增/修改，
     * 不依赖前端 bodySetBo.id。
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public Boolean updateByBo(CDeviceInfoBo bo) {
        // 1. 查询设备当前记录，获取 deviceBodySet
        CDeviceInfo existing = baseMapper.selectById(bo.getId());

        // 2. 更新设备主表
        CDeviceInfo update = MapstructUtils.convert(bo, CDeviceInfo.class);
        boolean flag = baseMapper.updateById(update) > 0;

        // 卧式时显式清空立式专用字段（NOT_NULL 策略不会写 null）
        if (flag && bo.getHoistingType() != null && bo.getHoistingType() == 1) {
            baseMapper.update(null, Wrappers.<CDeviceInfo>lambdaUpdate()
                .eq(CDeviceInfo::getId, bo.getId())
                .set(CDeviceInfo::getMainLiftForm, null)
                .set(CDeviceInfo::getTailLugForm, null)
                .set(CDeviceInfo::getBalanceBeamTail, null)
                .set(CDeviceInfo::getTailLugDetail, null));
        }

        if (flag && existing != null) {
            // 主吊形式变更：清空吊索具与起重机选型关联数据（模块组成由 mainLiftForm 决定）
            String oldForm = existing.getMainLiftForm();
            String newForm = bo.getMainLiftForm();
            if (!Objects.equals(oldForm, newForm)) {
                craneBindingService.deleteCraneConfig(bo.getId());
                deviceRiggingService.deleteRiggingConfig(bo.getId());
                log.warn("设备[{}]主吊形式变更[{}->{}]，已清空吊索具与起重机选型关联数据", bo.getId(), oldForm, newForm);
            }

            CDeviceBodySetBo bodySetBo = bo.getDeviceBodySet();
            if (bodySetBo != null) {
                bodySetBo.setDeviceId(bo.getId());
                if (existing.getDeviceBodySetId() == null) {
                    // 首次配置：插入本体设置，回写 ID 到设备表
                    bodySetService.insertByBo(bodySetBo);
                    CDeviceInfo patch = new CDeviceInfo();
                    patch.setId(bo.getId());
                    patch.setDeviceBodySetId(bodySetBo.getId());
                    baseMapper.updateById(patch);
                } else {
                    // 已有本体设置：用设备表记录的 ID 更新，忽略前端传的 id
                    bodySetBo.setId(existing.getDeviceBodySetId());
                    bodySetService.updateByBo(bodySetBo);
                }
            }
        }
        // 吊耳校核（无论修改是否命中 existing 都需要重算落库）
        persistLugCalc(bo.getId(), "main_lug", bo.getMainLugCalc());
        persistLugCalc(bo.getId(), "tail_lug", bo.getTailLugCalc());
        // 设备受力计算
        persistDeviceForceCalc(bo.getId(), bo.getDeviceForceCalc());
        return flag;
    }

    /**
     * 批量删除设备信息（级联删除关联的本体设置、起重机、索具、吊耳校核）
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public Boolean deleteWithValidByIds(Collection<Integer> ids, Boolean isValid) {
        // 先查出待删设备，收集关联的 bodySet ID
        List<CDeviceInfo> devices = baseMapper.selectBatchIds(ids);
        List<Long> bodySetIds = devices.stream()
            .map(CDeviceInfo::getDeviceBodySetId)
            .filter(Objects::nonNull)
            .collect(Collectors.toList());
        if (!bodySetIds.isEmpty()) {
            bodySetService.deleteWithValidByIds(bodySetIds, isValid);
        }
        // 级联删除起重机、吊索具（含配件/分配器）
        for (Integer id : ids) {
            craneBindingService.deleteCraneConfig(id);
            deviceRiggingService.deleteRiggingConfig(id);
            // 物理删除吊耳校核（绕开 @TableLogic，避免唯一索引 + 软删冲突）
            riggingCalcMapper.physicalDeleteByDeviceId(id);
        }
        return baseMapper.deleteByIds(ids) > 0;
    }

    // ================================================================
    // 吊耳校核持久化辅助方法
    // ================================================================

    /** 槽位：主吊耳 */
    private static final String LUG_SLOT_MAIN = "main_lug";
    /** 槽位：溜尾吊耳 */
    private static final String LUG_SLOT_TAIL = "tail_lug";

    /**
     * 单设备回填吊耳校核到 vo。
     */
    private void attachLugCalc(CDeviceInfoVo vo, Integer deviceId) {
        Map<String, DeviceLugCalcVo> slotMap = batchLoadLugCalc(List.of(deviceId))
            .getOrDefault(deviceId, Map.of());
        vo.setMainLugCalc(slotMap.get(LUG_SLOT_MAIN));
        vo.setTailLugCalc(slotMap.get(LUG_SLOT_TAIL));
    }

    /**
     * 批量按设备 ID 加载吊耳校核，返回 deviceId → (slot → vo)。
     */
    private Map<Integer, Map<String, DeviceLugCalcVo>> batchLoadLugCalc(List<Integer> deviceIds) {
        if (deviceIds == null || deviceIds.isEmpty()) {
            return Map.of();
        }
        LambdaQueryWrapper<DDeviceRiggingCalc> lqw = Wrappers.lambdaQuery();
        lqw.in(DDeviceRiggingCalc::getDeviceId, deviceIds);
        lqw.in(DDeviceRiggingCalc::getSlot, LUG_SLOT_MAIN, LUG_SLOT_TAIL);
        lqw.orderByAsc(DDeviceRiggingCalc::getId);
        List<DDeviceRiggingCalc> records = riggingCalcMapper.selectList(lqw);
        if (records.isEmpty()) {
            return Map.of();
        }
        Map<Integer, Map<String, DeviceLugCalcVo>> result = new HashMap<>();
        for (DDeviceRiggingCalc r : records) {
            result.computeIfAbsent(r.getDeviceId(), k -> new HashMap<>())
                .put(r.getSlot(), toLugCalcVo(r));
        }
        return result;
    }

    private DeviceLugCalcVo toLugCalcVo(DDeviceRiggingCalc r) {
        DeviceLugCalcVo vo = new DeviceLugCalcVo();
        vo.setId(r.getId());
        vo.setSlot(r.getSlot());
        vo.setLugType(r.getAlgorithmCode());
        vo.setRefId(r.getRefId());
        vo.setPassed(r.getPassed());
        Map<String, Object> input = parseJson(r.getInputJson());
        vo.setInput(input);
        vo.setResult(parseJson(r.getResultJson()));
        attachLugTypedParams(vo, input);
        return vo;
    }

    /**
     * 按 lugType 把 input Map 转回强类型 Params 写回 vo，便于前端编辑表单直接复用 BO 字段。
     */
    private void attachLugTypedParams(DeviceLugCalcVo vo, Map<String, Object> input) {
        if (input == null || vo.getLugType() == null) {
            return;
        }
        switch (vo.getLugType()) {
            case LugRiggingCalcHandler.CODE_SHAFT ->
                vo.setShaft(objectMapper.convertValue(input, DeviceLugCalcBo.ShaftParams.class));
            case LugRiggingCalcHandler.CODE_SIDEWALL ->
                vo.setSidewall(objectMapper.convertValue(input, DeviceLugCalcBo.SidewallParams.class));
            case LugRiggingCalcHandler.CODE_PLATE ->
                vo.setPlate(objectMapper.convertValue(input, DeviceLugCalcBo.PlateParams.class));
            case LugRiggingCalcHandler.CODE_TOP_PLATE ->
                vo.setTopPlate(objectMapper.convertValue(input, DeviceLugCalcBo.TopPlateParams.class));
            case LugRiggingCalcHandler.CODE_HANG_COVER ->
                vo.setHangCover(objectMapper.convertValue(input, DeviceLugCalcBo.HangCoverParams.class));
            default -> { /* 未知 lugType 时不强转，保持 input Map 即可 */ }
        }
    }

    private Map<String, Object> parseJson(String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readValue(json, new TypeReference<Map<String, Object>>() {});
        } catch (Exception e) {
            log.warn("解析吊耳校核 JSON 失败: {}", e.getMessage());
            return null;
        }
    }

    /**
     * 持久化单条吊耳校核。calcBo 为 null 时物理删除该槽位旧记录（整体替换）。
     */
    private void persistLugCalc(Integer deviceId, String slot, DeviceLugCalcBo calcBo) {
        if (deviceId == null) {
            return;
        }
        // 整体替换：先物理删除该 (deviceId, slot) 旧记录，避开唯一索引 + 软删冲突
        riggingCalcMapper.physicalDeleteByDeviceIdAndSlot(deviceId, slot);

        if (calcBo == null || StringUtils.isBlank(calcBo.getLugType())) {
            return;
        }
        Map<String, Object> input = toLugInputMap(calcBo);
        if (input == null) {
            return;
        }
        // 轴式吊耳：吊耳型式（data1=AXA/AXB/AXC）不在前端入参里，
        // 按 refId 关联 d_lifting_ear.lifting_ear_series（如 AXB-5）取前缀补齐
        if (LugRiggingCalcHandler.CODE_SHAFT.equals(calcBo.getLugType())
            && calcBo.getRefId() != null
            && StringUtils.isBlank(Objects.toString(input.get("data1"), null))) {
            org.lifting.admin.domain.vo.DLiftingEarVo ear = liftingEarMapper.selectVoById(calcBo.getRefId());
            if (ear != null && StringUtils.isNotBlank(ear.getLiftingEarSeries())) {
                input.put("data1", ear.getLiftingEarSeries().split("-")[0].trim());
            }
        }

        Integer passed;
        Object result;
        try {
            LugRiggingCalcHandler.LugCalcOutcome outcome =
                lugRiggingCalcHandler.calculate(calcBo.getLugType(), input);
            passed = outcome.passed();
            result = outcome.result();
        } catch (Exception e) {
            log.error("吊耳校核失败 deviceId={}, slot={}, lugType={}: {}",
                deviceId, slot, calcBo.getLugType(), e.getMessage(), e);
            passed = 0;
            result = Map.of("passed", 0, "error", e.getMessage() == null ? "校核失败" : e.getMessage());
        }

        DDeviceRiggingCalc entity = new DDeviceRiggingCalc();
        entity.setDeviceId(deviceId);
        entity.setSlot(slot);
        entity.setAlgorithmCode(calcBo.getLugType());
        entity.setRefId(calcBo.getRefId());
        entity.setPassed(passed);
        entity.setInputJson(writeJson(input));
        entity.setResultJson(writeJson(result));
        riggingCalcMapper.insert(entity);
    }

    /**
     * 按 lugType 取出对应嵌套参数并转 Map，交给 Handler 进一步映射到各算法 BO。
     */
    private Map<String, Object> toLugInputMap(DeviceLugCalcBo calc) {
        Object params = switch (calc.getLugType()) {
            case LugRiggingCalcHandler.CODE_SHAFT -> calc.getShaft();
            case LugRiggingCalcHandler.CODE_SIDEWALL -> calc.getSidewall();
            case LugRiggingCalcHandler.CODE_PLATE -> calc.getPlate();
            case LugRiggingCalcHandler.CODE_TOP_PLATE -> calc.getTopPlate();
            case LugRiggingCalcHandler.CODE_HANG_COVER -> calc.getHangCover();
            default -> null;
        };
        if (params == null) {
            return null;
        }
        try {
            return objectMapper.convertValue(params, new TypeReference<Map<String, Object>>() {});
        } catch (Exception e) {
            log.warn("吊耳入参转 Map 失败: {}", e.getMessage());
            return null;
        }
    }

    private String writeJson(Object value) {
        if (value == null) {
            return null;
        }
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception e) {
            log.warn("序列化吊耳校核 JSON 失败: {}", e.getMessage());
            return null;
        }
    }

    // ================================================================
    // 设备受力计算持久化辅助方法
    // ================================================================

    /** 槽位：设备受力计算 */
    private static final String DEVICE_FORCE_SLOT = "device_force";
    /** 算法编码：设备受力 */
    private static final String DEVICE_FORCE_ALGO = "deviceForce";

    /**
     * 单设备加载设备受力计算结果。
     */
    private DeviceForceCalcVo loadDeviceForceCalc(Integer deviceId) {
        return batchLoadDeviceForceCalc(List.of(deviceId)).get(deviceId);
    }

    /**
     * 批量按设备 ID 加载设备受力计算结果。
     */
    private Map<Integer, DeviceForceCalcVo> batchLoadDeviceForceCalc(List<Integer> deviceIds) {
        if (deviceIds == null || deviceIds.isEmpty()) {
            return Map.of();
        }
        LambdaQueryWrapper<DDeviceRiggingCalc> lqw = Wrappers.lambdaQuery();
        lqw.eq(DDeviceRiggingCalc::getSlot, DEVICE_FORCE_SLOT);
        lqw.in(DDeviceRiggingCalc::getDeviceId, deviceIds);
        lqw.orderByAsc(DDeviceRiggingCalc::getId);
        List<DDeviceRiggingCalc> records = riggingCalcMapper.selectList(lqw);
        if (records.isEmpty()) {
            return Map.of();
        }
        Map<Integer, DeviceForceCalcVo> result = new HashMap<>();
        for (DDeviceRiggingCalc r : records) {
            result.put(r.getDeviceId(), toDeviceForceCalcVo(r));
        }
        return result;
    }

    private DeviceForceCalcVo toDeviceForceCalcVo(DDeviceRiggingCalc r) {
        DeviceForceCalcVo vo = new DeviceForceCalcVo();
        vo.setId(r.getId());
        vo.setPassed(r.getPassed());
        Map<String, Object> input = parseJson(r.getInputJson());
        vo.setInput(input);
        vo.setResult(parseJson(r.getResultJson()));
        if (input != null) {
            // 将 input Map 转 DeviceForceBo 再回填强类型字段，与保存 BO 字段一一对应
            DeviceForceBo bo = objectMapper.convertValue(input, DeviceForceBo.class);
            vo.setLiftingMassQ(bo.getLiftingMassQ());
            vo.setDynamicLoadFactorKd(bo.getDynamicLoadFactorKd());
            vo.setUnevenFactorKu(bo.getUnevenFactorKu());
            vo.setDistanceL1(bo.getDistanceL1());
            vo.setDistanceL2(bo.getDistanceL2());
            vo.setDistanceL3(bo.getDistanceL3());
            vo.setDistanceL4(bo.getDistanceL4());
            vo.setTotalLengthL5(bo.getTotalLengthL5());
            vo.setDistanceL6(bo.getDistanceL6());
            vo.setDistanceL7(bo.getDistanceL7());
            vo.setInnerDiameterDm(bo.getInnerDiameterDm());
            vo.setWallThicknessT(bo.getWallThicknessT());
            vo.setMaterial(bo.getMaterial());
            vo.setYieldStrength(bo.getYieldStrength());
        }
        return vo;
    }

    /**
     * 持久化设备受力计算。calcBo 为 null 时整体删除该槽位旧记录（前端不传则清空）。
     */
    private void persistDeviceForceCalc(Integer deviceId, DeviceForceBo calcBo) {
        if (deviceId == null) {
            return;
        }
        // 整体替换：先物理删除该 (deviceId, slot) 旧记录
        riggingCalcMapper.physicalDeleteByDeviceIdAndSlot(deviceId, DEVICE_FORCE_SLOT);

        if (calcBo == null) {
            return;
        }
        Map<String, Object> input;
        Object result;
        Integer passed;
        try {
            input = objectMapper.convertValue(calcBo, new TypeReference<Map<String, Object>>() {});
            DeviceForceCalcResultVo calcResult = deviceForceService.calculate(calcBo);
            result = objectMapper.convertValue(calcResult, new TypeReference<Map<String, Object>>() {});
            passed = calcResult.getPassed();
        } catch (Exception e) {
            log.error("设备受力计算失败 deviceId={}: {}", deviceId, e.getMessage(), e);
            passed = 0;
            input = null;
            result = Map.of("passed", 0, "error", e.getMessage() == null ? "计算失败" : e.getMessage());
        }

        DDeviceRiggingCalc entity = new DDeviceRiggingCalc();
        entity.setDeviceId(deviceId);
        entity.setSlot(DEVICE_FORCE_SLOT);
        entity.setAlgorithmCode(DEVICE_FORCE_ALGO);
        entity.setPassed(passed);
        entity.setInputJson(writeJson(input));
        entity.setResultJson(writeJson(result));
        riggingCalcMapper.insert(entity);
    }
}
