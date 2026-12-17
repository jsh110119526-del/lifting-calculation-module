package org.lifting.admin.controller;

import cn.hutool.core.bean.BeanUtil;
import com.deepoove.poi.XWPFTemplate;
import com.deepoove.poi.config.Configure;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.lifting.admin.domain.bo.ShaftLiftingLugBo;
import org.lifting.admin.domain.vo.CalcResultVo;
import org.lifting.admin.domain.vo.CalcStepVo;
import org.lifting.admin.domain.vo.ShaftLiftingLugCalResVo;
import org.lifting.admin.service.IShaftLiftingLugService;
import org.lifting.admin.util.DocExportUtil;
import org.lifting.admin.util.DocxToPdfConverter;
import org.lifting.common.core.domain.R;
import org.lifting.common.log.annotation.Log;
import org.lifting.common.log.enums.BusinessType;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** 轴式吊耳计算书独立导出接口。 */
@Slf4j
@Validated
@RestController
@RequiredArgsConstructor
@RequestMapping("/shaftLiftingLugExport")
public class ShaftLiftingLugExportController {

    private static final String DOCX_CONTENT_TYPE =
        "application/vnd.openxmlformats-officedocument.wordprocessingml.document";

    private static final Configure DOUBLE_BRACE_CONFIG =
        Configure.builder().buildGramer("{{", "}}").build();

    private final IShaftLiftingLugService shaftLiftingLugService;
    private final DocxToPdfConverter docxToPdfConverter;

    private CalcStepVo buildStep(
        String stepName, String itemName, String formula,
        String result, String remark, Integer passed
    ) {
        CalcStepVo step = new CalcStepVo();
        step.setStepName(stepName);
        step.setItemName(itemName);
        step.setFormula(formula);
        step.setResult(result);
        step.setPassed(passed);
        step.setAllowableValue(null);
        step.setRemark(remark);
        return step;
    }

    @Log(title = "轴式吊耳计算", businessType = BusinessType.OTHER)
    @PostMapping("/calculate")
    public R<CalcResultVo> calculate(@Validated @RequestBody ShaftLiftingLugBo bo) {
        String type = normalizeType(bo.getData1());
        bo.setData1(type);

        ShaftLiftingLugCalResVo result = shaftLiftingLugService.calculateForExport(bo);
        CalcResultVo calcResult = new CalcResultVo();
        List<CalcStepVo> steps = new ArrayList<>();

        steps.add(buildStep("步骤 (1)", "载荷计算", "Qd = G × K1 × K2",
            result.getQd(), "设计载荷 Qd = " + result.getQd(), 2));

        steps.add(buildStep("步骤 (2)", "吊耳受力计算", "Fv、Fh 按吊索角度分解",
            "Fv = " + result.getFv() + "，Fh = " + result.getFh(), null, 2));

        steps.add(buildStep("步骤 (3)", "吊耳板孔壁承压校核", "σh ≤ [σ]",
            result.getSigmah(),
            Boolean.TRUE.equals(result.getQDJH1()) ? "满足要求" : "不满足要求",
            Boolean.TRUE.equals(result.getQDJH1()) ? 1 : 0));

        steps.add(buildStep("步骤 (4)", "吊耳板截面强度校核", "σx、τx 组合校核",
            "σx = " + result.getSigmaX() + "，τx = " + result.getTauX(),
            Boolean.TRUE.equals(result.getQDJH2()) ? "满足要求" : "不满足要求",
            Boolean.TRUE.equals(result.getQDJH2()) ? 1 : 0));

        steps.add(buildStep("步骤 (5)", "焊缝强度校核", "焊缝组合应力校核",
            "HFZH1 = " + result.getHFZH1() + "，HFZH2 = " + result.getHFZH2(),
            Boolean.TRUE.equals(result.getHFJH1()) ? "满足要求" : "不满足要求",
            Boolean.TRUE.equals(result.getHFJH1()) ? 1 : 0));

        calcResult.setSteps(steps);

        boolean passed = Boolean.TRUE.equals(result.getResult1())
            && Boolean.TRUE.equals(result.getResult2())
            && Boolean.TRUE.equals(result.getResult3())
            && Boolean.TRUE.equals(result.getResult4());

        calcResult.setPassed(passed ? 1 : 0);
        return R.ok(calcResult);
    }

    @Log(title = "轴式吊耳计算书独立导出", businessType = BusinessType.OTHER)
    @PostMapping("/download")
    public void download(HttpServletResponse response,
                         @Validated @RequestBody ShaftLiftingLugBo bo) throws IOException {
        String type = normalizeType(bo.getData1());
        bo.setData1(type);

        byte[] docxBytes = renderDocxBytes(bo, type);
        String fileName = type + "型轴式吊耳计算书报告.docx";

        response.reset();
        response.setContentType(DOCX_CONTENT_TYPE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setHeader(
            "Content-Disposition",
            "attachment; filename*=UTF-8''"
                + URLEncoder.encode(fileName, StandardCharsets.UTF_8).replace("+", "%20")
        );
        response.getOutputStream().write(docxBytes);
        response.flushBuffer();
    }

    @Log(title = "轴式吊耳计算书PDF", businessType = BusinessType.OTHER)
    @PostMapping("/download/pdf")
    public void downloadPdf(HttpServletResponse response,
                            @Validated @RequestBody ShaftLiftingLugBo bo) throws Exception {
        String type = normalizeType(bo.getData1());
        bo.setData1(type);

        byte[] docxBytes = renderDocxBytes(bo, type);
        byte[] pdfBytes = docxToPdfConverter.convert(
            docxBytes,
            type + "型轴式吊耳计算书报告.docx"
        );

        DocExportUtil.exportBytes(
            response,
            pdfBytes,
            type + "型轴式吊耳计算书报告_",
            "application/pdf",
            "pdf"
        );
    }

    /** 完整吊装方案流程调用：返回渲染好的轴式吊耳计算书 docx 字节流。 */
    public byte[] renderShaftLiftingLugReportBytes(ShaftLiftingLugBo bo) throws IOException {
        String type = normalizeType(bo.getData1());
        bo.setData1(type);
        return renderDocxBytes(bo, type);
    }

    private byte[] renderDocxBytes(ShaftLiftingLugBo bo, String type) throws IOException {
        ShaftLiftingLugCalResVo result = shaftLiftingLugService.calculateForExport(bo);
        Map<String, Object> dataModel = buildDataModel(bo, result);
        String templatePath = resolveTemplatePath(type);

        InputStream templateStream = getClass()
            .getClassLoader()
            .getResourceAsStream(templatePath);

        if (templateStream == null) {
            throw new IllegalArgumentException("找不到计算书模板：" + templatePath);
        }

        try (InputStream input = templateStream;
             ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            XWPFTemplate.compile(input, DOUBLE_BRACE_CONFIG)
                .render(dataModel)
                .write(output);
            return output.toByteArray();
        } catch (Exception e) {
            log.error("轴式吊耳计算书渲染失败，模板：{}，参数：{}", templatePath, bo, e);
            throw new IOException("轴式吊耳计算书生成失败：" + e.getMessage(), e);
        }
    }

    private Map<String, Object> buildDataModel(
        ShaftLiftingLugBo bo,
        ShaftLiftingLugCalResVo result
    ) {
        Map<String, Object> dataModel = new HashMap<>();
        dataModel.putAll(BeanUtil.beanToMap(bo));
        dataModel.putAll(BeanUtil.beanToMap(result));

        dataModel.put("Qd", result.getQd());
        dataModel.put("Fv", result.getFv());
        dataModel.put("Fh", result.getFh());
        dataModel.put("d", result.getD());
        dataModel.put("H", result.getH());
        dataModel.put("A", result.getA());
        dataModel.put("Sigmah", result.getSigmah());
        dataModel.put("Tau", result.getTau());
        dataModel.put("J", result.getJ());
        dataModel.put("W", result.getW());
        dataModel.put("M", result.getM());
        dataModel.put("Sigmab", result.getSigmab());

        dataModel.put("QDZH1", result.getQDZH1());
        dataModel.put("QDZH2", result.getQDZH2());
        dataModel.put("SigmaX", result.getSigmaX());
        dataModel.put("TauX", result.getTauX());
        dataModel.put("Tauh", result.getTauh());
        dataModel.put("TauX07", result.getTauX07());
        dataModel.put("Tauv", result.getTauv());
        dataModel.put("Sigmaph", result.getSigmaph());
        dataModel.put("Sigmapb", result.getSigmapb());
        dataModel.put("HFZH1", result.getHFZH1());
        dataModel.put("HFZH2", result.getHFZH2());
        dataModel.put("hWidth", result.getHWidth());
        dataModel.put("Phi", result.getPhi());

        putCondition(dataModel, "QDJH1", result.getQDJH1());
        putCondition(dataModel, "QDJH2", result.getQDJH2());
        putCondition(dataModel, "QDJH3", result.getQDJH3());
        putCondition(dataModel, "HFJH0", result.getHFJH0());
        putCondition(dataModel, "HFJH1", result.getHFJH1());
        putCondition(dataModel, "HFJH2", result.getHFJH2());
        putCondition(dataModel, "HFJH3", result.getHFJH3());
        putCondition(dataModel, "HFJH4", result.getHFJH4());
        putCondition(dataModel, "result1", result.getResult1());
        putCondition(dataModel, "result2", result.getResult2());
        putCondition(dataModel, "result3", result.getResult3());
        putCondition(dataModel, "result4", result.getResult4());

        return dataModel;
    }

    private void putCondition(Map<String, Object> dataModel, String name, Boolean value) {
        boolean checked = Boolean.TRUE.equals(value);
        dataModel.put(name, checked);
        dataModel.put("not" + name, !checked);
    }

    private String resolveTemplatePath(String type) {
        return "template/lug/吊耳计算书输出模板" + type + ".docx";
    }

    private String normalizeType(String value) {
        if (value == null || value.trim().isEmpty()) {
            throw new IllegalArgumentException("吊耳型式不能为空");
        }

        String type = value.trim();

        if ("AXA".equalsIgnoreCase(type) || "无内筋板".equals(type)) {
            return "AXA";
        }
        if ("AXB".equalsIgnoreCase(type) || "十字内筋板".equals(type)) {
            return "AXB";
        }
        if ("AXC".equalsIgnoreCase(type) || "井字内筋板".equals(type)) {
            return "AXC";
        }

        throw new IllegalArgumentException(
            "吊耳型式仅支持：无内筋板、十字内筋板、井字内筋板"
        );
    }
}
