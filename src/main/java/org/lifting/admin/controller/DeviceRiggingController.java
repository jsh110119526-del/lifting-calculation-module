package org.lifting.admin.controller;

import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.lifting.admin.domain.bo.RiggingConfigBo;
import org.lifting.admin.domain.vo.RiggingConfigVo;
import org.lifting.admin.domain.vo.RiggingOptionVo;
import org.lifting.admin.domain.vo.RiggingSummaryVo;
import org.lifting.admin.service.IDeviceRiggingService;
import org.lifting.admin.service.IRiggingOptionService;
import org.lifting.common.core.domain.R;
import org.lifting.common.web.core.BaseController;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 设备吊索具配置（整体保存/查询入口）
 * <p>
 * 管理一个设备下的平衡梁、吊耳卸扣及五类索具的统一配置，
 * 保存时采用「先清空再整体替换」策略。
 *
 * @author songliang
 * @date 2026-05-26
 */
@Validated
@RequiredArgsConstructor
@RestController
@RequestMapping("/deviceInfo")
public class DeviceRiggingController extends BaseController {

    private final IDeviceRiggingService deviceRiggingService;

    private final IRiggingOptionService riggingOptionService;

    /**
     * 查询索具下拉选项
     * <p>
     * 从 d_finishedrig 查询索具型号基础参数，
     * 并关联 d_rigging 获取当前设备下对应位置的安全系数、动载系数、不均匀系数等参数。
     *
     * @param deviceId    设备ID
     * @param rigPosition 索具位置，可不传；例如 main_hoist、main_upper、main_lower、tail_hoist
     * @return 索具下拉选项
     */
    @GetMapping("/rigging/options")
    public R<List<RiggingOptionVo>> riggingOptions(
        @RequestParam Integer deviceId,
        @RequestParam(required = false) String rigPosition) {
        return R.ok(riggingOptionService.queryOptions(deviceId, rigPosition));
    }

    /**
     * 获取设备吊索具配置摘要
     * <p>
     * 仅返回平衡梁的类型/载荷/长度，以及各索具的类型/规格/额定载荷，
     * 适合列表页展示。
     *
     * @param deviceId 设备主键ID
     * @return 平衡梁摘要 + 各位置索具摘要（key = rigPosition）
     */
    @GetMapping("/{deviceId}/riggingSummary")
    public R<RiggingSummaryVo> riggingSummary(@NotNull @PathVariable Integer deviceId) {
        return R.ok(deviceRiggingService.getRiggingSummary(deviceId));
    }

    /**
     * 获取设备吊索具配置详情
     * <p>
     * 返回平衡梁关联、吊耳卸扣关联、以及所有索具的完整字段。
     *
     * @param deviceId 设备主键ID
     * @return 完整索具配置（含 JOIN 后的平衡梁/卸扣信息）
     */
    @GetMapping("/{deviceId}/riggingConfig")
    public R<RiggingConfigVo> riggingConfig(@NotNull @PathVariable Integer deviceId) {
        return R.ok(deviceRiggingService.getRiggingConfig(deviceId));
    }

    /**
     * 设备吊索具配置 — 整体保存请求体
     * <p>
     * 保存策略：先清空该设备下所有已有配置，再按请求体逐条插入（整体替换）。
     * 请求体中为 null 或空数组的字段视为「不配置该项」，跳过插入。
     * <p>
     * 四类数据平级传输：
     * <ul>
     *   <li>components[] — 配件（平衡梁 / 卸扣 / 连接件），存入 d_device_component 表</li>
     *   <li>riggings[]  — 索具（主吊 / 上部 / 下部 / 辅拉 / 溜尾），存入 d_rigging 表</li>
     *   <li>distributor  — 分配器（双车主吊有分配器 + 吊盖时使用），存入 d_distributor 表，null 表示无分配器</li>
     *   <li>calcs[] — 校核结果，存入 d_device_rigging_calc（平衡梁由独立 Handler 重算后落库，不通过也保存）</li>
     * </ul>
     *
     * @param deviceId 设备主键ID
     * @param bo       整体保存请求体（含 components / riggings / distributor / calcs）
     * @return 操作结果
     */
    @PutMapping("/{deviceId}/riggingConfig")
    public R<Void> saveRiggingConfig(@NotNull @PathVariable Integer deviceId,
                                     @RequestBody RiggingConfigBo bo) {
        deviceRiggingService.saveRiggingConfig(deviceId, bo);
        return R.ok();
    }
}
