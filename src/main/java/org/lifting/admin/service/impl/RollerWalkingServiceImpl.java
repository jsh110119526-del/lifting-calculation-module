package org.lifting.admin.service.impl;

import lombok.extern.slf4j.Slf4j;
import org.lifting.admin.domain.bo.RollerWalkingBo;
import org.lifting.admin.domain.vo.CalcResultVo;
import org.lifting.admin.domain.vo.CalcStepVo;
import org.lifting.admin.domain.vo.RollerWalkingCalResVo;
import org.lifting.admin.service.IRollerWalkingService;
import org.lifting.common.core.utils.DecimalUtils;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

/**
 * 滚杠行走计算 Service 实现类
 */
@Slf4j
@Service
public class RollerWalkingServiceImpl implements IRollerWalkingService {

    /**
     * α 小于该值时，按“小角度”公式计算。
     */
    private static final double SMALL_ALPHA_THRESHOLD = 0.1D;

    private static final BigDecimal GRAVITY = new BigDecimal("9.8");

    @Override
    public CalcResultVo calculate(RollerWalkingBo bo) {
        CalcResultVo resultVo = new CalcResultVo();
        RollerWalkingCalResVo calResVo = new RollerWalkingCalResVo();
        performCalculation(bo, resultVo, calResVo);
        return resultVo;
    }

    @Override
    public RollerWalkingCalResVo calculateForExport(RollerWalkingBo bo) {
        CalcResultVo resultVo = new CalcResultVo();
        RollerWalkingCalResVo calResVo = new RollerWalkingCalResVo();
        performCalculation(bo, resultVo, calResVo);
        return calResVo;
    }

    /**
     * 滚杠行走核心计算逻辑。
     *
     * 一般角度：
     * S = Kq × W × g × [ (μ1 + μ2) / D + tanα ] × cosα
     *
     * α < 0.1°：
     * S = Kq × W × g × [ (μ1 + μ2) / D + 1 / n ]
     */
    private void performCalculation(RollerWalkingBo bo,
                                    CalcResultVo resultVo,
                                    RollerWalkingCalResVo calResVo) {
        log.info("滚杠行走计算，参数：{}", bo);

        List<CalcStepVo> steps = resultVo.getSteps();
        if (steps == null) {
            steps = new ArrayList<>();
            resultVo.setSteps(steps);
        }

        final int calcScale = 10;
        final RoundingMode rm = RoundingMode.HALF_UP;

        BigDecimal W = null;
        BigDecimal D = null;
        double alpha = 0D;

        // ==========================================
        // 1. 解析基础参数
        // ==========================================
        try {
            W = DecimalUtils.parseBigDecimal(bo.getTotalMassW(), "被牵引总质量 W");
            D = DecimalUtils.parseBigDecimal(bo.getRollerDiameterD(), "滚杠直径 D");
            alpha = Double.parseDouble(
                bo.getRoadSlopeAlpha() == null || bo.getRoadSlopeAlpha().isBlank()
                    ? "0"
                    : bo.getRoadSlopeAlpha()
            );

            if (W.compareTo(BigDecimal.ZERO) <= 0) {
                throw new IllegalArgumentException("被牵引总质量 W 必须大于 0");
            }
            if (D.compareTo(BigDecimal.ZERO) <= 0) {
                throw new IllegalArgumentException("滚杠直径 D 必须大于 0");
            }
            if (alpha < 0D) {
                throw new IllegalArgumentException("运输道路坡度角 α 不能小于 0");
            }
        } catch (Exception e) {
            log.warn("滚杠行走计算 - 基础参数解析异常: {}", e.getMessage());
        }

        // ==========================================
        // 2. 最大牵引力 S 计算
        // ==========================================
        try {
            BigDecimal mu1 = DecimalUtils.parseBigDecimal(
                bo.getFrictionFactorF1(),
                "滚杠与下走道之间的滚动摩擦系数 μ1"
            );
            BigDecimal mu2 = DecimalUtils.parseBigDecimal(
                bo.getFrictionFactorF2(),
                "滚杠与排子之间的滚动摩擦系数 μ2"
            );
            BigDecimal Kq = DecimalUtils.parseBigDecimal(
                bo.getStartCoefficientK(),
                "起动附加系数 Kq"
            );

            if (W == null || D == null) {
                throw new IllegalArgumentException("W 或 D 参数无效");
            }
            if (mu1.compareTo(BigDecimal.ZERO) < 0 || mu2.compareTo(BigDecimal.ZERO) < 0) {
                throw new IllegalArgumentException("滚动摩擦系数 μ1、μ2 不能小于 0");
            }
            if (Kq.compareTo(BigDecimal.ZERO) <= 0) {
                throw new IllegalArgumentException("起动附加系数 Kq 必须大于 0");
            }

            // (μ1 + μ2) / D
            BigDecimal frictionTerm = mu1.add(mu2).divide(D, calcScale, rm);

            BigDecimal S;
            CalcStepVo stepS = new CalcStepVo();
            stepS.setStepName("1. 最大牵引力计算");
            stepS.setItemName("牵引力 S");

            if (alpha < SMALL_ALPHA_THRESHOLD) {
                // α 很小时，按新文档中的近似公式：
                // S = Kq·W·g·[(μ1+μ2)/D + 1/n]
                BigDecimal n = DecimalUtils.parseBigDecimal(
                    bo.getSlopeDenominatorN(),
                    "坡度分母 n"
                );
                if (n.compareTo(BigDecimal.ZERO) <= 0) {
                    throw new IllegalArgumentException("坡度分母 n 必须大于 0");
                }

                BigDecimal slopeTerm = BigDecimal.ONE.divide(n, calcScale, rm);
                BigDecimal bracketTerm = frictionTerm.add(slopeTerm);

                S = Kq.multiply(W)
                    .multiply(GRAVITY)
                    .multiply(bracketTerm)
                    .setScale(2, rm);

                stepS.setFormula("S = Kq·W·g·[(μ1+μ2)/D + 1/n]");
                stepS.setRemark(
                    "α=" + alpha + "° < 0.1°，按小角度公式计算；坡度取 1/"
                        + n.stripTrailingZeros().toPlainString()
                );
            } else {
                // 一般角度：
                // S = Kq·W·g·[(μ1+μ2)/D + tanα]·cosα
                double alphaRad = Math.toRadians(alpha);
                BigDecimal tanAlpha = BigDecimal.valueOf(Math.tan(alphaRad));
                BigDecimal cosAlpha = BigDecimal.valueOf(Math.cos(alphaRad));
                BigDecimal bracketTerm = frictionTerm.add(tanAlpha);

                S = Kq.multiply(W)
                    .multiply(GRAVITY)
                    .multiply(bracketTerm)
                    .multiply(cosAlpha)
                    .setScale(2, rm);

                stepS.setFormula("S = Kq·W·g·[(μ1+μ2)/D + tanα]·cosα");
                stepS.setRemark("α=" + alpha + "° ≥ 0.1°，按一般角度公式计算");
            }

            calResVo.setMaxTractionForceS(DecimalUtils.roundToString(S));
            stepS.setResult(DecimalUtils.roundToString(S) + " N");
            stepS.setPassed(1);
            steps.add(stepS);

        } catch (Exception e) {
            log.warn("滚杠行走计算 - 最大牵引力计算异常: {}", e.getMessage());

            CalcStepVo errStep = new CalcStepVo();
            errStep.setStepName("1. 最大牵引力计算");
            errStep.setItemName("牵引力 S");
            errStep.setResult("计算未通过：" + e.getMessage());
            errStep.setPassed(0);
            steps.add(errStep);
        }

        // ==========================================
        // 3. 滚杠数量 m 计算
        // ==========================================
        try {
            BigDecimal L = DecimalUtils.parseBigDecimal(
                bo.getBearingLengthL(),
                "有效承压长度 L"
            );

            if (W == null || D == null) {
                throw new IllegalArgumentException("W 或 D 参数无效");
            }
            if (L.compareTo(BigDecimal.ZERO) <= 0) {
                throw new IllegalArgumentException("有效承压长度 L 必须大于 0");
            }

            // 新文档表2：
            // 厚壁无缝钢管 w = 35D
            // 锻造圆钢     w = 53D
            String material = bo.getRollerMaterial() != null
                ? bo.getRollerMaterial()
                : "";

            BigDecimal materialCoef = material.contains("锻造")
                ? new BigDecimal("53")
                : new BigDecimal("35");

            BigDecimal w = materialCoef.multiply(D).setScale(2, rm);
            calResVo.setAllowableLoadW(DecimalUtils.roundToString(w));

            // m ≥ W / (w·L)
            BigDecimal denominator = w.multiply(L);
            BigDecimal mCalc = W.divide(denominator, calcScale, rm);
            calResVo.setTheoreticalRollerCount(DecimalUtils.roundToString(mCalc));

            // 实际根数向上取整
            BigDecimal mFinal = mCalc.setScale(0, RoundingMode.CEILING);
            calResVo.setRequiredRollerCountM(mFinal.toPlainString());

            CalcStepVo stepM = new CalcStepVo();
            stepM.setStepName("2. 滚杠数量校核");
            stepM.setItemName("使用滚杠数量 m");
            stepM.setFormula("m ≥ W / (w·L)");
            stepM.setResult(
                "理论计算: " + DecimalUtils.roundToString(mCalc)
                    + "，取整: " + mFinal.toPlainString() + " 根"
            );
            stepM.setRemark(
                "材料允许载荷 w=" + DecimalUtils.roundToString(w) + " kg/cm"
            );
            stepM.setPassed(1);
            steps.add(stepM);

        } catch (Exception e) {
            log.warn("滚杠行走计算 - 滚杠数量计算异常: {}", e.getMessage());

            CalcStepVo errStep = new CalcStepVo();
            errStep.setStepName("2. 滚杠数量校核");
            errStep.setItemName("使用滚杠数量 m");
            errStep.setResult("计算未通过：" + e.getMessage());
            errStep.setPassed(0);
            steps.add(errStep);
        }

        // ==========================================
        // 4. 全局通过状态判定
        // ==========================================
        try {
            boolean isGlobalSafe = true;
            for (CalcStepVo step : steps) {
                if (step.getPassed() != null && step.getPassed() == 0) {
                    isGlobalSafe = false;
                    break;
                }
            }

            Integer currentPassed = resultVo.getPassed();
            if (currentPassed == null || currentPassed == 1) {
                resultVo.setPassed(isGlobalSafe ? 1 : 0);
            }
        } catch (Exception e) {
            log.error("滚杠行走计算 - 全局状态判定异常", e);
            resultVo.setPassed(0);
        }
    }
}
