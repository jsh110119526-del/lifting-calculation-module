package org.lifting.admin.service.impl;

import lombok.extern.slf4j.Slf4j;
import org.lifting.admin.domain.bo.ShaftLiftingLugBo;
import org.lifting.admin.domain.vo.CalcResultVo;
import org.lifting.admin.domain.vo.CalcStepVo;
import org.lifting.admin.domain.vo.ShaftLiftingLugCalResVo;
import org.lifting.admin.service.IShaftLiftingLugService;
import org.lifting.common.core.utils.DecimalUtils;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/**
 * 轴式吊耳（AXA/AXB/AXC）计算 Service 实现类。
 *
 * 计算公式按三个 Word 模板中的公式分别实现。
 */
@Slf4j
@Service
public class ShaftLiftingLugServiceImpl implements IShaftLiftingLugService {

    private static final int CALC_SCALE = 10;
    private static final RoundingMode ROUNDING_MODE = RoundingMode.HALF_UP;

    private static final BigDecimal ZERO = BigDecimal.ZERO;
    private static final BigDecimal TWO = new BigDecimal("2");
    private static final BigDecimal THREE = new BigDecimal("3");
    private static final BigDecimal FOUR = new BigDecimal("4");
    private static final BigDecimal FIVE = new BigDecimal("5");
    private static final BigDecimal SIX = new BigDecimal("6");
    private static final BigDecimal TWELVE = new BigDecimal("12");
    private static final BigDecimal THIRTY_TWO = new BigDecimal("32");
    private static final BigDecimal SIXTY_FOUR = new BigDecimal("64");

    private static final BigDecimal PI = BigDecimal.valueOf(Math.PI);
    private static final BigDecimal PI_314 = new BigDecimal("3.14");
    private static final BigDecimal GRAVITY = new BigDecimal("9.8");
    private static final BigDecimal KG_PER_TON = new BigDecimal("1000");

    private static final BigDecimal ALLOWABLE_DIVISOR = new BigDecimal("1.6");
    private static final BigDecimal SHEAR_RATIO = new BigDecimal("0.6");
    private static final BigDecimal END_WELD_RATIO = new BigDecimal("0.7");
    private static final BigDecimal END_WELD_DENOMINATOR_FACTOR = new BigDecimal("1.76");
    private static final BigDecimal WELD_EFFECTIVE_THICKNESS_FACTOR = new BigDecimal("0.56");
    private static final BigDecimal DEFAULT_WELD_COEFFICIENT = new BigDecimal("0.7");

    @Override
    public CalcResultVo calculate(ShaftLiftingLugBo bo) {
        CalcResultVo resultVo = new CalcResultVo();
        ShaftLiftingLugCalResVo calResVo = new ShaftLiftingLugCalResVo();

        try {
            performCalculation(bo, resultVo, calResVo);
        } catch (Exception e) {
            log.error("轴式吊耳计算异常，参数：{}", bo, e);
            addErrorStep(resultVo, e.getMessage());
        }

        return resultVo;
    }

    @Override
    public ShaftLiftingLugCalResVo calculateForExport(ShaftLiftingLugBo bo) {
        CalcResultVo resultVo = new CalcResultVo();
        ShaftLiftingLugCalResVo calResVo = new ShaftLiftingLugCalResVo();

        // 导出时参数或公式异常应直接抛出，避免生成内容不完整的计算书。
        performCalculation(bo, resultVo, calResVo);
        return calResVo;
    }

    private void performCalculation(ShaftLiftingLugBo bo,
                                    CalcResultVo resultVo,
                                    ShaftLiftingLugCalResVo vo) {

        log.info("轴式吊耳计算，参数：{}", bo);

        List<CalcStepVo> steps = resultVo.getSteps();
        if (steps == null) {
            steps = new ArrayList<>();
            resultVo.setSteps(steps);
        }

        String type = normalizeType(bo.getData1());
        bo.setData1(type);

        // ==========================================
        // 1. 输入参数
        // ==========================================
        BigDecimal yieldStrength = parsePositive(bo.getData4(), "材料屈服强度");
        BigDecimal designLoad = parsePositive(bo.getData5(), "单个吊耳设计载荷");
        BigDecimal dynamicFactor = parsePositive(bo.getData6(), "动载荷系数");
        BigDecimal unbalanceFactor = parsePositive(bo.getData7(), "不平衡系数");
        BigDecimal slingAngle = parseNonNegative(bo.getData8(), "吊索张角");

        BigDecimal t = null;
        if ("AXC".equals(type)) {
            t = parsePositive(bo.getTab1(), "AXC筋板间距 T");
        }

        BigDecimal d0 = parsePositive(bo.getTab2(), "管轴外径 D0");
        BigDecimal d1 = parsePositive(bo.getTab3(), "垫板外径 D1");
        parsePositive(bo.getTab4(), "挡板外径 D2");
        parsePositive(bo.getTab5(), "吊耳长度 L");
        BigDecimal s = parsePositive(bo.getTab6(), "管轴厚度 S");
        parsePositive(bo.getTab7(), "挡板厚度 S0");
        BigDecimal s1 = parsePositive(bo.getTab8(), "垫板厚度 S1");
        BigDecimal l0 = parsePositive(bo.getTab9(), "受力中心距离 L0");

        BigDecimal phi = isBlank(bo.getPhi())
            ? DEFAULT_WELD_COEFFICIENT
            : parsePositive(bo.getPhi(), "角焊缝系数 φn");

        validateGeometry(type, d0, s, t);
        if (slingAngle.compareTo(new BigDecimal("15")) >= 0) {
            throw new IllegalArgumentException("吊索张角必须小于 15°");
        }

        // ==========================================
        // 2. 吊耳计算载荷
        // Qd = Kd × Ku × P × 1000 × 9.8
        // ==========================================
        BigDecimal qd = dynamicFactor
            .multiply(unbalanceFactor)
            .multiply(designLoad)
            .multiply(KG_PER_TON)
            .multiply(GRAVITY);

        BigDecimal fv = qd;
        BigDecimal angleRad = BigDecimal.valueOf(
            Math.toRadians(slingAngle.doubleValue())
        );
        BigDecimal fh = fv.multiply(
            BigDecimal.valueOf(Math.tan(angleRad.doubleValue()))
        );

        setVo(vo::setQd, qd);
        setVo(vo::setFv, fv);
        setVo(vo::setFh, fh);

        // ==========================================
        // 3. 吊耳本体强度
        // ==========================================
        BigDecimal d = d0.subtract(TWO.multiply(s));
        BigDecimal h = null;
        BigDecimal area;
        BigDecimal inertia;

        BigDecimal hollowCircleInertia = divide(PI, SIXTY_FOUR)
            .multiply(d0.pow(4).subtract(d.pow(4)));

        switch (type) {
            case "AXA" -> {
                // A = π(D0 - S)S
                area = PI.multiply(d0.subtract(s)).multiply(s);

                // J = π/64 × [D0^4 - (D0 - 2S)^4]
                inertia = hollowCircleInertia;
            }
            case "AXB" -> {
                // H = D0 - 2S
                h = d;

                // A = D0S(π + 2) - S²(π + 5)
                area = d0.multiply(s).multiply(PI.add(TWO))
                    .subtract(s.pow(2).multiply(PI.add(FIVE)));

                // J = π/64(D0^4-D^4) + SH^3/12 + HS^3/12 - S^4/12
                inertia = hollowCircleInertia
                    .add(divide(s.multiply(h.pow(3)), TWELVE))
                    .add(divide(h.multiply(s.pow(3)), TWELVE))
                    .subtract(divide(s.pow(4), TWELVE));
            }
            case "AXC" -> {
                // H = sqrt[(D0 - 2S)^2 - T^2]
                h = sqrt(d.pow(2).subtract(t.pow(2)));

                // A = πS(D0-S) - 4S² + 4SH
                area = PI.multiply(s).multiply(d0.subtract(s))
                    .subtract(FOUR.multiply(s.pow(2)))
                    .add(FOUR.multiply(s).multiply(h));

                // J = π/64(D0^4-D^4) + SH^3/6 + HS^3/6
                //     + T²HS/12 - T²S² - S^4/3
                inertia = hollowCircleInertia
                    .add(divide(s.multiply(h.pow(3)), SIX))
                    .add(divide(h.multiply(s.pow(3)), SIX))
                    .add(divide(t.pow(2).multiply(h).multiply(s), TWELVE))
                    .subtract(t.pow(2).multiply(s.pow(2)))
                    .subtract(divide(s.pow(4), THREE));
            }
            default -> throw new IllegalArgumentException("不支持的吊耳型式：" + type);
        }

        ensurePositive(area, "吊耳横截面积 A");
        ensurePositive(inertia, "吊耳惯性矩 J");

        BigDecimal sigmaH = divide(fh, area);
        BigDecimal tau = divide(fv, area);
        BigDecimal sectionModulus = divide(TWO.multiply(inertia), d0);
        BigDecimal moment = fv.multiply(l0);
        BigDecimal sigmaB = divide(moment, sectionModulus);

        BigDecimal combinedNormal = sigmaH.add(sigmaB);
        BigDecimal combinedEquivalent = sqrt(
            combinedNormal.pow(2).add(tau.pow(2))
        );

        BigDecimal allowableSigma = divide(yieldStrength, ALLOWABLE_DIVISOR);
        BigDecimal allowableTau = allowableSigma.multiply(SHEAR_RATIO);

        boolean qdCheck1 = combinedNormal.compareTo(allowableSigma) <= 0;
        boolean qdCheck2 = combinedEquivalent.compareTo(allowableSigma) <= 0;
        boolean qdCheck3 = tau.compareTo(allowableTau) <= 0;

        setVo(vo::setD, d);
        vo.setH(h == null ? "" : format(h));
        setVo(vo::setA, area);
        setVo(vo::setSigmah, sigmaH);
        setVo(vo::setTau, tau);
        setVo(vo::setJ, inertia);
        setVo(vo::setW, sectionModulus);
        setVo(vo::setM, moment);
        setVo(vo::setSigmab, sigmaB);
        setVo(vo::setQDZH1, combinedNormal);
        setVo(vo::setQDZH2, combinedEquivalent);
        setVo(vo::setSigmaX, allowableSigma);
        setVo(vo::setTauX, allowableTau);

        vo.setQDJH1(qdCheck1);
        vo.setQDJH2(qdCheck2);
        vo.setQDJH3(qdCheck3);

        addCheckStep(
            steps,
            "1. 吊耳强度校核",
            "组合正应力 σh+σb",
            "σh + σb ≤ [σ]",
            combinedNormal,
            allowableSigma,
            "MPa",
            "吊耳组合正应力满足要求",
            "危险：吊耳组合正应力不满足要求"
        );

        addCheckStep(
            steps,
            "1. 吊耳强度校核",
            "组合应力",
            "√[(σh+σb)²+τ²] ≤ [σ]",
            combinedEquivalent,
            allowableSigma,
            "MPa",
            "吊耳组合应力满足要求",
            "危险：吊耳组合应力不满足要求"
        );

        addCheckStep(
            steps,
            "1. 吊耳强度校核",
            "吊耳剪切应力 τ",
            "τ = Fv/A ≤ [τ]",
            tau,
            allowableTau,
            "MPa",
            "吊耳剪切应力满足要求",
            "危险：吊耳剪切应力不满足要求"
        );

        // ==========================================
        // 4. 耳轴与端板连接角焊缝
        // τh = Fh / (1.76 S D0)
        // ==========================================
        BigDecimal tauH = divide(
            fh,
            END_WELD_DENOMINATOR_FACTOR.multiply(s).multiply(d0)
        );
        BigDecimal tauX07 = allowableTau.multiply(END_WELD_RATIO);
        boolean weldCheck0 = tauH.compareTo(tauX07) <= 0;

        setVo(vo::setTauh, tauH);
        setVo(vo::setTauX07, tauX07);
        vo.setHFJH0(weldCheck0);

        addCheckStep(
            steps,
            "2. 耳轴与端板连接角焊缝强度校核",
            "连接角焊缝剪应力 τh",
            "τh = Fh/(1.76SD0) ≤ 0.7[τ]",
            tauH,
            tauX07,
            "MPa",
            "耳轴与端板连接角焊缝满足要求",
            "危险：耳轴与端板连接角焊缝不满足要求"
        );

        // ==========================================
        // 5. 垫板与筒节连接角焊缝
        // h = 0.56S1
        // ==========================================
        BigDecimal weldThickness = WELD_EFFECTIVE_THICKNESS_FACTOR.multiply(s1);
        BigDecimal commonWeldDenominator = PI_314
            .multiply(weldThickness)
            .multiply(d1)
            .multiply(phi);

        BigDecimal tauV = divide(fv, commonWeldDenominator);
        BigDecimal sigmaPh = divide(fh, commonWeldDenominator);

        BigDecimal outerWeldDiameter = d1.add(TWO.multiply(weldThickness));
        BigDecimal bendingDenominator = PI
            .multiply(outerWeldDiameter.pow(4).subtract(d1.pow(4)))
            .multiply(phi);

        BigDecimal sigmaPb = divide(
            THIRTY_TWO.multiply(d1).multiply(fv).multiply(l0),
            bendingDenominator
        );

        BigDecimal weldCombinedNormal = sigmaPh.add(sigmaPb);
        BigDecimal weldCombinedEquivalent = sqrt(
            weldCombinedNormal.pow(2).add(tauV.pow(2))
        );

        boolean weldCheck1 = tauV.compareTo(allowableTau) <= 0;
        boolean weldCheck2 = sigmaPh.compareTo(allowableSigma) <= 0;
        boolean weldCheck3 = weldCombinedNormal.compareTo(allowableSigma) <= 0;
        boolean weldCheck4 = weldCombinedEquivalent.compareTo(allowableSigma) <= 0;

        setVo(vo::setTauv, tauV);
        setVo(vo::setSigmaph, sigmaPh);
        setVo(vo::setSigmapb, sigmaPb);
        setVo(vo::setHFZH1, weldCombinedNormal);
        setVo(vo::setHFZH2, weldCombinedEquivalent);
        setVo(vo::setHWidth, weldThickness);
        setVo(vo::setPhi, phi);

        vo.setHFJH1(weldCheck1);
        vo.setHFJH2(weldCheck2);
        vo.setHFJH3(weldCheck3);
        vo.setHFJH4(weldCheck4);

        addCheckStep(
            steps,
            "3. 垫板与筒节连接角焊缝强度校核",
            "焊缝剪应力 τv",
            "τv = Fv/(3.14hD1φn) ≤ [τ]",
            tauV,
            allowableTau,
            "MPa",
            "垫板焊缝剪应力满足要求",
            "危险：垫板焊缝剪应力不满足要求"
        );

        addCheckStep(
            steps,
            "3. 垫板与筒节连接角焊缝强度校核",
            "横向载荷引起的拉应力 σph",
            "σph = Fh/(3.14hD1φn) ≤ [σ]",
            sigmaPh,
            allowableSigma,
            "MPa",
            "垫板焊缝拉应力满足要求",
            "危险：垫板焊缝拉应力不满足要求"
        );

        addCheckStep(
            steps,
            "3. 垫板与筒节连接角焊缝强度校核",
            "组合正应力 σph+σpb",
            "σph + σpb ≤ [σ]",
            weldCombinedNormal,
            allowableSigma,
            "MPa",
            "垫板焊缝组合正应力满足要求",
            "危险：垫板焊缝组合正应力不满足要求"
        );

        addCheckStep(
            steps,
            "3. 垫板与筒节连接角焊缝强度校核",
            "组合应力",
            "√[(σph+σpb)²+τv²] ≤ [σ]",
            weldCombinedEquivalent,
            allowableSigma,
            "MPa",
            "垫板焊缝组合应力满足要求",
            "危险：垫板焊缝组合应力不满足要求"
        );

        // ==========================================
        // 6. 结论
        // ==========================================
        boolean result1 = qdCheck1 && qdCheck2 && qdCheck3;
        boolean result2 = weldCheck0;
        boolean result3 = weldCheck1 && weldCheck2 && weldCheck3 && weldCheck4;
        boolean result4 = result1 && result2 && result3;

        vo.setResult1(result1);
        vo.setResult2(result2);
        vo.setResult3(result3);
        vo.setResult4(result4);

        resultVo.setPassed(result4 ? 1 : 0);
    }

    private String normalizeType(String type) {
        if (isBlank(type)) {
            throw new IllegalArgumentException("吊耳型式不能为空");
        }

        String normalized = type.trim().toUpperCase(Locale.ROOT);
        if (!"AXA".equals(normalized)
            && !"AXB".equals(normalized)
            && !"AXC".equals(normalized)) {
            throw new IllegalArgumentException("吊耳型式仅支持 AXA、AXB、AXC");
        }
        return normalized;
    }

    private void validateGeometry(String type,
                                  BigDecimal d0,
                                  BigDecimal s,
                                  BigDecimal t) {

        BigDecimal innerDiameter = d0.subtract(TWO.multiply(s));
        if (innerDiameter.compareTo(ZERO) <= 0) {
            throw new IllegalArgumentException("管轴外径 D0 必须大于 2S");
        }

        if ("AXC".equals(type)) {
            BigDecimal radicand = innerDiameter.pow(2).subtract(t.pow(2));
            if (radicand.compareTo(ZERO) <= 0) {
                throw new IllegalArgumentException(
                    "AXC 型必须满足 (D0-2S)² > T²"
                );
            }
        }
    }

    private void addCheckStep(List<CalcStepVo> steps,
                              String stepName,
                              String itemName,
                              String formula,
                              BigDecimal result,
                              BigDecimal allowable,
                              String unit,
                              String passedRemark,
                              String failedRemark) {

        boolean passed = result.compareTo(allowable) <= 0;

        CalcStepVo step = new CalcStepVo();
        step.setStepName(stepName);
        step.setItemName(itemName);
        step.setFormula(formula);
        step.setResult(format(result) + " " + unit);
        step.setAllowableValue("≤ " + format(allowable) + " " + unit);
        step.setPassed(passed ? 1 : 0);
        step.setRemark(passed ? passedRemark : failedRemark);
        steps.add(step);
    }

    private void addErrorStep(CalcResultVo resultVo, String message) {
        List<CalcStepVo> steps = resultVo.getSteps();
        if (steps == null) {
            steps = new ArrayList<>();
            resultVo.setSteps(steps);
        }

        CalcStepVo errorStep = new CalcStepVo();
        errorStep.setStepName("轴式吊耳计算");
        errorStep.setItemName("输入参数与强度校核");
        errorStep.setFormula("AXA/AXB/AXC 吊耳及连接焊缝强度校核");
        errorStep.setResult("计算未通过：" + message);
        errorStep.setPassed(0);
        errorStep.setRemark("请检查吊耳型式、几何尺寸、载荷、材料强度及单位");
        steps.add(errorStep);
        resultVo.setPassed(0);
    }

    private BigDecimal parsePositive(String value, String fieldName) {
        BigDecimal parsed = DecimalUtils.parseBigDecimal(value, fieldName);
        if (parsed.compareTo(ZERO) <= 0) {
            throw new IllegalArgumentException("参数 [" + fieldName + "] 必须大于 0");
        }
        return parsed;
    }

    private BigDecimal parseNonNegative(String value, String fieldName) {
        BigDecimal parsed = DecimalUtils.parseBigDecimal(value, fieldName);
        if (parsed.compareTo(ZERO) < 0) {
            throw new IllegalArgumentException("参数 [" + fieldName + "] 不能小于 0");
        }
        return parsed;
    }

    private void ensurePositive(BigDecimal value, String fieldName) {
        if (value == null || value.compareTo(ZERO) <= 0) {
            throw new ArithmeticException(fieldName + " 必须大于 0");
        }
    }

    private BigDecimal divide(BigDecimal dividend, BigDecimal divisor) {
        if (divisor == null || divisor.compareTo(ZERO) == 0) {
            throw new ArithmeticException("计算分母不能为 0");
        }
        return dividend.divide(divisor, CALC_SCALE, ROUNDING_MODE);
    }

    private BigDecimal sqrt(BigDecimal value) {
        if (value == null || value.compareTo(ZERO) < 0) {
            throw new ArithmeticException("根号内数值不能小于 0");
        }
        return BigDecimal.valueOf(Math.sqrt(value.doubleValue()));
    }

    private void setVo(Consumer<String> setter, BigDecimal value) {
        setter.accept(format(value));
    }

    private String format(BigDecimal value) {
        if (value == null) {
            return "";
        }
        return DecimalUtils.roundToString(
            value.setScale(4, ROUNDING_MODE)
        );
    }

    private boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }
}
