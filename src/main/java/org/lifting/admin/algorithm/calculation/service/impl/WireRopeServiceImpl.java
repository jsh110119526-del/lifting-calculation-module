package org.lifting.admin.algorithm.calculation.service.impl;

import com.deepoove.poi.XWPFTemplate;
import lombok.RequiredArgsConstructor;
import org.lifting.admin.algorithm.calculation.service.IWireRopeService;
import org.lifting.admin.algorithm.calculation.util.WireRopeGb20118Table8;
import org.lifting.admin.domain.bo.WindingWireRopeSafetyBo;
import org.lifting.admin.domain.bo.WireRopeSafetyBo;
import org.lifting.admin.domain.vo.CalcResultVo;
import org.lifting.admin.domain.vo.CalcStepVo;
import org.lifting.admin.domain.vo.QqWCabledetailsVo;
import org.lifting.admin.domain.vo.WindingWireRopeCalResVo;
import org.lifting.admin.domain.vo.WireRopeCalResVo;
import org.lifting.admin.mapper.QqwCableMapper;
import org.lifting.common.core.utils.DecimalUtils;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** 常规钢丝绳和有缠绕钢丝绳计算服务。 */
@Service
@RequiredArgsConstructor
public class WireRopeServiceImpl implements IWireRopeService {

    private final QqwCableMapper cableMapper;

    @Override
    public CalcResultVo wireRopeCalculate(WireRopeSafetyBo bo) {
        CalcResultVo resultVo = new CalcResultVo();
        WireRopeCalResVo calResVo = new WireRopeCalResVo();
        performWireRopeCalculation(bo, resultVo, calResVo);
        return resultVo;
    }

    @Override
    public CalcResultVo windingWireRopeCalculate(WindingWireRopeSafetyBo bo) {
        CalcResultVo resultVo = new CalcResultVo();
        WindingWireRopeCalResVo calResVo = new WindingWireRopeCalResVo();
        performWindingWireRopeCalculation(bo, resultVo, calResVo);
        return resultVo;
    }

    @Override
    public WireRopeCalResVo calculateWireRopeForExport(WireRopeSafetyBo bo) {
        CalcResultVo resultVo = new CalcResultVo();
        WireRopeCalResVo calResVo = new WireRopeCalResVo();
        performWireRopeCalculation(bo, resultVo, calResVo);
        return calResVo;
    }

    @Override
    public WindingWireRopeCalResVo calculateWindingWireRopeForExport(
        WindingWireRopeSafetyBo bo) {
        CalcResultVo resultVo = new CalcResultVo();
        WindingWireRopeCalResVo calResVo = new WindingWireRopeCalResVo();
        performWindingWireRopeCalculation(bo, resultVo, calResVo);
        return calResVo;
    }

    /**
     * 常规算法（符号与页面参数一致）：
     * T = K1 × a × G × g / sinα
     * Kc、W 按结构类型+绳芯查 GB/T 20118 表8
     * P = Kc × D² × R₀ / 1000
     * K = P × N / T（N = 2 × n，n 为画面输入的单边股数，N 为总股数）
     * M = W × D²
     */
    private void performWireRopeCalculation(WireRopeSafetyBo bo,
                                            CalcResultVo resultVo,
                                            WireRopeCalResVo calResVo) {
        BigDecimal liftingWeightG = DecimalUtils.parseBigDecimal(
            bo.getLiftingWeightG(), "钢丝绳称重 G");
        BigDecimal hoistingAngleAlpha = DecimalUtils.parseBigDecimal(
            bo.getHoistingAngleAlpha(), "吊装角度 α");
        BigDecimal strandsPerSideN = DecimalUtils.parseBigDecimal(
            bo.getStrandsPerSideN(), "单边股数 n");
        BigDecimal nominalTensileStrengthR0 = DecimalUtils.parseBigDecimal(
            bo.getNominalTensileStrengthR0(), "公称抗拉强度 R₀");
        BigDecimal nominalDiameterD = DecimalUtils.parseBigDecimal(
            bo.getNominalDiameterD(), "钢丝绳公称直径 D");
        BigDecimal unevennessCoefficientA = DecimalUtils.parseBigDecimal(
            bo.getUnevennessCoefficientA(), "钢丝不均匀系数 a");
        BigDecimal dynamicLoadCoefficientK1 = DecimalUtils.parseBigDecimal(
            bo.getDynamicLoadCoefficientK1(), "动载系数 K1");
        BigDecimal requiredSafetyK = DecimalUtils.parseBigDecimal(
            bo.getSafetyCoefficientK(), "安全系数 K");

        if (hoistingAngleAlpha.compareTo(BigDecimal.ZERO) <= 0
            || hoistingAngleAlpha.compareTo(new BigDecimal("180")) >= 0) {
            throw new IllegalArgumentException("吊装角度必须大于0°且小于180°");
        }

        // 校验产品库中存在所选规格；系数不再由库中 Fmin/M 反算，统一查表8
        queryRope(bo, nominalTensileStrengthR0, nominalDiameterD);

        String structureType = firstNonBlank(bo.getOptionalStructureType(),
            bo.getRopeSpecification());
        WireRopeGb20118Table8.Coefficients coeffs =
            WireRopeGb20118Table8.lookup(structureType, bo.getCoreType());
        BigDecimal kc = coeffs.getMinBreakingForceCoefficient();
        BigDecimal w = coeffs.getWeightCoefficient();

        int scale = 4;
        RoundingMode rm = RoundingMode.HALF_UP;
        BigDecimal g = new BigDecimal("9.8");
        BigDecimal dSquare = nominalDiameterD.pow(2);

        calResVo.setMinBreakingForceKPrime(DecimalUtils.roundToString(kc));
        calResVo.setWeightCoefficientKz(DecimalUtils.roundToString(w));
        calResVo.setMinBreakingForceKc(DecimalUtils.roundToString(kc));
        calResVo.setWeightCoefficientW(DecimalUtils.roundToString(w));

        List<CalcStepVo> steps = resultVo.getSteps();
        if (steps == null) {
            steps = new ArrayList<>();
            resultVo.setSteps(steps);
        }

        BigDecimal tension;
        BigDecimal minBreakingForce;

        // 步骤1：T = K1 × a × G × g / sinα（G 单位 t，g = 9.8 m/s²，T 单位 kN）
        BigDecimal weightMt = liftingWeightG.multiply(new BigDecimal("1000"))
            .setScale(scale, rm);
        calResVo.setLiftingWeightMt(DecimalUtils.roundToString(weightMt));

        BigDecimal sinAlpha = BigDecimal.valueOf(
            Math.sin(Math.toRadians(hoistingAngleAlpha.doubleValue())));
        if (sinAlpha.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("sinα必须大于0");
        }

        tension = dynamicLoadCoefficientK1.multiply(unevennessCoefficientA)
            .multiply(liftingWeightG).multiply(g)
            .divide(sinAlpha, scale, rm);
        calResVo.setRopeTensionT(DecimalUtils.roundToString(tension));

        CalcStepVo stepT = new CalcStepVo();
        stepT.setStepName("步骤 (1)");
        stepT.setItemName("沿钢丝绳方向的拉力计算");
        stepT.setFormula("T = (K1 × a × G × g) / sinα");
        stepT.setResult(DecimalUtils.roundToString(tension) + " kN");
        stepT.setPassed(2);
        stepT.setRemark("G 单位 t，g = 9.8 m/s²");
        steps.add(stepT);

        // 步骤2：P = Kc × D² × R₀ / 1000（Kc、W 已由 GB/T 20118 表8 查得）
        minBreakingForce = kc.multiply(dSquare).multiply(nominalTensileStrengthR0)
            .divide(new BigDecimal("1000"), scale, rm);
        calResVo.setMinBreakingForceP(DecimalUtils.roundToString(minBreakingForce));

        BigDecimal referenceWeight = w.multiply(dSquare).setScale(scale, rm);
        calResVo.setReferenceWeightM(DecimalUtils.roundToString(referenceWeight));

        CalcStepVo stepP = new CalcStepVo();
        stepP.setStepName("步骤 (2)");
        stepP.setItemName("钢丝绳最小破断拉力计算");
        stepP.setFormula("P = Kc × D² × R₀ / 1000");
        stepP.setResult(DecimalUtils.roundToString(minBreakingForce) + " kN");
        stepP.setPassed(2);
        steps.add(stepP);

        // 步骤3：K = P × N / T；N = 2 × n（n 为单边股数，N 为总股数）
        BigDecimal totalStrandsN = strandsPerSideN.multiply(new BigDecimal("2"));
        calResVo.setTotalStrandsN(DecimalUtils.roundToString(totalStrandsN));

        BigDecimal calculatedK = minBreakingForce.multiply(totalStrandsN)
            .divide(tension, scale, rm);
        calResVo.setCalculatedSafetyCoefficient(DecimalUtils.roundToString(calculatedK));
        calResVo.setRequiredSafetyCoefficient(DecimalUtils.roundToString(requiredSafetyK));

        boolean isSafe = calculatedK.compareTo(requiredSafetyK) >= 0;
        CalcStepVo stepK = new CalcStepVo();
        stepK.setStepName("步骤 (3)");
        stepK.setItemName("钢丝绳安全系数校核");
        stepK.setFormula("K = (P × N) / T ≥ [K]");
        stepK.setResult(DecimalUtils.roundToString(calculatedK));
        stepK.setAllowableValue("≥ " + DecimalUtils.roundToString(requiredSafetyK));
        stepK.setPassed(isSafe ? 1 : 0);
        stepK.setRemark(isSafe ? "满足安全要求" : "危险：安全系数低于许用值");
        steps.add(stepK);

        calResVo.setIsSafeDesc(isSafe ? "满足安全要求" : "不满足安全要求");
        resultVo.setPassed(isSafe ? 1 : 0);
    }

    /** 通过页面选择的结构、强度和直径查询数据库钢丝绳参数。 */
    private QqWCabledetailsVo queryRope(WireRopeSafetyBo bo,
                                        BigDecimal r0,
                                        BigDecimal diameter) {
        String type = firstNonBlank(bo.getOptionalStructureType(),
            bo.getRopeSpecification());
        if (type == null) {
            throw new IllegalArgumentException("钢丝绳结构型号不能为空");
        }

        List<QqWCabledetailsVo> ropes = cableMapper.getCable3(type, r0.toPlainString());
        if (ropes == null || ropes.isEmpty()) {
            throw new IllegalArgumentException("没有找到钢丝绳型号：" + type
                + "，抗拉强度：" + r0.toPlainString());
        }

        String expectedDiameter = diameter.stripTrailingZeros().toPlainString();
        for (QqWCabledetailsVo rope : ropes) {
            if (sameNumber(rope.getDiameter(), expectedDiameter)) {
                if (isBlank(rope.getWeight())) {
                    throw new IllegalArgumentException("钢丝绳参考重量为空：" + type);
                }
                return rope;
            }
        }
        throw new IllegalArgumentException("型号" + type + "中没有直径"
            + expectedDiameter + "mm的钢丝绳参数");
    }

    private boolean sameNumber(String actual, String expected) {
        try {
            return new BigDecimal(actual).compareTo(new BigDecimal(expected)) == 0;
        } catch (Exception e) {
            return false;
        }
    }

    private String firstNonBlank(String first, String second) {
        if (!isBlank(first)) {
            return first.trim();
        }
        if (!isBlank(second)) {
            return second.trim();
        }
        return null;
    }

    private boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }

    /**
     * 有缠绕算法：K'、Kz 按结构类型+绳芯查 GB/T 20118 表8（对应 K、W）。
     */
    private void performWindingWireRopeCalculation(WindingWireRopeSafetyBo bo,
                                                    CalcResultVo resultVo,
                                                    WindingWireRopeCalResVo calResVo) {
        BigDecimal liftingWeightG = DecimalUtils.parseBigDecimal(bo.getLiftingWeightG(), "钢丝绳称重 G");
        BigDecimal hoistingAngleAlpha = DecimalUtils.parseBigDecimal(bo.getHoistingAngleAlpha(), "吊装角度 α");
        BigDecimal strandsPerSideN = DecimalUtils.parseBigDecimal(bo.getStrandsPerSideN(), "单边股数 n");
        BigDecimal nominalTensileStrengthR0 = DecimalUtils.parseBigDecimal(bo.getNominalTensileStrengthR0(), "公称抗拉强度 R0");
        BigDecimal nominalDiameterD = DecimalUtils.parseBigDecimal(bo.getNominalDiameterD(), "钢丝绳公称直径 d");
        BigDecimal pinDiameterD = DecimalUtils.parseBigDecimal(bo.getPinDiameterD(), "吊索绕过销轴直径 D");
        BigDecimal dynamicLoadCoefficientK1 = DecimalUtils.parseBigDecimal(bo.getDynamicLoadCoefficientK1(), "动载系数 K1");

        String structureType = firstNonBlank(bo.getOptionalStructureType(),
            bo.getRopeSpecification());
        WireRopeGb20118Table8.Coefficients coeffs =
            WireRopeGb20118Table8.lookup(structureType, bo.getCoreType());
        BigDecimal minBreakingForceKPrime = coeffs.getMinBreakingForceCoefficient();
        BigDecimal weightCoefficientKz = coeffs.getWeightCoefficient();

        int scale = 4;
        RoundingMode rm = RoundingMode.HALF_UP;
        BigDecimal g = new BigDecimal("9.8");
        BigDecimal requiredSafetyK = new BigDecimal("6");
        calResVo.setMinBreakingForceKPrime(DecimalUtils.roundToString(minBreakingForceKPrime));
        calResVo.setWeightCoefficientKz(DecimalUtils.roundToString(weightCoefficientKz));

        List<CalcStepVo> steps = resultVo.getSteps();
        if (steps == null) {
            steps = new ArrayList<>();
            resultVo.setSteps(steps);
        }

        BigDecimal weightMt = liftingWeightG.multiply(new BigDecimal("1000")).setScale(scale, rm);
        calResVo.setLiftingWeightMt(DecimalUtils.roundToString(weightMt));
        BigDecimal sinAlpha = BigDecimal.valueOf(Math.sin(Math.toRadians(hoistingAngleAlpha.doubleValue())));
        BigDecimal tension = dynamicLoadCoefficientK1.multiply(weightMt).multiply(g)
            .divide(new BigDecimal("1000"), scale, rm).divide(sinAlpha, scale, rm);
        calResVo.setRopeTensionT(DecimalUtils.roundToString(tension));

        BigDecimal dSquare = nominalDiameterD.pow(2);
        BigDecimal referenceWeight = weightCoefficientKz.multiply(dSquare).setScale(scale, rm);
        calResVo.setReferenceWeightM(DecimalUtils.roundToString(referenceWeight));
        BigDecimal minBreakingForce = minBreakingForceKPrime
            .multiply(dSquare).multiply(nominalTensileStrengthR0)
            .divide(new BigDecimal("1000"), scale, rm);
        calResVo.setMinBreakingForceP(DecimalUtils.roundToString(minBreakingForce));

        BigDecimal ratioR = pinDiameterD.divide(nominalDiameterD, scale, rm);
        calResVo.setRatioR(DecimalUtils.roundToString(ratioR));
        double r = ratioR.doubleValue();
        double e = r <= 6D ? 50D : 76D;
        double fa = r <= 6D ? 0.5D : 0.734D;
        BigDecimal efficiencyPercent = BigDecimal.valueOf(100D - e / Math.pow(r, fa))
            .setScale(scale, rm);
        calResVo.setEfficiencyE(DecimalUtils.roundToString(efficiencyPercent));

        BigDecimal calculatedK = minBreakingForce.multiply(strandsPerSideN)
            .multiply(efficiencyPercent.divide(new BigDecimal("100"), scale + 2, rm))
            .divide(tension, scale, rm);
        calResVo.setCalculatedSafetyCoefficient(DecimalUtils.roundToString(calculatedK));
        calResVo.setRequiredSafetyCoefficient(DecimalUtils.roundToString(requiredSafetyK));
        boolean safe = calculatedK.compareTo(requiredSafetyK) > 0;
        calResVo.setIsSafeDesc(safe ? "满足安全要求" : "不满足安全要求");

        CalcStepVo step = new CalcStepVo();
        step.setStepName("步骤 (4)");
        step.setItemName("钢丝绳缠绕安全系数校核");
        step.setFormula("K = (P × n × E) / T");
        step.setResult(DecimalUtils.roundToString(calculatedK));
        step.setAllowableValue("> 6");
        step.setPassed(safe ? 1 : 0);
        step.setRemark(safe ? "满足安全要求" : "危险：安全系数不达标");
        steps.add(step);
        resultVo.setPassed(safe ? 1 : 0);
    }

    @Override
    public byte[] downloadRoutineWireRope(WireRopeSafetyBo bo) throws Exception {
        WireRopeCalResVo vo = calculateWireRopeForExport(bo);
        Map<String, Object> dataModel = new HashMap<>();
        dataModel.putAll(DecimalUtils.beanToMapByFields(bo));
        dataModel.putAll(DecimalUtils.beanToMapByFields(vo));
        // 计算书模板中 N 为总股数；画面输入 n 为单边股数，N = 2 × n
        dataModel.put("N", vo.getTotalStrandsN());
        dataModel.put("n", bo.getStrandsPerSideN());
        return renderTemplate("template/wirerope/常规钢丝绳安全系数校核计算.docx", dataModel);
    }

    @Override
    public byte[] downloadWindingWireRope(WindingWireRopeSafetyBo bo) throws Exception {
        WindingWireRopeCalResVo vo = calculateWindingWireRopeForExport(bo);
        Map<String, Object> dataModel = new HashMap<>();
        dataModel.putAll(DecimalUtils.beanToMapByFields(bo));
        dataModel.putAll(DecimalUtils.beanToMapByFields(vo));
        return renderTemplate("template/wirerope/有缠绕时钢丝绳安全系数校核计算.docx", dataModel);
    }

    private byte[] renderTemplate(String path, Map<String, Object> dataModel) throws Exception {
        ClassPathResource resource = new ClassPathResource(path);
        if (!resource.exists()) {
            throw new IllegalStateException("找不到计算书模板：" + path);
        }
        try (InputStream inputStream = resource.getInputStream();
             ByteArrayOutputStream outputStream = new ByteArrayOutputStream();
             XWPFTemplate template = XWPFTemplate.compile(inputStream).render(dataModel)) {
            template.write(outputStream);
            return outputStream.toByteArray();
        }
    }
}
