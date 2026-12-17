package org.lifting.admin.service.impl;

import lombok.extern.slf4j.Slf4j;
import org.lifting.admin.domain.bo.DeviceForceBo;
import org.lifting.admin.domain.vo.CalcStepVo;
import org.lifting.admin.domain.vo.DeviceForceAngleVo;
import org.lifting.admin.domain.vo.DeviceForceCalResVo;
import org.lifting.admin.domain.vo.DeviceForceCalcResultVo;
import org.lifting.admin.service.IDeviceForceService;
import org.lifting.common.core.utils.DecimalUtils;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

/**
 * 设备受力计算 Service 实现。
 *
 * <p>计算公式完全对应“设备受力计算输出模板”，没有额外查表值或固定材料强度。</p>
 */
@Slf4j
@Service
public class DeviceForceServiceImpl implements IDeviceForceService {

    private static final int CALC_SCALE = 12;
    private static final RoundingMode ROUNDING_MODE = RoundingMode.HALF_UP;

    /** 重力加速度 g (N/kg) */
    private static final BigDecimal GRAVITY = new BigDecimal("9.8");

    /** 1 t = 1000 kg */
    private static final BigDecimal KG_PER_TON = new BigDecimal("1000");

    /** 许用应力安全系数：计算书给定 [sigma] = 屈服强度 / 1.6 */
    private static final BigDecimal STRESS_SAFETY_FACTOR = new BigDecimal("1.6");

    /** 焊缝折减系数 phi：计算书给定为 0.7 */
    private static final BigDecimal WELD_REDUCTION_FACTOR = new BigDecimal("0.7");

    @Override
    public DeviceForceCalcResultVo calculate(DeviceForceBo bo) {
        DeviceForceCalcResultVo resultVo = new DeviceForceCalcResultVo();
        DeviceForceCalResVo calResVo = new DeviceForceCalResVo();
        performCalculation(bo, resultVo, calResVo);
        resultVo.setTandFList(new ArrayList<>(calResVo.getTandFList()));
        return resultVo;
    }

    @Override
    public DeviceForceCalResVo calculateForExport(DeviceForceBo bo) {
        DeviceForceCalcResultVo resultVo = new DeviceForceCalcResultVo();
        DeviceForceCalResVo calResVo = new DeviceForceCalResVo();
        performCalculation(bo, resultVo, calResVo);
        return calResVo;
    }

    /**
     * 核心计算逻辑。
     */
    private void performCalculation(DeviceForceBo bo,
                                    DeviceForceCalcResultVo resultVo,
                                    DeviceForceCalResVo calResVo) {
        log.info("设备受力计算，参数：{}", bo);
        List<CalcStepVo> steps = new ArrayList<>();
        resultVo.setSteps(steps);

        try {
            // ============================================================
            // 1. 解析输入参数
            // ============================================================
            BigDecimal q = parsePositive(bo.getLiftingMassQ(), "设备吊装质量 Q");
            BigDecimal kd = parsePositive(bo.getDynamicLoadFactorKd(), "动载荷系数 Kd");
            BigDecimal ku = parsePositive(bo.getUnevenFactorKu(), "不均匀系数 Ku");

            BigDecimal l1 = parsePositive(bo.getDistanceL1(), "L1");
            BigDecimal l2 = parseNonNegative(bo.getDistanceL2(), "L2");
            parseNonNegative(bo.getDistanceL3(), "L3");
            BigDecimal l4 = parseNonNegative(bo.getDistanceL4(), "L4");
            BigDecimal l5 = parsePositive(bo.getTotalLengthL5(), "L5");
            BigDecimal l6 = parseNonNegative(bo.getDistanceL6(), "L6");
            parseNonNegative(bo.getDistanceL7(), "L7");

            BigDecimal dm = parsePositive(bo.getInnerDiameterDm(), "设备内径 Dm");
            BigDecimal thickness = parsePositive(bo.getWallThicknessT(), "设备壁厚 t");
            BigDecimal yieldStrength = parsePositive(bo.getYieldStrength(), "材料屈服强度");

            fillInputEcho(bo, calResVo);

            // ============================================================
            // 2. 计算吊装质量 Qd
            // 公式：Qd = Kd × Ku × Q
            // ============================================================
            BigDecimal qd = kd.multiply(ku).multiply(q);
            calResVo.setQd(format(qd, 4));

            // ============================================================
            // 3. 计算 0°～90° 各提升角的主吊力 F 和溜尾力 T
            // T = Qd·L2·cos(theta) / [L1·cos(theta) + L4·sin(theta)]
            // F = Qd - T
            // ============================================================
            List<DeviceForceAngleVo> forceList = calculateAngleForces(qd, l1, l2, l4);
            calResVo.setTandFList(forceList);

            // ============================================================
            // 4. 计算设备均布荷载 Q5
            // 公式：Q5 = Kd·Ku·Q·g / L5
            // Q 以 t 输入，因此乘 1000 将 t 换算为 kg，结果单位为 N/mm。
            // ============================================================
            BigDecimal q5 = divide(
                kd.multiply(ku).multiply(q).multiply(KG_PER_TON).multiply(GRAVITY),
                l5
            );
            calResVo.setQ5(format(q5, 4));

            // ============================================================
            // 5. 内侧段最大轴向弯矩 M1max
            // M1max = Q5·(L1²-L6²)² / (8·L1²)
            // ============================================================
            BigDecimal l1Squared = l1.pow(2);
            BigDecimal l6Squared = l6.pow(2);
            BigDecimal lengthDifferenceSquared = l1Squared.subtract(l6Squared).pow(2);
            BigDecimal m1max = divide(
                q5.multiply(lengthDifferenceSquared),
                new BigDecimal("8").multiply(l1Squared)
            );
            calResVo.setM1max(format(m1max, 4));

            // ============================================================
            // 6. 外伸段最大轴向弯矩 M2max
            // M2max = Q5·L6² / 2
            // ============================================================
            BigDecimal m2max = divide(q5.multiply(l6Squared), new BigDecimal("2"));
            calResVo.setM2max(format(m2max, 4));

            // ============================================================
            // 7. 设备截面抗弯模量 W
            // W = pi·(Dm+t)²·t / 4
            // ============================================================
            BigDecimal pi = BigDecimal.valueOf(Math.PI);
            BigDecimal sectionModulusW = divide(
                pi.multiply(dm.add(thickness).pow(2)).multiply(thickness),
                new BigDecimal("4")
            );
            calResVo.setW(format(sectionModulusW, 4));

            // ============================================================
            // 8. 最大弯曲应力
            // sigma1 = M1max / W；sigma2 = M2max / W
            // N·mm / mm³ = N/mm² = MPa
            // ============================================================
            BigDecimal sigma1 = divide(m1max, sectionModulusW);
            BigDecimal sigma2 = divide(m2max, sectionModulusW);
            calResVo.setSigma1(format(sigma1, 4));
            calResVo.setSigma2(format(sigma2, 4));

            // ============================================================
            // 9. 许用应力
            // [sigma] = 材料屈服强度 / 1.6
            // 材料屈服强度直接使用前端传值，不按钢材牌号写死。
            // ============================================================
            BigDecimal allowableStress = divide(yieldStrength, STRESS_SAFETY_FACTOR);
            BigDecimal weldAllowableStress = allowableStress.multiply(WELD_REDUCTION_FACTOR);
            calResVo.setSigmah(format(allowableStress, 4));

            // ============================================================
            // 10. 壳体稳定性校核
            // sigma1 <= [sigma]；sigma2 <= [sigma]
            // ============================================================
            boolean stability1 = sigma1.compareTo(allowableStress) <= 0;
            boolean stability2 = sigma2.compareTo(allowableStress) <= 0;
            boolean stabilityPassed = stability1 && stability2;
            calResVo.setWDXJY1(stability1);
            calResVo.setWDXJY2(stability2);
            calResVo.setWDXJY(stabilityPassed);

            BigDecimal maxStress = sigma1.max(sigma2);
            addCheckStep(
                steps,
                "1. 壳体稳定性校核",
                "最大弯曲应力 sigma",
                "sigma1=M1max/W，sigma2=M2max/W，max(sigma1,sigma2) <= [sigma]",
                maxStress,
                allowableStress,
                stabilityPassed,
                "壳体稳定性满足要求",
                "危险：壳体稳定性不满足要求"
            );

            // ============================================================
            // 11. 壳体拉应力（焊缝折减）校核
            // sigma1 <= [sigma]·phi；sigma2 <= [sigma]·phi，phi=0.7
            // ============================================================
            boolean tension1 = sigma1.compareTo(weldAllowableStress) <= 0;
            boolean tension2 = sigma2.compareTo(weldAllowableStress) <= 0;
            boolean tensionPassed = tension1 && tension2;
            calResVo.setYLJY1(tension1);
            calResVo.setYLJY2(tension2);
            calResVo.setYLJY(tensionPassed);
            calResVo.setResult(stabilityPassed && tensionPassed);

            addCheckStep(
                steps,
                "2. 壳体拉应力校核",
                "焊缝折减后最大弯曲应力 sigma",
                "max(sigma1,sigma2) <= [sigma]·phi，phi=0.7",
                maxStress,
                weldAllowableStress,
                tensionPassed,
                "壳体拉应力满足要求",
                "危险：壳体拉应力不满足要求"
            );

            resultVo.setPassed(stabilityPassed && tensionPassed ? 1 : 0);
        } catch (Exception e) {
            log.error("设备受力计算异常", e);
            calResVo.setResult(false);
            resultVo.setPassed(0);

            CalcStepVo errorStep = new CalcStepVo();
            errorStep.setStepName("设备受力计算");
            errorStep.setItemName("输入参数与公式计算");
            errorStep.setFormula("吊装力、设备弯矩及壳体应力验算");
            errorStep.setResult("计算未通过：" + e.getMessage());
            errorStep.setPassed(0);
            errorStep.setRemark("请检查输入参数和单位");
            steps.add(errorStep);
        }
    }

    /**
     * 计算每 5° 一组吊装力。90° 时直接令 T=0，避免浮点 cos(90°) 残差。
     */
    private List<DeviceForceAngleVo> calculateAngleForces(BigDecimal qd,
                                                           BigDecimal l1,
                                                           BigDecimal l2,
                                                           BigDecimal l4) {
        List<DeviceForceAngleVo> list = new ArrayList<>();
        for (int angle = 0; angle <= 90; angle += 5) {
            BigDecimal tailForce;
            if (angle == 90) {
                tailForce = BigDecimal.ZERO;
            } else {
                double radians = Math.toRadians(angle);
                BigDecimal cos = BigDecimal.valueOf(Math.cos(radians));
                BigDecimal sin = BigDecimal.valueOf(Math.sin(radians));
                BigDecimal denominator = l1.multiply(cos).add(l4.multiply(sin));
                tailForce = divide(qd.multiply(l2).multiply(cos), denominator);
            }
            BigDecimal mainForce = qd.subtract(tailForce);
            list.add(new DeviceForceAngleVo(
                String.valueOf(angle),
                format(mainForce, 2),
                format(tailForce, 2)
            ));
        }
        return list;
    }

    /** 将语义化 BO 字段复制到 Word 模板使用的 data1～data14。 */
    private void fillInputEcho(DeviceForceBo bo, DeviceForceCalResVo vo) {
        vo.setData1(bo.getLiftingMassQ());
        vo.setData2(bo.getDynamicLoadFactorKd());
        vo.setData3(bo.getUnevenFactorKu());
        vo.setData4(bo.getDistanceL1());
        vo.setData5(bo.getDistanceL2());
        vo.setData6(bo.getDistanceL3());
        vo.setData7(bo.getDistanceL4());
        vo.setData8(bo.getTotalLengthL5());
        vo.setData9(bo.getDistanceL6());
        vo.setData10(bo.getDistanceL7());
        vo.setData11(bo.getInnerDiameterDm());
        vo.setData12(bo.getWallThicknessT());
        vo.setData13(bo.getMaterial());
        vo.setData14(bo.getYieldStrength());
    }

    private void addCheckStep(List<CalcStepVo> steps,
                              String stepName,
                              String itemName,
                              String formula,
                              BigDecimal result,
                              BigDecimal allowable,
                              boolean passed,
                              String passedRemark,
                              String failedRemark) {
        CalcStepVo step = new CalcStepVo();
        step.setStepName(stepName);
        step.setItemName(itemName);
        step.setFormula(formula);
        step.setResult(format(result, 4) + " MPa");
        step.setAllowableValue("<= " + format(allowable, 4) + " MPa");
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

    private BigDecimal divide(BigDecimal dividend, BigDecimal divisor) {
        if (divisor == null || divisor.compareTo(BigDecimal.ZERO) == 0) {
            throw new ArithmeticException("计算分母不能为 0");
        }
        return dividend.divide(divisor, CALC_SCALE, ROUNDING_MODE);
    }

    /**
     * 最多保留指定小数位，并去除无意义的末尾 0。
     */
    private String format(BigDecimal value, int scale) {
        BigDecimal rounded = value.setScale(scale, ROUNDING_MODE).stripTrailingZeros();
        return rounded.compareTo(BigDecimal.ZERO) == 0 ? "0" : rounded.toPlainString();
    }
}
