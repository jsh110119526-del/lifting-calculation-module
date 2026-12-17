package org.lifting.admin.controller;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.lifting.admin.domain.bo.TemplateTableConfigBo;
import org.lifting.admin.domain.vo.TemplateTableConfigVo;
import org.lifting.admin.service.ITemplateTableConfigService;
import org.lifting.admin.util.OssDownloader;
import org.lifting.admin.util.UploadedTableRenderer;
import org.lifting.common.core.domain.R;
import org.lifting.common.core.validate.AddGroup;
import org.lifting.common.core.validate.EditGroup;
import org.lifting.common.log.annotation.Log;
import org.lifting.common.log.enums.BusinessType;
import org.lifting.common.mybatis.core.page.PageQuery;
import org.lifting.common.mybatis.core.page.TableDataInfo;
import org.lifting.common.web.core.BaseController;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 表格模板管理
 *
 * @author Lifting
 */
@Validated
@RequiredArgsConstructor
@RestController
@RequestMapping("/system/tableTemplate")
public class TemplateTableConfigController extends BaseController {

    private final ITemplateTableConfigService tableTemplateService;
    private final OssDownloader ossDownloader;

    /**
     * 查询表格模板分页列表
     */
    @GetMapping("/list")
    public TableDataInfo<TemplateTableConfigVo> list(TemplateTableConfigBo bo, PageQuery pageQuery) {
        return tableTemplateService.queryPageList(bo, pageQuery);
    }

    /**
     * 查询全部表格模板（用于下拉选择）
     */
    @GetMapping("/listAll")
    public R<List<TemplateTableConfigVo>> listAll() {
        return R.ok(tableTemplateService.listAll());
    }

    /**
     * 查询表格模板详情
     */
    @GetMapping("/{tableConfigId:\\d+}")
    public R<TemplateTableConfigVo> getInfo(@NotNull @PathVariable("tableConfigId") Long tableConfigId) {
        return R.ok(tableTemplateService.queryById(tableConfigId));
    }

    /**
     * 新增表格模板
     */
    @Log(title = "表格模板", businessType = BusinessType.INSERT)
    @PostMapping()
    public R<Void> add(@Validated(AddGroup.class) @RequestBody TemplateTableConfigBo bo) {
        return toAjax(tableTemplateService.insertByBo(bo));
    }

    /**
     * 修改表格模板
     */
    @Log(title = "表格模板", businessType = BusinessType.UPDATE)
    @PutMapping()
    public R<Void> edit(@Validated(EditGroup.class) @RequestBody TemplateTableConfigBo bo) {
        return toAjax(tableTemplateService.updateByBo(bo));
    }

    /**
     * 删除表格模板
     */
    @Log(title = "表格模板", businessType = BusinessType.DELETE)
    @DeleteMapping("/{tableConfigIds}")
    public R<Void> remove(@NotEmpty @PathVariable Long[] tableConfigIds) {
        return toAjax(tableTemplateService.deleteWithValidByIds(List.of(tableConfigIds), true));
    }

    /**
     * 查询表格模板引用数
     */
    @GetMapping("/{tableConfigId:\\d+}/refCount")
    public R<Long> getRefCount(@NotNull @PathVariable("tableConfigId") Long tableConfigId) {
        return R.ok(tableTemplateService.countReferences(tableConfigId));
    }

    /**
     * 验证上传的Word模板
     * <p>
     * 前端在用户上传文件后调用此接口，验证模板格式并提取占位符列表
     * </p>
     *
     * @param ossId 模板文件 OSS ID（走 sysOssService 拿现签 URL）
     * @param headerRowCount 表头行数
     * @return 验证结果（valid, message, placeholders）
     */
    @GetMapping("/validateTemplate")
    public R<Map<String, Object>> validateTemplate(
        @RequestParam("ossId") Long ossId,
        @RequestParam("headerRowCount") Integer headerRowCount) {

        if (ossId == null) {
            return R.fail("OSS文件ID不能为空");
        }
        if (headerRowCount == null || headerRowCount < 1) {
            return R.fail("表头行数必须大于等于1");
        }

        try {
            // 下载模板文件（通过 ossId 走 sysOssService 拿现签 URL，避免签名过期）
            byte[] templateBytes = ossDownloader.downloadById(ossId, "子模板(校验-validate)");
            if (templateBytes == null || templateBytes.length == 0) {
                return R.fail("模板文件下载失败，请检查OSS文件");
            }

            // 验证模板并提取占位符
            UploadedTableRenderer.TemplateValidationResult result =
                UploadedTableRenderer.validateTemplate(templateBytes, headerRowCount);

            Map<String, Object> resultMap = new HashMap<>();
            resultMap.put("valid", result.isValid());
            resultMap.put("message", result.getMessage());
            resultMap.put("placeholders", result.getPlaceholders());

            return R.ok(resultMap);
        } catch (Exception e) {
            return R.fail("验证模板失败：" + e.getMessage());
        }
    }

    /**
     * 批量导入表格模板（用于初始化数据）
     * <p>
     * 从指定目录读取所有Word模板文件，自动探测表头行数，批量上传到OSS并保存到数据库
     * </p>
     *
     * @param baseDir 基础目录路径（如：D:/Lifting/project/sa0100/file/算法文档/整体吊装方案/表格/模板/模板）
     * @return 导入结果
     */
    @Log(title = "表格模板批量导入", businessType = BusinessType.INSERT)
    @PostMapping("/batchImport")
    public R<Map<String, Object>> batchImport(
        @RequestParam("baseDir") String baseDir) {

        try {
            Map<String, Object> result = tableTemplateService.batchImportFromDirectory(baseDir, null);
            return R.ok(result);
        } catch (Exception e) {
            return R.fail("批量导入失败：" + e.getMessage());
        }
    }

    /**
     * 更新表格模板的列标签（手动修正）
     * <p>
     * 用于修正自动提取的中文标签不正确的情况
     * </p>
     *
     * @param tableConfigId 表格模板ID
     * @param request 请求参数，包含 columns 列定义 JSON 字符串
     * @return 是否成功
     */
    @Log(title = "更新列标签", businessType = BusinessType.UPDATE)
    @PutMapping("/{tableConfigId}/columnLabels")
    public R<Void> updateColumnLabels(
        @PathVariable("tableConfigId") Long tableConfigId,
        @RequestBody Map<String, String> request) {

        try {
            String columns = request.get("columns");
            return toAjax(tableTemplateService.updateColumnLabels(tableConfigId, columns));
        } catch (Exception e) {
            return R.fail("更新列标签失败：" + e.getMessage());
        }
    }

    /**
     * 从模板重新提取列标签（模板更新后使用）
     * <p>
     * 当Word模板文件更新后，重新提取列定义并更新到数据库
     * </p>
     *
     * @param tableConfigId 表格模板ID
     * @return 重新提取的列定义
     */
    @Log(title = "重新提取列标签", businessType = BusinessType.UPDATE)
    @PostMapping("/{tableConfigId}/reExtractColumnLabels")
    public R<List<Map<String, String>>> reExtractColumnLabels(
        @PathVariable("tableConfigId") Long tableConfigId) {

        try {
            List<Map<String, String>> result = tableTemplateService.reExtractColumnLabels(tableConfigId);
            return R.ok(result);
        } catch (Exception e) {
            return R.fail("重新提取列标签失败：" + e.getMessage());
        }
    }

    /**
     * 解析Excel
     * <p>
     * 根据 table_config_id 查询 template_table_config.columns，
     * 使用Excel中文表头匹配columns中的label，并转换成对应的name返回。
     * </p>
     *
     * @param excel Excel文件
     * @param tableConfigId 表格模板ID；不传时默认使用需求指定ID
     * @return 解析后的数据数组
     */
    @PostMapping(value = "/parseExcel", consumes = "multipart/form-data")
    public R<List<Map<String, Object>>> parseExcel(
        @RequestPart("excel") MultipartFile excel,
        @RequestParam(value = "table_config_id", defaultValue = "2074763226734362626") Long tableConfigId) {

        if (excel == null || excel.isEmpty()) {
            return R.fail("Excel文件不能为空");
        }

        try {
            List<Map<String, Object>> result = tableTemplateService.parseExcel(
                excel.getInputStream(), tableConfigId);
            return R.ok(result);
        } catch (Exception e) {
            return R.fail("解析Excel失败：" + e.getMessage());
        }
    }

}
