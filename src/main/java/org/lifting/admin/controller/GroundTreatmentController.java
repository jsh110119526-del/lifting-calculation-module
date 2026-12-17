package org.lifting.admin.controller;

import lombok.RequiredArgsConstructor;
import org.lifting.admin.domain.bo.GroundTreatmentBo;
import org.lifting.admin.domain.vo.GroundTreatmentVo;
import org.lifting.admin.service.IGroundTreatmentService;
import org.lifting.admin.util.DocExportUtil;
import org.lifting.admin.util.DocxToPdfConverter;
import org.lifting.common.core.domain.R;
import org.lifting.common.log.annotation.Log;
import org.lifting.common.log.enums.BusinessType;
import org.lifting.common.web.core.BaseController;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;

/**
 * 地基处理（换填垫层法）计算 Controller
 */
@Validated
@RequiredArgsConstructor
@RestController
@RequestMapping("/ground-treatment")
public class GroundTreatmentController extends BaseController {

    private final IGroundTreatmentService groundTreatmentService;
    private final DocxToPdfConverter docxToPdfConverter;

    /**
     * 计算地基处理（换填垫层法）
     */
    @Log(title = "地基处理-换填垫层法计算", businessType = BusinessType.OTHER)
    @PostMapping("/calculate")
    public R<GroundTreatmentVo> calculate(@Validated @RequestBody GroundTreatmentBo bo) {
        return R.ok(groundTreatmentService.calculate(bo));
    }

    /**
     * 下载地基处理计算书（docx）
     */
    @Log(title = "地基处理-换填垫层法计算书导出", businessType = BusinessType.OTHER)
    @PostMapping("/download/template")
    public void downloadTemplate(HttpServletResponse response, @Validated @RequestBody GroundTreatmentBo bo) throws IOException {
        DocExportUtil.exportWord(response, groundTreatmentService.downloadReplacementMethod(bo), "地基处理计算书_");
    }

    /**
     * 下载地基处理计算书（pdf）
     * <p>先生成 docx，再调 yly-doc-handle 服务转成 pdf 返回。</p>
     */
    @Log(title = "地基处理-换填垫层法计算书PDF", businessType = BusinessType.OTHER)
    @PostMapping("/download/pdf")
    public void downloadPdf(HttpServletResponse response, @Validated @RequestBody GroundTreatmentBo bo) throws IOException {
        // 1. 生成 docx
        byte[] docxBytes = groundTreatmentService.downloadReplacementMethod(bo);
        // 2. 调 doc-handle 转 pdf
        byte[] pdfBytes = docxToPdfConverter.convert(docxBytes, "地基处理计算书.docx");
        // 3. 写回 pdf
        DocExportUtil.exportBytes(response, pdfBytes, "地基处理计算书_", "application/pdf", "pdf");
    }
}
