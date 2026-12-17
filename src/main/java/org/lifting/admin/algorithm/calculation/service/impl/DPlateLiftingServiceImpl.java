package org.lifting.admin.algorithm.calculation.service.impl;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.lifting.admin.domain.vo.DPlateLiftingCalResVo;
import org.lifting.admin.domain.vo.DPlateLiftingVo;
import org.lifting.common.core.utils.DecimalUtils;
import org.springframework.stereotype.Service;
import org.lifting.admin.domain.bo.DPlateLiftingBo;
import org.lifting.admin.domain.vo.DPlateLiftingStepVo;
import org.lifting.admin.algorithm.calculation.service.IDPlateLiftingService;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** 板式吊耳计算 Service实现 */
@Slf4j
@RequiredArgsConstructor
@Service
public class DPlateLiftingServiceImpl implements IDPlateLiftingService {


    private static final BigDecimal SAFETY_FACTOR = new BigDecimal("1.5");
    private static final BigDecimal WELD_COEFFICIENT = new BigDecimal("0.7");

    @Override
    public DPlateLiftingVo calculate(DPlateLiftingBo bo) {
        DPlateLiftingVo resultVo = new DPlateLiftingVo(); // 板式吊耳计算结果视图对象，包含step列表和passed标志
        DPlateLiftingCalResVo calResVo = new DPlateLiftingCalResVo(); // 板式吊耳全量计算结果（Word导出用）
        performCalculation(bo, resultVo, calResVo);
        return resultVo;
    }

    @Override
    public DPlateLiftingCalResVo calculateForExport(DPlateLiftingBo bo) {
        DPlateLiftingVo resultVo = new DPlateLiftingVo();
        DPlateLiftingCalResVo calResVo = new DPlateLiftingCalResVo();
        performCalculation(bo, resultVo, calResVo);
        return calResVo;
    }

    /**
     * 板式吊耳强度计算
     *
     * 计算依据：
     * 一、吊耳的强度计算：
     *   ① I-I截面所受拉应力：σ = P_X / A_{I-I} = P × cos(α) / A_{I-I}
     *   ② 最小截面处的截面积：A_{I-I} = (L - D)δ
     *   ③ 许用应力：[σ] = σs / n
     *   ④ 强度验算：若 σ ≤ [σ]，满足要求；若 σ > [σ]，不满足要求
     *
     * 二、吊耳焊缝强度计算：
     *   ① 垂直焊缝方向强度应力：τNX = P × cos(α) / (0.7 × Σhf × Lf)
     *   ② 平行焊缝方向强度应力：τNY = P × sin(α) / (0.7 × Σhf × Lf)
     *   ③ 焊缝强度：τN = √(τNX² + τNY²)
     *   ④ 焊缝强度：若 τN ≤ [τR]，则满足要求；若 τN > [τR]，则不满足要求
     *      其中：[τR] = 0.85 × 0.7 × [σ]
     *
     * @param bo       输入参数
     * @param resultVo 返回给前端的结果
     * @param calResVo 用于Word导出的全量计算结果
     */
    private void performCalculation(DPlateLiftingBo bo, DPlateLiftingVo resultVo, DPlateLiftingCalResVo calResVo) {
        log.info("板式吊耳计算，参数：{}", bo);
        List<DPlateLiftingStepVo> resultList = new ArrayList<>();

        // ========== 参数解析 ==========
        // 吊耳承受外部的拉力 P（N）
        BigDecimal P = DecimalUtils.parseBigDecimal(bo.getExternalForce(), "吊耳承受外部的拉力 P（N）");
        // 吊耳板厚度 δ（mm）
        BigDecimal delta = DecimalUtils.parseBigDecimal(bo.getPlateThickness(), "吊耳板厚度 δ（mm）");
        // 吊耳板圆弧半径 R（mm）
        BigDecimal R = DecimalUtils.parseBigDecimal(bo.getArcRadius(), "吊耳板圆弧半径 R（mm）");
        // 吊耳板开孔直径 D（mm）
        BigDecimal D = DecimalUtils.parseBigDecimal(bo.getHoleDiameter(), "吊耳板开孔直径 D（mm）");
        // 吊耳板长度 L（mm）
        BigDecimal L = DecimalUtils.parseBigDecimal(bo.getVerticalDistance(), "吊耳板长度 L（mm）");
        // 焊缝高度 hf（mm）
        BigDecimal hf = DecimalUtils.parseBigDecimal(bo.getWeldHeight(), "焊缝高度 hf（mm）");
        // 吊索与水平方向的夹角 α（°）
        BigDecimal alpha = DecimalUtils.parseBigDecimal(bo.getLoadAngle(), "吊索与水平方向的夹角 α（°）");
        // 材料屈服强度 σs（MPa）
        BigDecimal yieldStrength = DecimalUtils.parseBigDecimal(
            bo.getYieldStrength(),
            "材料屈服强度 σs"
        );

        // 将角度转换为弧度用于三角函数计算
        BigDecimal alphaRad = BigDecimal.valueOf(Math.toRadians(alpha.doubleValue()));

        // 计算cos(α)和sin(α)
        BigDecimal cosAlpha = BigDecimal.valueOf(Math.cos(alphaRad.doubleValue()));
        BigDecimal sinAlpha = BigDecimal.valueOf(Math.sin(alphaRad.doubleValue()));

        // 计算水平分力 Px = P × cos(α)（用于中间计算）
        BigDecimal Px = P.multiply(cosAlpha);
        BigDecimal pxRounded = DecimalUtils.roundToBigDecimal(Px);
        calResVo.setHorizontalForce(DecimalUtils.roundToString(pxRounded));

        // 计算垂直分力 Py = P × sin(α)（用于中间计算）
        BigDecimal Py = P.multiply(sinAlpha);
        BigDecimal pyRounded = DecimalUtils.roundToBigDecimal(Py);
        calResVo.setVerticalForce(DecimalUtils.roundToString(pyRounded));

        // ========== 一、吊耳的强度计算 ==========

        // ① I-I截面所受拉应力：σ = P_X / A_{I-I} = P × cos(α) / A_{I-I}
        // 首先需要计算 A_{I-I}，即最小截面处的截面积
        // ② 最小截面处的截面积：A_{I-I} = (L - D)δ
        BigDecimal widthMinusHole = L.subtract(D);
        BigDecimal A_I_I = widthMinusHole.multiply(delta);
        BigDecimal aIIRounded = DecimalUtils.roundToBigDecimal(A_I_I);
        calResVo.setMinSectionArea(DecimalUtils.roundToString(aIIRounded));

        // 计算 I-I截面所受拉应力：σ = P × cos(α) / A_{I-I}
        BigDecimal sigma = Px.divide(A_I_I, 10, RoundingMode.HALF_UP);
        BigDecimal sigmaRounded = DecimalUtils.roundToBigDecimal(sigma);
        calResVo.setSigma(DecimalUtils.roundToString(sigmaRounded));

        DPlateLiftingStepVo stepSigma = new DPlateLiftingStepVo();
        stepSigma.setStepName("一、吊耳的强度计算");
        stepSigma.setItemName("① I-I截面所受拉应力 σ");
        stepSigma.setFormula("σ = P_X / A_{I-I} = P × cos(α) / A_{I-I}");
        stepSigma.setResult(DecimalUtils.roundToString(sigmaRounded) + " MPa");
        stepSigma.setPassed(1);
        stepSigma.setAllowableValue("σ（待校核）");
        stepSigma.setRemark("I-I截面拉应力计算完成");
        resultList.add(stepSigma);

        // 添加截面积计算步骤
        DPlateLiftingStepVo stepArea = new DPlateLiftingStepVo();
        stepArea.setStepName("一、吊耳的强度计算");
        stepArea.setItemName("② 最小截面处的截面积 A_{I-I}");
        stepArea.setFormula("A_{I-I} = (L - D)δ");
        stepArea.setResult(DecimalUtils.roundToString(aIIRounded) + " mm²");
        stepArea.setPassed(1);
        stepArea.setAllowableValue("A_{I-I}");
        stepArea.setRemark("截面积计算完成");
        resultList.add(stepArea);

        // ③ 许用应力：[σ] = σs / n
        // σs 使用前端传入的材料屈服强度，n = 1.5
        BigDecimal allowableStress =
            yieldStrength.divide(
                SAFETY_FACTOR,
                10,
                RoundingMode.HALF_UP
            );
        BigDecimal allowableStressRounded = DecimalUtils.roundToBigDecimal(allowableStress);
        calResVo.setAllowableStress(DecimalUtils.roundToString(allowableStressRounded));

        DPlateLiftingStepVo stepAllowable = new DPlateLiftingStepVo();
        stepAllowable.setStepName("一、吊耳的强度计算");
        stepAllowable.setItemName("③ 许用应力 [σ]");
        stepAllowable.setFormula("[σ] = σs / n");
        stepAllowable.setResult(DecimalUtils.roundToString(allowableStressRounded) + " MPa");
        stepAllowable.setPassed(1);
        stepAllowable.setAllowableValue("[σ]");
        stepAllowable.setRemark("许用应力计算完成");
        resultList.add(stepAllowable);

        // ④ 强度验算：若 σ ≤ [σ]，满足要求；若 σ > [σ]，不满足要求
        boolean isPlatePassed = sigma.compareTo(allowableStress) <= 0;

        DPlateLiftingStepVo stepPlate = new DPlateLiftingStepVo();
        stepPlate.setStepName("一、吊耳的强度计算");
        stepPlate.setItemName("④ 强度验算");
        stepPlate.setFormula("σ ≤ [σ]");
        if (isPlatePassed) {
            stepPlate.setResult("σ = " + DecimalUtils.roundToString(sigmaRounded) + " MPa ≤ [σ] = " + DecimalUtils.roundToString(allowableStressRounded) + " MPa");
            stepPlate.setPassed(1);
            stepPlate.setRemark("满足要求");
        } else {
            stepPlate.setResult("σ = " + DecimalUtils.roundToString(sigmaRounded) + " MPa > [σ] = " + DecimalUtils.roundToString(allowableStressRounded) + " MPa");
            stepPlate.setPassed(0);
            stepPlate.setRemark("不满足要求");
        }
        stepPlate.setAllowableValue("[σ] = " + DecimalUtils.roundToString(allowableStressRounded) + " MPa");
        resultList.add(stepPlate);

        // ========== 二、吊耳焊缝强度计算 ==========

        // 计算焊缝长度：Lf = (L - 10) × 2
        // 说明：每条焊缝两端各减去5mm未焊透部分，共减10mm；共有2条焊缝
        BigDecimal singleWeldLength = L.subtract(new BigDecimal("10"));
        BigDecimal Lf = singleWeldLength.multiply(new BigDecimal("2"));
        BigDecimal lfRounded = DecimalUtils.roundToBigDecimal(Lf);

        // 计算 Σhf × Lf（两条焊缝的焊缝高度总和 × 焊缝长度）
        // Lf 已包含两条焊缝长度：Lf=(L-10)×2
        BigDecimal sigmaHfLf = hf.multiply(Lf);
        // ① 垂直焊缝方向强度应力：τNX = P × cos(α) / (0.7 × Σhf × Lf)
        BigDecimal denominatorNX = WELD_COEFFICIENT.multiply(sigmaHfLf);
        BigDecimal tauNX = Px.divide(denominatorNX, 10, RoundingMode.HALF_UP);
        BigDecimal tauNXRounded = DecimalUtils.roundToBigDecimal(tauNX);
        calResVo.setTauPerp(DecimalUtils.roundToString(tauNXRounded));

        DPlateLiftingStepVo stepTauNX = new DPlateLiftingStepVo();
        stepTauNX.setStepName("二、吊耳焊缝强度计算");
        stepTauNX.setItemName("① 垂直焊缝方向强度应力 τNX");
        stepTauNX.setFormula("τNX = P × cos(α) / (0.7 × Σhf × Lf)");
        stepTauNX.setResult(DecimalUtils.roundToString(tauNXRounded) + " MPa");
        stepTauNX.setPassed(1);
        stepTauNX.setAllowableValue("τNX（待合成）");
        stepTauNX.setRemark("垂直焊缝方向强度应力计算完成");
        resultList.add(stepTauNX);

        // ② 平行焊缝方向强度应力：τNY = P × sin(α) / (0.7 × Σhf × Lf)
        BigDecimal tauNY = Py.divide(denominatorNX, 10, RoundingMode.HALF_UP);
        BigDecimal tauNYRounded = DecimalUtils.roundToBigDecimal(tauNY);
        calResVo.setTauPar(DecimalUtils.roundToString(tauNYRounded));

        DPlateLiftingStepVo stepTauNY = new DPlateLiftingStepVo();
        stepTauNY.setStepName("二、吊耳焊缝强度计算");
        stepTauNY.setItemName("② 平行焊缝方向强度应力 τNY");
        stepTauNY.setFormula("τNY = P × sin(α) / (0.7 × Σhf × Lf)");
        stepTauNY.setResult(DecimalUtils.roundToString(tauNYRounded) + " MPa");
        stepTauNY.setPassed(1);
        stepTauNY.setAllowableValue("τNY（待合成）");
        stepTauNY.setRemark("平行焊缝方向强度应力计算完成");
        resultList.add(stepTauNY);

        // ③ 焊缝强度：τN = √(τNX² + τNY²)
        BigDecimal tauNXSq = tauNX.multiply(tauNX);
        BigDecimal tauNYSq = tauNY.multiply(tauNY);
        double tauNSqSum = tauNXSq.add(tauNYSq).doubleValue();
        BigDecimal tauN = new BigDecimal(Math.sqrt(tauNSqSum)).setScale(10, RoundingMode.HALF_UP);
        BigDecimal tauNRounded = DecimalUtils.roundToBigDecimal(tauN);
        calResVo.setTau(DecimalUtils.roundToString(tauNRounded));

        DPlateLiftingStepVo stepTauN = new DPlateLiftingStepVo();
        stepTauN.setStepName("二、吊耳焊缝强度计算");
        stepTauN.setItemName("③ 焊缝强度 τN");
        stepTauN.setFormula("τN = √(τNX² + τNY²)");
        stepTauN.setResult(DecimalUtils.roundToString(tauNRounded) + " MPa");
        stepTauN.setPassed(1);
        stepTauN.setAllowableValue("τN（待校核）");
        stepTauN.setRemark("焊缝强度计算完成");
        resultList.add(stepTauN);

        // 计算焊缝许用剪应力：[τR] = 0.85 × 0.7 × [σ]
        BigDecimal weldAllowableFactor = new BigDecimal("0.85").multiply(WELD_COEFFICIENT);
        BigDecimal allowableShearStress = allowableStress.multiply(weldAllowableFactor);
        BigDecimal allowableShearStressRounded = DecimalUtils.roundToBigDecimal(allowableShearStress);
        calResVo.setAllowableShearStress(DecimalUtils.roundToString(allowableShearStressRounded));

        // ④ 焊缝强度验算：若 τN ≤ [τR]，则满足要求；若 τN > [τR]，则不满足要求
        boolean isWeldPassed = tauN.compareTo(allowableShearStress) <= 0;

        DPlateLiftingStepVo stepWeld = new DPlateLiftingStepVo();
        stepWeld.setStepName("二、吊耳焊缝强度计算");
        stepWeld.setItemName("④ 焊缝强度验算");
        stepWeld.setFormula("τN ≤ [τR]（其中[τR] = 0.85 × 0.7 × [σ]）");
        if (isWeldPassed) {
            stepWeld.setResult("τN = " + DecimalUtils.roundToString(tauNRounded) + " MPa ≤ [τR] = " + DecimalUtils.roundToString(allowableShearStressRounded) + " MPa");
            stepWeld.setPassed(1);
            stepWeld.setRemark("满足要求");
        } else {
            stepWeld.setResult("τN = " + DecimalUtils.roundToString(tauNRounded) + " MPa > [τR] = " + DecimalUtils.roundToString(allowableShearStressRounded) + " MPa");
            stepWeld.setPassed(0);
            stepWeld.setRemark("不满足要求");
        }
        stepWeld.setAllowableValue("[τR] = " + DecimalUtils.roundToString(allowableShearStressRounded) + " MPa");
        resultList.add(stepWeld);

        // ========== 总体结论 ==========
        boolean allPassed = isPlatePassed && isWeldPassed;
        resultVo.setSteps(resultList);
        resultVo.setPassed(allPassed ? 1 : 0);
    }

    /** 下载板式吊耳计算书 */
    @Override
    public byte[] downloadPlateLifting(DPlateLiftingBo bo) throws Exception {
        // 1. 调用已有的计算接口，拿到全量计算结果 vo
        DPlateLiftingCalResVo vo = calculateForExport(bo);

        // 2. 组装数据模型（使用 Hutool 将 bo 和 vo 扁平化合并）
        Map<String, Object> dataModel = new HashMap<>();
        dataModel.putAll(DecimalUtils.beanToMapByFields(bo));
        dataModel.putAll(DecimalUtils.beanToMapByFields(vo));

        // 3. 使用 poi-tl 进行渲染
        com.deepoove.poi.XWPFTemplate template = null;
        java.io.InputStream inputStream = null;
        java.io.ByteArrayOutputStream outputStream = null;

        try {
            org.springframework.core.io.ClassPathResource resource =
                new org.springframework.core.io.ClassPathResource("template/lifting/BanSiear137-板式吊耳.docx");
            inputStream = resource.getInputStream();
            outputStream = new java.io.ByteArrayOutputStream();

            template = com.deepoove.poi.XWPFTemplate.compile(inputStream).render(dataModel);
            template.write(outputStream);

            return outputStream.toByteArray();
        } finally {
            if (template != null) {
                template.close();
            }
            if (inputStream != null) {
                inputStream.close();
            }
            if (outputStream != null) {
                outputStream.close();
            }
        }
    }
}
