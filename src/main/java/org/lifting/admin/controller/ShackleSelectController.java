package org.lifting.admin.controller;

import cn.hutool.core.date.DateUtil;
import com.deepoove.poi.XWPFTemplate;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.lifting.admin.domain.bo.ShackleSelectBo;
import org.lifting.admin.domain.vo.ShackleSelectCalResVo;
import org.lifting.admin.domain.vo.ShackleSelectCalcResultVo;
import org.lifting.admin.service.IShackleSelectService;
import org.lifting.admin.util.DocExportUtil;
import org.lifting.admin.util.DocxToPdfConverter;
import org.lifting.common.core.domain.R;
import org.lifting.common.log.annotation.Log;
import org.lifting.common.log.enums.BusinessType;
import org.springframework.core.io.ClassPathResource;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URLEncoder;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.Map;

/** 卸扣选型计算与计算书导出接口。 */
@Validated
@RestController
@RequiredArgsConstructor
@RequestMapping("/shackleSelect")
public class ShackleSelectController {

    private static final String TEMPLATE_PATH = "template/shackleSelect/卸扣计算书.docx";

    private final IShackleSelectService shackleSelectService;
    private final DocxToPdfConverter docxToPdfConverter;

    /** 计算单个卸扣载荷，并查询满足载荷的推荐卸扣。 */
    @Log(title = "卸扣选型计算", businessType = BusinessType.OTHER)
    @PostMapping("/calculate")
    public R<ShackleSelectCalcResultVo> calculate(@Validated @RequestBody ShackleSelectBo bo) {
        return R.ok(shackleSelectService.calculate(bo));
    }

    /** 下载用户选定卸扣的 Word 计算书。 */
    @Log(title = "卸扣选型计算书导出", businessType = BusinessType.OTHER)
    @PostMapping("/download")
    public void download(@Validated @RequestBody ShackleSelectBo bo,
                         HttpServletResponse response) throws IOException {
        ShackleSelectCalResVo vo = shackleSelectService.calculateForExport(bo);
        byte[] content = renderWord(vo);
        writeResponse(response, content);
    }

    /** 下载用户选定卸扣的 PDF 计算书。 */
    @Log(title = "卸扣选型计算书PDF", businessType = BusinessType.OTHER)
    @PostMapping("/download/pdf")
    public void downloadPdf(@Validated @RequestBody ShackleSelectBo bo,
                            HttpServletResponse response) throws Exception {
        ShackleSelectCalResVo vo = shackleSelectService.calculateForExport(bo);
        byte[] docxBytes = renderWord(vo);
        byte[] pdfBytes = docxToPdfConverter.convert(docxBytes, "卸扣计算书.docx");
        DocExportUtil.exportBytes(response, pdfBytes, "卸扣计算书_", "application/pdf", "pdf");
    }

    /** 完整吊装方案流程调用：返回渲染好的卸扣计算书 docx 字节流。 */
    public byte[] renderShackleSelectReportBytes(ShackleSelectBo bo) throws IOException {
        ShackleSelectCalResVo vo = shackleSelectService.calculateForExport(bo);
        return renderWord(vo);
    }

    private byte[] renderWord(ShackleSelectCalResVo vo) throws IOException {
        ClassPathResource resource = new ClassPathResource(TEMPLATE_PATH);
        if (!resource.exists()) {
            throw new IllegalStateException("系统找不到 Word 模板：" + TEMPLATE_PATH);
        }
        try (ByteArrayOutputStream output = new ByteArrayOutputStream();
             XWPFTemplate template = XWPFTemplate.compile(resource.getInputStream()).render(buildData(vo))) {
            template.write(output);
            return output.toByteArray();
        } catch (Exception e) {
            throw new IllegalStateException("卸扣计算书渲染失败：" + e.getMessage(), e);
        }
    }

    /** Map 的 key 与 Word 模板中的占位符严格对应。 */
    private Map<String, Object> buildData(ShackleSelectCalResVo vo) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("G", vo.getLiftingMassG());
        data.put("Kd", vo.getDynamicLoadFactorKd());
        data.put("Ku", vo.getUnevenFactorKu());
        data.put("n", vo.getLiftingPointCountN());
        data.put("ang", vo.getAngle());
        data.put("T", vo.getSingleShackleLoadT());
        data.put("brandname", vo.getBrandName());
        data.put("series_name", vo.getSeriesName());
        data.put("productname", vo.getProductName());
        data.put("eding", vo.getRatedLoad());
        return data;
    }

    private void writeResponse(HttpServletResponse response, byte[] content) throws IOException {
        response.setContentType("application/vnd.openxmlformats-officedocument.wordprocessingml.document");
        response.setCharacterEncoding("UTF-8");
        String rawFileName = "卸扣计算书_" + DateUtil.format(new Date(), "yyyyMMddHHmmss") + ".docx";
        String fileName = URLEncoder.encode(rawFileName, "UTF-8").replace("+", "%20");
        response.setHeader("Content-Disposition", "attachment;filename*=UTF-8''" + fileName);
        response.getOutputStream().write(content);
        response.flushBuffer();
    }
}
