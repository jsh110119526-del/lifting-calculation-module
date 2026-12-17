package org.lifting.admin.controller;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.lifting.admin.domain.bo.ConstructionMethodQueryBo;
import org.lifting.admin.domain.bo.ConstructionMethodSaveBo;
import org.lifting.admin.domain.vo.ConstructionMethodVo;
import org.lifting.admin.service.IConstructionMethodService;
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

import java.util.List;

/**
 * 工法标准（查询页 + 管理页共用一个 Controller）
 */
@Validated
@RequiredArgsConstructor
@RestController
@RequestMapping("/construction-method")
public class ConstructionMethodController extends BaseController {

    private final IConstructionMethodService constructionMethodService;

    /** 管理页分页查询：包含未上传 PDF 的记录 */
    @GetMapping("/list")
    public TableDataInfo<ConstructionMethodVo> list(ConstructionMethodQueryBo bo, PageQuery pageQuery) {
        return constructionMethodService.managePageList(bo, pageQuery);
    }

    /** 查询页：仅返回已上传 PDF 的记录 */
    @GetMapping("/query")
    public TableDataInfo<ConstructionMethodVo> query(ConstructionMethodQueryBo bo, PageQuery pageQuery) {
        return constructionMethodService.queryList(bo, pageQuery);
    }

    /** 分类下拉项 */
    @GetMapping("/options")
    public R<List<String>> options() {
        return R.ok(constructionMethodService.queryCategories());
    }

    /** 查询详情（pdfOssId 会通过 VO Translation 同时得到 pdfUrl） */
    @GetMapping("/{id}")
    public R<ConstructionMethodVo> getInfo(@NotNull @PathVariable("id") Long id) {
        return R.ok(constructionMethodService.getById(id));
    }

    /** 新增基本信息 */
    @Log(title = "工法标准管理", businessType = BusinessType.INSERT)
    @PostMapping("/add")
    public R<Long> add(@Validated(AddGroup.class) @RequestBody ConstructionMethodSaveBo bo) {
        return R.ok(constructionMethodService.insertRecord(bo));
    }

    /** 修改基本信息 */
    @Log(title = "工法标准管理", businessType = BusinessType.UPDATE)
    @PutMapping("/edit")
    public R<Void> edit(@Validated(EditGroup.class) @RequestBody ConstructionMethodSaveBo bo) {
        constructionMethodService.updateRecord(bo);
        return R.ok();
    }

    /** 上传/替换 PDF；文件上传到 OSS 后把返回的 ossId 写入 pdf_oss_id */
    @Log(title = "工法标准管理-上传 PDF", businessType = BusinessType.UPDATE)
    @PostMapping(value = "/{id}/upload-pdf", consumes = {"multipart/form-data"})
    public R<Void> uploadPdf(@NotNull @PathVariable("id") Long id,
                             @RequestPart("file") MultipartFile file) {
        constructionMethodService.replacePdfFile(id, file);
        return R.ok();
    }

    /** 上传/替换封面图片；文件上传到 OSS 后把返回的 ossId 写入 cover_oss_id */
    @Log(title = "工法标准管理-上传封面", businessType = BusinessType.UPDATE)
    @PostMapping(value = "/{id}/upload-cover", consumes = {"multipart/form-data"})
    public R<Void> uploadCover(@NotNull @PathVariable("id") Long id,
                               @RequestPart("file") MultipartFile file) {
        constructionMethodService.replaceCover(id, file);
        return R.ok();
    }

    /** 批量删除业务记录，不级联删除 OSS 文件 */
    @Log(title = "工法标准管理", businessType = BusinessType.DELETE)
    @DeleteMapping("/{ids}")
    public R<Void> remove(@NotEmpty @PathVariable("ids") Long[] ids) {
        constructionMethodService.deleteWithValidByIds(List.of(ids), Boolean.TRUE);
        return R.ok();
    }
}
