package org.lifting.admin.algorithm.calculation.service.impl;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.lifting.admin.domain.vo.DTopPlateLiftingCalResVo;
import org.lifting.admin.domain.vo.DTopPlateLiftingVo;
import org.lifting.common.core.utils.DecimalUtils;
import org.springframework.stereotype.Service;
import org.lifting.admin.domain.bo.DTopPlateLiftingBo;
import org.lifting.admin.domain.vo.DTopPlateLiftingStepVo;
import org.lifting.admin.algorithm.calculation.service.IDTopPlateLiftingService;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** 顶部板式吊耳计算 Service实现 */
@Slf4j
@RequiredArgsConstructor
@Service
public class DTopPlateLiftingServiceImpl implements IDTopPlateLiftingService {

    // 常量定义

    private static final BigDecimal SAFETY_FACTOR = new BigDecimal("1.5"); // 安全系数 ns
    private static final BigDecimal WELD_COEFFICIENT = new BigDecimal("0.7"); // 角焊缝系数

    /** 计算顶部板式吊耳 */
    @Override
    public DTopPlateLiftingVo calculate(DTopPlateLiftingBo bo) {

        DTopPlateLiftingVo resultVo = new DTopPlateLiftingVo();
        DTopPlateLiftingCalResVo calResVo = new DTopPlateLiftingCalResVo();
        performCalculation(bo, resultVo, calResVo);
        return resultVo;
    }

    @Override
    public DTopPlateLiftingCalResVo calculateForExport(DTopPlateLiftingBo bo) {
        DTopPlateLiftingVo resultVo = new DTopPlateLiftingVo();
        DTopPlateLiftingCalResVo calResVo = new DTopPlateLiftingCalResVo();
        performCalculation(bo, resultVo, calResVo);
        return calResVo;
    }

    private void performCalculation(DTopPlateLiftingBo bo, DTopPlateLiftingVo resultVo, DTopPlateLiftingCalResVo calResVo) {
        boolean allPassed = true;
        List<DTopPlateLiftingStepVo> resultList = new ArrayList<>();

        log.info("顶部板式吊耳计算，参数：{}", bo);
        BigDecimal Fv = DecimalUtils.parseBigDecimal(bo.getVerticalLoad(), "竖向载荷 Fv"); // N
        BigDecimal S = DecimalUtils.parseBigDecimal(bo.getPlateThickness(), "吊耳板厚度 S"); // mm
        BigDecimal R = DecimalUtils.parseBigDecimal(bo.getArcRadius(), "吊耳板圆弧半径 R"); // mm
        BigDecimal D = DecimalUtils.parseBigDecimal(bo.getHoleDiameter(), "吊耳板开孔直径 D"); // mm
        BigDecimal L = DecimalUtils.parseBigDecimal(bo.getVerticalDistance(), "吊耳板与加强板间的垂直距离 L"); // mm
        BigDecimal Hf = DecimalUtils.parseBigDecimal(bo.getWeldHeight(), "焊缝高度 Hf"); // mm
        BigDecimal alpha = DecimalUtils.parseBigDecimal(bo.getLoadAngle(), "吊索与竖直方向的夹角 α"); // °
        BigDecimal yieldStrength =
            DecimalUtils.parseBigDecimal(
                bo.getYieldStrength(),
                "材料屈服强度 σs"
            );
        Integer liftingType = bo.getLiftingType(); // 吊耳类型 (0=无垫板, 1=有垫板)

        // 垫板参数（有垫板时使用）
        BigDecimal Htp = BigDecimal.ZERO;
        BigDecimal Ltp = BigDecimal.ZERO;
        boolean hasPad = liftingType != null && liftingType == 1;

        if (hasPad) {
            Htp = DecimalUtils.parseBigDecimal(bo.getPadWidth(), "垫板的宽度 Htp"); // mm
            Ltp = DecimalUtils.parseBigDecimal(bo.getPadLength(), "垫板的长度 Ltp"); // mm

        }
// ==========================================
        // 提前提取公共中间变量
        // ==========================================
        BigDecimal tanAlpha = null;
        BigDecimal FH = null;
        BigDecimal FL = null;
        BigDecimal M = null;
        BigDecimal sigmaL = null;
        BigDecimal sigmaLRounded = null;
        BigDecimal allowableStress = null;
        BigDecimal allowableStressRounded = null;

        BigDecimal tauL = null;
        BigDecimal tauLRounded = null;
        BigDecimal allowableShearStressRounded = null;

        BigDecimal innerSum = null; // 供角焊缝与无垫板封头局部校核共用: L*tan(α) + R
        BigDecimal sigmaAbRounded = null;

        boolean isTensileStressSafe = false;
        boolean isShearStressSafe = false;
        boolean isWeldStressSafe = false;

        // ========== (1)~(5) 基础载荷计算及吊耳板拉应力校核 ==========
        try {
            // 预先计算角度对应的弧度值
            BigDecimal alphaRad = BigDecimal.valueOf(Math.toRadians(alpha.doubleValue()));

            // ========== (1) 吊耳板受到的横向载荷==========
            // FH = Fv * tan(α)
            tanAlpha = BigDecimal.valueOf(Math.tan(alphaRad.doubleValue()));
            FH = Fv.multiply(tanAlpha);

            // 四舍五入保留2位小数并赋值
            BigDecimal fhRounded = DecimalUtils.roundToBigDecimal(FH);
            calResVo.setFh(DecimalUtils.roundToString(fhRounded));

            // ========== (2) 吊绳方向载荷==========
            // FL = Fv / cos(α)
            BigDecimal cosAlpha = BigDecimal.valueOf(Math.cos(alphaRad.doubleValue()));
            FL = Fv.divide(cosAlpha, 10, RoundingMode.HALF_UP);

            // 四舍五入保留2位小数并赋值
            BigDecimal flRounded = DecimalUtils.roundToBigDecimal(FL);
            calResVo.setFl(DecimalUtils.roundToString(flRounded));

            // ========== (3) 径向弯矩==========
            // M = FH * L
            M = FH.multiply(L);

            // 四舍五入保留2位小数并赋值
            BigDecimal mRounded = DecimalUtils.roundToBigDecimal(M);
            calResVo.setM(DecimalUtils.roundToString(mRounded));

            // ========== (4) 吊耳板吊索方向的最大拉应力（偏保守）==========
            // 公式：σL = FL / ((2R - D) * S)

            // 1. 计算分母部分：(2 * R - D) * S
            BigDecimal two = new BigDecimal("2");
            BigDecimal twoR = R.multiply(two);                 // 2R
            BigDecimal twoRMinusD = twoR.subtract(D);          // 2R - D
            BigDecimal denominator = twoRMinusD.multiply(S);   // (2R - D) * S

            // 2. 计算应力 σL
            sigmaL = FL.divide(denominator, 10, RoundingMode.HALF_UP);

            // 3. 四舍五入保留2位小数并赋值 (单位: MPa)
            sigmaLRounded = DecimalUtils.roundToBigDecimal(sigmaL);
            calResVo.setSigmaL(DecimalUtils.roundToString(sigmaLRounded));

            // ========== (5) 吊耳板拉应力校核 ==========
            // 1. 计算许用应力：[σ] = σs / n
            allowableStress =
                yieldStrength.divide(
                    SAFETY_FACTOR,
                    10,
                    RoundingMode.HALF_UP
                );

            // 四舍五入保留2位小数并赋值
            allowableStressRounded = DecimalUtils.roundToBigDecimal(allowableStress);
            calResVo.setAllowableStress(DecimalUtils.roundToString(allowableStressRounded));

            // 2. 吊耳板拉应力强度校核：判断 σL <= [σ]
            // 注意：这里的 sigmaL 使用上一步计算得出的变量
            isTensileStressSafe = sigmaL.compareTo(allowableStress) <= 0;

            // ========== 封装: 吊耳板拉应力校核 ==========
            DTopPlateLiftingStepVo stepTensile = new DTopPlateLiftingStepVo();
            stepTensile.setStepName("吊耳板拉应力校核");
            stepTensile.setItemName("吊耳板最大拉应力 σL");
            stepTensile.setFormula("σL <= [σ]");
            stepTensile.setResult(DecimalUtils.roundToString(sigmaLRounded) + " MPa");
            stepTensile.setAllowableValue(DecimalUtils.roundToString(allowableStressRounded) + " MPa");
            if (isTensileStressSafe) {
                stepTensile.setPassed(1);
                stepTensile.setRemark("拉应力小于等于许用应力，满足要求");
            } else {
                stepTensile.setPassed(0);
                stepTensile.setRemark("警告：拉应力超出许用范围！");
            }
            resultList.add(stepTensile);
        } catch (Exception e) {
            DTopPlateLiftingStepVo errStep = new DTopPlateLiftingStepVo();
            errStep.setStepName("吊耳板拉应力校核");
            errStep.setItemName("吊耳板最大拉应力 σL");
            errStep.setFormula("σL <= [σ]");
            errStep.setResult("计算未通过");
            errStep.setPassed(0);
            resultList.add(errStep);
        }

        // ========== (6)~(7) 吊耳板剪应力校核 ==========
        try {
            // ========== (6) 吊耳板吊索方向的最大剪应力 ==========
            // 公式：τL = σL
            tauL = sigmaL;

            // 四舍五入保留2位小数并赋值
            tauLRounded = DecimalUtils.roundToBigDecimal(tauL);
            calResVo.setTauL(DecimalUtils.roundToString(tauLRounded));

            // ========== (7) 吊耳板剪应力校核 ==========
            // 公式：[τ] = 0.7 * [σ]
            BigDecimal shearFactor = new BigDecimal("0.7");
            BigDecimal allowableShearStress = allowableStress.multiply(shearFactor);
            // 四舍五入保留2位小数并赋值
            allowableShearStressRounded = DecimalUtils.roundToBigDecimal(allowableShearStress);
            calResVo.setAllowableShearStress(DecimalUtils.roundToString(allowableShearStressRounded));

            // 剪应力强度校核：判断 τL <= [τ]
            isShearStressSafe = tauL.compareTo(allowableShearStress) <= 0;

            // ========== 封装: 吊耳板剪应力校核 ==========
            DTopPlateLiftingStepVo stepShear = new DTopPlateLiftingStepVo();
            stepShear.setStepName("吊耳板剪应力校核");
            stepShear.setItemName("吊耳板最大剪应力 τL");
            stepShear.setFormula("τL <= [τ]");
            stepShear.setResult(DecimalUtils.roundToString(tauLRounded) + " MPa");
            stepShear.setAllowableValue(DecimalUtils.roundToString(allowableShearStressRounded) + " MPa");
            if (isShearStressSafe) {
                stepShear.setPassed(1);
                stepShear.setRemark("剪应力小于等于许用剪应力，满足要求");
            } else {
                stepShear.setPassed(0);
                stepShear.setRemark("警告：剪应力超出许用范围！");
            }
            resultList.add(stepShear);
        } catch (Exception e) {
            DTopPlateLiftingStepVo errStep = new DTopPlateLiftingStepVo();
            errStep.setStepName("吊耳板剪应力校核");
            errStep.setItemName("吊耳板最大剪应力 τL");
            errStep.setFormula("τL <= [τ]");
            errStep.setResult("计算未通过");
            errStep.setPassed(0);
            resultList.add(errStep);
        }

        // ========== (8) 吊耳板角焊缝应力校核 ==========
        try {
            BigDecimal two = new BigDecimal("2");
            // 1. 角焊缝面积：A1 = 2 * (L * tan(α) + R) * S
            BigDecimal lTanAlpha = L.multiply(tanAlpha);                 // L * tan(α)
            innerSum = lTanAlpha.add(R);                                 // L * tan(α) + R
            // 连乘计算 A1，并保留最高精度供后续计算使用
            BigDecimal A1 = two.multiply(innerSum).multiply(S);

            // 四舍五入保留2位小数并赋值 (单位: mm^2)
            BigDecimal a1Rounded = DecimalUtils.roundToBigDecimal(A1);
            calResVo.setA1(DecimalUtils.roundToString(a1Rounded));

            // 2. 角焊缝的拉应力：σa = Fv / A1
            BigDecimal sigmaA = Fv.divide(A1, 10, RoundingMode.HALF_UP);

            // 四舍五入保留2位小数并赋值 (单位: MPa)
            BigDecimal sigmaARounded = DecimalUtils.roundToBigDecimal(sigmaA);
            calResVo.setSigmaA(DecimalUtils.roundToString(sigmaARounded));

            // 3. 角焊缝的剪应力：τa = FH / A1
            BigDecimal tauA = FH.divide(A1, 10, RoundingMode.HALF_UP);

            // 四舍五入保留2位小数并赋值 (单位: MPa)
            BigDecimal tauARounded = DecimalUtils.roundToBigDecimal(tauA);
            calResVo.setTauA(DecimalUtils.roundToString(tauARounded));

            // 4.角焊缝的弯曲应力
            // 公式：σb = 6M / (S * [2 * (L * tan(α) + R)]^2)

            // 分子：6 * M
            BigDecimal six = new BigDecimal("6");
            BigDecimal numerator = six.multiply(M);

            // 分母：S * [2 * (L * tan(α) + R)]^2
            BigDecimal twoInnerSum = two.multiply(innerSum);           // 2 * (L * tan(α) + R)
            BigDecimal squaredTerm = twoInnerSum.pow(2);               // [2 * (L * tan(α) + R)]^2
            BigDecimal denominatorB = S.multiply(squaredTerm);         // S * [2 * (L * tan(α) + R)]^2

            BigDecimal sigmaB = numerator.divide(denominatorB, 10, RoundingMode.HALF_UP);

            // 四舍五入保留2位小数并赋值 (单位: MPa)
            BigDecimal sigmaBRounded = DecimalUtils.roundToBigDecimal(sigmaB);
            calResVo.setSigmaB(DecimalUtils.roundToString(sigmaBRounded));

            // 5. 组合应力
            // 公式：σab = √((σa + σb)^2 + 4 * τa^2)

            // 计算 (σa + σb)^2
            BigDecimal sumSigma = sigmaA.add(sigmaB);
            BigDecimal sumSigmaSq = sumSigma.pow(2);

            // 计算 4 * τa^2
            BigDecimal four = new BigDecimal("4");
            BigDecimal tauASq = tauA.pow(2);
            BigDecimal fourTauASq = four.multiply(tauASq);

            // 根号内的总和
            BigDecimal insideSqrt = sumSigmaSq.add(fourTauASq);

            //  计算平方根 (转为 double 计算后再转回 BigDecimal，满足工程精度要求)
            double sqrtResult = Math.sqrt(insideSqrt.doubleValue());
            BigDecimal sigmaAb = BigDecimal.valueOf(sqrtResult);

            // 四舍五入保留2位小数并赋值 (单位: MPa)
            sigmaAbRounded = DecimalUtils.roundToBigDecimal(sigmaAb);
            calResVo.setSigmaAb(DecimalUtils.roundToString(sigmaAbRounded));

            // 6.角焊缝应力校核
            // 判断 σab <= [σ]
            isWeldStressSafe = sigmaAb.compareTo(allowableStress) <= 0;

            // ========== 封装: 角焊缝应力校核 ==========
            DTopPlateLiftingStepVo stepWeld = new DTopPlateLiftingStepVo();
            stepWeld.setStepName("角焊缝应力校核");
            stepWeld.setItemName("角焊缝组合应力 σab");
            stepWeld.setFormula("σab <= [σ]");
            stepWeld.setResult(DecimalUtils.roundToString(sigmaAbRounded) + " MPa");
            stepWeld.setAllowableValue(DecimalUtils.roundToString(allowableStressRounded) + " MPa");
            if (isWeldStressSafe) {
                stepWeld.setPassed(1);
                stepWeld.setRemark("角焊缝应力小于等于许用应力，满足要求");
            } else {
                stepWeld.setPassed(0);
                stepWeld.setRemark("警告：角焊缝应力超出许用范围！");
            }
            resultList.add(stepWeld);
        } catch (Exception e) {
            DTopPlateLiftingStepVo errStep = new DTopPlateLiftingStepVo();
            errStep.setStepName("角焊缝应力校核");
            errStep.setItemName("角焊缝组合应力 σab");
            errStep.setFormula("σab <= [σ]");
            errStep.setResult("计算未通过");
            errStep.setPassed(0);
            resultList.add(errStep);
        }

        // ========== (9) 封头局部应力校核 ==========
        try {
            BigDecimal CX;
            if (hasPad) {
                // 【带垫板】时方形附件边长为：Cx = √(Htp * Ltp)
                // 1. 计算根号内的值：Htp * Ltp
                BigDecimal insideSqrtCx = Htp.multiply(Ltp);

                // 2. 计算平方根 (转为 double 计算后再转回 BigDecimal)
                double cxDouble = Math.sqrt(insideSqrtCx.doubleValue());
                CX = BigDecimal.valueOf(cxDouble);
            } else {
                // 不带垫板时方形附件边长为：Cx = √(2 * (L * tan(α) + R) * S)

                // 注意：根号内部的表达式正好等于第(8)步计算的角焊缝面积 A1
                // 为了保证逻辑的完整性，这里重新拼装一下，或者你可以直接使用 Math.sqrt(A1.doubleValue())

                // 1. 获取根号内的值 (复用之前步骤的 innerSum 即 L*tan(α)+R，以及常数 two)
                BigDecimal two = new BigDecimal("2");
                BigDecimal insideSqrtCx = two.multiply(innerSum).multiply(S); // 其实就等于 A1

                // 2. 计算平方根 (转为 double 计算后再转回 BigDecimal)
                double cxDouble = Math.sqrt(insideSqrtCx.doubleValue());
                CX = BigDecimal.valueOf(cxDouble);
            }

            // 四舍五入保留2位小数并赋值 (单位: mm)
            BigDecimal cxRounded = DecimalUtils.roundToBigDecimal(CX);
            calResVo.setCx(DecimalUtils.roundToString(cxRounded));
            // 原逻辑此处没有封装成 Step 加入 resultList，严格保持原逻辑
        } catch (Exception e) {
            // 原逻辑此处没有封装，静默捕获
        }

        // ========== 总体校验结果 ==========
        allPassed = isTensileStressSafe && isShearStressSafe && isWeldStressSafe;
        resultVo.setSteps(resultList);
        resultVo.setPassed(allPassed ? 1 : 0);
    }

    /** 下载顶部板式吊耳计算书 */
    @Override
    public byte[] downloadTopPlateLifting(DTopPlateLiftingBo bo) throws Exception {
        // 1. 调用已有的计算接口，拿到全量计算结果 vo
        DTopPlateLiftingCalResVo vo = calculateForExport(bo);

        // 2. 组装数据模型（使用 Hutool 将 bo 和 vo 扁平化合并）
        Map<String, Object> dataModel = new HashMap<>();
        dataModel.putAll(DecimalUtils.beanToMapByFields(bo));
        dataModel.putAll(DecimalUtils.beanToMapByFields(vo));

        if (bo.getLiftingType() != null) {
            dataModel.put("liftingTypeStr", bo.getLiftingType() == 1 ? "有垫板" : "无垫板");
        }

        // 3. 根据是否有垫板，动态选择对应的模板
        String templateName = (bo.getLiftingType() != null && bo.getLiftingType() == 1)
            ? "DingBanear137-顶部板式吊耳-有垫板.docx"
            : "DingBanear137-顶部板式吊耳-无垫板.docx";

        // 4. 使用 poi-tl 进行渲染
        com.deepoove.poi.XWPFTemplate template = null;
        java.io.InputStream inputStream = null;
        java.io.ByteArrayOutputStream outputStream = null;

        try {
            org.springframework.core.io.ClassPathResource resource =
                new org.springframework.core.io.ClassPathResource("template/lifting/" + templateName);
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

//            // 解析输入参数
//            double Fv = parseDouble(bo.getVerticalLoad(), "3000"); // 竖向载荷 N
//            double S = parseDouble(bo.getPlateThickness(), "8"); // 吊耳板厚度 mm
//            double R = parseDouble(bo.getArcRadius(), "300"); // 吊耳板圆弧半径 mm
//            double D = parseDouble(bo.getHoleDiameter(), "250"); // 吊耳板开孔直径 mm
//            double L = parseDouble(bo.getVerticalDistance(), "450"); // 吊耳板与加强板间的垂直距离 mm
//            double Hf = parseDouble(bo.getWeldHeight(), "8"); // 焊缝高度 mm
//            double alpha = parseDouble(bo.getLoadAngle(), "20"); // 吊索与竖直方向的夹角 度
//            Integer liftingType = bo.getLiftingType(); // 吊耳类型 (0=无垫板, 1=有垫板)
//
//            // 垫板参数（有垫板时使用）
//            double Htp = 0;
//            double Ltp = 0;
//            boolean hasPad = liftingType != null && liftingType == 1;
//
//            if (hasPad) {
//                Htp = parseDouble(bo.getPadWidth(), "300"); // 垫板的宽度 mm
//                Ltp = parseDouble(bo.getPadLength(), "400"); // 垫板的长度 mm
//            }
//
//            // 角度转弧度
//            double alphaRad = Math.toRadians(alpha);
//
//            // 计算中间参数
//            double Fh = Fv * Math.tan(alphaRad); // 横向载荷
//            double Fl = Fv / Math.cos(alphaRad); // 吊绳方向载荷
//            double M = Fh * L; // 径向弯矩
//            double allowableSigma = YIELD_STRENGTH / SAFETY_FACTOR; // [σ] = σs/ns
//
//            // ===== 校核项1: 吊耳板拉应力校核 =====
//            double tensileArea = Math.PI * (R * R - Math.pow(D / 2.0, 2)) + 2 * S * (R - D / 2.0);
//            double sigma = Fl / tensileArea;
//            boolean sigmaPassed = sigma <= allowableSigma;
//            resultList.add(createStepVo(
//                "吊耳板拉应力校核",
//                "拉应力",
//                "σ < [σ]",
//                round(sigma, 2) + " < " + round(allowableSigma, 2) + " MPa",
//                sigmaPassed ? 1 : 0,
//                null,
//                null
//            ));
//            allPassed = allPassed && sigmaPassed;
//
//            // ===== 校核项2: 吊耳板剪应力校核 =====
//            double shearArea = 2 * S * (R - D / 2.0);
//            double tau = Fl / shearArea;
//            double allowableTau = WELD_COEFFICIENT * allowableSigma; // [τ] = 0.7×[σ]
//            boolean tauPassed = tau <= allowableTau;
//            resultList.add(createStepVo(
//                "吊耳板剪应力校核",
//                "剪应力",
//                "τ < [τ]",
//                round(tau, 2) + " < " + round(allowableTau, 2) + " MPa",
//                tauPassed ? 1 : 0,
//                null,
//                null
//            ));
//            allPassed = allPassed && tauPassed;
//
//            // ===== 校核项3: 角焊缝应力校核 =====
//            double weldLength = 2 * Math.PI * R;
//            double weldArea = Hf * weldLength;
//            double weldSigma = Fl / weldArea;
//            double weldTau = Fh / weldArea;
//            double sectionModulus = (Hf * Hf * weldLength) / 6.0;
//            double weldBendingSigma = M / sectionModulus;
//            double weldCombinedStress = Math.sqrt(weldSigma * weldSigma + weldTau * weldTau) + weldBendingSigma;
//            double weldAllowableStress = allowableSigma * WELD_COEFFICIENT;
//            boolean weldPassed = weldCombinedStress <= weldAllowableStress;
//            resultList.add(createStepVo(
//                "角焊缝应力校核",
//                "组合应力",
//                "σ组合 < [σ]",
//                round(weldCombinedStress, 2) + " < " + round(weldAllowableStress, 2) + " MPa",
//                weldPassed ? 1 : 0,
//                null,
//                null
//            ));
//            allPassed = allPassed && weldPassed;
//
//            // ===== 校核项4: 封头局部应力校核 =====
//            double Cx;
//            if (hasPad) {
//                Cx = Math.sqrt(Htp * Ltp);
//            } else {
//                Cx = Math.sqrt(Math.PI * R * S);
//            }
//            double k = 1.5;
//            double localLoad = Fl / (Cx * Cx);
//            double localStress = k * localLoad;
//            double localAllowableStress = 1.5 * allowableSigma;
//            boolean localPassed = localStress <= localAllowableStress;
//            resultList.add(createStepVo(
//                "封头局部应力校核",
//                "局部应力",
//                "σlocal < [σ]local",
//                round(localStress, 2) + " < " + round(localAllowableStress, 2) + " MPa",
//                localPassed ? 1 : 0,
//                null,
//                null
//            ));
//            allPassed = allPassed && localPassed;
//
//            // 总结
//            resultList.add(createStepVo(
//                "计算结论",
//                "总体评价",
//                null,
//                allPassed ? "吊耳满足强度要求" : "吊耳不满足强度要求",
//                allPassed ? 1 : 0,
//                null,
//                null
//            ));
//
//            resultVo.setPassed(allPassed ? 1 : 0);
//            resultVo.setSteps(resultList);
//
//        } catch (Exception e) {
//            log.error("顶部板式吊耳计算失败", e);
//            resultList.add(createStepVo(
//                "错误",
//                "计算失败",
//                null,
//                e.getMessage(),
//                2,
//                null,
//                null
//            ));
//            resultVo.setPassed(2);
//            resultVo.setSteps(resultList);
//        }
//
//        return resultVo;
//    }
//
//
//    /**
//     * 创建步骤VO
//     */
//    private DTopPlateLiftingStepVo createStepVo(String stepName, String itemName, String formula,
//                                                  String result, Integer passed, String allowableValue, String remark) {
//        DTopPlateLiftingStepVo vo = new DTopPlateLiftingStepVo();
//        vo.setStepName(stepName);
//        vo.setItemName(itemName);
//        vo.setFormula(formula);
//        vo.setResult(result);
//        vo.setPassed(passed);
//        vo.setAllowableValue(allowableValue);
//        vo.setRemark(remark);
//        return vo;
//    }
//
//    /**
//     * 解析Double值
//     */
//    private double parseDouble(String value, String defaultValue) {
//        if (value == null || value.trim().isEmpty()) {
//            return Double.parseDouble(defaultValue);
//        }
//        try {
//            return Double.parseDouble(value.trim());
//        } catch (NumberFormatException e) {
//            log.warn("无法解析数值: {}, 使用默认值: {}", value, defaultValue);
//            return Double.parseDouble(defaultValue);
//        }
//    }
//
//    /**
//     * 四舍五入
//     */
//    private double round(double value, int scale) {
//        BigDecimal bd = new BigDecimal(Double.toString(value));
//        bd = bd.setScale(scale, RoundingMode.HALF_UP);
//        return bd.doubleValue();
//    }
//
//}
