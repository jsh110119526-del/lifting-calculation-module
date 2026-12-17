package org.lifting.admin.algorithm.calculation.service.impl;

import com.deepoove.poi.XWPFTemplate;
import com.deepoove.poi.config.Configure;
import com.deepoove.poi.config.ConfigureBuilder;
import com.deepoove.poi.data.DocxRenderData;
import com.deepoove.poi.policy.DocxRenderPolicy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.lifting.admin.algorithm.calculation.service.IBalanceBeamCalService;
import org.lifting.admin.domain.bo.BalanceBeamCalBo;
import org.lifting.admin.domain.vo.BalanceBeamCalResVo;
import org.lifting.admin.domain.vo.BalanceBeamCalVo;
import org.lifting.admin.domain.vo.BalanceBeamStepVo;
import org.lifting.common.core.utils.DecimalUtils;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;

/**
 * 平衡梁15种分支计算 Service实现
 *
 * 分支维度:
 *   liftingType: lift(吊装) / sus(支撑)
 *   isComb:      0(非组合) / 1(组合)
 *   isUniPt:     0(无弯矩) / 1(有弯矩)
 *   sectionType: 0(箱型) / 1(管式) / 2(H型) / 3(方型) / 4(管型)
 *
 * @author Lifting
 * @date 2026-05-26
 */
@Slf4j
@RequiredArgsConstructor
@Service
public class BalanceBeamCalServiceImpl implements IBalanceBeamCalService {

    @Override
    public BalanceBeamCalVo calculate(BalanceBeamCalBo bo) {
        // BalanceBeamCalVo：返回给前端，只有 passed(通过/不通过) + steps(步骤列表)，轻量
        BalanceBeamCalVo resultVo = new BalanceBeamCalVo();
        // BalanceBeamCalResVo：全量计算结果 70+ 字段，给 Word 导出用，字段名是 PascalCase（DownLiftPtDist、UDThk 等）
        BalanceBeamCalResVo calResVo = new BalanceBeamCalResVo();
        performCalculation(bo, resultVo, calResVo);
        return resultVo;
    }

    @Override
    public BalanceBeamCalResVo calculateForExport(BalanceBeamCalBo bo) {
        BalanceBeamCalVo resultVo = new BalanceBeamCalVo();
        BalanceBeamCalResVo calResVo = new BalanceBeamCalResVo();
        performCalculation(bo, resultVo, calResVo);
        return calResVo;
    }

    /**
     * 核心计算方法，按顺序调用6大模块
     */
    private void performCalculation(BalanceBeamCalBo bo, BalanceBeamCalVo resultVo, BalanceBeamCalResVo calResVo) {
        log.info("平衡梁计算，参数：liftingType={}, isComb={}, isUniPt={}, sectionType={}",
            bo.getLiftingType(), bo.getIsComb(), bo.getIsUniPt(), bo.getSectionType());

        // 稳定性系数：前端不传时默认为 0.85
        if (bo.getStableFactor() == null || bo.getStableFactor().isEmpty()) {
            bo.setStableFactor("0.85");
        }

        List<BalanceBeamStepVo> steps = new ArrayList<>();
        boolean allPassed = true;

        // 模块1: 结构参数
        try {
            calcStructuralParams(bo, steps, calResVo);
        } catch (Exception e) {
            log.warn("模块1 结构参数计算失败", e);
            steps.add(createStep("结构参数", "结构参数透传", "", "计算失败", 0, null,
                "计算异常: " + e.getMessage()));
        }

        // 模块2: 许用应力
        try {
            calcAllowableStress(bo, steps, calResVo);
        } catch (Exception e) {
            log.warn("模块2 许用应力计算失败", e);
            steps.add(createStep("许用应力", "许用拉应力 [σ]", "", "计算失败", 0, null,
                "计算异常: " + e.getMessage()));
        }

        // 模块3: 截面性质
        try {
            calcSectionProperties(bo, steps, calResVo);
        } catch (Exception e) {
            log.warn("模块3 截面性质计算失败", e);
            steps.add(createStep("截面性质", "截面性质", "", "计算失败", 0, null,
                "计算异常: " + e.getMessage()));
        }

        // 模块4: 危险截面校核
        try {
            calcCriticalSection(bo, steps, calResVo);
        } catch (Exception e) {
            log.warn("模块4 危险截面校核计算失败", e);
            steps.add(createStep("危险截面校核", "危险截面校核", "", "计算失败", 0, null,
                "计算异常: " + e.getMessage()));
        }

        // 模块5: 螺栓校核（仅组合式）
        if ("1".equals(bo.getIsComb())) {
            try {
                calcBoltCheck(bo, steps, calResVo);
            } catch (Exception e) {
                log.warn("模块5 螺栓校核计算失败", e);
                steps.add(createStep("螺栓校核", "螺栓校核", "", "计算失败", 0, null,
                    "计算异常: " + e.getMessage()));
            }
        }

        // 模块6: 吊耳校核（排除4种情况：无弯矩+箱型/管式）
        if (shouldCalcLug(bo)) {
            try {
                calcLugCheck(bo, steps, calResVo);
            } catch (Exception e) {
                log.warn("模块6 吊耳校核计算失败", e);
                steps.add(createStep("吊耳校核", "吊耳校核", "", "计算失败", 0, null,
                    "计算异常: " + e.getMessage()));
            }
        }

        // 判断整体是否通过
        for (BalanceBeamStepVo step : steps) {
            if (step.getPassed() != null && step.getPassed() == 0) {
                allPassed = false;
                break;
            }
        }

        resultVo.setSteps(steps);
        resultVo.setPassed(allPassed ? 1 : 0);
    }

    // ==================== 吊耳校核条件判断 ====================

    /**
     * 排除4种情况：isUniPt=0 且 sectionType为0(箱型)或1(管式)
     */
    private boolean shouldCalcLug(BalanceBeamCalBo bo) {
        if ("0".equals(bo.getIsUniPt())) {
            String sectionType = bo.getSectionType();
            return !"0".equals(sectionType) && !"1".equals(sectionType);
        }
        return true;
    }

    // ==================== 模板选择方法 ====================

    private String getStructuralParamsTemplate(BalanceBeamCalBo bo) {
        String liftingType = bo.getLiftingType();
        String sectionType = bo.getSectionType();
        String isUniPt = bo.getIsUniPt();

        if ("lift".equals(liftingType)) {
            switch (sectionType) {
                case "0":
                    if ("0".equals(isUniPt)) {
                        return "struct/平衡梁结构参数(箱型截面无附加弯矩).docx";
                    } else {
                        return "struct/平衡梁结构参数(箱型截面).docx";
                    }
                case "1":
                    if ("0".equals(isUniPt)) {
                        return "struct/平衡梁结构参数(管式截面无附加弯矩).docx";
                    } else {
                        return "struct/平衡梁结构参数(管式截面).docx";
                    }
                case "2": return "struct/平衡梁结构参数(H型截面).docx";
                case "3": return "struct/平衡梁结构参数(R型截面).docx";
                case "4": return "struct/平衡梁结构参数(O型截面).docx";
                default: return null;
            }
        } else if ("sus".equals(liftingType)) {
            switch (sectionType) {
                case "0": return "struct/平衡梁结构参数(箱型截面支撑).docx";
                case "1": return "struct/平衡梁结构参数(管式截面支撑).docx";
                default: return null;
            }
        }
        return null;
    }

    private int getStressTemplateIndex(BigDecimal ratio) {
        BigDecimal threshold = new BigDecimal("0.7");
        int cmp = ratio.compareTo(threshold);
        if (cmp < 0) return 1;
        if (cmp > 0) return 2;
        return 3;
    }

    private String getSectionPropertiesTemplate(BalanceBeamCalBo bo) {
        switch (bo.getSectionType()) {
            case "0": return "section/平衡梁截面性质(箱型).docx";
            case "1": return "section/平衡梁截面性质(O型).docx";
            case "2": return "section/平衡梁截面性质(H型).docx";
            case "3": return "section/平衡梁截面性质(R型).docx";
            case "4": return "section/平衡梁截面性质(O型).docx";
            default: return null;
        }
    }

    private String getCriticalSectionTemplate(BalanceBeamCalBo bo) {
        if ("sus".equals(bo.getLiftingType())) {
            return "critical/平衡梁危险截面校核(支撑).docx";
        }
        if ("0".equals(bo.getIsUniPt())) {
            return "critical/平衡梁危险截面校核(无附加弯矩).docx";
        }
        if ("1".equals(bo.getIsComb())) {
            return "critical/平衡梁危险截面校核(穿透吊耳).docx";
        } else {
            return "critical/平衡梁危险截面校核(有附加弯矩).docx";
        }
    }

    private String getLugCriticalSectionTemplate(BalanceBeamCalBo bo) {
        if ("lift".equals(bo.getLiftingType())) {
            return "lug/吊耳危险截面校核(吊装).docx";
        } else {
            return "lug/吊耳危险截面校核(支撑).docx";
        }
    }

    private String getLugStructureTemplate() {
        return "lug/吊耳结构参数.docx";
    }

    private int getLugStressTemplateIndex(BigDecimal ratio) {
        return getStressTemplateIndex(ratio);
    }

    private String getLugSectionPropertiesTemplate() {
        return "lug/吊耳截面性质.docx";
    }

    // ==================== 辅助方法 ====================

    private BalanceBeamStepVo createStep(String stepName, String itemName, String formula,
                                          String result, Integer passed, String allowableValue, String remark) {
        BalanceBeamStepVo step = new BalanceBeamStepVo();
        step.setStepName(stepName);
        step.setItemName(itemName);
        step.setFormula(formula);
        step.setResult(result);
        step.setPassed(passed);
        step.setAllowableValue(allowableValue);
        step.setRemark(remark);
        return step;
    }

    private BigDecimal calcPermitPullStress(BigDecimal yieldStr, BigDecimal tensileStr, BigDecimal safetyValue) {
        BigDecimal ratio = yieldStr.divide(tensileStr, 10, RoundingMode.HALF_UP);
        BigDecimal permitStress;
        if (ratio.compareTo(new BigDecimal("0.7")) < 0) {
            permitStress = yieldStr.divide(safetyValue, 10, RoundingMode.HALF_UP);
        } else {
            BigDecimal part1 = new BigDecimal("0.5").multiply(yieldStr);
            BigDecimal part2 = new BigDecimal("0.35").multiply(tensileStr);
            permitStress = part1.add(part2).divide(safetyValue, 10, RoundingMode.HALF_UP);
        }
        return DecimalUtils.roundToBigDecimal(permitStress);
    }

    /**
     * 安全执行单个计算步骤：捕获所有异常，失败时自动添加 passed=0 的步骤
     * 保证单个公式计算失败不影响其他计算继续执行
     */
    private void safeStep(List<BalanceBeamStepVo> steps, String stepName, String itemName,
                          String formula, Runnable calcBlock) {
        try {
            calcBlock.run();
        } catch (Exception e) {
            log.warn("计算失败 [{}/{}]: {}", stepName, itemName, e.getMessage());
            steps.add(createStep(stepName, itemName, formula, "计算失败", 0, null,
                "计算异常: " + e.getMessage()));
        }
    }

    // ==================== 6大计算模块 ====================

    /**
     * 模块1: 结构参数 — 透传输入参数到CalResVo，无计算
     */
    private void calcStructuralParams(BalanceBeamCalBo bo, List<BalanceBeamStepVo> steps, BalanceBeamCalResVo calResVo) {
        String template = getStructuralParamsTemplate(bo);
        log.info("模块1 结构参数，模板: {}", template);

        String sectionType = bo.getSectionType();
        String liftingType = bo.getLiftingType();
        boolean isNoMoment = "0".equals(bo.getIsUniPt());

        switch (sectionType) {
            case "0": // 箱型
                calResVo.setDownLiftPtDist(bo.getDownLiftPtDist());
                calResVo.setUpStringAngle(bo.getLoadAngle());
                if (!isNoMoment) {
                    calResVo.setULoadPtToCentVDist(bo.getULoadPtToCentVDist());
                    calResVo.setUDLoadPtHDist(bo.getUdLoadPtHDist());
                }
                calResVo.setUDThk(bo.getUdThk());
                calResVo.setLRThk(bo.getLrThk());
                calResVo.setUDWidth(bo.getUdWidth());
                calResVo.setUDDist(bo.getUdDist());
                calResVo.setLRDist(bo.getLrDist());
                break;
            case "1": // 管式
                calResVo.setDownLiftPtDist(bo.getDownLiftPtDist());
                calResVo.setUpStringAngle(bo.getLoadAngle());
                calResVo.setODiaPipe(bo.getOuterDiameter());
                calResVo.setThkBalence(bo.getWallThickness());
                if (!isNoMoment) {
                    calResVo.setULoadPtToCentVDist(bo.getULoadPtToCentVDist());
                    calResVo.setUDLoadPtHDist(bo.getUdLoadPtHDist());
                }
                break;
            case "2": // H型
                calResVo.setDownLiftPtDist(bo.getDownLiftPtDist());
                calResVo.setULoadPtToCentVDist(bo.getULoadPtToCentVDist());
                calResVo.setUpStringAngle(bo.getLoadAngle());
                calResVo.setM_dB(bo.getSectionWidth());
                calResVo.setM_dHs(bo.getSectionHeight());
                calResVo.setM_dT1(bo.getFlangeThickness());
                calResVo.setM_dT2(bo.getWebThickness());
                break;
            case "3": // R型(方型)
                calResVo.setDownLiftPtDist(bo.getDownLiftPtDist());
                calResVo.setULoadPtToCentVDist(bo.getULoadPtToCentVDist());
                calResVo.setUpStringAngle(bo.getLoadAngle());
                calResVo.setM_dT1(bo.getSquareThickness());
                calResVo.setM_dT2(bo.getSquareThickness2());
                calResVo.setM_dL1(bo.getSideLength());
                calResVo.setM_dL2(bo.getSideLength2());
                break;
            case "4": // O型(管型)
                calResVo.setDownLiftPtDist(bo.getDownLiftPtDist());
                calResVo.setULoadPtToCentVDist(bo.getULoadPtToCentVDist());
                calResVo.setUpStringAngle(bo.getLoadAngle());
                calResVo.setODiaPipe(bo.getOuterDiameter());
                calResVo.setThkBalence(bo.getWallThickness());
                break;
            default:
                break;
        }

        // 支撑类型额外参数
        if ("sus".equals(liftingType)) {
            calResVo.setAidLiftHeight(bo.getAidLiftHeight());
            calResVo.setAidLoadPtDist(bo.getAidLoadPtDist());
            calResVo.setAidStringAngle(bo.getAidStringAngle());
        }
    }

    /**
     * 模块2: 许用应力
     * 屈强比 < 0.7 → [σ] = σs / n
     * 屈强比 >= 0.7 → [σ] = (0.5×σs + 0.35×σb) / n
     */
    private void calcAllowableStress(BalanceBeamCalBo bo, List<BalanceBeamStepVo> steps, BalanceBeamCalResVo calResVo) {
        safeStep(steps, "许用应力", "许用拉应力 [σ]", "", () -> {
            BigDecimal yieldStr = DecimalUtils.parseBigDecimal(bo.getYieldStrength(), "屈服强度");
            BigDecimal tensileStr = DecimalUtils.parseBigDecimal(bo.getTensileStrength(), "抗拉强度");
            BigDecimal safetyValue = DecimalUtils.parseBigDecimal(bo.getSafetyFactor(), "安全系数");

            BigDecimal ratio = yieldStr.divide(tensileStr, 10, RoundingMode.HALF_UP);
            BigDecimal permitStress = calcPermitPullStress(yieldStr, tensileStr, safetyValue);

            calResVo.setBalanceMaterial(bo.getMaterial());
            calResVo.setDResistSTR(DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(tensileStr)));
            calResVo.setSubmitSTR(DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(yieldStr)));
            calResVo.setSafetyValue(DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(safetyValue)));
            calResVo.setSubResSTR(DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(ratio)));
            calResVo.setPermitPullStress(DecimalUtils.roundToString(permitStress));

            int templateIndex = getStressTemplateIndex(ratio);
            String template = "stress/平衡梁材料及许用应力" + templateIndex + ".docx";
            log.info("模块2 许用应力，屈强比={}, [σ]={} MPa, 模板: {}", ratio, permitStress, template);

            String formula = ratio.compareTo(new BigDecimal("0.7")) < 0 ? "[σ] = σs / n" : "[σ] = (0.5×σs + 0.35×σb) / n";
            steps.add(createStep("许用应力", "许用拉应力 [σ]",
                formula,
                DecimalUtils.roundToString(permitStress) + " MPa", 1,
                null, "屈强比=" + DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(ratio))));
        });
    }

    /**
     * 模块3: 截面性质
     */
    private void calcSectionProperties(BalanceBeamCalBo bo, List<BalanceBeamStepVo> steps, BalanceBeamCalResVo calResVo) {
        String template = getSectionPropertiesTemplate(bo);
        log.info("模块3 截面性质，模板: {}", template);

        switch (bo.getSectionType()) {
            case "0": calcBoxSectionProperties(bo, steps, calResVo); break;
            case "1":
            case "4": calcOSectionProperties(bo, steps, calResVo); break;
            case "2": calcHSectionProperties(bo, steps, calResVo); break;
            case "3": calcRSectionProperties(bo, steps, calResVo); break;
            default: break;
        }
    }

    /**
     * 箱型截面性质计算
     */
    private void calcBoxSectionProperties(BalanceBeamCalBo bo, List<BalanceBeamStepVo> steps, BalanceBeamCalResVo calResVo) {
        // 解析公共参数（被多个步骤共享）
        BigDecimal[] shared = new BigDecimal[4]; // [udThk, lrThk, udWidth, udDist]
        try {
            shared[0] = DecimalUtils.parseBigDecimal(bo.getUdThk(), "上下盖板厚度");
            shared[1] = DecimalUtils.parseBigDecimal(bo.getLrThk(), "左右腹板厚度");
            shared[2] = DecimalUtils.parseBigDecimal(bo.getUdWidth(), "上下盖板宽度");
            shared[3] = DecimalUtils.parseBigDecimal(bo.getUdDist(), "上下盖板间距");
        } catch (Exception e) {
            log.warn("箱型截面参数解析失败: {}", e.getMessage());
            steps.add(createStep("截面性质", "截面性质", "", "计算失败", 0, null,
                "参数解析异常: " + e.getMessage()));
            return;
        }
        BigDecimal udThk = shared[0], lrThk = shared[1], udWidth = shared[2], udDist = shared[3];

        BigDecimal innerH = udDist.subtract(udThk.multiply(new BigDecimal("2")));
        // 中间变量容器
        BigDecimal[] mid = new BigDecimal[2]; // [area, inertia]

        safeStep(steps, "截面性质", "横截面面积 A", "A = 2×t×(B + t1×(H - 2t))", () -> {
            BigDecimal area = new BigDecimal("2").multiply(udThk).multiply(udWidth.add(lrThk.multiply(innerH)));
            mid[0] = DecimalUtils.roundToBigDecimal(area);
            calResVo.setSectionArea(DecimalUtils.roundToString(mid[0]));
            steps.add(createStep("截面性质", "横截面面积 A",
                "A = 2×t×(B + t1×(H - 2t))",
                DecimalUtils.roundToString(mid[0]) + " mm²", 1, null, null));
        });

        safeStep(steps, "截面性质", "惯性矩 I", "I = (B×H³ - (B-2t1)×(H-2t)³) / 12", () -> {
            double udDistCubed = Math.pow(udDist.doubleValue(), 3);
            BigDecimal innerWidth = udWidth.subtract(lrThk.multiply(new BigDecimal("2")));
            double innerHCubed = Math.pow(innerH.doubleValue(), 3);
            BigDecimal inertia = new BigDecimal(udWidth.doubleValue() * udDistCubed
                - innerWidth.doubleValue() * innerHCubed)
                .divide(new BigDecimal("12"), 10, RoundingMode.HALF_UP);
            mid[1] = DecimalUtils.roundToBigDecimal(inertia);
            calResVo.setInertiaMoment(DecimalUtils.roundToString(mid[1]));
            steps.add(createStep("截面性质", "惯性矩 I",
                "I = (B×H³ - (B-2t1)×(H-2t)³) / 12",
                DecimalUtils.roundToString(mid[1]) + " mm⁴", 1, null, null));
        });

        safeStep(steps, "截面性质", "抗弯模量 W", "W = 2×I / H", () -> {
            BigDecimal inertia = mid[1] != null ? mid[1] : DecimalUtils.parseBigDecimal(calResVo.getInertiaMoment(), "惯性矩");
            BigDecimal resistBend = new BigDecimal("2").multiply(inertia).divide(udDist, 10, RoundingMode.HALF_UP);
            BigDecimal resistBendRounded = DecimalUtils.roundToBigDecimal(resistBend);
            calResVo.setResistBendFactor(DecimalUtils.roundToString(resistBendRounded));
            steps.add(createStep("截面性质", "抗弯模量 W",
                "W = 2×I / H",
                DecimalUtils.roundToString(resistBendRounded) + " mm³", 1, null, null));
        });

        safeStep(steps, "截面性质", "惯性半径 r", "r = √(I/A)", () -> {
            BigDecimal inertia = mid[1] != null ? mid[1] : DecimalUtils.parseBigDecimal(calResVo.getInertiaMoment(), "惯性矩");
            BigDecimal area = mid[0] != null ? mid[0] : DecimalUtils.parseBigDecimal(calResVo.getSectionArea(), "截面面积");
            double radius = Math.sqrt(inertia.doubleValue() / area.doubleValue());
            BigDecimal inertiaRadius = DecimalUtils.roundToBigDecimal(new BigDecimal(radius));
            calResVo.setInertiaRadius(DecimalUtils.roundToString(inertiaRadius));
            steps.add(createStep("截面性质", "惯性半径 r",
                "r = √(I/A)",
                DecimalUtils.roundToString(inertiaRadius) + " mm", 1, null, null));
        });
    }

    /**
     * O型截面性质计算（管式/管型，sectionType=1 或 4）
     */
    private void calcOSectionProperties(BalanceBeamCalBo bo, List<BalanceBeamStepVo> steps, BalanceBeamCalResVo calResVo) {
        BigDecimal[] shared = new BigDecimal[2]; // [d, t]
        try {
            shared[0] = DecimalUtils.parseBigDecimal(bo.getOuterDiameter(), "外径");
            shared[1] = DecimalUtils.parseBigDecimal(bo.getWallThickness(), "壁厚");
        } catch (Exception e) {
            log.warn("O型截面参数解析失败: {}", e.getMessage());
            steps.add(createStep("截面性质", "截面性质", "", "计算失败", 0, null,
                "参数解析异常: " + e.getMessage()));
            return;
        }
        BigDecimal d = shared[0], t = shared[1];
        BigDecimal innerD = d.subtract(t.multiply(new BigDecimal("2")));
        BigDecimal[] mid = new BigDecimal[2]; // [area, inertia]

        safeStep(steps, "截面性质", "横截面面积 A", "A = π/4 × (D² - (D-2t)²)", () -> {
            BigDecimal area = BigDecimal.valueOf(Math.PI).divide(new BigDecimal("4"), 10, RoundingMode.HALF_UP)
                .multiply(d.pow(2).subtract(innerD.pow(2)));
            mid[0] = DecimalUtils.roundToBigDecimal(area);
            calResVo.setSectionArea(DecimalUtils.roundToString(mid[0]));
            steps.add(createStep("截面性质", "横截面面积 A",
                "A = π/4 × (D² - (D-2t)²)",
                DecimalUtils.roundToString(mid[0]) + " mm²", 1, null, null));
        });

        safeStep(steps, "截面性质", "惯性矩 I", "I = π/64 × (D⁴ - (D-2t)⁴)", () -> {
            BigDecimal inertia = BigDecimal.valueOf(Math.PI).divide(new BigDecimal("64"), 10, RoundingMode.HALF_UP)
                .multiply(d.pow(4).subtract(innerD.pow(4)));
            mid[1] = DecimalUtils.roundToBigDecimal(inertia);
            calResVo.setInertiaMoment(DecimalUtils.roundToString(mid[1]));
            steps.add(createStep("截面性质", "惯性矩 I",
                "I = π/64 × (D⁴ - (D-2t)⁴)",
                DecimalUtils.roundToString(mid[1]) + " mm⁴", 1, null, null));
        });

        safeStep(steps, "截面性质", "抗弯模量 W", "W = 2I / D", () -> {
            BigDecimal inertia = mid[1] != null ? mid[1] : DecimalUtils.parseBigDecimal(calResVo.getInertiaMoment(), "惯性矩");
            BigDecimal resistBend = new BigDecimal("2").multiply(inertia).divide(d, 10, RoundingMode.HALF_UP);
            BigDecimal resistBendRounded = DecimalUtils.roundToBigDecimal(resistBend);
            calResVo.setResistBendFactor(DecimalUtils.roundToString(resistBendRounded));
            steps.add(createStep("截面性质", "抗弯模量 W",
                "W = 2I / D",
                DecimalUtils.roundToString(resistBendRounded) + " mm³", 1, null, null));
        });

        safeStep(steps, "截面性质", "惯性半径 r", "r = √(I/A)", () -> {
            BigDecimal inertia = mid[1] != null ? mid[1] : DecimalUtils.parseBigDecimal(calResVo.getInertiaMoment(), "惯性矩");
            BigDecimal area = mid[0] != null ? mid[0] : DecimalUtils.parseBigDecimal(calResVo.getSectionArea(), "截面面积");
            double radius = Math.sqrt(inertia.doubleValue() / area.doubleValue());
            BigDecimal inertiaRadius = DecimalUtils.roundToBigDecimal(new BigDecimal(radius));
            calResVo.setInertiaRadius(DecimalUtils.roundToString(inertiaRadius));
            steps.add(createStep("截面性质", "惯性半径 r",
                "r = √(I/A)",
                DecimalUtils.roundToString(inertiaRadius) + " mm", 1, null, null));
        });
    }

    /**
     * H型截面性质计算（sectionType=2）
     */
    private void calcHSectionProperties(BalanceBeamCalBo bo, List<BalanceBeamStepVo> steps, BalanceBeamCalResVo calResVo) {
        BigDecimal[] shared = new BigDecimal[4]; // [B, H, tf, tw]
        try {
            shared[0] = DecimalUtils.parseBigDecimal(bo.getSectionWidth(), "截面宽度");
            shared[1] = DecimalUtils.parseBigDecimal(bo.getSectionHeight(), "截面高度");
            shared[2] = DecimalUtils.parseBigDecimal(bo.getFlangeThickness(), "翼缘厚度");
            shared[3] = DecimalUtils.parseBigDecimal(bo.getWebThickness(), "腹板厚度");
        } catch (Exception e) {
            log.warn("H型截面参数解析失败: {}", e.getMessage());
            steps.add(createStep("截面性质", "截面性质", "", "计算失败", 0, null,
                "参数解析异常: " + e.getMessage()));
            return;
        }
        BigDecimal B = shared[0], H = shared[1], tf = shared[2], tw = shared[3];

        BigDecimal innerH = H.subtract(tf.multiply(new BigDecimal("2")));
        BigDecimal[] mid = new BigDecimal[2]; // [area, inertia]

        safeStep(steps, "截面性质", "横截面面积 A", "A = B×tf×2 + (H-2tf)×tw", () -> {
            BigDecimal area = B.multiply(tf).multiply(new BigDecimal("2")).add(innerH.multiply(tw));
            mid[0] = DecimalUtils.roundToBigDecimal(area);
            calResVo.setSectionArea(DecimalUtils.roundToString(mid[0]));
            steps.add(createStep("截面性质", "横截面面积 A",
                "A = B×tf×2 + (H-2tf)×tw",
                DecimalUtils.roundToString(mid[0]) + " mm²", 1, null, null));
        });

        safeStep(steps, "截面性质", "惯性矩 I", "I = (B×H³ - (B-tw)×(H-2tf)³) / 12", () -> {
            BigDecimal innerB = B.subtract(tw);
            double hCubed = Math.pow(H.doubleValue(), 3);
            double innerHCubed = Math.pow(innerH.doubleValue(), 3);
            BigDecimal inertia = new BigDecimal(B.doubleValue() * hCubed
                - innerB.doubleValue() * innerHCubed)
                .divide(new BigDecimal("12"), 10, RoundingMode.HALF_UP);
            mid[1] = DecimalUtils.roundToBigDecimal(inertia);
            calResVo.setInertiaMoment(DecimalUtils.roundToString(mid[1]));
            steps.add(createStep("截面性质", "惯性矩 I",
                "I = (B×H³ - (B-tw)×(H-2tf)³) / 12",
                DecimalUtils.roundToString(mid[1]) + " mm⁴", 1, null, null));
        });

        safeStep(steps, "截面性质", "抗弯模量 W", "W = 2I / H", () -> {
            BigDecimal inertia = mid[1] != null ? mid[1] : DecimalUtils.parseBigDecimal(calResVo.getInertiaMoment(), "惯性矩");
            BigDecimal resistBend = new BigDecimal("2").multiply(inertia).divide(H, 10, RoundingMode.HALF_UP);
            BigDecimal resistBendRounded = DecimalUtils.roundToBigDecimal(resistBend);
            calResVo.setResistBendFactor(DecimalUtils.roundToString(resistBendRounded));
            steps.add(createStep("截面性质", "抗弯模量 W",
                "W = 2I / H",
                DecimalUtils.roundToString(resistBendRounded) + " mm³", 1, null, null));
        });

        safeStep(steps, "截面性质", "惯性半径 r", "r = √(I/A)", () -> {
            BigDecimal inertia = mid[1] != null ? mid[1] : DecimalUtils.parseBigDecimal(calResVo.getInertiaMoment(), "惯性矩");
            BigDecimal area = mid[0] != null ? mid[0] : DecimalUtils.parseBigDecimal(calResVo.getSectionArea(), "截面面积");
            double radius = Math.sqrt(inertia.doubleValue() / area.doubleValue());
            BigDecimal inertiaRadius = DecimalUtils.roundToBigDecimal(new BigDecimal(radius));
            calResVo.setInertiaRadius(DecimalUtils.roundToString(inertiaRadius));
            steps.add(createStep("截面性质", "惯性半径 r",
                "r = √(I/A)",
                DecimalUtils.roundToString(inertiaRadius) + " mm", 1, null, null));
        });
    }

    /**
     * R型截面性质计算（方型，sectionType=3）
     */
    private void calcRSectionProperties(BalanceBeamCalBo bo, List<BalanceBeamStepVo> steps, BalanceBeamCalResVo calResVo) {
        BigDecimal[] shared = new BigDecimal[4]; // [L1, L2, T1, T2]
        try {
            shared[0] = DecimalUtils.parseBigDecimal(bo.getSideLength(), "边长L1");
            shared[1] = DecimalUtils.parseBigDecimal(bo.getSideLength2(), "边长L2");
            shared[2] = DecimalUtils.parseBigDecimal(bo.getSquareThickness(), "壁厚T1");
            shared[3] = DecimalUtils.parseBigDecimal(bo.getSquareThickness2(), "壁厚T2");
        } catch (Exception e) {
            log.warn("R型截面参数解析失败: {}", e.getMessage());
            steps.add(createStep("截面性质", "截面性质", "", "计算失败", 0, null,
                "参数解析异常: " + e.getMessage()));
            return;
        }
        BigDecimal L1 = shared[0], L2 = shared[1], T1 = shared[2], T2 = shared[3];

        BigDecimal innerL1 = L1.subtract(T2.multiply(new BigDecimal("2")));
        BigDecimal innerL2 = L2.subtract(T1.multiply(new BigDecimal("2")));
        BigDecimal[] mid = new BigDecimal[2]; // [area, inertia]

        safeStep(steps, "截面性质", "横截面面积 A", "A = L1×L2 - (L1-2T2)×(L2-2T1)", () -> {
            BigDecimal area = L1.multiply(L2).subtract(innerL1.multiply(innerL2));
            mid[0] = DecimalUtils.roundToBigDecimal(area);
            calResVo.setSectionArea(DecimalUtils.roundToString(mid[0]));
            steps.add(createStep("截面性质", "横截面面积 A",
                "A = L1×L2 - (L1-2T2)×(L2-2T1)",
                DecimalUtils.roundToString(mid[0]) + " mm²", 1, null, null));
        });

        safeStep(steps, "截面性质", "惯性矩 I", "I = (L1×L2³ - (L1-2T2)×(L2-2T1)³) / 12", () -> {
            double l2Cubed = Math.pow(L2.doubleValue(), 3);
            double innerL2Cubed = Math.pow(innerL2.doubleValue(), 3);
            BigDecimal inertia = new BigDecimal(L1.doubleValue() * l2Cubed
                - innerL1.doubleValue() * innerL2Cubed)
                .divide(new BigDecimal("12"), 10, RoundingMode.HALF_UP);
            mid[1] = DecimalUtils.roundToBigDecimal(inertia);
            calResVo.setInertiaMoment(DecimalUtils.roundToString(mid[1]));
            steps.add(createStep("截面性质", "惯性矩 I",
                "I = (L1×L2³ - (L1-2T2)×(L2-2T1)³) / 12",
                DecimalUtils.roundToString(mid[1]) + " mm⁴", 1, null, null));
        });

        safeStep(steps, "截面性质", "抗弯模量 W", "W = 2I / L2", () -> {
            BigDecimal inertia = mid[1] != null ? mid[1] : DecimalUtils.parseBigDecimal(calResVo.getInertiaMoment(), "惯性矩");
            BigDecimal resistBend = new BigDecimal("2").multiply(inertia).divide(L2, 10, RoundingMode.HALF_UP);
            BigDecimal resistBendRounded = DecimalUtils.roundToBigDecimal(resistBend);
            calResVo.setResistBendFactor(DecimalUtils.roundToString(resistBendRounded));
            steps.add(createStep("截面性质", "抗弯模量 W",
                "W = 2I / L2",
                DecimalUtils.roundToString(resistBendRounded) + " mm³", 1, null, null));
        });

        safeStep(steps, "截面性质", "惯性半径 r", "r = √(I/A)", () -> {
            BigDecimal inertia = mid[1] != null ? mid[1] : DecimalUtils.parseBigDecimal(calResVo.getInertiaMoment(), "惯性矩");
            BigDecimal area = mid[0] != null ? mid[0] : DecimalUtils.parseBigDecimal(calResVo.getSectionArea(), "截面面积");
            double radius = Math.sqrt(inertia.doubleValue() / area.doubleValue());
            BigDecimal inertiaRadius = DecimalUtils.roundToBigDecimal(new BigDecimal(radius));
            calResVo.setInertiaRadius(DecimalUtils.roundToString(inertiaRadius));
            steps.add(createStep("截面性质", "惯性半径 r",
                "r = √(I/A)",
                DecimalUtils.roundToString(inertiaRadius) + " mm", 1, null, null));
        });
    }

    /**
     * 模块4: 危险截面校核
     */
    private void calcCriticalSection(BalanceBeamCalBo bo, List<BalanceBeamStepVo> steps, BalanceBeamCalResVo calResVo) {
        String template = getCriticalSectionTemplate(bo);
        log.info("模块4 危险截面校核，模板: {}", template);

        if ("sus".equals(bo.getLiftingType())) {
            calcCriticalSectionSupport(bo, steps, calResVo);
        } else if ("0".equals(bo.getIsUniPt())) {
            calcCriticalSectionNoMoment(bo, steps, calResVo);
        } else if ("1".equals(bo.getIsComb())) {
            calcCriticalSectionPenetrateLug(bo, steps, calResVo);
        } else {
            calcCriticalSectionWeldedLug(bo, steps, calResVo);
        }
    }

    /**
     * 危险截面校核 — 无附加弯矩
     */
    private void calcCriticalSectionNoMoment(BalanceBeamCalBo bo, List<BalanceBeamStepVo> steps, BalanceBeamCalResVo calResVo) {
        // 解析公共参数
        BigDecimal[] shared = new BigDecimal[6]; // [gEquip, gDRing, gBalance, upStringAngle, downLiftPtDist, stableFactor]
        try {
            shared[0] = DecimalUtils.parseBigDecimal(bo.getGEquip(), "被吊重物质量");
            shared[1] = DecimalUtils.parseBigDecimal(bo.getGDRing(), "下吊环质量");
            shared[2] = DecimalUtils.parseBigDecimal(bo.getGBalance(), "平衡梁质量");
            shared[3] = DecimalUtils.parseBigDecimal(bo.getLoadAngle(), "上部钢丝绳角度");
            shared[4] = DecimalUtils.parseBigDecimal(bo.getDownLiftPtDist(), "下吊点距离");
            shared[5] = DecimalUtils.parseBigDecimal(bo.getStableFactor(), "稳定性系数");
        } catch (Exception e) {
            log.warn("危险截面校核(无附加弯矩)参数解析失败: {}", e.getMessage());
            steps.add(createStep("危险截面校核", "危险截面校核", "", "计算失败", 0, null,
                "参数解析异常: " + e.getMessage()));
            return;
        }
        BigDecimal gEquip = shared[0], gDRing = shared[1], gBalance = shared[2];
        BigDecimal upStringAngle = shared[3], downLiftPtDist = shared[4], stableFactor = shared[5];

        calResVo.setGEquip(bo.getGEquip());
        calResVo.setGDRing(bo.getGDRing());
        calResVo.setGBalence(bo.getGBalance());
        calResVo.setStableFactor(bo.getStableFactor());

        BigDecimal[] mid = new BigDecimal[3]; // [axisForce, bendMoment, sectionArea]

        // 轴向力
        safeStep(steps, "危险截面校核", "轴向力 F_N",
            "F_N = (G_设备 + G_吊环 + G_梁) × 9800 / (2×tan(α))", () -> {
                BigDecimal totalMass = gEquip.add(gDRing).add(gBalance);
                BigDecimal tanAlpha = BigDecimal.valueOf(Math.tan(Math.toRadians(upStringAngle.doubleValue())));
                BigDecimal axisForce = totalMass.multiply(new BigDecimal("9800"))
                    .divide(new BigDecimal("2").multiply(tanAlpha), 10, RoundingMode.HALF_UP);
                mid[0] = DecimalUtils.roundToBigDecimal(axisForce);
                calResVo.setAxisForce(DecimalUtils.roundToString(mid[0]));
                steps.add(createStep("危险截面校核", "轴向力 F_N",
                    "F_N = (G_设备 + G_吊环 + G_梁) × 9800 / (2×tan(α))",
                    DecimalUtils.roundToString(mid[0]) + " N", 1, null, null));
            });

        // 弯矩
        safeStep(steps, "危险截面校核", "弯矩 M", "M = G_梁 × 9800 × L / 8", () -> {
                BigDecimal bendMoment = gBalance.multiply(new BigDecimal("9800"))
                    .multiply(downLiftPtDist)
                    .divide(new BigDecimal("8"), 10, RoundingMode.HALF_UP);
                mid[1] = DecimalUtils.roundToBigDecimal(bendMoment);
                calResVo.setBendMoment(DecimalUtils.roundToString(mid[1]));
                steps.add(createStep("危险截面校核", "弯矩 M",
                    "M = G_梁 × 9800 × L / 8",
                    DecimalUtils.roundToString(mid[1]) + " N·mm", 1, null, null));
            });

        // 截面面积读取（可能来自前面模块）
        safeStep(steps, "危险截面校核", "截面面积 A", "", () -> {
                mid[2] = DecimalUtils.parseBigDecimal(calResVo.getSectionArea(), "截面面积");
            });

        BigDecimal sectionArea = mid[2] != null ? mid[2] : BigDecimal.ZERO;
        BigDecimal axisForce = mid[0] != null ? mid[0] : BigDecimal.ZERO;
        BigDecimal bendMoment = mid[1] != null ? mid[1] : BigDecimal.ZERO;

        // 强度应力
        safeStep(steps, "危险截面校核", "强度应力 σ", "σ = F_N/A + M/W", () -> {
                BigDecimal resistBendFactor = DecimalUtils.parseBigDecimal(calResVo.getResistBendFactor(), "抗弯模量");
                BigDecimal permitPullStress = DecimalUtils.parseBigDecimal(calResVo.getPermitPullStress(), "许用拉应力");
                BigDecimal strengthStress = axisForce.divide(sectionArea, 10, RoundingMode.HALF_UP)
                    .add(bendMoment.divide(resistBendFactor, 10, RoundingMode.HALF_UP));
                BigDecimal strengthStressRounded = DecimalUtils.roundToBigDecimal(strengthStress);
                boolean strengthPassed = strengthStress.compareTo(permitPullStress) <= 0;
                calResVo.setStrengthStress(DecimalUtils.roundToString(strengthStressRounded));
                calResVo.setZA(strengthPassed ? "≤" : ">");
                calResVo.setZAR(strengthPassed ? "满足要求" : "不满足要求");
                steps.add(createStep("危险截面校核", "强度应力 σ",
                    "σ = F_N/A + M/W",
                    DecimalUtils.roundToString(strengthStressRounded) + " MPa",
                    strengthPassed ? 1 : 0,
                    DecimalUtils.roundToString(permitPullStress) + " MPa",
                    strengthPassed ? "强度应力小于许用应力，满足要求" : "警告：强度应力超出许用范围！"));
            });

        // 稳定性应力
        safeStep(steps, "危险截面校核", "稳定性应力 σ_稳定", "σ_稳定 = F_N/(φ×A) + M/W", () -> {
                BigDecimal resistBendFactor = DecimalUtils.parseBigDecimal(calResVo.getResistBendFactor(), "抗弯模量");
                BigDecimal permitPullStress = DecimalUtils.parseBigDecimal(calResVo.getPermitPullStress(), "许用拉应力");
                BigDecimal stableStress = axisForce.divide(stableFactor.multiply(sectionArea), 10, RoundingMode.HALF_UP)
                    .add(bendMoment.divide(resistBendFactor, 10, RoundingMode.HALF_UP));
                BigDecimal stableStressRounded = DecimalUtils.roundToBigDecimal(stableStress);
                boolean stablePassed = stableStress.compareTo(permitPullStress) <= 0;
                calResVo.setStableStress(DecimalUtils.roundToString(stableStressRounded));
                calResVo.setZB(stablePassed ? "≤" : ">");
                calResVo.setZBR(stablePassed ? "满足要求" : "不满足要求");
                steps.add(createStep("危险截面校核", "稳定性应力 σ_稳定",
                    "σ_稳定 = F_N/(φ×A) + M/W",
                    DecimalUtils.roundToString(stableStressRounded) + " MPa",
                    stablePassed ? 1 : 0,
                    DecimalUtils.roundToString(permitPullStress) + " MPa",
                    stablePassed ? "稳定性应力小于许用应力，满足要求" : "警告：稳定性应力超出许用范围！"));
            });
    }

    /**
     * 支撑平衡梁危险截面校核（liftingType=sus）
     */
    private void calcCriticalSectionSupport(BalanceBeamCalBo bo, List<BalanceBeamStepVo> steps, BalanceBeamCalResVo calResVo) {
        // 解析公共参数
        BigDecimal[] shared = new BigDecimal[9];
        try {
            shared[0] = DecimalUtils.parseBigDecimal(bo.getGEquip(), "被吊重物质量");
            shared[1] = DecimalUtils.parseBigDecimal(bo.getGDRing(), "下吊环质量");
            shared[2] = DecimalUtils.parseBigDecimal(bo.getGBalance(), "平衡梁质量");
            shared[3] = DecimalUtils.parseBigDecimal(bo.getLoadAngle(), "上部钢丝绳角度");
            shared[4] = DecimalUtils.parseBigDecimal(bo.getDownLiftPtDist(), "下吊点距离");
            shared[5] = DecimalUtils.parseBigDecimal(bo.getAidLiftHeight(), "支撑高度");
            shared[6] = DecimalUtils.parseBigDecimal(bo.getAidLoadPtDist(), "支撑载荷点距离");
            shared[7] = DecimalUtils.parseBigDecimal(bo.getAidStringAngle(), "支撑钢丝绳角度");
            shared[8] = DecimalUtils.parseBigDecimal(bo.getStableFactor(), "稳定性系数");
        } catch (Exception e) {
            log.warn("危险截面校核(支撑)参数解析失败: {}", e.getMessage());
            steps.add(createStep("危险截面校核", "危险截面校核", "", "计算失败", 0, null,
                "参数解析异常: " + e.getMessage()));
            return;
        }
        BigDecimal gEquip = shared[0], gDRing = shared[1], gBalance = shared[2];
        BigDecimal upStringAngle = shared[3], downLiftPtDist = shared[4];
        BigDecimal aidLiftHeight = shared[5], aidLoadPtDist = shared[6], aidStringAngle = shared[7];
        BigDecimal stableFactor = shared[8];

        calResVo.setGEquip(bo.getGEquip());
        calResVo.setGDRing(bo.getGDRing());
        calResVo.setGBalence(bo.getGBalance());
        calResVo.setStableFactor(bo.getStableFactor());

        BigDecimal[] mid = new BigDecimal[2]; // [axisForce, bendMoment]

        // 轴向力
        safeStep(steps, "危险截面校核", "轴向力 F_N",
            "F_N = (G_设备+G_吊环)/2 × 9800 × cos(α)", () -> {
                double alphaRad = Math.toRadians(upStringAngle.doubleValue());
                double cosAlpha = Math.cos(alphaRad);
                BigDecimal fPerp = gEquip.add(gDRing).divide(new BigDecimal("2"), 10, RoundingMode.HALF_UP)
                    .multiply(new BigDecimal("9800")).multiply(new BigDecimal(cosAlpha));
                mid[0] = DecimalUtils.roundToBigDecimal(fPerp);
                calResVo.setAxisForce(DecimalUtils.roundToString(mid[0]));
                calResVo.setNormalAxisForce(calResVo.getAxisForce());
                steps.add(createStep("危险截面校核", "轴向力 F_N",
                    "F_N = (G_设备+G_吊环)/2 × 9800 × cos(α)",
                    DecimalUtils.roundToString(mid[0]) + " N", 1, null, null));
            });

        // 弯矩（含中间计算）
        safeStep(steps, "危险截面校核", "控制弯矩 M", "M = max(|M_seat|, |M_mid|)", () -> {
                double alphaRad = Math.toRadians(upStringAngle.doubleValue());
                double sinAlpha = Math.sin(alphaRad);
                double betaRad = Math.toRadians(aidStringAngle.doubleValue());
                double sinBeta = Math.sin(betaRad);
                double cosBeta = Math.cos(betaRad);

                BigDecimal fVert = gEquip.add(gDRing).divide(new BigDecimal("2"), 10, RoundingMode.HALF_UP)
                    .multiply(new BigDecimal("9800")).multiply(new BigDecimal(1 - sinAlpha));
                BigDecimal fAid = gEquip.multiply(new BigDecimal(1 - sinAlpha))
                    .divide(new BigDecimal("2"), 10, RoundingMode.HALF_UP)
                    .add(gBalance.divide(new BigDecimal("2"), 10, RoundingMode.HALF_UP))
                    .multiply(new BigDecimal("9800"));

                BigDecimal L = downLiftPtDist;
                BigDecimal L1 = aidLoadPtDist;
                BigDecimal halfDiff = L.subtract(L1).divide(new BigDecimal("2"), 10, RoundingMode.HALF_UP);

                BigDecimal seatMoment = fVert.multiply(halfDiff)
                    .add(gBalance.multiply(new BigDecimal("9800")).divide(L, 10, RoundingMode.HALF_UP)
                        .multiply(halfDiff.pow(2)).divide(new BigDecimal("2"), 10, RoundingMode.HALF_UP))
                    .subtract(fAid.multiply(new BigDecimal(cosBeta)).multiply(aidLiftHeight));
                BigDecimal midMoment = fVert.multiply(L).divide(new BigDecimal("2"), 10, RoundingMode.HALF_UP)
                    .add(gBalance.multiply(new BigDecimal("9800")).multiply(L).divide(new BigDecimal("8"), 10, RoundingMode.HALF_UP))
                    .subtract(fAid.multiply(new BigDecimal(cosBeta)).multiply(aidLiftHeight))
                    .subtract(fAid.multiply(new BigDecimal(sinBeta)).multiply(L1).divide(new BigDecimal("2"), 10, RoundingMode.HALF_UP));

                BigDecimal bendMoment = seatMoment.abs().compareTo(midMoment.abs()) > 0 ? seatMoment : midMoment;
                mid[1] = DecimalUtils.roundToBigDecimal(bendMoment);
                calResVo.setBendMoment(DecimalUtils.roundToString(mid[1]));
                calResVo.setSeatMoment(DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(seatMoment)));
                calResVo.setMiddleMoment(DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(midMoment)));
                calResVo.setAidLiftForce(DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(fAid)));
                steps.add(createStep("危险截面校核", "控制弯矩 M",
                    "M = max(|M_seat|, |M_mid|)",
                    DecimalUtils.roundToString(mid[1]) + " N·mm", 1, null, null));
            });

        BigDecimal axisForce = mid[0] != null ? mid[0] : BigDecimal.ZERO;
        BigDecimal bendMoment = mid[1] != null ? mid[1] : BigDecimal.ZERO;

        // 强度应力
        safeStep(steps, "危险截面校核", "强度应力 σ", "σ = F_N/A + M/W", () -> {
                BigDecimal sectionArea = DecimalUtils.parseBigDecimal(calResVo.getSectionArea(), "截面面积");
                BigDecimal resistBendFactor = DecimalUtils.parseBigDecimal(calResVo.getResistBendFactor(), "抗弯模量");
                BigDecimal permitPullStress = DecimalUtils.parseBigDecimal(calResVo.getPermitPullStress(), "许用拉应力");
                BigDecimal strengthStress = axisForce.divide(sectionArea, 10, RoundingMode.HALF_UP)
                    .add(bendMoment.divide(resistBendFactor, 10, RoundingMode.HALF_UP));
                BigDecimal strengthStressRounded = DecimalUtils.roundToBigDecimal(strengthStress);
                boolean strengthPassed = strengthStress.compareTo(permitPullStress) <= 0;
                calResVo.setStrengthStress(DecimalUtils.roundToString(strengthStressRounded));
                calResVo.setZA(strengthPassed ? "≤" : ">");
                calResVo.setZAR(strengthPassed ? "满足要求" : "不满足要求");
                steps.add(createStep("危险截面校核", "强度应力 σ",
                    "σ = F_N/A + M/W",
                    DecimalUtils.roundToString(strengthStressRounded) + " MPa",
                    strengthPassed ? 1 : 0,
                    DecimalUtils.roundToString(permitPullStress) + " MPa",
                    strengthPassed ? "强度应力小于许用应力，满足要求" : "警告：强度应力超出许用范围！"));
            });

        // 稳定性应力
        safeStep(steps, "危险截面校核", "稳定性应力 σ_稳定", "σ_稳定 = F_N/(φ×A) + M/W", () -> {
                BigDecimal sectionArea = DecimalUtils.parseBigDecimal(calResVo.getSectionArea(), "截面面积");
                BigDecimal resistBendFactor = DecimalUtils.parseBigDecimal(calResVo.getResistBendFactor(), "抗弯模量");
                BigDecimal permitPullStress = DecimalUtils.parseBigDecimal(calResVo.getPermitPullStress(), "许用拉应力");
                BigDecimal stableStress = axisForce.divide(stableFactor.multiply(sectionArea), 10, RoundingMode.HALF_UP)
                    .add(bendMoment.divide(resistBendFactor, 10, RoundingMode.HALF_UP));
                BigDecimal stableStressRounded = DecimalUtils.roundToBigDecimal(stableStress);
                boolean stablePassed = stableStress.compareTo(permitPullStress) <= 0;
                calResVo.setStableStress(DecimalUtils.roundToString(stableStressRounded));
                calResVo.setZB(stablePassed ? "≤" : ">");
                calResVo.setZBR(stablePassed ? "满足要求" : "不满足要求");
                steps.add(createStep("危险截面校核", "稳定性应力 σ_稳定",
                    "σ_稳定 = F_N/(φ×A) + M/W",
                    DecimalUtils.roundToString(stableStressRounded) + " MPa",
                    stablePassed ? 1 : 0,
                    DecimalUtils.roundToString(permitPullStress) + " MPa",
                    stablePassed ? "稳定性应力小于许用应力，满足要求" : "警告：稳定性应力超出许用范围！"));
            });
    }

    /**
     * 穿透吊耳危险截面校核（liftingType=lift, isUniPt=1, isComb=1）
     */
    private void calcCriticalSectionPenetrateLug(BalanceBeamCalBo bo, List<BalanceBeamStepVo> steps, BalanceBeamCalResVo calResVo) {
        BigDecimal[] shared = new BigDecimal[7];
        try {
            shared[0] = DecimalUtils.parseBigDecimal(bo.getGEquip(), "被吊重物质量");
            shared[1] = DecimalUtils.parseBigDecimal(bo.getGDRing(), "下吊环质量");
            shared[2] = DecimalUtils.parseBigDecimal(bo.getGBalance(), "平衡梁质量");
            shared[3] = DecimalUtils.parseBigDecimal(bo.getLoadAngle(), "上部钢丝绳角度");
            shared[4] = DecimalUtils.parseBigDecimal(bo.getDownLiftPtDist(), "下吊点距离");
            shared[5] = DecimalUtils.parseBigDecimal(bo.getULoadPtToCentVDist(), "载荷点中心垂直距离");
            shared[6] = DecimalUtils.parseBigDecimal(bo.getStableFactor(), "稳定性系数");
        } catch (Exception e) {
            log.warn("危险截面校核(穿透吊耳)参数解析失败: {}", e.getMessage());
            steps.add(createStep("危险截面校核", "危险截面校核", "", "计算失败", 0, null,
                "参数解析异常: " + e.getMessage()));
            return;
        }
        BigDecimal gEquip = shared[0], gDRing = shared[1], gBalance = shared[2];
        BigDecimal upStringAngle = shared[3], downLiftPtDist = shared[4];
        BigDecimal uLoadPtToCentVDist = shared[5], stableFactor = shared[6];

        calResVo.setGEquip(bo.getGEquip());
        calResVo.setGDRing(bo.getGDRing());
        calResVo.setGBalence(bo.getGBalance());
        calResVo.setStableFactor(bo.getStableFactor());

        BigDecimal[] mid = new BigDecimal[2]; // [axisForce, bendMoment]

        safeStep(steps, "危险截面校核", "轴向力 F_N",
            "F_N = (G_设备+G_吊环+G_梁) × 9800 / (2×tan(α))", () -> {
                double alphaRad = Math.toRadians(upStringAngle.doubleValue());
                double tanAlpha = Math.tan(alphaRad);
                BigDecimal totalMass = gEquip.add(gDRing).add(gBalance);
                BigDecimal axisForce = totalMass.multiply(new BigDecimal("9800"))
                    .divide(new BigDecimal("2").multiply(new BigDecimal(tanAlpha)), 10, RoundingMode.HALF_UP);
                mid[0] = DecimalUtils.roundToBigDecimal(axisForce);
                calResVo.setAxisForce(DecimalUtils.roundToString(mid[0]));
                steps.add(createStep("危险截面校核", "轴向力 F_N",
                    "F_N = (G_设备+G_吊环+G_梁) × 9800 / (2×tan(α))",
                    DecimalUtils.roundToString(mid[0]) + " N", 1, null, null));
            });

        BigDecimal axisForce = mid[0] != null ? mid[0] : BigDecimal.ZERO;

        safeStep(steps, "危险截面校核", "控制弯矩 M", "M = max(|M_吊点|, |M_跨中|)", () -> {
                double alphaRad = Math.toRadians(upStringAngle.doubleValue());
                double tanAlpha = Math.tan(alphaRad);
                BigDecimal m1 = axisForce.negate().multiply(uLoadPtToCentVDist);
                BigDecimal m2 = gEquip.add(gDRing).multiply(new BigDecimal("9800"))
                    .multiply(downLiftPtDist).divide(new BigDecimal("4"), 10, RoundingMode.HALF_UP)
                    .add(gBalance.multiply(new BigDecimal("9800")).multiply(downLiftPtDist)
                        .divide(new BigDecimal("8"), 10, RoundingMode.HALF_UP))
                    .subtract(axisForce.multiply(uLoadPtToCentVDist))
                    .subtract(axisForce.multiply(new BigDecimal(tanAlpha)).multiply(downLiftPtDist)
                        .divide(new BigDecimal("2"), 10, RoundingMode.HALF_UP));
                BigDecimal bendMoment = m1.abs().compareTo(m2.abs()) > 0 ? m1 : m2;
                mid[1] = DecimalUtils.roundToBigDecimal(bendMoment);
                calResVo.setBendMoment(DecimalUtils.roundToString(mid[1]));
                calResVo.setSeatMoment(DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(m1)));
                calResVo.setMiddleMoment(DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(m2)));
                steps.add(createStep("危险截面校核", "控制弯矩 M",
                    "M = max(|M_吊点|, |M_跨中|)",
                    DecimalUtils.roundToString(mid[1]) + " N·mm", 1, null, null));
            });

        BigDecimal bendMoment = mid[1] != null ? mid[1] : BigDecimal.ZERO;

        // 长细比和欧拉临界载荷（非步骤，仅存储到ResVo供模板使用）
        try {
            BigDecimal inertiaRadius = DecimalUtils.parseBigDecimal(calResVo.getInertiaRadius(), "惯性半径");
            BigDecimal longThinScale = downLiftPtDist.divide(inertiaRadius, 10, RoundingMode.HALF_UP);
            calResVo.setLongThinScale(DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(longThinScale)));
            BigDecimal sectionArea = DecimalUtils.parseBigDecimal(calResVo.getSectionArea(), "截面面积");
            BigDecimal eulerLoad = new BigDecimal(Math.PI).pow(2)
                .multiply(new BigDecimal("210000")).multiply(sectionArea)
                .divide(longThinScale.pow(2), 10, RoundingMode.HALF_UP);
            calResVo.setEulerLoad(DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(eulerLoad)));
        } catch (Exception e) {
            log.warn("长细比/欧拉临界载荷计算失败: {}", e.getMessage());
        }

        // 强度应力
        safeStep(steps, "危险截面校核", "强度应力 σ", "σ = F_N/A + M/W", () -> {
                BigDecimal sectionArea = DecimalUtils.parseBigDecimal(calResVo.getSectionArea(), "截面面积");
                BigDecimal resistBendFactor = DecimalUtils.parseBigDecimal(calResVo.getResistBendFactor(), "抗弯模量");
                BigDecimal permitPullStress = DecimalUtils.parseBigDecimal(calResVo.getPermitPullStress(), "许用拉应力");
                BigDecimal strengthStress = axisForce.divide(sectionArea, 10, RoundingMode.HALF_UP)
                    .add(bendMoment.divide(resistBendFactor, 10, RoundingMode.HALF_UP));
                BigDecimal strengthStressRounded = DecimalUtils.roundToBigDecimal(strengthStress);
                boolean strengthPassed = strengthStress.compareTo(permitPullStress) <= 0;
                calResVo.setStrengthStress(DecimalUtils.roundToString(strengthStressRounded));
                calResVo.setZA(strengthPassed ? "≤" : ">");
                calResVo.setZAR(strengthPassed ? "满足要求" : "不满足要求");
                steps.add(createStep("危险截面校核", "强度应力 σ",
                    "σ = F_N/A + M/W",
                    DecimalUtils.roundToString(strengthStressRounded) + " MPa",
                    strengthPassed ? 1 : 0,
                    DecimalUtils.roundToString(permitPullStress) + " MPa",
                    strengthPassed ? "强度应力小于许用应力，满足要求" : "警告：强度应力超出许用范围！"));
            });

        // 稳定性应力
        safeStep(steps, "危险截面校核", "稳定性应力 σ_稳定", "σ_稳定 = F_N/(φ×A) + M/W", () -> {
                BigDecimal sectionArea = DecimalUtils.parseBigDecimal(calResVo.getSectionArea(), "截面面积");
                BigDecimal resistBendFactor = DecimalUtils.parseBigDecimal(calResVo.getResistBendFactor(), "抗弯模量");
                BigDecimal permitPullStress = DecimalUtils.parseBigDecimal(calResVo.getPermitPullStress(), "许用拉应力");
                BigDecimal stableStress = axisForce.divide(stableFactor.multiply(sectionArea), 10, RoundingMode.HALF_UP)
                    .add(bendMoment.divide(resistBendFactor, 10, RoundingMode.HALF_UP));
                BigDecimal stableStressRounded = DecimalUtils.roundToBigDecimal(stableStress);
                boolean stablePassed = stableStress.compareTo(permitPullStress) <= 0;
                calResVo.setStableStress(DecimalUtils.roundToString(stableStressRounded));
                calResVo.setZB(stablePassed ? "≤" : ">");
                calResVo.setZBR(stablePassed ? "满足要求" : "不满足要求");
                steps.add(createStep("危险截面校核", "稳定性应力 σ_稳定",
                    "σ_稳定 = F_N/(φ×A) + M/W",
                    DecimalUtils.roundToString(stableStressRounded) + " MPa",
                    stablePassed ? 1 : 0,
                    DecimalUtils.roundToString(permitPullStress) + " MPa",
                    stablePassed ? "稳定性应力小于许用应力，满足要求" : "警告：稳定性应力超出许用范围！"));
            });
    }

    /**
     * 焊接吊耳危险截面校核（liftingType=lift, isUniPt=1, isComb=0）
     */
    private void calcCriticalSectionWeldedLug(BalanceBeamCalBo bo, List<BalanceBeamStepVo> steps, BalanceBeamCalResVo calResVo) {
        BigDecimal[] shared = new BigDecimal[8];
        try {
            shared[0] = DecimalUtils.parseBigDecimal(bo.getGEquip(), "被吊重物质量");
            shared[1] = DecimalUtils.parseBigDecimal(bo.getGDRing(), "下吊环质量");
            shared[2] = DecimalUtils.parseBigDecimal(bo.getGBalance(), "平衡梁质量");
            shared[3] = DecimalUtils.parseBigDecimal(bo.getLoadAngle(), "上部钢丝绳角度");
            shared[4] = DecimalUtils.parseBigDecimal(bo.getDownLiftPtDist(), "下吊点距离");
            shared[5] = DecimalUtils.parseBigDecimal(bo.getUdLoadPtHDist(), "上下载荷点水平距离");
            shared[6] = DecimalUtils.parseBigDecimal(bo.getULoadPtToCentVDist(), "载荷点中心垂直距离");
            shared[7] = DecimalUtils.parseBigDecimal(bo.getStableFactor(), "稳定性系数");
        } catch (Exception e) {
            log.warn("危险截面校核(焊接吊耳)参数解析失败: {}", e.getMessage());
            steps.add(createStep("危险截面校核", "危险截面校核", "", "计算失败", 0, null,
                "参数解析异常: " + e.getMessage()));
            return;
        }
        BigDecimal gEquip = shared[0], gDRing = shared[1], gBalance = shared[2];
        BigDecimal upStringAngle = shared[3], downLiftPtDist = shared[4];
        BigDecimal udLoadPtHDist = shared[5], uLoadPtToCentVDist = shared[6], stableFactor = shared[7];

        calResVo.setGEquip(bo.getGEquip());
        calResVo.setGDRing(bo.getGDRing());
        calResVo.setGBalence(bo.getGBalance());
        calResVo.setStableFactor(bo.getStableFactor());

        BigDecimal[] mid = new BigDecimal[2]; // [axisForce, bendMoment]

        safeStep(steps, "危险截面校核", "轴向力 F_N",
            "F_N = (G_设备+G_吊环+G_梁) × 9800 / (2×tan(α))", () -> {
                double alphaRad = Math.toRadians(upStringAngle.doubleValue());
                double tanAlpha = Math.tan(alphaRad);
                BigDecimal totalMass = gEquip.add(gDRing).add(gBalance);
                BigDecimal axisForce = totalMass.multiply(new BigDecimal("9800"))
                    .divide(new BigDecimal("2").multiply(new BigDecimal(tanAlpha)), 10, RoundingMode.HALF_UP);
                mid[0] = DecimalUtils.roundToBigDecimal(axisForce);
                calResVo.setAxisForce(DecimalUtils.roundToString(mid[0]));
                steps.add(createStep("危险截面校核", "轴向力 F_N",
                    "F_N = (G_设备+G_吊环+G_梁) × 9800 / (2×tan(α))",
                    DecimalUtils.roundToString(mid[0]) + " N", 1, null, null));
            });

        BigDecimal axisForce = mid[0] != null ? mid[0] : BigDecimal.ZERO;

        safeStep(steps, "危险截面校核", "弯矩 M",
            "M = (G_设备+G_吊环)×9800×L5/2 + G_梁×9800/L×L5²/2 - F_N×H", () -> {
                BigDecimal L5 = udLoadPtHDist;
                BigDecimal H = uLoadPtToCentVDist;
                BigDecimal bendMoment = gEquip.add(gDRing).multiply(new BigDecimal("9800"))
                    .multiply(L5).divide(new BigDecimal("2"), 10, RoundingMode.HALF_UP)
                    .add(gBalance.multiply(new BigDecimal("9800")).divide(downLiftPtDist, 10, RoundingMode.HALF_UP)
                        .multiply(L5.pow(2)).divide(new BigDecimal("2"), 10, RoundingMode.HALF_UP))
                    .subtract(axisForce.multiply(H));
                mid[1] = DecimalUtils.roundToBigDecimal(bendMoment);
                calResVo.setBendMoment(DecimalUtils.roundToString(mid[1]));
                calResVo.setSeatMoment(calResVo.getBendMoment());
                calResVo.setMiddleMoment(calResVo.getBendMoment());
                steps.add(createStep("危险截面校核", "弯矩 M",
                    "M = (G_设备+G_吊环)×9800×L5/2 + G_梁×9800/L×L5²/2 - F_N×H",
                    DecimalUtils.roundToString(mid[1]) + " N·mm", 1, null, null));
            });

        BigDecimal bendMoment = mid[1] != null ? mid[1] : BigDecimal.ZERO;

        // 强度应力
        safeStep(steps, "危险截面校核", "强度应力 σ", "σ = F_N/A + M/W", () -> {
                BigDecimal sectionArea = DecimalUtils.parseBigDecimal(calResVo.getSectionArea(), "截面面积");
                BigDecimal resistBendFactor = DecimalUtils.parseBigDecimal(calResVo.getResistBendFactor(), "抗弯模量");
                BigDecimal permitPullStress = DecimalUtils.parseBigDecimal(calResVo.getPermitPullStress(), "许用拉应力");
                BigDecimal strengthStress = axisForce.divide(sectionArea, 10, RoundingMode.HALF_UP)
                    .add(bendMoment.divide(resistBendFactor, 10, RoundingMode.HALF_UP));
                BigDecimal strengthStressRounded = DecimalUtils.roundToBigDecimal(strengthStress);
                boolean strengthPassed = strengthStress.compareTo(permitPullStress) <= 0;
                calResVo.setStrengthStress(DecimalUtils.roundToString(strengthStressRounded));
                calResVo.setZA(strengthPassed ? "≤" : ">");
                calResVo.setZAR(strengthPassed ? "满足要求" : "不满足要求");
                steps.add(createStep("危险截面校核", "强度应力 σ",
                    "σ = F_N/A + M/W",
                    DecimalUtils.roundToString(strengthStressRounded) + " MPa",
                    strengthPassed ? 1 : 0,
                    DecimalUtils.roundToString(permitPullStress) + " MPa",
                    strengthPassed ? "强度应力小于许用应力，满足要求" : "警告：强度应力超出许用范围！"));
            });

        // 稳定性应力
        safeStep(steps, "危险截面校核", "稳定性应力 σ_稳定", "σ_稳定 = F_N/(φ×A) + M/W", () -> {
                BigDecimal sectionArea = DecimalUtils.parseBigDecimal(calResVo.getSectionArea(), "截面面积");
                BigDecimal resistBendFactor = DecimalUtils.parseBigDecimal(calResVo.getResistBendFactor(), "抗弯模量");
                BigDecimal permitPullStress = DecimalUtils.parseBigDecimal(calResVo.getPermitPullStress(), "许用拉应力");
                BigDecimal stableStress = axisForce.divide(stableFactor.multiply(sectionArea), 10, RoundingMode.HALF_UP)
                    .add(bendMoment.divide(resistBendFactor, 10, RoundingMode.HALF_UP));
                BigDecimal stableStressRounded = DecimalUtils.roundToBigDecimal(stableStress);
                boolean stablePassed = stableStress.compareTo(permitPullStress) <= 0;
                calResVo.setStableStress(DecimalUtils.roundToString(stableStressRounded));
                calResVo.setZB(stablePassed ? "≤" : ">");
                calResVo.setZBR(stablePassed ? "满足要求" : "不满足要求");
                steps.add(createStep("危险截面校核", "稳定性应力 σ_稳定",
                    "σ_稳定 = F_N/(φ×A) + M/W",
                    DecimalUtils.roundToString(stableStressRounded) + " MPa",
                    stablePassed ? 1 : 0,
                    DecimalUtils.roundToString(permitPullStress) + " MPa",
                    stablePassed ? "稳定性应力小于许用应力，满足要求" : "警告：稳定性应力超出许用范围！"));
            });
    }

    /**
     * 模块5: 螺栓校核（仅组合式 isComb=1）
     * <p>
     * 当 boltItems 不为空时，按组循环计算；否则回退到旧版单值计算。
     */
    private void calcBoltCheck(BalanceBeamCalBo bo, List<BalanceBeamStepVo> steps, BalanceBeamCalResVo calResVo) {
        // 解析材料参数
        BigDecimal[] shared = new BigDecimal[3];
        try {
            shared[0] = DecimalUtils.parseBigDecimal(bo.getBoltYieldStrength(), "螺栓材料屈服强度");
            shared[1] = DecimalUtils.parseBigDecimal(bo.getBoltTensileStrength(), "螺栓材料抗拉强度");
            shared[2] = DecimalUtils.parseBigDecimal(bo.getBoltSafetyValue(), "螺栓安全系数");
        } catch (Exception e) {
            log.warn("螺栓材料参数解析失败: {}", e.getMessage());
            steps.add(createStep("螺栓校核", "螺栓校核", "", "计算失败", 0, null,
                "参数解析异常: " + e.getMessage()));
            return;
        }
        BigDecimal boltYieldStr = shared[0], boltTensileStr = shared[1], boltSafetyValue = shared[2];

        BigDecimal[] boltMid = new BigDecimal[1]; // [boltPermitStress]

        // 螺栓许用应力
        safeStep(steps, "螺栓许用应力", "螺栓许用拉应力 [σ_bolt]", "", () -> {
            BigDecimal boltRatio = boltYieldStr.divide(boltTensileStr, 10, RoundingMode.HALF_UP);
            BigDecimal boltPermitStress = calcPermitPullStress(boltYieldStr, boltTensileStr, boltSafetyValue);
            boltMid[0] = boltPermitStress;

            int boltTemplateIndex = getStressTemplateIndex(boltRatio);
            log.info("模块5 螺栓校核，螺栓屈强比={}, 模板: {}", boltRatio,
                "bolt/螺栓材料及许用应力" + boltTemplateIndex + ".docx");

            calResVo.setBoltLugMaterial(bo.getBoltMaterial());
            calResVo.setBoltdResistSTR(DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(boltTensileStr)));
            calResVo.setBoltSubmitSTR(DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(boltYieldStr)));
            calResVo.setBoltSafetyValue(DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(boltSafetyValue)));
            calResVo.setBoltSubResSTR(DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(boltRatio)));
            calResVo.setBoltPermitPullStress(DecimalUtils.roundToString(boltPermitStress));
            calResVo.setSubResSTR(DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(boltRatio)));

            String formula = boltRatio.compareTo(new BigDecimal("0.7")) < 0 ? "[σ] = σs / n" : "[σ] = (0.5×σs + 0.35×σb) / n";
            steps.add(createStep("螺栓许用应力", "螺栓许用拉应力 [σ_bolt]",
                formula,
                DecimalUtils.roundToString(boltPermitStress) + " MPa", 1,
                null, "螺栓屈强比=" + DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(boltRatio))));
        });

        BigDecimal boltPermitStress = boltMid[0] != null ? boltMid[0] : BigDecimal.ZERO;

        // 解析螺栓校核所需的前置参数
        BigDecimal boltF0, axisForce, bendMoment;
        try {
            boltF0 = DecimalUtils.parseBigDecimal(bo.getBoltF0(), "螺栓预紧力");
            axisForce = DecimalUtils.parseBigDecimal(calResVo.getAxisForce(), "轴向力");
            bendMoment = DecimalUtils.parseBigDecimal(calResVo.getBendMoment(), "弯矩");
        } catch (Exception e) {
            log.warn("螺栓校核前置参数解析失败: {}", e.getMessage());
            steps.add(createStep("螺栓校核", "螺栓应力 σ_bolt", "", "计算失败", 0, null,
                "参数解析异常: " + e.getMessage()));
            return;
        }
        calResVo.setBoltF0(bo.getBoltF0());

        // 优先使用 boltItems 列表循环计算
        List<BalanceBeamCalBo.BoltItem> boltItems = bo.getBoltItems();
        if (boltItems != null && !boltItems.isEmpty()) {
            List<BalanceBeamCalResVo.BoltCheckItem> boltCheckList = new ArrayList<>();
            for (int i = 0; i < boltItems.size(); i++) {
                final int idx = i;
                BalanceBeamCalBo.BoltItem item = boltItems.get(i);
                safeStep(steps, "螺栓校核-" + (idx + 1), "螺栓应力 σ_bolt",
                    "σ_bolt = (F0 + 0.3×(F_N/Z + M×Lmax/ΣLi²)) / (π×d²/4)", () -> {
                        BigDecimal Z = DecimalUtils.parseBigDecimal(item.getBoltCount(), "螺栓个数");
                        BigDecimal Li = DecimalUtils.parseBigDecimal(item.getBoltDist(), "螺栓中心到中性轴距离");
                        BigDecimal d = DecimalUtils.parseBigDecimal(item.getBoltDia(), "螺栓直径");

                        BigDecimal squereSum = Z.multiply(Li.pow(2));
                        BigDecimal maxDist = Li;

                        BigDecimal part1 = axisForce.divide(Z, 10, RoundingMode.HALF_UP);
                        BigDecimal part2 = bendMoment.multiply(maxDist).divide(squereSum, 10, RoundingMode.HALF_UP);
                        BigDecimal innerForce = new BigDecimal("0.3").multiply(part1.add(part2));
                        BigDecimal totalForce = boltF0.add(innerForce);

                        double boltArea = Math.PI * Math.pow(d.doubleValue(), 2) / 4;
                        BigDecimal boltStress = totalForce.divide(new BigDecimal(boltArea), 10, RoundingMode.HALF_UP);
                        BigDecimal boltStressRounded = DecimalUtils.roundToBigDecimal(boltStress);

                        boolean boltPassed = boltStress.compareTo(boltPermitStress) <= 0;

                        BalanceBeamCalResVo.BoltCheckItem checkItem = new BalanceBeamCalResVo.BoltCheckItem();
                        checkItem.setIndex(idx + 1);
                        checkItem.setBoltCount(DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(Z)));
                        checkItem.setBoltDist(DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(Li)));
                        checkItem.setBoltDia(DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(d)));
                        checkItem.setSquereSum(DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(squereSum)));
                        checkItem.setBoltStress(DecimalUtils.roundToString(boltStressRounded));
                        checkItem.setBoltZE(boltPassed ? "≤" : ">");
                        checkItem.setBoltZER(boltPassed ? "满足要求" : "不满足要求");
                        boltCheckList.add(checkItem);

                        steps.add(createStep("螺栓校核-" + (idx + 1), "螺栓应力 σ_bolt",
                            "σ_bolt = (F0 + 0.3×(F_N/Z + M×Lmax/ΣLi²)) / (π×d²/4)",
                            DecimalUtils.roundToString(boltStressRounded) + " MPa",
                            boltPassed ? 1 : 0,
                            DecimalUtils.roundToString(boltPermitStress) + " MPa",
                            boltPassed ? "螺栓应力小于许用应力，满足要求" : "警告：螺栓应力超出许用范围！"));
                    });
            }
            calResVo.setBoltChecks(boltCheckList);
        } else {
            // 回退：旧版单值参数
            safeStep(steps, "螺栓校核", "螺栓应力 σ_bolt",
                "σ_bolt = (F0 + 0.3×(F_N/Z + M×Lmax/ΣLi²)) / (π×d²/4)", () -> {
                    BigDecimal numBolt = DecimalUtils.parseBigDecimal(bo.getBoltCount(), "螺栓个数");
                    BigDecimal boltDia = DecimalUtils.parseBigDecimal(bo.getBoltDia(), "螺栓直径");
                    BigDecimal maxDist = DecimalUtils.parseBigDecimal(bo.getMaxDist(), "最大螺栓到中性轴距离");
                    BigDecimal squereSum = DecimalUtils.parseBigDecimal(bo.getSquereSum(), "ΣLi²");

                    BigDecimal part1 = axisForce.divide(numBolt, 10, RoundingMode.HALF_UP);
                    BigDecimal part2 = bendMoment.multiply(maxDist).divide(squereSum, 10, RoundingMode.HALF_UP);
                    BigDecimal innerForce = new BigDecimal("0.3").multiply(part1.add(part2));
                    BigDecimal totalForce = boltF0.add(innerForce);

                    double boltArea = Math.PI * Math.pow(boltDia.doubleValue(), 2) / 4;
                    BigDecimal boltStress = totalForce.divide(new BigDecimal(boltArea), 10, RoundingMode.HALF_UP);
                    BigDecimal boltStressRounded = DecimalUtils.roundToBigDecimal(boltStress);

                    calResVo.setNumBoltALink(bo.getBoltCount());
                    calResVo.setMaxDist(bo.getMaxDist());
                    calResVo.setSquereSum(bo.getSquereSum());
                    calResVo.setBoltDia(bo.getBoltDia());

                    boolean boltPassed = boltStress.compareTo(boltPermitStress) <= 0;
                    calResVo.setBoltStress(DecimalUtils.roundToString(boltStressRounded));
                    calResVo.setBoltZE(boltPassed ? "≤" : ">");
                    calResVo.setBoltZER(boltPassed ? "满足要求" : "不满足要求");

                    steps.add(createStep("螺栓校核", "螺栓应力 σ_bolt",
                        "σ_bolt = (F0 + 0.3×(F_N/Z + M×Lmax/ΣLi²)) / (π×d²/4)",
                        DecimalUtils.roundToString(boltStressRounded) + " MPa",
                        boltPassed ? 1 : 0,
                        DecimalUtils.roundToString(boltPermitStress) + " MPa",
                        boltPassed ? "螺栓应力小于许用应力，满足要求" : "警告：螺栓应力超出许用范围！"));
                });
        }
    }

    // ==================== 模块6: 吊耳校核 ====================

    /**
     * 模块6: 吊耳校核（11种工况，排除无弯矩+箱型/管式4种）
     */
    private void calcLugCheck(BalanceBeamCalBo bo, List<BalanceBeamStepVo> steps, BalanceBeamCalResVo calResVo) {
        // ===== ① 吊耳结构参数.doc =====
        String structTemplate = getLugStructureTemplate();
        log.info("模块6 ① 吊耳结构参数，模板: {}", structTemplate);
        calResVo.setM_dLugR(bo.getLugArcRadius());
        calResVo.setM_dLugT(bo.getLugThickness());
        calResVo.setM_dLugD(bo.getLugHoleDiameter());
        calResVo.setLugWeldHeight(bo.getLugWeldHeight());

        // ===== ② 吊耳材料及许用应力.doc =====
        BigDecimal[] lugMid = new BigDecimal[3]; // [lugPermitStress, lugPermitCutStress, lugBearingLimit]
        safeStep(steps, "吊耳许用应力", "吊耳许用拉应力 [σ_lug]", "", () -> {
            BigDecimal lugYield = DecimalUtils.parseBigDecimal(bo.getLugYieldStrength(), "吊耳屈服强度");
            BigDecimal lugTensile = DecimalUtils.parseBigDecimal(bo.getLugTensileStrength(), "吊耳抗拉强度");
            BigDecimal safetyValue = DecimalUtils.parseBigDecimal(bo.getSafetyFactor(), "安全系数");

            BigDecimal lugRatio = lugYield.divide(lugTensile, 10, RoundingMode.HALF_UP);
            BigDecimal lugPermitStress = calcPermitPullStress(lugYield, lugTensile, safetyValue);
            lugMid[0] = lugPermitStress;
            lugMid[1] = lugPermitStress.multiply(new BigDecimal("0.6"));
            lugMid[2] = lugPermitStress.multiply(new BigDecimal("1.5"));

            int stressTemplateIdx = getLugStressTemplateIndex(lugRatio);
            String stressTemplate = "lug/吊耳材料及许用应力" + stressTemplateIdx + ".docx";
            log.info("模块6 ② 吊耳许用应力，屈强比={}，模板: {}", lugRatio, stressTemplate);

            calResVo.setLugMaterial(bo.getLugMaterial());
            calResVo.setLugSafetyValue(bo.getLugSafetyValue());
            calResVo.setM_dLugIntensity(DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(lugTensile)));
            calResVo.setM_dLugSubmitlimit(DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(lugYield)));
            calResVo.setM_dLugRata(DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(lugRatio)));
            calResVo.setM_dLugPermitStress(DecimalUtils.roundToString(lugPermitStress));
            calResVo.setM_dLugPermitCutStress(DecimalUtils.roundToString(lugMid[1]));
            calResVo.setM_dLugBearingLimit(DecimalUtils.roundToString(lugMid[2]));
            String formula = lugRatio.compareTo(new BigDecimal("0.7")) < 0 ? "[σ] = σs/n" : "[σ] = (0.5σs+0.35σb)/n";
            steps.add(createStep("吊耳许用应力", "吊耳许用拉应力 [σ_lug]",
                formula,
                DecimalUtils.roundToString(lugPermitStress) + " MPa", 1, null,
                "吊耳屈强比=" + DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(lugRatio))));
        });

        BigDecimal lugPermitStress = lugMid[0] != null ? lugMid[0] : BigDecimal.ZERO;
        BigDecimal lugPermitCutStress = lugMid[1] != null ? lugMid[1] : BigDecimal.ZERO;
        BigDecimal lugBearingLimit = lugMid[2] != null ? lugMid[2] : BigDecimal.ZERO;

        // ===== ③ 吊耳截面性质.doc =====
        String sectionTemplate = getLugSectionPropertiesTemplate();
        log.info("模块6 ③ 吊耳截面性质，模板: {}", sectionTemplate);

        BigDecimal[] sectionMid = new BigDecimal[4]; // [T, R, D, cutArea]
        try {
            sectionMid[0] = DecimalUtils.parseBigDecimal(bo.getLugThickness(), "吊耳厚度");
            sectionMid[1] = DecimalUtils.parseBigDecimal(bo.getLugArcRadius(), "吊耳圆弧半径");
            sectionMid[2] = DecimalUtils.parseBigDecimal(bo.getLugHoleDiameter(), "吊耳孔径");
        } catch (Exception e) {
            log.warn("吊耳截面参数解析失败: {}", e.getMessage());
            steps.add(createStep("吊耳截面性质", "吊耳截面性质", "", "计算失败", 0, null,
                "参数解析异常: " + e.getMessage()));
            return;
        }
        BigDecimal T = sectionMid[0], R = sectionMid[1], D = sectionMid[2];

        safeStep(steps, "吊耳截面性质", "剪切面积 A_s", "A_s = T × (R - D/2)", () -> {
            BigDecimal halfD = D.divide(new BigDecimal("2"), 10, RoundingMode.HALF_UP);
            BigDecimal cutArea = T.multiply(R.subtract(halfD));
            sectionMid[3] = DecimalUtils.roundToBigDecimal(cutArea);
            calResVo.setM_dLugCutArea(DecimalUtils.roundToString(sectionMid[3]));
            steps.add(createStep("吊耳截面性质", "剪切面积 A_s",
                "A_s = T × (R - D/2)",
                DecimalUtils.roundToString(sectionMid[3]) + " mm²", 1, null, null));
        });

        BigDecimal cutArea = sectionMid[3];

        safeStep(steps, "吊耳截面性质", "拉伸面积 A_t", "A_t = 2T × (R - D/2)", () -> {
            BigDecimal localCutArea = cutArea != null ? cutArea
                : DecimalUtils.parseBigDecimal(calResVo.getM_dLugCutArea(), "剪切面积");
            BigDecimal pullArea = new BigDecimal("2").multiply(localCutArea);
            BigDecimal pullAreaRounded = DecimalUtils.roundToBigDecimal(pullArea);
            calResVo.setM_dLugPullArea(DecimalUtils.roundToString(pullAreaRounded));
            steps.add(createStep("吊耳截面性质", "拉伸面积 A_t",
                "A_t = 2T × (R - D/2)",
                DecimalUtils.roundToString(pullAreaRounded) + " mm²", 1, null, null));
        });

        safeStep(steps, "吊耳截面性质", "挤压面积 A_b", "A_b = D × T", () -> {
            BigDecimal extruArea = D.multiply(T);
            BigDecimal extruAreaRounded = DecimalUtils.roundToBigDecimal(extruArea);
            calResVo.setM_dLugExtruArea(DecimalUtils.roundToString(extruAreaRounded));
            steps.add(createStep("吊耳截面性质", "挤压面积 A_b",
                "A_b = D × T",
                DecimalUtils.roundToString(extruAreaRounded) + " mm²", 1, null, null));
        });

        // ===== ④ 吊耳危险截面校核(吊装/支撑).doc =====
        String criticalTemplate = getLugCriticalSectionTemplate(bo);
        log.info("模块6 ④ 吊耳危险截面校核，模板: {}", criticalTemplate);

        BigDecimal[] forceMid = new BigDecimal[2]; // [fv, fh]
        safeStep(steps, "吊耳校核", "吊耳载荷力 Fv/Fh", "", () -> {
            BigDecimal fv, fh;
            if ("lift".equals(bo.getLiftingType())) {
                BigDecimal gEquip = DecimalUtils.parseBigDecimal(bo.getGEquip(), "被吊重物质量");
                BigDecimal gDRing = DecimalUtils.parseBigDecimal(bo.getGDRing(), "下吊环质量");
                BigDecimal gBalance = DecimalUtils.parseBigDecimal(bo.getGBalance(), "平衡梁质量");
                fv = gEquip.add(gDRing).add(gBalance).multiply(new BigDecimal("9800"))
                    .divide(new BigDecimal("2"), 10, RoundingMode.HALF_UP);
                fh = DecimalUtils.parseBigDecimal(calResVo.getAxisForce(), "轴向力");
            } else {
                BigDecimal gEquip = DecimalUtils.parseBigDecimal(bo.getGEquip(), "被吊重物质量");
                BigDecimal gBalance = DecimalUtils.parseBigDecimal(bo.getGBalance(), "平衡梁质量");
                BigDecimal upStringAngle = DecimalUtils.parseBigDecimal(bo.getLoadAngle(), "上部钢丝绳角度");
                BigDecimal aidStringAngle = DecimalUtils.parseBigDecimal(bo.getAidStringAngle(), "支撑钢丝绳角度");
                double sinAlpha = Math.sin(Math.toRadians(upStringAngle.doubleValue()));
                double sinBeta = Math.sin(Math.toRadians(aidStringAngle.doubleValue()));
                double cosBeta = Math.cos(Math.toRadians(aidStringAngle.doubleValue()));
                BigDecimal aidLiftForce = gEquip.multiply(new BigDecimal(1 - sinAlpha))
                    .divide(new BigDecimal("2"), 10, RoundingMode.HALF_UP)
                    .add(gBalance.divide(new BigDecimal("2"), 10, RoundingMode.HALF_UP))
                    .multiply(new BigDecimal("9800"));
                fv = aidLiftForce.multiply(new BigDecimal(sinBeta));
                fh = aidLiftForce.multiply(new BigDecimal(cosBeta));
                calResVo.setAidLiftForce(DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(aidLiftForce)));
            }
            forceMid[0] = fv;
            forceMid[1] = fh;
            calResVo.setM_dLugFv(DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(fv)));
            calResVo.setM_dLugFh(DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(fh)));
        });

        BigDecimal fv = forceMid[0] != null ? forceMid[0] : BigDecimal.ZERO;

        // 剪切校核
        safeStep(steps, "吊耳校核", "剪切应力 τ", "τ = Fv / A_s", () -> {
            BigDecimal localCutArea = cutArea != null ? cutArea
                : DecimalUtils.parseBigDecimal(calResVo.getM_dLugCutArea(), "剪切面积");
            BigDecimal cutStress = fv.divide(localCutArea, 10, RoundingMode.HALF_UP);
            BigDecimal cutStressRounded = DecimalUtils.roundToBigDecimal(cutStress);
            boolean cutPassed = cutStress.compareTo(lugPermitCutStress) <= 0;
            calResVo.setM_dLugCutStress(DecimalUtils.roundToString(cutStressRounded));
            calResVo.setLugC(cutPassed ? "≤" : ">");
            calResVo.setLugCR(cutPassed ? "满足要求" : "不满足要求");
            steps.add(createStep("吊耳校核", "剪切应力 τ",
                "τ = Fv / A_s",
                DecimalUtils.roundToString(cutStressRounded) + " MPa",
                cutPassed ? 1 : 0,
                DecimalUtils.roundToString(lugPermitCutStress) + " MPa",
                cutPassed ? "剪切应力小于许用值，满足要求" : "警告：剪切应力超出许用范围！"));
        });

        // 拉伸校核
        safeStep(steps, "吊耳校核", "拉伸应力 σ_t", "σ_t = Fv / A_t", () -> {
            BigDecimal pullArea = DecimalUtils.parseBigDecimal(calResVo.getM_dLugPullArea(), "拉伸面积");
            BigDecimal pullStress = fv.divide(pullArea, 10, RoundingMode.HALF_UP);
            BigDecimal pullStressRounded = DecimalUtils.roundToBigDecimal(pullStress);
            boolean pullPassed = pullStress.compareTo(lugPermitStress) <= 0;
            calResVo.setM_dLugPullStress(DecimalUtils.roundToString(pullStressRounded));
            calResVo.setLugP(pullPassed ? "≤" : ">");
            calResVo.setLugPR(pullPassed ? "满足要求" : "不满足要求");
            steps.add(createStep("吊耳校核", "拉伸应力 σ_t",
                "σ_t = Fv / A_t",
                DecimalUtils.roundToString(pullStressRounded) + " MPa",
                pullPassed ? 1 : 0,
                DecimalUtils.roundToString(lugPermitStress) + " MPa",
                pullPassed ? "拉伸应力小于许用值，满足要求" : "警告：拉伸应力超出许用范围！"));
        });

        // 挤压校核
        safeStep(steps, "吊耳校核", "挤压应力 σ_b", "σ_b = Fv / A_b", () -> {
            BigDecimal extruArea = DecimalUtils.parseBigDecimal(calResVo.getM_dLugExtruArea(), "挤压面积");
            BigDecimal extruStress = fv.divide(extruArea, 10, RoundingMode.HALF_UP);
            BigDecimal extruStressRounded = DecimalUtils.roundToBigDecimal(extruStress);
            boolean extruPassed = extruStress.compareTo(lugBearingLimit) <= 0;
            calResVo.setM_dLugExtrusionStress(DecimalUtils.roundToString(extruStressRounded));
            calResVo.setLugE(extruPassed ? "≤" : ">");
            calResVo.setLugER(extruPassed ? "满足要求" : "不满足要求");
            steps.add(createStep("吊耳校核", "挤压应力 σ_b",
                "σ_b = Fv / A_b",
                DecimalUtils.roundToString(extruStressRounded) + " MPa",
                extruPassed ? 1 : 0,
                DecimalUtils.roundToString(lugBearingLimit) + " MPa",
                extruPassed ? "挤压应力小于许用值，满足要求" : "警告：挤压应力超出许用范围！"));
        });
    }

    /**
     * 调试用：返回每个子模板单独渲染后的 ZIP 包
     */
    @Override
    public byte[] exportSubTemplates(BalanceBeamCalBo bo) throws Exception {
        BalanceBeamCalResVo calResVo = calculateForExport(bo);
        Map<String, Object> data = DecimalUtils.beanToMapByFields(calResVo);
        List<List<String>> modulePaths = collectModuleTemplatePaths(bo, calResVo);
        String[] moduleNames = {"module1-结构参数", "module2-许用应力", "module3-截面性质",
            "module4-危险截面校核", "module5-螺栓校核", "module6-吊耳校核"};

        ByteArrayOutputStream zipBos = new ByteArrayOutputStream();
        try (java.util.zip.ZipOutputStream zos = new java.util.zip.ZipOutputStream(zipBos)) {
            for (int m = 0; m < modulePaths.size(); m++) {
                List<String> paths = modulePaths.get(m);
                if (paths.isEmpty()) continue;
                for (int i = 0; i < paths.size(); i++) {
                    if (m == 4 && i == 1 && calResVo.getBoltChecks() != null && !calResVo.getBoltChecks().isEmpty()) {
                        // 多组螺栓校核：每组单独输出
                        int seq = 1;
                        for (BalanceBeamCalResVo.BoltCheckItem checkItem : calResVo.getBoltChecks()) {
                            Map<String, Object> checkData = buildBoltCheckData(checkItem, calResVo);
                            byte[] bytes = renderTemplate(paths.get(i), checkData);
                            if (bytes != null) {
                                String name = moduleNames[m] + "-check-" + seq + ".docx";
                                java.util.zip.ZipEntry entry = new java.util.zip.ZipEntry(name);
                                zos.putNextEntry(entry);
                                zos.write(bytes);
                                zos.closeEntry();
                                seq++;
                            }
                        }
                    } else {
                        byte[] bytes = renderTemplate(paths.get(i), data);
                        if (bytes != null) {
                            String name = moduleNames[m] + "-" + (i + 1) + ".docx";
                            java.util.zip.ZipEntry entry = new java.util.zip.ZipEntry(name);
                            zos.putNextEntry(entry);
                            zos.write(bytes);
                            zos.closeEntry();
                        }
                    }
                }
            }
        }
        return zipBos.toByteArray();
    }

    // ==================== Word 导出 ====================

    @Override
    public byte[] exportToWord(BalanceBeamCalBo bo) throws Exception {
        BalanceBeamCalResVo calResVo = calculateForExport(bo);
        Map<String, Object> data = DecimalUtils.beanToMapByFields(calResVo);

        List<List<String>> modulePaths = collectModuleTemplatePaths(bo, calResVo);
        String[][] placeholderNames = {
            {"m1"},
            {"m2"},
            {"m3"},
            {"m4"},
            {"m5_stress", "m5_check"},
            {"m6_struct", "m6_stress", "m6_section", "m6_critical"}
        };

        Map<String, Object> masterData = new HashMap<>(data);
        for (int m = 0; m < modulePaths.size(); m++) {
            List<String> paths = modulePaths.get(m);
            String[] pns = placeholderNames[m];
            for (int i = 0; i < pns.length; i++) {
                if (i < paths.size()) {
                    if (m == 4 && i == 1 && calResVo.getBoltChecks() != null && !calResVo.getBoltChecks().isEmpty()) {
                        // 多组螺栓校核：逐组渲染后合并为一份文档
                        List<byte[]> boltDocs = new ArrayList<>();
                        for (BalanceBeamCalResVo.BoltCheckItem checkItem : calResVo.getBoltChecks()) {
                            Map<String, Object> checkData = buildBoltCheckData(checkItem, calResVo);
                            byte[] checkBytes = renderTemplate(paths.get(i), checkData);
                            if (checkBytes != null) {
                                boltDocs.add(checkBytes);
                            }
                        }
                        if (!boltDocs.isEmpty()) {
                            try {
                                byte[] merged = mergeDocx(boltDocs);
                                masterData.put(pns[i], new DocxRenderData(new ByteArrayInputStream(merged)));
                            } catch (Exception e) {
                                log.warn("合并螺栓校核文档失败: {}", e.getMessage());
                            }
                        }
                    } else {
                        byte[] bytes = renderTemplate(paths.get(i), data);
                        if (bytes != null) {
                            masterData.put(pns[i], new DocxRenderData(new ByteArrayInputStream(bytes)));
                        }
                    }
                }
            }
        }

        InputStream masterStream = new ClassPathResource(
            "template/balancebeam/15种平衡梁模板.docx").getInputStream();
        Configure config = buildMasterConfig(masterData);
        XWPFTemplate master = XWPFTemplate.compile(masterStream, config).render(masterData);
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        master.write(bos);
        master.close();
        masterStream.close();
        return bos.toByteArray();
    }

    private List<List<String>> collectModuleTemplatePaths(BalanceBeamCalBo bo, BalanceBeamCalResVo calResVo) {
        List<List<String>> modules = new ArrayList<>();
        modules.add(List.of(getStructuralParamsTemplate(bo)));

        // 屈强比可能因模块2失败而为空，使用默认值 0.7（对应模板索引 3）
        BigDecimal ratio = safeParseFromResVo(calResVo.getSubResSTR(), "屈强比");
        modules.add(List.of("stress/平衡梁材料及许用应力" + getStressTemplateIndex(ratio) + ".docx"));
        modules.add(List.of(getSectionPropertiesTemplate(bo)));
        modules.add(List.of(getCriticalSectionTemplate(bo)));
        if ("1".equals(bo.getIsComb())) {
            BigDecimal boltRatio = safeParseFromResVo(calResVo.getBoltSubResSTR(), "螺栓屈强比");
            modules.add(List.of(
                "bolt/螺栓材料及许用应力" + getStressTemplateIndex(boltRatio) + ".docx",
                "bolt/螺栓校核.docx"));
        } else {
            modules.add(List.of());
        }
        if (shouldCalcLug(bo)) {
            BigDecimal lugRatio = safeParseFromResVo(calResVo.getM_dLugRata(), "吊耳屈强比");
            modules.add(List.of(
                getLugStructureTemplate(),
                "lug/吊耳材料及许用应力" + getLugStressTemplateIndex(lugRatio) + ".docx",
                getLugSectionPropertiesTemplate(),
                getLugCriticalSectionTemplate(bo)));
        } else {
            modules.add(List.of());
        }
        return modules;
    }

    /**
     * 从 calResVo 安全读取值，为 null 时返回默认值 0.7
     * 用于模板导出场景：即使上游模块计算失败，模板路径选取仍不中断
     */
    private BigDecimal safeParseFromResVo(String value, String fieldName) {
        try {
            return DecimalUtils.parseBigDecimal(value, fieldName);
        } catch (Exception e) {
            log.warn("从计算结果读取 '{}' 失败，使用默认值 0.7: {}", fieldName, e.getMessage());
            return new BigDecimal("0.7");
        }
    }

    /** 只为实际有 DocxRenderData 值的占位符注册 DocxRenderPolicy */
    private static Configure buildMasterConfig(Map<String, Object> masterData) {
        ConfigureBuilder builder = Configure.builder();
        for (Map.Entry<String, Object> entry : masterData.entrySet()) {
            if (entry.getValue() instanceof DocxRenderData) {
                builder.bind(entry.getKey(), new DocxRenderPolicy());
            }
        }
        return builder.build();
    }

    private byte[] renderTemplate(String templatePath, Map<String, Object> data) {
        String fullPath = "template/balancebeam/" + templatePath;
        log.info("渲染子模板: {}", fullPath);
        try (InputStream is = new ClassPathResource(fullPath).getInputStream()) {
            XWPFTemplate template = XWPFTemplate.compile(is).render(data);
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            template.write(bos);
            template.close();
            return bos.toByteArray();
        } catch (Exception e) {
            log.warn("渲染子模板失败: {}，原因: {}", fullPath, e.getMessage());
            return null;
        }
    }

    /**
     * 构建单组螺栓校核的模板变量 Map
     */
    private Map<String, Object> buildBoltCheckData(BalanceBeamCalResVo.BoltCheckItem item,
                                                    BalanceBeamCalResVo calResVo) {
        Map<String, Object> data = new HashMap<>();
        // 序号从 4.4 开始递增：4.4, 4.5, 4.6...
        data.put("BoltCheckTitle", "4." + (3 + item.getIndex()) + "  螺栓强度校核");
        data.put("NumBoltALink", item.getBoltCount());
        data.put("MaxDist", item.getBoltDist());
        data.put("SquereSum", item.getSquereSum());
        data.put("BoltDia", item.getBoltDia());
        data.put("BoltStress", item.getBoltStress());
        data.put("BoltZE", item.getBoltZE());
        data.put("BoltZER", item.getBoltZER());
        data.put("AxisForce", calResVo.getAxisForce());
        data.put("BendMoment", calResVo.getBendMoment());
        data.put("BoltF0", calResVo.getBoltF0());
        data.put("BoltPermitPullStress", calResVo.getBoltPermitPullStress());
        return data;
    }

    /**
     * 将多个 docx 字节数组合并为一份文档（在各份之间插入分页符）
     */
    private byte[] mergeDocx(List<byte[]> docs) throws Exception {
        if (docs.isEmpty()) return null;
        if (docs.size() == 1) return docs.get(0);

        org.apache.poi.xwpf.usermodel.XWPFDocument merged =
            new org.apache.poi.xwpf.usermodel.XWPFDocument(new ByteArrayInputStream(docs.get(0)));

        for (int i = 1; i < docs.size(); i++) {
            org.apache.poi.xwpf.usermodel.XWPFDocument next =
                new org.apache.poi.xwpf.usermodel.XWPFDocument(new ByteArrayInputStream(docs.get(i)));

            org.apache.poi.xwpf.usermodel.XWPFParagraph breakPara = merged.createParagraph();
            breakPara.setPageBreak(true);

            for (org.apache.poi.xwpf.usermodel.IBodyElement element : next.getBodyElements()) {
                if (element instanceof org.apache.poi.xwpf.usermodel.XWPFParagraph para) {
                    org.apache.poi.xwpf.usermodel.XWPFParagraph newPara = merged.createParagraph();
                    newPara.getCTP().set(para.getCTP().copy());
                } else if (element instanceof org.apache.poi.xwpf.usermodel.XWPFTable table) {
                    org.apache.poi.xwpf.usermodel.XWPFTable newTable = merged.createTable();
                    newTable.getCTTbl().set(table.getCTTbl().copy());
                }
            }
            next.close();
        }

        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        merged.write(bos);
        merged.close();
        return bos.toByteArray();
    }
}
