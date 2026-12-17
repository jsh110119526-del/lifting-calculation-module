package org.lifting.admin.service.impl;

import lombok.RequiredArgsConstructor;
import org.lifting.admin.domain.bo.ShackleSelectBo;
import org.lifting.admin.domain.vo.CalcStepVo;
import org.lifting.admin.domain.vo.ShackleSelectCalResVo;
import org.lifting.admin.domain.vo.ShackleSelectCalcResultVo;
import org.lifting.admin.service.IShackleSelectService;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

/**
 * 卸扣选型计算实现。
 *
 * <p>单个卸扣计算载荷：T = G × Kd × Ku / (n × sin(α))。</p>
 */
@Service
@RequiredArgsConstructor
public class ShackleSelectServiceImpl implements IShackleSelectService {

    private static final int CALC_SCALE = 10;
    private static final RoundingMode ROUNDING_MODE = RoundingMode.HALF_UP;
    private static final BigDecimal DEFAULT_ANGLE = new BigDecimal("60");

    @Override
    public ShackleSelectCalcResultVo calculate(ShackleSelectBo bo) {
        BigDecimal angle = resolveAngle(bo);
        BigDecimal calculatedLoad = calculateLoad(bo, angle);
        BigDecimal ratedLoad = parsePositive(bo.getRatedLoad(), "额定荷载");
        boolean passed = ratedLoad.compareTo(calculatedLoad) > 0;

        List<CalcStepVo> steps = new ArrayList<>();

        CalcStepVo stepLoad = new CalcStepVo();
        stepLoad.setStepName("步骤 (1)");
        stepLoad.setItemName("单个卸扣计算载荷");
        stepLoad.setFormula("T = G × Kd × Ku / (n × sinα)");
        stepLoad.setResult(format(calculatedLoad) + " t");
        stepLoad.setPassed(2);
        stepLoad.setRemark("α = " + format(angle) + "°");
        steps.add(stepLoad);

        CalcStepVo stepCheck = new CalcStepVo();
        stepCheck.setStepName("步骤 (2)");
        stepCheck.setItemName("卸扣额定荷载校核");
        stepCheck.setFormula("额定荷载 > T");
        stepCheck.setResult(format(ratedLoad) + " t");
        stepCheck.setAllowableValue("> " + format(calculatedLoad) + " t");
        stepCheck.setPassed(passed ? 1 : 0);
        stepCheck.setRemark(passed ? "满足要求" : "额定荷载不大于计算载荷");
        steps.add(stepCheck);

        ShackleSelectCalcResultVo result = new ShackleSelectCalcResultVo();
        result.setAngle(format(angle));
        result.setSingleShackleLoadT(format(calculatedLoad));
        result.setSteps(steps);
        result.setPassed(passed ? 1 : 0);
        return result;
    }

    @Override
    public ShackleSelectCalResVo calculateForExport(ShackleSelectBo bo) {
        BigDecimal angle = resolveAngle(bo);
        BigDecimal calculatedLoad = calculateLoad(bo, angle);
        BigDecimal ratedLoad = parsePositive(bo.getRatedLoad(), "额定荷载");
        if (ratedLoad.compareTo(calculatedLoad) <= 0) {
            throw new IllegalArgumentException("选中卸扣额定荷载必须大于单个卸扣计算载荷");
        }

        ShackleSelectCalResVo result = new ShackleSelectCalResVo();
        result.setLiftingMassG(format(parsePositive(bo.getLiftingMassG(), "吊物重量")));
        result.setDynamicLoadFactorKd(format(parsePositive(bo.getDynamicLoadFactorKd(), "动载系数")));
        result.setUnevenFactorKu(format(parsePositive(bo.getUnevenFactorKu(), "不均匀系数")));
        result.setLiftingPointCountN(format(parsePositive(bo.getLiftingPointCountN(), "吊点数量")));
        result.setAngle(format(angle));
        result.setSingleShackleLoadT(format(calculatedLoad));
        result.setBrandName(requireText(bo.getBrandName(), "厂家"));
        result.setSeriesName(requireText(bo.getSeriesName(), "类型"));
        result.setProductName(requireText(bo.getProductName(), "型号"));
        result.setRatedLoad(format(ratedLoad));
        return result;
    }

    private BigDecimal resolveAngle(ShackleSelectBo bo) {
        if (bo.getAngle() == null || bo.getAngle().trim().isEmpty()) {
            return DEFAULT_ANGLE;
        }
        BigDecimal angle = parsePositive(bo.getAngle(), "卸扣夹角");
        if (angle.compareTo(BigDecimal.ZERO) <= 0 || angle.compareTo(new BigDecimal("180")) >= 0) {
            throw new IllegalArgumentException("卸扣夹角必须大于 0° 且小于 180°");
        }
        return angle;
    }

    private BigDecimal calculateLoad(ShackleSelectBo bo, BigDecimal angle) {
        BigDecimal g = parsePositive(bo.getLiftingMassG(), "吊物重量");
        BigDecimal kd = parsePositive(bo.getDynamicLoadFactorKd(), "动载系数");
        BigDecimal ku = parsePositive(bo.getUnevenFactorKu(), "不均匀系数");
        BigDecimal n = parsePositive(bo.getLiftingPointCountN(), "吊点数量");
        BigDecimal sinAngle = BigDecimal.valueOf(Math.sin(Math.toRadians(angle.doubleValue())));
        if (sinAngle.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("sinα 必须大于 0");
        }
        return g.multiply(kd).multiply(ku)
            .divide(n.multiply(sinAngle), CALC_SCALE, ROUNDING_MODE);
    }

    private BigDecimal parsePositive(String value, String fieldName) {
        try {
            BigDecimal parsed = new BigDecimal(value);
            if (parsed.compareTo(BigDecimal.ZERO) <= 0) {
                throw new IllegalArgumentException("参数[" + fieldName + "]必须大于 0");
            }
            return parsed;
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("参数[" + fieldName + "]必须是数字");
        }
    }

    private String requireText(String value, String fieldName) {
        if (value == null || value.trim().isEmpty()) {
            throw new IllegalArgumentException("参数[" + fieldName + "]不能为空");
        }
        return value.trim();
    }

    private String format(BigDecimal value) {
        return value.setScale(2, ROUNDING_MODE).stripTrailingZeros().toPlainString();
    }
}
