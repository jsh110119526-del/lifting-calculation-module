package org.lifting.admin.controller;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.lifting.admin.domain.bo.CDeviceInfoBo;
import org.lifting.admin.domain.vo.CDeviceInfoVo;
import org.lifting.admin.domain.vo.CDeviceLiftingConfigVo;
import org.lifting.admin.service.ICDeviceInfoService;
import org.lifting.common.core.domain.R;
import org.lifting.common.core.validate.AddGroup;
import org.lifting.common.core.validate.EditGroup;
import org.lifting.common.idempotent.annotation.RepeatSubmit;
import org.lifting.common.log.annotation.Log;
import org.lifting.common.log.enums.BusinessType;
import org.lifting.common.mybatis.core.page.PageQuery;
import org.lifting.common.mybatis.core.page.TableDataInfo;
import org.lifting.common.web.core.BaseController;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 设备信息表
 *
 * @author songliang
 * @date 2026-05-26
 */
@Validated
@RequiredArgsConstructor
@RestController
@RequestMapping("/deviceInfo")
public class CDeviceInfoController extends BaseController {

    private final ICDeviceInfoService cDeviceInfoService;

    /** 分页查询设备信息列表。 */
    @GetMapping("/list")
    public TableDataInfo<CDeviceInfoVo> list(CDeviceInfoBo bo, PageQuery pageQuery) {
        return cDeviceInfoService.queryPageList(bo, pageQuery);
    }

    /** 根据主键查询设备详细信息。 */
    @GetMapping("/{id}")
    public R<CDeviceInfoVo> getInfo(
        @NotNull(message = "主键不能为空") @PathVariable("id") Integer id) {
        return R.ok(cDeviceInfoService.queryById(id));
    }

    /**
     * 按设备 ID 查询完整吊装配置。
     * Word 导出接口 HoistingDocumentController 将调用同一个 Service 方法取数。
     */
    @GetMapping("/{id}/liftingConfig")
    public R<CDeviceLiftingConfigVo> getLiftingConfig(
        @NotNull(message = "主键不能为空") @PathVariable("id") Integer id) {
        return R.ok(cDeviceInfoService.queryLiftingConfigById(id));
    }

    /** 新增设备信息。 */
    @Log(title = "设备信息", businessType = BusinessType.INSERT)
    @RepeatSubmit()
    @PostMapping
    public R<Void> add(@Validated(AddGroup.class) @RequestBody CDeviceInfoBo bo) {
        return toAjax(cDeviceInfoService.insertByBo(bo));
    }

    /** 修改设备信息。 */
    @Log(title = "设备信息", businessType = BusinessType.UPDATE)
    @RepeatSubmit()
    @PutMapping
    public R<Void> edit(@Validated(EditGroup.class) @RequestBody CDeviceInfoBo bo) {
        return toAjax(cDeviceInfoService.updateByBo(bo));
    }

    /** 删除设备信息，支持批量。 */
    @Log(title = "设备信息", businessType = BusinessType.DELETE)
    @DeleteMapping("/{ids}")
    public R<Void> remove(
        @NotEmpty(message = "主键不能为空") @PathVariable("ids") Integer[] ids) {
        return toAjax(cDeviceInfoService.deleteWithValidByIds(List.of(ids), true));
    }
}
