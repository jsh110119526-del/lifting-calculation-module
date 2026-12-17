package org.lifting.admin.controller;

import cn.hutool.core.date.DateUtil;
import com.deepoove.poi.XWPFTemplate;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.lifting.admin.domain.enums.MainLiftFormEnum;
import org.lifting.admin.domain.vo.CDeviceInfoVo;
import org.lifting.admin.domain.vo.CDeviceLiftingConfigVo;
import org.lifting.admin.domain.vo.CraneBindingVo;
import org.lifting.admin.domain.vo.DDistributorVo;
import org.lifting.admin.service.ICDeviceInfoService;
import org.lifting.admin.service.hoisting.CraneFormatter;
import org.lifting.admin.service.hoisting.DeviceFormatter;
import org.lifting.admin.service.hoisting.HoistingFormatUtils;
import org.lifting.admin.service.hoisting.HoistingTemplateResolver;
import org.lifting.admin.service.hoisting.LiftingEarFormatter;
import org.lifting.admin.service.hoisting.RiggingFormatter;
import org.lifting.common.log.annotation.Log;
import org.lifting.common.log.enums.BusinessType;
import org.springframework.core.io.ClassPathResource;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URLEncoder;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 吊装工艺表。
 * 前端访问路由地址为：/admin/hoisting
 *
 * @author Lifting
 * @date 2026-03-27
 */
@Slf4j
@Validated
@RequiredArgsConstructor
@RestController
@RequestMapping("/hoisting")
public class HoistingDocumentController {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    private final ICDeviceInfoService deviceInfoService;
    private final RiggingFormatter riggingFormatter;
    private final CraneFormatter craneFormatter;
    private final DeviceFormatter deviceFormatter;
    private final LiftingEarFormatter liftingEarFormatter;

    /**
     * 按设备 ID 查询完整吊装配置并填充吊装工艺参数表 Word 模板。
     */
    @Log(title = "吊装工艺-参数表导出", businessType = BusinessType.OTHER)
    @PostMapping("/download/hoistingProcessTable/{deviceId}")
    public void downloadHoistingProcessTable(
        HttpServletResponse response,
        @PathVariable("deviceId") Integer deviceId) throws IOException {

        CDeviceLiftingConfigVo config = deviceInfoService.queryLiftingConfigById(deviceId);
        if (config == null || config.getDevice() == null) {
            response.sendError(HttpServletResponse.SC_NOT_FOUND, "设备不存在，deviceId=" + deviceId);
            return;
        }

        Map<String, Object> dataModel = buildDataModel(config);

        String templatePath = HoistingTemplateResolver.resolve(config);
        ClassPathResource templateResource = new ClassPathResource(templatePath);
        if (!templateResource.exists()) {
            // 具体形态模板缺失时回退到通用样式，避免导出直接失败
            log.warn("未找到模板 {}，回退到 {}", templatePath, HoistingTemplateResolver.FALLBACK_TEMPLATE);
            templateResource = new ClassPathResource(HoistingTemplateResolver.FALLBACK_TEMPLATE);
        }
        if (!templateResource.exists()) {
            throw new IllegalStateException("系统找不到 Word 模板：" + templatePath
                + "，且回退模板也不存在：" + HoistingTemplateResolver.FALLBACK_TEMPLATE);
        }
        log.info("吊装工艺表导出 deviceId={} 使用模板={}", deviceId, templateResource.getPath());

        response.setContentType(
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document");
        response.setCharacterEncoding("UTF-8");

        String timestamp = DateUtil.format(new Date(), "yyyyMMddHHmmss");
        String deviceNo = HoistingFormatUtils.text(config.getDevice().getDeviceNo());
        String rawFileName = (deviceNo.isEmpty() ? "吊装工艺参数表" : deviceNo + "_吊装工艺参数表")
            + "_" + timestamp + ".docx";
        String fileName = URLEncoder.encode(rawFileName, "UTF-8").replace("+", "%20");
        response.setHeader("Content-Disposition", "attachment;filename*=UTF-8''" + fileName);

        try (XWPFTemplate template =
                 XWPFTemplate.compile(templateResource.getInputStream()).render(dataModel)) {
            template.write(response.getOutputStream());
            response.flushBuffer();
        } catch (Exception e) {
            log.error("吊装工艺参数表导出失败，deviceId={}", deviceId, e);
            throw new IllegalStateException("吊装工艺参数表导出失败：" + e.getMessage(), e);
        }
    }

    /**
     * 按设备 ID 渲染吊装工艺参数表为字节流，供"完整吊装方案"在内存里直接拼装到主 docx，
     * 不走 HTTP 响应。
     */
    public byte[] renderHoistingProcessTableBytes(Integer deviceId) throws IOException {
        CDeviceLiftingConfigVo config = deviceInfoService.queryLiftingConfigById(deviceId);
        if (config == null || config.getDevice() == null) {
            throw new IllegalArgumentException("设备不存在，deviceId=" + deviceId);
        }

        Map<String, Object> dataModel = buildDataModel(config);

        String templatePath = HoistingTemplateResolver.resolve(config);
        ClassPathResource templateResource = new ClassPathResource(templatePath);
        if (!templateResource.exists()) {
            log.warn("未找到模板 {}，回退到 {}", templatePath, HoistingTemplateResolver.FALLBACK_TEMPLATE);
            templateResource = new ClassPathResource(HoistingTemplateResolver.FALLBACK_TEMPLATE);
        }
        if (!templateResource.exists()) {
            throw new IllegalStateException("系统找不到 Word 模板：" + templatePath
                + "，且回退模板也不存在：" + HoistingTemplateResolver.FALLBACK_TEMPLATE);
        }
        log.info("吊装工艺表渲染 deviceId={} 使用模板={}", deviceId, templateResource.getPath());

        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try (XWPFTemplate template =
                 XWPFTemplate.compile(templateResource.getInputStream()).render(dataModel)) {
            template.write(baos);
        } catch (Exception e) {
            log.error("吊装工艺参数表渲染失败，deviceId={}", deviceId, e);
            throw new IllegalStateException("吊装工艺参数表渲染失败：" + e.getMessage(), e);
        }
        return baos.toByteArray();
    }

    /**
     * 将设备、起重机和索具数据转换成 Word 模板占位符对应的数据。
     */
    private Map<String, Object> buildDataModel(CDeviceLiftingConfigVo config) {
        CDeviceInfoVo device = config.getDevice();
        Map<String, Object> data = new LinkedHashMap<>();

        // 安装方式
        data.put("installType", deviceFormatter.formatInstallType(device.getHoistingType()));
        // 吊装工艺
        data.put("liftingProcess", deviceFormatter.formatMainLiftForm(device.getMainLiftForm(), device.getHoistingType()));
        // 设备名称及位号
        data.put("deviceNameNo", deviceFormatter.joinNameAndNo(device.getDeviceName(), device.getDeviceNo()));
        // 设备规格
        data.put("deviceSpec", deviceFormatter.formatDeviceSpec(device.getDeviceBodySet()));

        // 设备壳重
        data.put("shellWeight", HoistingFormatUtils.text(device.getDeviceWeight()));
        // 设备附件重
        data.put("accessoryWeight", HoistingFormatUtils.text(device.getTotalAccessoryWeight()));
        // 设备本体重量 = 设备壳重 + 设备附件重
        data.put("deviceWeight",
            deviceFormatter.addWeight(device.getDeviceWeight(), device.getTotalAccessoryWeight()));

        // 主吊车钩头+跑绳+吊装绳具总重量
        // 双主机抬吊递送法（有分配器）时还需加上分配器自重
        MainLiftFormEnum mainLiftForm = MainLiftFormEnum.getByCode(device.getMainLiftForm());
        DDistributorVo distributor = config.getDistributor();
        String distributorWeight = distributor == null ? null : distributor.getWeight();
        String mainRiggingWeight =
            riggingFormatter.formatCraneHookRigging(config.getComponents(), config.getRiggings(), "main_",
                mainLiftForm, distributorWeight);
        data.put("mainRiggingWeight", mainRiggingWeight);
        data.put("mainRigging", riggingFormatter.formatRiggings(config.getRiggings(), config.getComponents(), "main_"));
        // 溜尾吊车钩头+跑绳+吊装绳具总重量
        data.put("tailRiggingWeight",
            riggingFormatter.formatCraneHookRigging(config.getComponents(), config.getRiggings(), "tail_",
                mainLiftForm, distributorWeight));
        data.put("tailRigging", riggingFormatter.formatRiggings(config.getRiggings(), config.getComponents(), "tail_"));

        data.put("distributorInfo", deviceFormatter.formatDistributor(config.getDistributor()));
        data.put("connectorInfo", deviceFormatter.formatConnector(config.getComponents()));

        // 主吊耳 / 溜尾吊耳规格字符串
        Integer deviceId = device.getId();
        data.put("mainLugSpec", liftingEarFormatter.formatMainLugSpec(deviceId));
        data.put("tailLugSpec", liftingEarFormatter.formatTailLugSpec(deviceId));


        fillCraneData(data, config.getCraneConfig(), deviceId);

        // 吊装重量 = 主吊车钩头+跑绳+吊装绳具总重量 + 设备净重 + 设备附件总重，起吊和就位共用
        String mainLiftWeight = deviceFormatter.liftWeight(device, mainRiggingWeight);
        data.put("mainLiftWeight", mainLiftWeight);
        data.put("mainPlaceWeight", mainLiftWeight);
        return data;
    }

    /**
     * 解析主吊和溜尾工况 JSON，并填充起吊、就位、溜尾三组数据。
     */
    private void fillCraneData(Map<String, Object> data, CraneBindingVo craneConfig, Integer deviceId) {
        Map<String, Object> liftCondition = Collections.emptyMap();
        Map<String, Object> liftCondition2 = Collections.emptyMap();
        Map<String, Object> placeCondition = Collections.emptyMap();
        Map<String, Object> tailCondition = Collections.emptyMap();

        if (craneConfig != null && craneConfig.getMainCrane() != null) {
            CraneBindingVo.MainCraneInfo mainCrane = craneConfig.getMainCrane();
            liftCondition = parseCondition(mainCrane.getLiftCondition());
            placeCondition = parseCondition(mainCrane.getPlaceCondition());
            if (placeCondition.isEmpty()) {
                placeCondition = liftCondition;
            }
            data.put("mainHookRiggingWeight",
                mainCrane.getMainHook() == null ? "" : HoistingFormatUtils.text(mainCrane.getMainHook().getHookWeight()));
        } else {
            data.put("mainHookRiggingWeight", "");
        }

        if (craneConfig != null && craneConfig.getMainCrane2() != null) {
            CraneBindingVo.MainCraneInfo mainCrane2 = craneConfig.getMainCrane2();
            liftCondition2 = parseCondition(mainCrane2.getLiftCondition());
            data.put("mainHookRiggingWeight2",
                mainCrane2.getMainHook() == null ? "" : HoistingFormatUtils.text(mainCrane2.getMainHook().getHookWeight()));
        } else {
            data.put("mainHookRiggingWeight2", "");
        }

        if (craneConfig != null && craneConfig.getTailCrane() != null) {
            CraneBindingVo.TailCraneInfo tailCrane = craneConfig.getTailCrane();
            tailCondition = parseCondition(tailCrane.getTailCondition());
            data.put("tailHookRiggingWeight",
                tailCrane.getTailHook() == null ? "" : HoistingFormatUtils.text(tailCrane.getTailHook().getHookWeight()));
        } else {
            data.put("tailHookRiggingWeight", "");
        }

        // 解析第一主起重机工况
        putMainCraneFields(data, "", liftCondition);
        // 解析第二主起重机工况
        if (!liftCondition2.isEmpty()){
            putMainCraneFields(data, "2", liftCondition2);
        }

        // 就位工况名
        data.put("mainPlaceCondition", CraneFormatter.conditionName(placeCondition));
        // 就位作业半径
        data.put("mainPlaceRadius", HoistingFormatUtils.firstNonBlank(
            HoistingFormatUtils.value(placeCondition, "selectArr", "Radius", "radius"),
            HoistingFormatUtils.value(placeCondition, "radius")));
        // 就位额定载荷
        data.put("mainPlaceCapacity", HoistingFormatUtils.firstNonBlank(
            HoistingFormatUtils.value(placeCondition, "selectArr", "Radius", "capacity"),
            HoistingFormatUtils.value(placeCondition, "textCapacity"),
            HoistingFormatUtils.value(placeCondition, "capacity")));
        // 就位吊装重量
        data.put("mainPlaceWeight", HoistingFormatUtils.firstNonBlank(
            HoistingFormatUtils.value(placeCondition, "textLiftLoad"),
            HoistingFormatUtils.value(placeCondition, "liftLoad")));
        // 就位吊车负载率
        data.put("mainPlaceLoadFactor", percent(HoistingFormatUtils.firstNonBlank(
            HoistingFormatUtils.value(placeCondition, "loadFactor"),
            HoistingFormatUtils.value(placeCondition, "liftFactor"))));

        // 溜尾吊车吊耳型号
        data.put("tailCraneModel", craneFormatter.craneModel(tailCondition));
        // 溜尾吊车工况名
        data.put("tailCondition", CraneFormatter.conditionName(tailCondition));
        data.put("tailBoomLength", CraneFormatter.boomLength(tailCondition));
        // 溜尾吊车工作半径
        data.put("tailRadius", HoistingFormatUtils.firstNonBlank(
            HoistingFormatUtils.value(tailCondition, "selectArr", "Radius", "radius"),
            HoistingFormatUtils.value(tailCondition, "radius")));
        // 溜尾吊车额定载荷
        data.put("tailCapacity", HoistingFormatUtils.firstNonBlank(
            HoistingFormatUtils.value(tailCondition, "selectArr", "Radius", "capacity"),
            HoistingFormatUtils.value(tailCondition, "textCapacity"),
            HoistingFormatUtils.value(tailCondition, "capacity")));
        // 溜尾吊装总重量：从设备受力计算（slot=device_force）结果中取溜尾力 T 最大值
        data.put("tailLiftWeight", deviceFormatter.tailLiftWeight(deviceId));
        // 溜尾吊车负载率
        data.put("tailLoadFactor", percent(HoistingFormatUtils.firstNonBlank(
            HoistingFormatUtils.value(tailCondition, "loadFactor"),
            HoistingFormatUtils.value(tailCondition, "liftFactor"))));
    }

    /**
     * 填充第1/第2主吊工况字段。suffix 为空表示第1主吊，"2" 表示第2主吊。
     * <p>对应 key 含义（均带 suffix 后缀）：
     * <ul>
     *   <li>mainCraneModel — 主吊起重机型号</li>
     *   <li>mainBoomLength — 主臂长</li>
     *   <li>mainLiftCondition — 起吊工况名</li>
     *   <li>mainLiftRadius — 起吊作业半径</li>
     *   <li>mainLiftCapacity — 起吊额定载荷</li>
     *   <li>mainLiftWeight — 起吊吊装重量</li>
     *   <li>mainLiftLoadFactor — 起吊吊车负载率</li>
     * </ul>
     */
    private void putMainCraneFields(Map<String, Object> data, String suffix, Map<String, Object> condition) {
        // 主吊起重机型号
        data.put("mainCraneModel" + suffix, craneFormatter.craneModel(condition));
        // 主臂长
        data.put("mainBoomLength" + suffix, CraneFormatter.boomLength(condition));
        // 起吊工况名
        data.put("mainLiftCondition" + suffix, CraneFormatter.conditionName(condition));
        // 起吊作业半径
        data.put("mainLiftRadius" + suffix, HoistingFormatUtils.firstNonBlank(
            HoistingFormatUtils.value(condition, "selectArr", "Radius", "radius"),
            HoistingFormatUtils.value(condition, "radius")));
        // 起吊额定载荷
        data.put("mainLiftCapacity" + suffix, HoistingFormatUtils.firstNonBlank(
            HoistingFormatUtils.value(condition, "selectArr", "Radius", "capacity"),
            HoistingFormatUtils.value(condition, "textCapacity"),
            HoistingFormatUtils.value(condition, "capacity")));
        // 起吊吊装重量
        data.put("mainLiftWeight" + suffix, HoistingFormatUtils.firstNonBlank(
            HoistingFormatUtils.value(condition, "textLiftLoad"),
            HoistingFormatUtils.value(condition, "liftLoad")));
        // 起吊吊车负载率
        data.put("mainLiftLoadFactor" + suffix, percent(HoistingFormatUtils.firstNonBlank(
            HoistingFormatUtils.value(condition, "loadFactor"),
            HoistingFormatUtils.value(condition, "liftFactor"))));
    }

    private Map<String, Object> parseCondition(String json) {
        if (json == null || json.isBlank()) {
            return Collections.emptyMap();
        }
        try {
            return OBJECT_MAPPER.readValue(json, new TypeReference<Map<String, Object>>() {
            });
        } catch (Exception e) {
            log.warn("起重机工况 JSON 解析失败：{}", json, e);
            return Collections.emptyMap();
        }
    }

    private String percent(String value) {
        if (value == null || value.isBlank()) {
            return "";
        }
        return value.endsWith("%") ? value : value + "%";
    }
}
