package org.lifting.admin.service.impl;

import lombok.extern.slf4j.Slf4j;
import org.lifting.admin.domain.bo.TempSteelFrameBo;
import org.lifting.admin.domain.vo.CalcResultVo;
import org.lifting.admin.domain.vo.CalcStepVo;
import org.lifting.admin.domain.vo.TempSteelFrameCalResVo;
import org.lifting.admin.service.ITempSteelFrameService;
import org.lifting.common.core.utils.DecimalUtils;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

/**
 * 临时钢架计算 Service 实现类。
 *
 * <p>计算依据：</p>
 * <ul>
 *     <li>GB 50017-2017《钢结构设计标准》</li>
 *     <li>GB 50009-2012《建筑结构荷载规范》</li>
 * </ul>
 */
@Slf4j
@Service
public class TempSteelFrameServiceImpl implements ITempSteelFrameService {

    private static final int CALC_SCALE = 10;
    private static final RoundingMode ROUNDING_MODE = RoundingMode.HALF_UP;

    private static final BigDecimal TWO = new BigDecimal("2");
    private static final BigDecimal EIGHT = new BigDecimal("8");
    private static final BigDecimal TWELVE = new BigDecimal("12");
    private static final BigDecimal TWO_HUNDRED_FIFTY = new BigDecimal("250");
    private static final BigDecimal THOUSAND = new BigDecimal("1000");
    private static final BigDecimal MILLION = new BigDecimal("1000000");

    /**
     * 计算书说明：起重吊装设备结构要求在弹性范围内工作，γx 取 1.0。
     */
    private static final BigDecimal GAMMA_X = BigDecimal.ONE;
    /**
     * 计算书给定的稳定验算系数。
     * 这些值当前为固定取值；后续若需要按规范自动取值，应改为根据构件约束、长细比等条件查询。
     */
    private static final BigDecimal BETA_MX = BigDecimal.ONE;
    private static final BigDecimal BETA_TX = BigDecimal.ONE;
    private static final BigDecimal ETA = new BigDecimal("0.7");
    private static final BigDecimal PHI_BY = BigDecimal.ONE;

    /** 已确认的立柱强轴、弱轴稳定系数。 */
    private static final BigDecimal PHI_X = new BigDecimal("0.85");
    private static final BigDecimal PHI_Y = new BigDecimal("0.80");



    private static final BigDecimal RESISTANCE_FACTOR = new BigDecimal("1.1");

    @Override
    public CalcResultVo calculate(TempSteelFrameBo bo) {
        CalcResultVo resultVo = new CalcResultVo();
        TempSteelFrameCalResVo calResVo = new TempSteelFrameCalResVo();
        performCalculation(bo, resultVo, calResVo);
        return resultVo;
    }

    @Override
    public TempSteelFrameCalResVo calculateForExport(TempSteelFrameBo bo) {
        CalcResultVo resultVo = new CalcResultVo();
        TempSteelFrameCalResVo calResVo = new TempSteelFrameCalResVo();
        performCalculation(bo, resultVo, calResVo);
        return calResVo;
    }

    /**
     * 临时钢架核心计算。
     * 内部统一采用 N、mm、N/mm、N·mm，写入计算书时再转换为其标注单位
     */
    private void performCalculation(TempSteelFrameBo bo,
                                    CalcResultVo resultVo,
                                    TempSteelFrameCalResVo calResVo) {
        log.info("临时钢架计算，参数：{}", bo);
        List<CalcStepVo> steps = new ArrayList<>();
        resultVo.setSteps(steps);

        try {
            // =============================================================
            // 1. 输入参数
            // =============================================================
            BigDecimal spanL = parsePositive(bo.getSpanL(), "支架跨度 L");
            BigDecimal heightH = parsePositive(bo.getHeightH(), "立柱高度 H");
            BigDecimal spacingB = parsePositive(bo.getSpacingB(), "纵向柱距 B");

            BigDecimal designStrengthF = parsePositive(bo.getDesignStrengthF(), "抗弯/压设计强度 f");
            BigDecimal shearStrengthFv = parsePositive(bo.getShearStrengthFv(), "抗剪设计强度 fv");
            BigDecimal elasticModulusE = parsePositive(bo.getElasticModulusE(), "弹性模量 E");

            BigDecimal beamWx = parsePositive(bo.getBeamWx(), "横梁截面模量 Wx");
            BigDecimal beamIx = parsePositive(bo.getBeamIx(), "横梁惯性矩 Ix");
            // 前端暂未传入横梁 b、h、tf、tw，暂按固定截面计算

            BigDecimal beamWidth = parsePositive(bo.getBeamWidth(), "横梁翼缘宽 B");
            BigDecimal beamHeight = parsePositive(bo.getBeamHeight(), "横梁总高 H");
            BigDecimal beamFlangeThickness = parsePositive(bo.getBeamFlangeThickness(), "横梁翼缘厚 tf");
            BigDecimal beamWebThickness = parsePositive(bo.getBeamWebThickness(), "横梁腹板厚 tw");
            validateBeamSection(beamHeight, beamFlangeThickness);

            BigDecimal columnArea = parsePositive(bo.getColumnA(), "立柱截面积 A");
            BigDecimal columnRadiusY = parsePositive(bo.getColumnIy(), "立柱弱轴回转半径 iy");
            BigDecimal columnW1x = parsePositive(bo.getColumnW1x(), "立柱强轴截面模量 W1x");
            BigDecimal columnIx = parsePositive(bo.getColumnI1x(), "立柱强轴惯性矩 I1x");

            BigDecimal deadLoadGk = parseNonNegative(bo.getDeadLoadGk(), "永久荷载标准值 Gk");
            BigDecimal liveLoadQk = parseNonNegative(bo.getLiveLoadQk(), "施工活荷载标准值 Qk");
            BigDecimal gammaG = parsePositive(bo.getGammaG(), "永久荷载分项系数 γG");
            BigDecimal gammaQ = parsePositive(bo.getGammaQ(), "可变荷载分项系数 γQ");

            // =============================================================
            // 2. 荷载与横梁内力
            // =============================================================
            // B(mm) -> B(m)；1 kN/m = 1 N/mm，因此线荷载数值可直接用于后续 N、mm 制计算。
            BigDecimal spacingBMeter = divide(spacingB, THOUSAND);

            // 设计线荷载：q = (γG × Gk + γQ × Qk) × B，单位 kN/m（数值等于 N/mm）。
            BigDecimal linearDesignLoadQ = gammaG.multiply(deadLoadGk)
                .add(gammaQ.multiply(liveLoadQk))
                .multiply(spacingBMeter);

            // 标准线荷载：qk = (Gk + Qk) × B，用于正常使用极限状态下的挠度验算。
            BigDecimal linearStandardLoadQk = deadLoadGk.add(liveLoadQk)
                .multiply(spacingBMeter);

            // 简支梁承受均布荷载时的最大弯矩：Mmax = q × L² / 8，单位 N·mm。
            BigDecimal beamMaxMomentNmm = divide(
                linearDesignLoadQ.multiply(spanL.pow(2)), EIGHT);

            // 简支梁承受均布荷载时的最大剪力（支座反力）：Vmax = q × L / 2，单位 N。
            BigDecimal beamMaxShearN = divide(
                linearDesignLoadQ.multiply(spanL), TWO);

            setVo(calResVo::setLinearDesignLoadQ, linearDesignLoadQ);
            setVo(calResVo::setLinearStandardLoadQk, linearStandardLoadQk);

            // 工字形截面中性轴以上半截面的面积矩 Sx，单位 mm³，用于横梁抗剪验算。
            BigDecimal beamSx = calculateHalfSectionFirstMoment(
                beamHeight, beamWidth, beamWebThickness, beamFlangeThickness);
            setVo(calResVo::setBeamSx, beamSx);

            // 计算书标注为 kN·m 和 kN；内部计算仍保留 N·mm 和 N。
            setVo(calResVo::setBeamMaxMomentM, divide(beamMaxMomentNmm, MILLION));
            setVo(calResVo::setBeamMaxShearV, divide(beamMaxShearN, THOUSAND));

            // =============================================================
            // 3. 横梁抗弯、抗剪、挠度验算
            // =============================================================
            // 横梁最大弯曲应力：σ = Mmax / (γx × Wx)，单位 N/mm² = MPa。
            BigDecimal beamBendingStress = divide(
                beamMaxMomentNmm, GAMMA_X.multiply(beamWx));
            setVo(calResVo::setBeamBendingStress, beamBendingStress);
            addCheckStep(steps,
                "1. 横梁抗弯强度验算",
                "最大弯曲应力 σ",
                "σ = Mmax/(γx·Wnx) ≤ f",
                beamBendingStress,
                designStrengthF,
                "MPa",
                "横梁抗弯强度满足要求",
                "危险：横梁抗弯强度不足");

            // 横梁最大剪应力：τ = Vmax × Sx / (Ix × tw)，单位 N/mm² = MPa。
            BigDecimal beamShearStress = divide(
                beamMaxShearN.multiply(beamSx),
                beamIx.multiply(beamWebThickness));
            setVo(calResVo::setBeamShearStress, beamShearStress);
            addCheckStep(steps,
                "2. 横梁抗剪强度验算",
                "最大剪应力 τ",
                "τ = Vmax·Sx/(Ix·tw) ≤ fv",
                beamShearStress,
                shearStrengthFv,
                "MPa",
                "横梁抗剪强度满足要求",
                "危险：横梁抗剪强度不足");

            // 简支梁均布标准荷载下的最大挠度：f = 5 × qk × L⁴ / (384 × E × Ix)，单位 mm。
            BigDecimal beamDeflection = divide(
                new BigDecimal("5").multiply(linearStandardLoadQk).multiply(spanL.pow(4)),
                new BigDecimal("384").multiply(elasticModulusE).multiply(beamIx));

            // 允许挠度：[f] = L / 250，单位 mm。
            BigDecimal allowableDeflection = divide(spanL, TWO_HUNDRED_FIFTY);
            setVo(calResVo::setBeamDeflection, beamDeflection);
            setVo(calResVo::setAllowableDeflection, allowableDeflection);
            addCheckStep(steps,
                "3. 横梁挠度验算",
                "最大挠度 f",
                "f = 5·qk·L⁴/(384·E·I) ≤ L/250",
                beamDeflection,
                allowableDeflection,
                "mm",
                "横梁挠度满足要求",
                "危险：横梁挠度超限");

            // =============================================================
            // 4. 立柱线刚度与柱顶弯矩
            // =============================================================
            // 立柱线刚度：ic = E × Ic / H，单位 N。
            BigDecimal columnLinearStiffness = divide(
                elasticModulusE.multiply(columnIx), heightH);

            // 横梁线刚度：ib = E × Ib / L，单位 N。
            BigDecimal beamLinearStiffness = divide(
                elasticModulusE.multiply(beamIx), spanL);

            // 刚度分配系数：ic / (ic + ib)。
            BigDecimal stiffnessRatio = divide(
                columnLinearStiffness,
                columnLinearStiffness.add(beamLinearStiffness));

            // 柱顶弯矩：Mc = q × L² / 12 × ic / (ic + ib)，单位 N·mm。
            BigDecimal columnTopMomentMc = divide(
                linearDesignLoadQ.multiply(spanL.pow(2)), TWELVE)
                .multiply(stiffnessRatio);

            setVo(calResVo::setColumnLinearStiffness, columnLinearStiffness);
            setVo(calResVo::setBeamLinearStiffness, beamLinearStiffness);
            setVo(calResVo::setColumnTopMomentMc, columnTopMomentMc);
            setVo(calResVo::setColumnAxialForceN, beamMaxShearN);

            // =============================================================
            // 5. 立柱压弯构件稳定验算
            // =============================================================
            // 立柱稳定验算限值采用前端按钢材牌号/厚度回填、且允许修改的抗弯/压设计强度 f。
            setVo(calResVo::setLimitDesignStress, designStrengthF);

            // 强轴回转半径：ix = √(I1x / A)，单位 mm。
            BigDecimal columnRadiusX = sqrt(divide(columnIx, columnArea));

            // 长细比：λx = H / ix，λy = H / iy，无量纲。
            BigDecimal lambdaX = divide(heightH, columnRadiusX);
            BigDecimal lambdaY = divide(heightH, columnRadiusY);
            log.debug("临时钢架立柱长细比：lambdaX={}, lambdaY={}", lambdaX, lambdaY);

            // π²，用于立柱稳定参数 N'Ex 的计算。
            BigDecimal piSquared = BigDecimal.valueOf(Math.PI).pow(2);

            // 压弯构件平面内稳定参数：N'Ex = π² × E × A / (1.1 × λx²)，单位 N。
            BigDecimal nExPrime = divide(
                piSquared.multiply(elasticModulusE).multiply(columnArea),
                RESISTANCE_FACTOR.multiply(lambdaX.pow(2)));

            // 强轴稳定第一项（轴压应力）：N / (φx × A)。
            BigDecimal strongAxisTerm1 = divide(
                beamMaxShearN, PHI_X.multiply(columnArea));

            // 二阶效应修正系数：1 - 0.8 × N / N'Ex；必须大于 0。
            BigDecimal nExCorrection = BigDecimal.ONE.subtract(
                new BigDecimal("0.8").multiply(divide(beamMaxShearN, nExPrime)));
            if (nExCorrection.compareTo(BigDecimal.ZERO) <= 0) {
                throw new IllegalArgumentException("立柱轴向压力已达到或超过欧拉临界力修正限值");
            }
            // 强轴稳定第二项（弯矩应力）：βmx × Mc / [γx × W1x × (1 - 0.8N/N'Ex)]。
            BigDecimal strongAxisTerm2 = divide(
                BETA_MX.multiply(columnTopMomentMc),
                GAMMA_X.multiply(columnW1x).multiply(nExCorrection));

            // 立柱平面内（强轴）综合压应力：σx = 第一项 + 第二项。
            BigDecimal columnStrongAxisStress = strongAxisTerm1.add(strongAxisTerm2);
            setVo(calResVo::setColumnStrongAxisStress, columnStrongAxisStress);
            addCheckStep(steps,
                "4. 立柱平面内稳定验算（绕强轴）",
                "强轴综合压应力 σx",
                "N/(φx·A)+βmx·Mc/[γx·W1x·(1-0.8N/N'Ex)] ≤ f",
                columnStrongAxisStress,
                designStrengthF,
                "MPa",
                "立柱平面内稳定满足要求",
                "危险：立柱平面内稳定不足");

            // 弱轴稳定第一项（轴压应力）：N / (φy × A)。
            BigDecimal weakAxisTerm1 = divide(
                beamMaxShearN, PHI_Y.multiply(columnArea));

            // 弱轴稳定第二项（弯矩应力）：η × βtx × Mc / (φby × W1x)。
            BigDecimal weakAxisTerm2 = divide(
                ETA.multiply(BETA_TX).multiply(columnTopMomentMc),
                PHI_BY.multiply(columnW1x));

            // 立柱平面外（弱轴）综合压应力：σy = 第一项 + 第二项。
            BigDecimal columnWeakAxisStress = weakAxisTerm1.add(weakAxisTerm2);
            setVo(calResVo::setColumnWeakAxisStress, columnWeakAxisStress);
            addCheckStep(steps,
                "5. 立柱平面外稳定验算（绕弱轴）",
                "弱轴综合压应力 σy",
                "N/(φy·A)+η·βtx·Mc/(φby·W1x) ≤ f",
                columnWeakAxisStress,
                designStrengthF,
                "MPa",
                "立柱平面外稳定满足要求",
                "危险：立柱平面外稳定不足");

            resultVo.setPassed(steps.stream().allMatch(step -> Integer.valueOf(1).equals(step.getPassed())) ? 1 : 0);
        } catch (Exception e) {
            log.error("临时钢架计算异常", e);
            CalcStepVo errorStep = new CalcStepVo();
            errorStep.setStepName("临时钢架计算");
            errorStep.setItemName("输入参数与结构验算");
            errorStep.setFormula("横梁强度/挠度及立柱稳定验算");
            errorStep.setResult("计算未通过：" + e.getMessage());
            errorStep.setPassed(0);
            errorStep.setRemark("请检查输入参数、截面参数和单位");
            steps.add(errorStep);
            resultVo.setPassed(0);
        }
    }

    /**
     * 根据工字形横梁截面尺寸，计算中性轴以上半截面对中性轴的面积矩 Sx。
     * 当前调用处的 b、h、tf、tw 为固定常量；单位为 mm，结果单位为 mm³。
     */
    private BigDecimal calculateHalfSectionFirstMoment(BigDecimal height,
                                                       BigDecimal width,
                                                       BigDecimal webThickness,
                                                       BigDecimal flangeThickness) {
        // 中性轴至截面顶面的距离：h / 2。
        BigDecimal halfHeight = divide(height, TWO);

        // 上翼缘面积矩：b × tf × (h / 2 - tf / 2)。
        BigDecimal flangeFirstMoment = width.multiply(flangeThickness)
            .multiply(halfHeight.subtract(divide(flangeThickness, TWO)));

        // 中性轴以上腹板高度：h / 2 - tf。
        BigDecimal halfWebHeight = halfHeight.subtract(flangeThickness);

        // 上半腹板面积矩：tw / 2 × (h / 2 - tf)²。
        BigDecimal webFirstMoment = webThickness.multiply(new BigDecimal("0.5"))
            .multiply(halfWebHeight.pow(2));

        // 截面静矩：Sx = 上翼缘面积矩 + 上半腹板面积矩。
        return flangeFirstMoment.add(webFirstMoment);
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
        step.setResult(DecimalUtils.roundToString(result) + " " + unit);
        step.setAllowableValue("≤ " + DecimalUtils.roundToString(allowable) + " " + unit);
        step.setPassed(passed ? 1 : 0);
        step.setRemark(passed ? passedRemark : failedRemark);
        steps.add(step);
    }

    private BigDecimal parsePositive(String value, String fieldName) {
        BigDecimal parsed = DecimalUtils.parseBigDecimal(value, fieldName);
        if (parsed.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("参数 [" + fieldName + "] 必须大于 0");
        }
        return parsed;
    }

    private BigDecimal parseNonNegative(String value, String fieldName) {
        BigDecimal parsed = DecimalUtils.parseBigDecimal(value, fieldName);
        if (parsed.compareTo(BigDecimal.ZERO) < 0) {
            throw new IllegalArgumentException("参数 [" + fieldName + "] 不能小于 0");
        }
        return parsed;
    }

    private void validateBeamSection(BigDecimal height, BigDecimal flangeThickness) {
        if (height.compareTo(TWO.multiply(flangeThickness)) <= 0) {
            throw new IllegalArgumentException("横梁截面高度 h 必须大于 2tf");
        }
    }

    private BigDecimal divide(BigDecimal dividend, BigDecimal divisor) {
        if (divisor == null || divisor.compareTo(BigDecimal.ZERO) == 0) {
            throw new ArithmeticException("计算分母不能为 0");
        }
        return dividend.divide(divisor, CALC_SCALE, ROUNDING_MODE);
    }

    private BigDecimal sqrt(BigDecimal value) {
        if (value.compareTo(BigDecimal.ZERO) < 0) {
            throw new ArithmeticException("负数不能开平方");
        }
        return BigDecimal.valueOf(Math.sqrt(value.doubleValue()));
    }

    private void setVo(java.util.function.Consumer<String> setter, BigDecimal value) {
        setter.accept(DecimalUtils.roundToString(value));
    }
}
