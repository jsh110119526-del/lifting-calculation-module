package org.lifting.admin.algorithm.calculation.controller;

import cn.hutool.core.date.DateUtil;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.lifting.admin.algorithm.calculation.service.ILiftingSlingService;
import org.lifting.admin.domain.bo.QqwShackleCalBo;
import org.lifting.admin.domain.bo.QqwShackleQueryBo;
import org.lifting.admin.domain.vo.QqWCabledetailsVo;
import org.lifting.common.log.annotation.Log;
import org.lifting.common.log.enums.BusinessType;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * 吊索具计算接口。
 */
@Validated
@RequiredArgsConstructor
@RestController
@RequestMapping("/liftingSling")
public class LiftingSlingController {

    private static final Float DEFAULT_G = 10f;
    private static final Float DEFAULT_KD = 1.1f;
    private static final Float DEFAULT_KU = 1.1f;
    private static final Float DEFAULT_K = 6f;
    private static final Integer DEFAULT_M = 2;
    private static final Float DEFAULT_N = 1f;
    private static final Float DEFAULT_D = 100f;
    private static final Float DEFAULT_ANG_A = 60f;

    private final ILiftingSlingService liftingSlingService;

    /** 计算并返回各钢丝绳系列的推荐规格（必填校验）。 */
    @Log(title = "吊索具计算", businessType = BusinessType.OTHER)
    @GetMapping("/calculate")
    public List<QqWCabledetailsVo> calculate(@Validated QqwShackleCalBo bo) {
        return liftingSlingService.shackleCal(bo);
    }

    /** 取钢丝绳全量数据 */
    private List<QqWCabledetailsVo> listWithParams(QqwShackleQueryBo bo) {
        QqwShackleCalBo fullBo = new QqwShackleCalBo();
        if (bo != null) {
            fullBo.setG(bo.getG());
            fullBo.setKd(bo.getKd());
            fullBo.setKu(bo.getKu());
            fullBo.setK(bo.getK());
            fullBo.setM(bo.getM());
            fullBo.setN(bo.getN());
            fullBo.setD(bo.getD());
            fullBo.setAngA(bo.getAngA());
        }
        if (fullBo.getG() == null)    fullBo.setG(DEFAULT_G);
        if (fullBo.getKd() == null)   fullBo.setKd(DEFAULT_KD);
        if (fullBo.getKu() == null)   fullBo.setKu(DEFAULT_KU);
        if (fullBo.getK() == null)    fullBo.setK(DEFAULT_K);
        if (fullBo.getM() == null)    fullBo.setM(DEFAULT_M);
        if (fullBo.getN() == null)    fullBo.setN(DEFAULT_N);
        if (fullBo.getD() == null)    fullBo.setD(DEFAULT_D);
        if (fullBo.getAngA() == null) fullBo.setAngA(DEFAULT_ANG_A);
        return liftingSlingService.shackleCal(fullBo);
    }


    /** 钢丝绳规格：从 type 截取 + 号前的字符串 */
    @PostMapping("/mode")
    public List<String> queryMode(@RequestBody QqwShackleQueryBo bo) {
        return queryType(bo).stream()
            .map(t -> {
                int idx = t.indexOf('+');
                return idx > 0 ? t.substring(0, idx) : t;
            })
            .distinct()
            .collect(Collectors.toList());
    }

    /** 可选钢丝绳结构类型 */
    @PostMapping("/type")
    public List<String> queryType(@RequestBody QqwShackleQueryBo bo) {
        String mode = bo.getMode();
        return listWithParams(bo).stream()
            .map(QqWCabledetailsVo::getType)
            .filter(t -> t != null && !t.isEmpty())
            .filter(t -> mode == null || mode.isEmpty() || t.startsWith(mode))
            .distinct()
            .collect(Collectors.toList());
    }

    /** 公称抗拉强度 */
    @PostMapping("/strength")
    public List<String> queryStrength(@RequestBody QqwShackleQueryBo bo) {
        String type = bo.getType();
        String diameter = bo.getDiameter();
        return listWithParams(bo).stream()
            .filter(r -> isBlank(type) || Objects.equals(r.getType(), type))
            .filter(r -> isBlank(diameter) || Objects.equals(r.getDiameter(), diameter))
            .map(QqWCabledetailsVo::getStrength)
            .filter(s -> s != null && !s.isEmpty())
            .distinct()
            .collect(Collectors.toList());
    }

    /** 公称直径*/
    @PostMapping("/diameter")
    public List<String> queryDiameter(@RequestBody QqwShackleQueryBo bo) {
        String type = bo.getType();
        return listWithParams(bo).stream()
            .filter(r -> isBlank(type) || Objects.equals(r.getType(), type))
            .map(QqWCabledetailsVo::getDiameter)
            .filter(d -> d != null && !d.isEmpty())
            .distinct()
            .collect(Collectors.toList());
    }

    private static boolean isBlank(String s) {
        return s == null || s.isEmpty();
    }

    /**
     * 下载 Word 计算书。
     * n=1 使用索具计算书1；n≠1 使用索具计算书2。
     */
    @Log(title = "吊索具计算书导出", businessType = BusinessType.EXPORT)
    @PostMapping("/download")
    public void download(@Validated @RequestBody QqwShackleCalBo bo,
                         HttpServletResponse response) throws Exception {
        byte[] docxBytes = liftingSlingService.downloadLiftingSling(bo);

        String rawFileName = "索具计算书_"
            + DateUtil.format(new Date(), "yyyyMMddHHmmss") + ".docx";
        String fileName = URLEncoder.encode(rawFileName, StandardCharsets.UTF_8)
            .replace("+", "%20");

        response.setContentType(
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document");
        response.setHeader("Content-Disposition", "attachment;filename*=UTF-8''" + fileName);
        response.getOutputStream().write(docxBytes);
        response.flushBuffer();
    }
}
