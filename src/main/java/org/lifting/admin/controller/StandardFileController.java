package org.lifting.admin.controller;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.lifting.admin.domain.bo.StandardBatchImportBo;
import org.lifting.admin.domain.bo.StandardFileQueryBo;
import org.lifting.admin.domain.bo.StandardFileSaveBo;
import org.lifting.admin.domain.vo.StandardBatchImportVo;
import org.lifting.admin.domain.vo.StandardFileVo;
import org.lifting.admin.domain.vo.StandardFilterOptionsVo;
import org.lifting.admin.service.IStandardFileService;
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
 * 标准文档管理（CRUD + 文件上传）。
 * <p>
 * 与查询页面（{@code /standard/*}）解耦：查询页只读，管理页负责增删改 + 文件上传。
 * 文件全部走 OSS（{@code RemoteFileService.upload}），库表存 {@code pdfOssId/coverOssId}。
 */
@Validated
@RequiredArgsConstructor
@RestController
@RequestMapping("/standard-file")
public class StandardFileController extends BaseController {

    private final IStandardFileService standardFileService;

    /**
     * 管理页：分页查询（含未上传文件的记录）。
     */
    @GetMapping("/list")
    public TableDataInfo<StandardFileVo> list(StandardFileQueryBo bo, PageQuery pageQuery) {
        return standardFileService.managePageList(bo, pageQuery);
    }

    /**
     * 查询页（只读）：按标准前缀 + 分类分页，仅返回已上传 PDF 的记录。
     */
    @GetMapping("/query")
    public TableDataInfo<StandardFileVo> query(StandardFileQueryBo bo, PageQuery pageQuery) {
        return standardFileService.queryList(bo, pageQuery);
    }

    /**
     * 管理页：查询单条详情（含 ossId 解析后的 url）。
     */
    @GetMapping("/{id}")
    public R<StandardFileVo> getInfo(@NotNull @PathVariable("id") Long id) {
        return R.ok(standardFileService.getById(id));
    }

    /**
     * 管理页：新增一条标准记录（基本字段，不含文件）。
     */
    @Log(title = "标准文件管理", businessType = BusinessType.INSERT)
    @PostMapping("/add")
    public R<Long> add(@Validated(AddGroup.class) @RequestBody StandardFileSaveBo bo) {
        return R.ok(standardFileService.insertWithFile(bo, null, null));
    }

    /**
     * 管理页：修改基本字段（分类/名称/代号）。
     */
    @Log(title = "标准文件管理", businessType = BusinessType.UPDATE)
    @PutMapping("/edit")
    public R<Void> edit(@Validated(EditGroup.class) @RequestBody StandardFileSaveBo bo) {
        standardFileService.updateRecord(bo);
        return R.ok();
    }

    /**
     * 管理页：上传 PDF 文件（multipart），内部走 OSS 上传并回写 ossId。
     */
    @Log(title = "标准文件管理-上传 PDF", businessType = BusinessType.UPDATE)
    @PostMapping(value = "/{id}/upload-pdf", consumes = {"multipart/form-data"})
    public R<Void> uploadPdf(@NotNull @PathVariable("id") Long id,
                             @RequestPart("file") MultipartFile file) {
        standardFileService.replacePdfFile(id, file);
        return R.ok();
    }

    /**
     * 管理页：上传封面图片（multipart），内部走 OSS 上传并回写 ossId。
     */
    @Log(title = "标准文件管理-上传封面", businessType = BusinessType.UPDATE)
    @PostMapping(value = "/{id}/upload-cover", consumes = {"multipart/form-data"})
    public R<Void> uploadCover(@NotNull @PathVariable("id") Long id,
                               @RequestPart("file") MultipartFile file) {
        standardFileService.replaceCover(id, file);
        return R.ok();
    }

    /**
     * 管理页：批量删除记录（不级联清理 OSS 资源，按需另开清理接口）。
     */
    @Log(title = "标准文件管理", businessType = BusinessType.DELETE)
    @DeleteMapping("/{ids}")
    public R<Void> remove(@NotEmpty @PathVariable("ids") Long[] ids) {
        standardFileService.deleteWithValidByIds(List.of(ids), Boolean.TRUE);
        return R.ok();
    }

    /**
     * 管理页：从本地目录批量导入（按文件名匹配）。详见 {@code StandardBatchImportBo}。
     */
    @Log(title = "标准文件管理-批量导入", businessType = BusinessType.IMPORT)
    @PostMapping("/batch-import-from-local")
    public R<StandardBatchImportVo> batchImportFromLocal(@Valid @RequestBody StandardBatchImportBo bo) {
        return R.ok(standardFileService.batchImportFromLocal(bo));
    }

    /**
     * 筛选项（分类、标准前缀）——管理页可复用查询页的字典。
     */
    @GetMapping("/options")
    public R<StandardFilterOptionsVo> options() {
        return R.ok(standardFileService.queryOptions());
    }

    /** 仅替换 URL 用的最小 BO（已废弃，保留仅为兼容性参考） */
    @Deprecated
    @Data
    public static class UrlReplaceBo {
        @jakarta.validation.constraints.NotBlank(message = "URL 不能为空")
        private String url;
    }
}