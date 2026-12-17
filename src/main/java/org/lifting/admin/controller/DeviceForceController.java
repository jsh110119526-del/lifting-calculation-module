package org.lifting.admin.controller;

import cn.hutool.core.date.DateUtil;
import com.deepoove.poi.XWPFTemplate;
import com.deepoove.poi.config.Configure;
import com.deepoove.poi.plugin.table.LoopRowTableRenderPolicy;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.lifting.admin.domain.bo.DeviceForceBo;
import org.lifting.admin.domain.vo.DeviceForceAngleVo;
import org.lifting.admin.domain.vo.DeviceForceCalResVo;
import org.lifting.admin.domain.vo.DeviceForceCalcResultVo;
import org.lifting.admin.service.IDeviceForceService;
import org.lifting.admin.util.DocxToPdfConverter;
import org.lifting.common.core.domain.R;
import org.lifting.common.log.annotation.Log;
import org.lifting.common.log.enums.BusinessType;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.springframework.core.io.ClassPathResource;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.io.ByteArrayOutputStream;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

/**
 * 设备受力计算接口。
 */
@Validated
@RequiredArgsConstructor
@RestController
@RequestMapping("/deviceForce")
public class DeviceForceController {

    private static final String WORD_TEMPLATE_PATH =
        "template/deviceForce/设备受力计算输出模板.docx";

    private static final String PDF_TEMPLATE_PATH =
        "template/deviceForce/设备受力计算输出模板_PDF.docx";

    private final IDeviceForceService deviceForceService;
    private final DocxToPdfConverter docxToPdfConverter;

    /** 页面点击“计算”调用 */
    @Log(title = "设备受力计算", businessType = BusinessType.OTHER)
    @PostMapping("/calculate")
    public R<DeviceForceCalcResultVo> calculate(@Validated @RequestBody DeviceForceBo bo) {
        return R.ok(deviceForceService.calculate(bo));
    }

    /** 下载 Word 计算书 */
    @Log(title = "设备受力计算书导出", businessType = BusinessType.OTHER)
    @PostMapping("/download")
    public void download(HttpServletResponse response,
                         @Validated @RequestBody DeviceForceBo bo) throws IOException {
        DeviceForceCalResVo vo = deviceForceService.calculateForExport(bo);
        byte[] docxBytes = renderWord(vo, WORD_TEMPLATE_PATH);
        writeWordResponse(response, docxBytes);
    }

    /** 下载 PDF 计算书 */
    @Log(title = "设备受力计算PDF", businessType = BusinessType.OTHER)
    @PostMapping("/download/pdf")
    public void downloadPdf(HttpServletResponse response,
                            @Validated @RequestBody DeviceForceBo bo) throws Exception {
        DeviceForceCalResVo vo = deviceForceService.calculateForExport(bo);
        byte[] docxBytes = renderWord(vo, PDF_TEMPLATE_PATH);
        // 仅对 PDF 转换输入清理旧式 Equation.3 OLE，Word 下载仍保留原始公式。
        byte[] pdfInput = makeLibreOfficeSafe(docxBytes);
        byte[] pdfBytes = docxToPdfConverter.convert(pdfInput, "设备受力计算书报告.docx");
        response.setContentType("application/pdf");
        response.setHeader("Content-Disposition", "attachment;filename=设备受力计算书报告.pdf");
        response.getOutputStream().write(pdfBytes);
        response.flushBuffer();
    }

    /** 完整吊装方案流程调用：返回渲染好的设备受力计算书 docx 字节流。 */
    public byte[] renderDeviceForceReportBytes(DeviceForceBo bo) throws IOException {
        DeviceForceCalResVo vo = deviceForceService.calculateForExport(bo);
        return renderWord(vo, WORD_TEMPLATE_PATH);
    }

    /** 使用 poi-tl 直接渲染；Map 的 key 与 Word 模板占位符严格一一对应。 */
    private byte[] renderWord(DeviceForceCalResVo vo, String templatePath) throws IOException {
        ClassPathResource templateResource = new ClassPathResource(templatePath);
        if (!templateResource.exists()) {
            throw new IllegalStateException("系统找不到 Word 模板：" + templatePath);
        }

        try (ByteArrayOutputStream output = new ByteArrayOutputStream();
             XWPFTemplate template = XWPFTemplate.compile(
                     templateResource.getInputStream(),
                     // true：TandFList 锚点与 [ang]/[F]/[T] 循环字段在同一行。
                     Configure.builder().bind("TandFList", new LoopRowTableRenderPolicy(true)).build())
                 .render(buildDataModel(vo))) {
            // LoopRowTableRenderPolicy 复制 TandFList 行时会复制 _GoBack 书签。
            // 重复书签会导致 LibreOffice 转 PDF 长时间卡住。
            removeGoBackBookmarks(template.getXWPFDocument());
            template.write(output);
            return output.toByteArray();
        } catch (Exception e) {
            throw new IllegalStateException("设备受力计算书渲染失败：" + e.getMessage(), e);
        }
    }

    private static final String WORD_NS =
            "http://schemas.openxmlformats.org/wordprocessingml/2006/main";

    /** 删除 poi-tl 循环复制产生的重复 _GoBack 书签。 */
    private static void removeGoBackBookmarks(XWPFDocument doc) {
        Node documentNode = doc.getDocument().getDomNode();
        Document xmlDocument = documentNode.getNodeType() == Node.DOCUMENT_NODE
                ? (Document) documentNode
                : documentNode.getOwnerDocument();

        if (xmlDocument == null) {
            return;
        }

        NodeList starts = xmlDocument.getElementsByTagNameNS(
                WORD_NS, "bookmarkStart");
        Set<String> goBackIds = new HashSet<>();
        Set<Node> removeNodes = new HashSet<>();

        for (int i = 0; i < starts.getLength(); i++) {
            Element start = (Element) starts.item(i);
            if ("_GoBack".equals(start.getAttributeNS(WORD_NS, "name"))) {
                String id = start.getAttributeNS(WORD_NS, "id");
                goBackIds.add(id);
                removeNodes.add(start);
            }
        }

        NodeList ends = xmlDocument.getElementsByTagNameNS(
                WORD_NS, "bookmarkEnd");
        for (int i = 0; i < ends.getLength(); i++) {
            Element end = (Element) ends.item(i);
            if (goBackIds.contains(end.getAttributeNS(WORD_NS, "id"))) {
                removeNodes.add(end);
            }
        }

        for (Node node : removeNodes) {
            Node parent = node.getParentNode();
            if (parent != null) {
                parent.removeChild(node);
            }
        }
    }

    /** 删除旧式 Equation.3 OLE 激活节点，保留同一对象中的 VML 预览图。 */
    private static byte[] makeLibreOfficeSafe(byte[] docxBytes) throws IOException {
        try (ByteArrayInputStream input = new ByteArrayInputStream(docxBytes);
             XWPFDocument doc = new XWPFDocument(input);
             ByteArrayOutputStream output = new ByteArrayOutputStream()) {

            Node documentNode = doc.getDocument().getDomNode();
            Document xmlDocument = documentNode.getNodeType() == Node.DOCUMENT_NODE
                    ? (Document) documentNode
                    : documentNode.getOwnerDocument();
            if (xmlDocument == null) {
                return docxBytes;
            }

            NodeList objects = xmlDocument.getElementsByTagNameNS(
                    WORD_NS, "object");
            for (int i = 0; i < objects.getLength(); i++) {
                Element object = (Element) objects.item(i);
                NodeList oleNodes = object.getElementsByTagNameNS(
                        "urn:schemas-microsoft-com:office:office", "OLEObject");

                for (int j = oleNodes.getLength() - 1; j >= 0; j--) {
                    Element ole = (Element) oleNodes.item(j);
                    if (!"Equation.3".equals(ole.getAttribute("ProgID"))) {
                        continue;
                    }

                    Node parent = ole.getParentNode();
                    if (parent != null) {
                        parent.removeChild(ole);
                    }

                    NodeList shapes = object.getElementsByTagNameNS(
                            "urn:schemas-microsoft-com:vml", "shape");
                    for (int k = 0; k < shapes.getLength(); k++) {
                        ((Element) shapes.item(k)).removeAttributeNS(
                                "urn:schemas-microsoft-com:office:office", "ole");
                    }
                }
            }

            doc.write(output);
            return output.toByteArray();
        }
    }

    /**
     * 不用 BeanUtil 自动转换，避免 Qd、M1max、TandFList 等大小写字段被改名，
     * 导致 Word 占位符无法命中。
     */
    private Map<String, Object> buildDataModel(DeviceForceCalResVo vo) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("data1", vo.getData1());
        data.put("data2", vo.getData2());
        data.put("data3", vo.getData3());
        data.put("data4", vo.getData4());
        data.put("data5", vo.getData5());
        data.put("data6", vo.getData6());
        data.put("data7", vo.getData7());
        data.put("data8", vo.getData8());
        data.put("data9", vo.getData9());
        data.put("data10", vo.getData10());
        data.put("data11", vo.getData11());
        data.put("data12", vo.getData12());
        data.put("data13", vo.getData13());
        data.put("data14", vo.getData14());
        data.put("Qd", vo.getQd());
        data.put("Q5", vo.getQ5());
        data.put("M1max", vo.getM1max());
        data.put("M2max", vo.getM2max());
        data.put("W", vo.getW());
        data.put("sigma1", vo.getSigma1());
        data.put("sigma2", vo.getSigma2());
        data.put("sigmah", vo.getSigmah());
        data.put("WDXJY1", vo.getWDXJY1());
        data.put("WDXJY2", vo.getWDXJY2());
        data.put("WDXJY", vo.getWDXJY());
        data.put("YLJY1", vo.getYLJY1());
        data.put("YLJY2", vo.getYLJY2());
        data.put("YLJY", vo.getYLJY());
        data.put("result", vo.getResult());

        data.put("WDXJY1Symbol", Boolean.TRUE.equals(vo.getWDXJY1()) ? "≤" : "＞");
        data.put("WDXJY2Symbol", Boolean.TRUE.equals(vo.getWDXJY2()) ? "≤" : "＞");
        data.put("YLJY1Symbol", Boolean.TRUE.equals(vo.getYLJY1()) ? "≤" : "＞");
        data.put("YLJY2Symbol", Boolean.TRUE.equals(vo.getYLJY2()) ? "≤" : "＞");
        data.put("WDXJY1Conclusion", Boolean.TRUE.equals(vo.getWDXJY1()) ? "满足要求！" : "不满足要求！");
        data.put("WDXJY2Conclusion", Boolean.TRUE.equals(vo.getWDXJY2()) ? "满足要求！" : "不满足要求！");
        data.put("YLJY1Conclusion", Boolean.TRUE.equals(vo.getYLJY1()) ? "满足要求！" : "不满足要求！");
        data.put("YLJY2Conclusion", Boolean.TRUE.equals(vo.getYLJY2()) ? "满足要求！" : "不满足要求！");
        data.put("WDXJYMark", Boolean.TRUE.equals(vo.getWDXJY()) ? "√" : "×");
        data.put("YLJYMark", Boolean.TRUE.equals(vo.getYLJY()) ? "√" : "×");
        data.put("resultConclusion", Boolean.TRUE.equals(vo.getResult()) ? "设备壳体安全！" : "设备壳体不安全！");

        List<Map<String, Object>> forceRows = new ArrayList<>();
        for (DeviceForceAngleVo row : vo.getTandFList()) {
            Map<String, Object> forceRow = new LinkedHashMap<>();
            forceRow.put("ang", row.getAng());
            forceRow.put("F", row.getF());
            forceRow.put("T", row.getT());
            forceRows.add(forceRow);
        }
        data.put("TandFList", forceRows);
        return data;
    }

    private void writeWordResponse(HttpServletResponse response, byte[] docxBytes) throws IOException {
        response.setContentType("application/vnd.openxmlformats-officedocument.wordprocessingml.document");
        response.setCharacterEncoding("UTF-8");
        String timestamp = DateUtil.format(new Date(), "yyyyMMddHHmmss");
        String rawFileName = "设备受力计算书报告_" + timestamp + ".docx";
        String fileName = URLEncoder.encode(rawFileName, "UTF-8").replace("+", "%20");
        response.setHeader("Content-Disposition", "attachment;filename*=UTF-8''" + fileName);
        response.getOutputStream().write(docxBytes);
        response.flushBuffer();
    }
}
