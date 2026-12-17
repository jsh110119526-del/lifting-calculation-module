package org.lifting.admin.algorithm.calculation.service.impl;

import com.deepoove.poi.XWPFTemplate;
import com.deepoove.poi.config.Configure;
import com.deepoove.poi.config.ConfigureBuilder;
import com.deepoove.poi.data.DocxRenderData;
import com.deepoove.poi.policy.DocxRenderPolicy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.apache.poi.xwpf.usermodel.XWPFTable;
import org.lifting.admin.domain.bo.LugCalBo;
import org.lifting.admin.domain.vo.BalanceBeamStepVo;
import org.lifting.admin.domain.vo.LugCalResVo;
import org.lifting.admin.domain.vo.LugCalVo;
import org.lifting.admin.algorithm.calculation.service.ILugCalService;
import org.lifting.admin.service.impl.Wrc297CoefficientService;
import org.lifting.common.core.utils.DecimalUtils;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;

/** 吊耳校核计算 Service实现 */
@Slf4j
@RequiredArgsConstructor
@Service
public class LugCalServiceImpl implements ILugCalService {

    private static final String TEMPLATE_BASE = "template/lug/";
    private static final BigDecimal THRESHOLD = new BigDecimal("0.7");
    private static final BigDecimal SIX = new BigDecimal("6");
    private static final BigDecimal PI = new BigDecimal(String.valueOf(Math.PI));
    private static final BigDecimal TWO = new BigDecimal("2");

    private final Wrc297CoefficientService wrc297Service;

    @Override
    public LugCalVo calculate(LugCalBo bo) {
        LugCalVo resultVo = new LugCalVo();
        LugCalResVo calResVo = new LugCalResVo();
        performCalculation(bo, resultVo, calResVo);
        return resultVo;
    }

    private LugCalResVo calculateForExport(LugCalBo bo) {
        LugCalVo resultVo = new LugCalVo();
        LugCalResVo calResVo = new LugCalResVo();
        performCalculation(bo, resultVo, calResVo);
        return calResVo;
    }

    /**
     * 核心计算方法，按顺序调用5大模块
     */
    private void performCalculation(LugCalBo bo, LugCalVo resultVo, LugCalResVo calResVo) {
        log.info("吊耳校核计算，lugCategory={}, plateSubType={}, mainLugForceDir={}, mainLugTangType={}",
            bo.getLugCategory(), bo.getPlateSubType(), bo.getMainLugForceDir(), bo.getMainLugTangType());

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

        // 销轴校核 —— 仅吊盖
        if ("hang".equals(bo.getLugCategory())) {
            try {
                calcSpindleCheck(bo, steps, calResVo);
            } catch (Exception e) {
                log.warn("销轴校核计算失败", e);
                steps.add(createStep(
                    "销轴校核",
                    "销轴强度校核",
                    "",
                    "计算失败",
                    0,
                    null,
                    "计算异常: " + e.getMessage()
                ));
            }
        }
        // 模块5: 局部应力
        try {
            calcLocalStress(bo, steps, calResVo);
        } catch (Exception e) {
            log.warn("模块5 局部应力计算失败", e);
            steps.add(createStep("局部应力", "局部应力", "", "计算失败", 0, null,
                "计算异常: " + e.getMessage()));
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

    // ==================== 5大计算模块 ====================

    /**
     * 模块1: 结构参数 — 透传输入参数到 ResVo
     */
    private void calcStructuralParams(LugCalBo bo, List<BalanceBeamStepVo> steps, LugCalResVo calResVo) {
        String template = getStructuralTemplate(bo);
        log.info("模块1 结构参数，模板: {}", template);

        // 透传通用结构参数
        calResVo.setM_dL1(bo.getM_dL1());
        calResVo.setM_dL2(bo.getM_dL2());
        calResVo.setM_dL3(bo.getM_dL3());
        calResVo.setM_dL4(bo.getM_dL4());
        calResVo.setM_dL5(bo.getM_dL5());
        // 溜尾：L6=耳板左边缘距离, L7=耳板右边缘距离；主吊耳：L6=翼板外边缘距离
        calResVo.setM_dL6("tail".equals(bo.getPlateSubType()) ? bo.getLugEdgeL() : bo.getM_dL6());
        calResVo.setM_dL7(bo.getLugEdgeR());
        calResVo.setM_dS(bo.getM_dS());
        calResVo.setM_dS2(bo.getM_dS2());
        calResVo.setM_dS3(bo.getM_dS3());
        calResVo.setM_dD(bo.getM_dD());
        calResVo.setM_dD1(
            "1".equals(bo.getHasReinforceRing())
                ? bo.getM_dD1()
                : null
        );
        calResVo.setM_dc(bo.getM_dc());
        calResVo.setM_dH(bo.getM_dH());
        calResVo.setM_dR(bo.getM_dR());
        if ("tubular".equals(bo.getLugCategory())) {
            calResVo.setM_dRigAngle(bo.getRopeAngle());
        } else {
            calResVo.setM_dRigAngle(bo.getM_dRigAngle());
        }
        calResVo.setM_dTheta(bo.getM_dTheta());
        calResVo.setM_dBeta(bo.getBetaAngle());
        calResVo.setEDistance(bo.getEccentricity());
        calResVo.setM_de(bo.getEccentricity());
        // 溜尾筋板参数
        calResVo.setM_dL8(bo.getRibDistL());
        calResVo.setM_dL9(bo.getRibDistR());
        calResVo.setM_dL11(bo.getRibLenR());
        calResVo.setM_dT5(bo.getRibWidthL());
        calResVo.setM_dT6(bo.getRibWidthR());
        calResVo.setM_dL10(bo.getRibLenL());
        calResVo.setM_dT1(bo.getM_dT1());
        calResVo.setM_dT2(bo.getM_dT2());
        calResVo.setM_dSlotH(bo.getM_dSlotH());
        calResVo.setM_dEarPadH(bo.getM_dEarPadH());
        calResVo.setM_dHeadH(bo.getM_dHeadH());
        calResVo.setM_dPadLen(bo.getM_dPadLen());
        calResVo.setM_dD2(bo.getM_dD2());
        calResVo.setM_dWebGap(bo.getM_dWebGap());
        calResVo.setM_dWebDist(bo.getM_dWebDist());

        // 管式吊耳参数 — 模板 {{m_dD0}} 在管式上下文中是管轴外径
        calResVo.setM_dL(bo.getRopeWidth());
        if ("tubular".equals(bo.getLugCategory())) {
            calResVo.setM_dD0(bo.getLugOuterDia()); // 管轴外径，用于结构参数表显示
        } else {
            // 管式：模板 {{m_dD0}} = 管轴外径；其他：= 设备外径(WRC297)
            calResVo.setM_dD0("tubular".equals(bo.getLugCategory())
                ? bo.getLugOuterDia() : bo.getM_dD0());
        }
        calResVo.setM_dS0(bo.getM_dS0());
        calResVo.setM_dS5(bo.getOuterRibThickness());
        calResVo.setM_db(bo.getOuterRibHeight());
        calResVo.setM_dn(bo.getBoltCount());
        calResVo.setM_dWeldingHeight(bo.getWeldLegHeight());
        calResVo.setM_dS1(bo.getReinfPlateThickness());

        steps.add(createStep("结构参数", "结构参数透传", "", "成功", 1, null, "模板: " + template));
    }

    /**
     * 模块2: 许用应力
     * 屈强比 < 0.7 → [σ] = σs / n
     * 屈强比 >= 0.7 → [σ] = (0.5×σs + 0.35×σb) / n
     */
    private void calcAllowableStress(LugCalBo bo, List<BalanceBeamStepVo> steps, LugCalResVo calResVo) {
        safeStep(steps, "许用应力", "许用拉应力 [σ]", "", () -> {
            BigDecimal yieldStr = DecimalUtils.parseBigDecimal(bo.getLugYieldStrength(), "屈服强度");
            BigDecimal tensileStr = DecimalUtils.parseBigDecimal(bo.getLugTensileStrength(), "抗拉强度");
            BigDecimal safetyValue = DecimalUtils.parseBigDecimal(bo.getSafetyFactor(), "安全系数");

            BigDecimal ratio = yieldStr.divide(tensileStr, 10, RoundingMode.HALF_UP);
            BigDecimal permitStress = calcPermitPullStress(yieldStr, tensileStr, safetyValue);
            BigDecimal permitCutStress = permitStress.divide(new BigDecimal("1.732"), 10, RoundingMode.HALF_UP);
            BigDecimal bearingStress = new BigDecimal("1.4").multiply(permitStress);

            calResVo.setLugMaterial(bo.getLugMaterial());
            calResVo.setDResistSTR(DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(tensileStr)));
            calResVo.setSubmitSTR(DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(yieldStr)));
            calResVo.setSafetyValue(DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(safetyValue)));
            calResVo.setSubResSTR(DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(ratio)));
            calResVo.setPermitPullStress(DecimalUtils.roundToString(permitStress));
            calResVo.setPermitCutStress(DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(permitCutStress)));
            calResVo.setBearingStress(DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(bearingStress)));

            // 弹性模量 + 支撑板许用压缩应力
            if (bo.getElasticModulus() != null && !bo.getElasticModulus().isEmpty()
                && bo.getM_dS3() != null && bo.getM_dc() != null) {
                calResVo.setE(bo.getElasticModulus());
                BigDecimal e = DecimalUtils.parseBigDecimal(bo.getElasticModulus(), "弹性模量");
                BigDecimal s3 = DecimalUtils.parseBigDecimal(bo.getM_dS3(), "支撑板厚度");
                BigDecimal dc = DecimalUtils.parseBigDecimal(bo.getM_dc(), "支撑板长度");
                BigDecimal plankStress = new BigDecimal("0.8225") // π²/12 ≈ 0.8225
                    .multiply(e)
                    .multiply(s3.divide(dc, 10, RoundingMode.HALF_UP).pow(2));
                calResVo.setPlankBearingStress(DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(plankStress)));
            }

            int templateIndex = getStressTemplateIndex(ratio);
            String template = getStressTemplate(bo, templateIndex);
            log.info("模块2 许用应力，屈强比={}, [σ]={} MPa, 模板: {}", ratio, permitStress, template);

            String formula = ratio.compareTo(THRESHOLD) < 0
                ? "[σ] = σs / n" : "[σ] = (0.5×σs + 0.35×σb) / n";
            steps.add(createStep("许用应力", "许用拉应力 [σ]",
                formula,
                DecimalUtils.roundToString(permitStress) + " MPa", 1,
                null, "屈强比=" + DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(ratio))));
        });
    }

    /**
     * 模块3: 截面性质
     */
    private void calcSectionProperties(LugCalBo bo, List<BalanceBeamStepVo> steps, LugCalResVo calResVo) {
        String template = getSectionTemplate(bo);
        log.info("模块3 截面性质，模板: {}", template);

        if ("plate".equals(bo.getLugCategory()) && "main".equals(bo.getPlateSubType())) {
            if ("1".equals(bo.getMainLugTangType())) {
                calcEnhancedPlateSection(bo, steps, calResVo);
            } else {
                calcMainLugSingleSection(bo, steps, calResVo);
            }
        } else if ("plate".equals(bo.getLugCategory()) && "tail".equals(bo.getPlateSubType())) {
            calcTailLugSection(bo, steps, calResVo);
        } else if ("hang".equals(bo.getLugCategory())) {
            calcCoverSection(bo, steps, calResVo);
        } else if ("tubular".equals(bo.getLugCategory())) {
            calcTubularSection(bo, steps, calResVo);
        }
    }

    /**
     * 模块4: 危险截面校核
     */
    private void calcCriticalSection(LugCalBo bo, List<BalanceBeamStepVo> steps, LugCalResVo calResVo) {
        String template = getCriticalTemplate(bo);
        log.info("模块4 危险截面校核，模板: {}", template);

        if ("tubular".equals(bo.getLugCategory())) {
            calcTubularCritical(bo, steps, calResVo);
        } else if ("plate".equals(bo.getLugCategory())) {
            if ("main".equals(bo.getPlateSubType())) {
                if ("1".equals(bo.getMainLugTangType())) {
                    calcEnhancedPlateCritical(bo, steps, calResVo);
                } else {
                    // 主吊耳单板：拉力和压力公式相同，仅校核标准不同
                    calcMainLugSingleCritical(bo, steps, calResVo);
                }
            } else {
                calcTailLugCritical(bo, steps, calResVo);
            }
        } else if ("hang".equals(bo.getLugCategory())) {
            calcCoverCritical(bo, steps, calResVo);
        }
    }

    /**
     * 模块5: 局部应力 — WRC297 完整计算
     * <p>
     * 计算链:
     * 1. 计算 λ, T/t, d/t → 查数据库得 12 个无量纲系数
     * 2. 由系数 + Fv/Mb → 24 个应力分量 (σr, σθ, τ)
     * 3. 合成主应力 S1/S2/S3 → 取 |Smax| 与 |3σs| 比较
     * 4. 根据补强板宽度选择子模板
     */
    private void calcLocalStress(LugCalBo bo, List<BalanceBeamStepVo> steps, LugCalResVo calResVo) {
        safeStep(steps, "局部应力", "局部应力最大值",
            "WRC297 方法计算", () -> {
                BigDecimal yieldStr = DecimalUtils.parseBigDecimal(bo.getLugYieldStrength(), "屈服强度");
                BigDecimal threeYield = new BigDecimal("3").multiply(yieldStr);
                BigDecimal fv = safeGetDecimal(calResVo.getFv(), "Fv");
                BigDecimal mb = safeGetDecimal(calResVo.getMb(), "Mb");

                if (fv.compareTo(BigDecimal.ZERO) == 0) {
                    calResVo.setLocalcheckResult("无需局部应力校核");
                    steps.add(createStep("局部应力", "局部应力", "",
                        "无需局部应力校核", 1, null, null));
                    return;
                }

                // === Step 1: 计算 WRC297 输入参数 ===
                BigDecimal s0 = nvl(bo.getM_dS0(), "10");     // 设备壁厚 T（公式中的 S0）
                BigDecimal d0 = nvl(bo.getM_dD0(), "1000");   // 设备直径 D（公式中的 D0）
                // 局部应力表专用数据
                calResVo.setLocalD(rd(d0));

// 横向载荷前面危险截面已经算过
                calResVo.setLocalFh(calResVo.getFh());

// 管式补强板 D1
                if (bo.getReinfPlateWidth() != null
                    && !bo.getReinfPlateWidth().isEmpty()) {

                    calResVo.setLocalD1(
                        rd(DecimalUtils.parseBigDecimal(
                            bo.getReinfPlateWidth(),
                            "补强板直径D1"
                        ))
                    );
                }
                // WRC λ 中的 d：管式取管轴外径，其它取吊耳孔径
                String attachmentDia = "tubular".equals(bo.getLugCategory())
                    ? firstNonBlank(bo.getLugOuterDia(), bo.getM_dD())
                    : bo.getM_dD();
                BigDecimal dd = nvl(attachmentDia, "100");
                BigDecimal s = nvl(firstNonBlank(bo.getM_dS(), bo.getPipeWallThickness()), "20");

                // 局部应力计算实际采用的圆筒壳体参数
                calResVo.setLocalS0(rd(s0));
                calResVo.setLocalD0(rd(d0));

                // 有补强板时修正有效壁厚
                BigDecimal s1 = parseOrZero(bo.getReinfPlateThickness());
                BigDecimal tEff = s0.add(s1);                 // 有效壁厚

                // λ = d / √(D·T)
                BigDecimal lambda = dd.divide(
                    sqrt(d0.multiply(tEff)), 10, RoundingMode.HALF_UP);
                // d/t
                BigDecimal dBt = dd.divide(s, 10, RoundingMode.HALF_UP);
                // T/t
                BigDecimal tBt = tEff.divide(s, 10, RoundingMode.HALF_UP);

                // 设置中间参数到 ResVo
                calResVo.setLocalSS(DecimalUtils.roundToString(tBt));
                calResVo.setLocalD0SS(DecimalUtils.roundToString(dBt));
                calResVo.setLocalS0SS(DecimalUtils.roundToString(tEff));
                calResVo.setLocalLambda(DecimalUtils.roundToString(lambda));
                calResVo.setLocalM_dWW(DecimalUtils.roundToString(dd));

                log.info("WRC297 参数: λ={}, d/t={}, T/t={}", lambda, dBt, tBt);

                // === Step 2: 查数据库得 12 个系数 ===
                double[] factors = wrc297Service.calculateFactors(
                    lambda.doubleValue(), dBt.doubleValue(), tBt.doubleValue());
                double Pmr = factors[0],  Pnr = factors[1],  Pmo = factors[2],  Pno = factors[3];
                double Mlmr = factors[4], Mlnr = factors[5], Mlmo = factors[6], Mlno = factors[7];
                double Mcmr = factors[8], Mcnr = factors[9], Mcmo = factors[10], Mcno = factors[11];

                // 填充 8 个系数到 ResVo
                calResVo.setMrF(rd(Pmr));  calResVo.setNrF(rd(Pnr));
                calResVo.setMthitF(rd(Pmo)); calResVo.setNthitF(rd(Pno));
                calResVo.setMrM(rd(Mcmr)); calResVo.setNrM(rd(Mcnr));
                calResVo.setMthitM(rd(Mcmo)); calResVo.setNthitM(rd(Mcno));

                // === Step 3: 计算应力量（与计算书式 5.1~5.4 一致）===
                // σ = FH·(n+6m)/S0² ， σ = MB·(n+6m)/(S0²·D0)
                BigDecimal tSq = tEff.pow(2);
                BigDecimal fh = safeGetDecimal(calResVo.getFh(), "Fh");
                BigDecimal Fc = tSq.compareTo(BigDecimal.ZERO) > 0
                    ? fh.divide(tSq, 10, RoundingMode.HALF_UP) : BigDecimal.ZERO;
                BigDecimal d0Tsq = tSq.multiply(d0);
                BigDecimal McFac = d0Tsq.compareTo(BigDecimal.ZERO) > 0
                    ? mb.divide(d0Tsq, 10, RoundingMode.HALF_UP) : BigDecimal.ZERO;

                // 0° 内侧应力分量 (内壁 = 膜 + 弯)
                BigDecimal sigRFi = Fc.multiply(bd(Pmr)).add(SIX.multiply(Fc).multiply(bd(Pmo)));
                BigDecimal sigThetaFi = Fc.multiply(bd(Pnr)).add(SIX.multiply(Fc).multiply(bd(Pno)));
                BigDecimal sigRM0i = McFac.multiply(bd(Mcmr)).add(SIX.multiply(McFac).multiply(bd(Mcmo)));
                BigDecimal sigThetaM0i = McFac.multiply(bd(Mcnr)).add(SIX.multiply(McFac).multiply(bd(Mcno)));

                // 0° 外侧应力分量 (外壁 = 膜 - 弯)
                BigDecimal sigRFo = Fc.multiply(bd(Pmr)).subtract(SIX.multiply(Fc).multiply(bd(Pmo)));
                BigDecimal sigThetaFo = Fc.multiply(bd(Pnr)).subtract(SIX.multiply(Fc).multiply(bd(Pno)));
                BigDecimal sigRM0o = McFac.multiply(bd(Mcmr)).subtract(SIX.multiply(McFac).multiply(bd(Mcmo)));
                BigDecimal sigThetaM0o = McFac.multiply(bd(Mcnr)).subtract(SIX.multiply(McFac).multiply(bd(Mcno)));

                // 180° 弯矩应力分量反号
                BigDecimal sigRM180i = sigRM0i.negate();
                BigDecimal sigThetaM180i = sigThetaM0i.negate();
                BigDecimal sigRM180o = sigRM0o.negate();
                BigDecimal sigThetaM180o = sigThetaM0o.negate();

                // 合成总应力
                BigDecimal sigR0i = sigRFi.add(sigRM0i);
                BigDecimal sigTheta0i = sigThetaFi.add(sigThetaM0i);
                BigDecimal sigR0o = sigRFo.add(sigRM0o);
                BigDecimal sigTheta0o = sigThetaFo.add(sigThetaM0o);
                BigDecimal sigR180i = sigRFi.add(sigRM180i);
                BigDecimal sigTheta180i = sigThetaFi.add(sigThetaM180i);
                BigDecimal sigR180o = sigRFo.add(sigRM180o);
                BigDecimal sigTheta180o = sigThetaFo.add(sigThetaM180o);

                // 剪应力: τ = 2×Fv/(π×D₀×S₀)
                BigDecimal tau = BigDecimal.ZERO;
                if (d0.compareTo(BigDecimal.ZERO) > 0 && tEff.compareTo(BigDecimal.ZERO) > 0) {
                    tau = TWO.multiply(fv)
                        .divide(PI.multiply(d0).multiply(tEff), 10, RoundingMode.HALF_UP);
                }

                // 填充应力分量到 ResVo
                calResVo.setSigma_rFi(rd(sigRFi)); calResVo.setSigma_rFo(rd(sigRFo));
                calResVo.setSigma_thetaFi(rd(sigThetaFi)); calResVo.setSigma_thetaFo(rd(sigThetaFo));
                calResVo.setSigma_rM0i(rd(sigRM0i)); calResVo.setSigma_rM0o(rd(sigRM0o));
                calResVo.setSigma_thetaM0i(rd(sigThetaM0i)); calResVo.setSigma_thetaM0o(rd(sigThetaM0o));
                calResVo.setSigma_rM180i(rd(sigRM180i)); calResVo.setSigma_rM180o(rd(sigRM180o));
                calResVo.setSigma_thetaM180i(rd(sigThetaM180i)); calResVo.setSigma_thetaM180o(rd(sigThetaM180o));
                calResVo.setSigma_r0i(rd(sigR0i)); calResVo.setSigma_r0o(rd(sigR0o));
                calResVo.setSigma_theta0i(rd(sigTheta0i)); calResVo.setSigma_theta0o(rd(sigTheta0o));
                calResVo.setSigma_r180i(rd(sigR180i)); calResVo.setSigma_r180o(rd(sigR180o));
                calResVo.setSigma_theta180i(rd(sigTheta180i)); calResVo.setSigma_theta180o(rd(sigTheta180o));
                calResVo.setTau0i(rd(tau)); calResVo.setTau0o(rd(tau));
                calResVo.setTau180i(rd(tau)); calResVo.setTau180o(rd(tau));

                // === Step 4: 主应力和应力强度 ===
                BigDecimal sMax = computePrincipalStresses(sigR0i, sigTheta0i, tau,
                    calResVo, "0i"); // 同时填充 S0i1..S0imax
                BigDecimal sMax0o = computePrincipalStresses(sigR0o, sigTheta0o, tau,
                    calResVo, "0o");
                BigDecimal sMax180i = computePrincipalStresses(sigR180i, sigTheta180i, tau,
                    calResVo, "180i");
                BigDecimal sMax180o = computePrincipalStresses(sigR180o, sigTheta180o, tau,
                    calResVo, "180o");

                // 取四个位置的最大值
                BigDecimal localStressMax = sMax;
                if (sMax0o.compareTo(localStressMax) > 0) localStressMax = sMax0o;
                if (sMax180i.compareTo(localStressMax) > 0) localStressMax = sMax180i;
                if (sMax180o.compareTo(localStressMax) > 0) localStressMax = sMax180o;

                // 有补强板时的额外中间参数
                if (s1.compareTo(BigDecimal.ZERO) > 0) {
                    calResVo.setLocalS0S(rd(tEff));
                    calResVo.setLocalS0SSS(rd(tEff));
                    calResVo.setLocalMS(rd(McFac.multiply(bd(Mcnr))));
                }

                // === Step 5: 校核判断 ===
                String str1 = DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(localStressMax));
                String str2 = DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(threeYield));
                String checkResult;
                BigDecimal diff = localStressMax.subtract(threeYield.abs());

                if (diff.compareTo(new BigDecimal("0.001")) > 0) {
                    checkResult = "所以局部应力最大值为: " + str1 + " MPa, 大于3倍屈服极限" + str2 + " MPa, 不满足强度要求";
                } else if (diff.compareTo(new BigDecimal("-0.001")) < 0) {
                    checkResult = "所以局部应力最大值为: " + str1 + " MPa, 小于3倍屈服极限" + str2 + " MPa, 满足强度要求";
                } else {
                    checkResult = "所以局部应力最大值为: " + str1 + " MPa, 等于3倍屈服极限" + str2 + " MPa, 满足强度要求";
                }
                calResVo.setLocalcheckResult(checkResult);

                String template = getLocalStressTemplate(bo);
                log.info("模块5 局部应力，模板: {}, WRC297 计算完成", template);

                int passed = checkResult.contains("不满足") ? 0 : 1;
                steps.add(createStep("局部应力", "局部应力最大值",
                    "WRC297: 查 Fig3-Fig34 插值 → 应力分量 → |Smax| vs |3σs|",
                    str1 + " MPa",
                    passed, threeYield + " MPa", checkResult));
            });
    }

    /**
     * 根据 σr, σθ, τ 计算主应力 S1/S2/S3 和应力强度 Smax (Tresca)
     */
    private BigDecimal computePrincipalStresses(
        BigDecimal sigR, BigDecimal sigTheta, BigDecimal tau,
        LugCalResVo resVo, String suffix) {

        // S1,S2 = (σr+σθ)/2 ± √[((σr-σθ)/2)² + τ²]
        BigDecimal sum = sigR.add(sigTheta);
        BigDecimal diff = sigR.subtract(sigTheta);
        BigDecimal halfSum = sum.divide(TWO, 10, RoundingMode.HALF_UP);
        BigDecimal halfDiff = diff.divide(TWO, 10, RoundingMode.HALF_UP);
        BigDecimal root = sqrt(halfDiff.pow(2).add(tau.pow(2)));

        BigDecimal s1 = halfSum.add(root);
        BigDecimal s2 = halfSum.subtract(root);
        BigDecimal s3 = BigDecimal.ZERO;

        // Tresca: max(|S1-S2|, |S2-S3|, |S3-S1|)
        BigDecimal s12 = s1.subtract(s2).abs();
        BigDecimal s23 = s2.subtract(s3).abs();
        BigDecimal s31 = s3.subtract(s1).abs();
        BigDecimal sMax = s12;
        if (s23.compareTo(sMax) > 0) sMax = s23;
        if (s31.compareTo(sMax) > 0) sMax = s31;

        // 存入 ResVo
        switch (suffix) {
            case "0i":
                resVo.setS0i1(rd(s1)); resVo.setS0i2(rd(s2));
                resVo.setS0i3(rd(s3)); resVo.setS0imax(rd(sMax));
                break;
            case "0o":
                resVo.setS0o1(rd(s1)); resVo.setS0o2(rd(s2));
                resVo.setS0o3(rd(s3)); resVo.setS0omax(rd(sMax));
                break;
            case "180i":
                resVo.setS180i1(rd(s1)); resVo.setS180i2(rd(s2));
                resVo.setS180i3(rd(s3)); resVo.setS180imax(rd(sMax));
                break;
            case "180o":
                resVo.setS180o1(rd(s1)); resVo.setS180o2(rd(s2));
                resVo.setS180o3(rd(s3)); resVo.setS180omax(rd(sMax));
                break;
        }
        return sMax;
    }

    /** BigDecimal → 四舍五入字符串 */
    private String rd(BigDecimal v) {
        if (v == null) return "0";
        return DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(v));
    }

    /** double → 四舍五入字符串 */
    private String rd(double v) {
        return rd(BigDecimal.valueOf(v));
    }

    /** double → BigDecimal */
    private BigDecimal bd(double v) {
        return BigDecimal.valueOf(v);
    }

    private BigDecimal safeGetDecimal(String val, String name) {
        if (val == null || val.trim().isEmpty()) return BigDecimal.ZERO;
        try {
            return DecimalUtils.parseBigDecimal(val, name);
        } catch (Exception e) {
            return BigDecimal.ZERO;
        }
    }

    // ==================== 截面性质：主吊耳单板 ====================

    private void calcMainLugSingleSection(LugCalBo bo, List<BalanceBeamStepVo> steps, LugCalResVo calResVo) {
        String areaFormula = "1".equals(bo.getHasReinforceRing())
            ? "A = (H-D)×S + 2×(D1-D)×S2"
            : "A = (H-D)×S";

        safeStep(steps, "截面性质", "A-A截面面积 A", areaFormula, () -> {
            BigDecimal H = DecimalUtils.parseBigDecimal(bo.getM_dH(), "m_dH");
            BigDecimal D = DecimalUtils.parseBigDecimal(bo.getM_dD(), "m_dD");
            BigDecimal S = DecimalUtils.parseBigDecimal(bo.getM_dS(), "m_dS");

            BigDecimal area = H.subtract(D).multiply(S);

            // 只有有加强环时，D1 和 S2 才参与计算
            if ("1".equals(bo.getHasReinforceRing())) {
                BigDecimal D1 = DecimalUtils.parseBigDecimal(bo.getM_dD1(), "m_dD1");
                BigDecimal S2 = DecimalUtils.parseBigDecimal(bo.getM_dS2(), "m_dS2");

                BigDecimal ringArea = new BigDecimal("2")
                    .multiply(D1.subtract(D))
                    .multiply(S2);

                area = area.add(ringArea);
            }

            calResVo.setA(
                DecimalUtils.roundToString(
                    DecimalUtils.roundToBigDecimal(area)
                )
            );

            steps.add(createStep(
                "截面性质",
                "A-A截面面积 A",
                areaFormula,
                DecimalUtils.roundToString(
                    DecimalUtils.roundToBigDecimal(area)
                ) + " mm²",
                1,
                null,
                null
            ));
        });

        safeStep(steps, "截面性质", "B-B截面面积 B", "B = H × S", () -> {
            BigDecimal H = DecimalUtils.parseBigDecimal(bo.getM_dH(), "m_dH");
            BigDecimal S = DecimalUtils.parseBigDecimal(bo.getM_dS(), "m_dS");
            BigDecimal area = H.multiply(S);
            calResVo.setB(DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(area)));
            steps.add(createStep("截面性质", "B-B截面面积 B",
                "B = H × S",
                DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(area)) + " mm²", 1, null, null));
        });

        safeStep(steps, "截面性质", "吊耳孔的挤压面积 AD", "AD = D × S", () -> {
            BigDecimal D = DecimalUtils.parseBigDecimal(bo.getM_dD(), "m_dD");
            BigDecimal S = DecimalUtils.parseBigDecimal(bo.getM_dS(), "m_dS");
            BigDecimal ad = D.multiply(S);
            calResVo.setAD(DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(ad)));
            steps.add(createStep("截面性质", "吊耳孔的挤压面积 AD",
                "AD = D × S",
                DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(ad)) + " mm²", 1, null, null));
        });

        safeStep(steps, "截面性质", "B-B截面惯性矩 IBB", "IBB = H × S³ / 12", () -> {
            BigDecimal H = DecimalUtils.parseBigDecimal(bo.getM_dH(), "m_dH");
            BigDecimal S = DecimalUtils.parseBigDecimal(bo.getM_dS(), "m_dS");
            BigDecimal sCubed = S.pow(3);
            BigDecimal ibb = H.multiply(sCubed).divide(new BigDecimal("12"), 10, RoundingMode.HALF_UP);
            calResVo.setIBB(DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(ibb)));
            steps.add(createStep("截面性质", "B-B截面惯性矩 IBB",
                "IBB = H × S³ / 12",
                DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(ibb)) + " mm⁴", 1, null, null));
        });

        safeStep(steps, "截面性质", "B-B截面抗弯模量 Wb", "Wb = 2 × IBB / S", () -> {
            BigDecimal ibb = DecimalUtils.parseBigDecimal(calResVo.getIBB(), "IBB");
            BigDecimal S = DecimalUtils.parseBigDecimal(bo.getM_dS(), "m_dS");
            BigDecimal wb = new BigDecimal("2").multiply(ibb).divide(S, 10, RoundingMode.HALF_UP);
            calResVo.setWb(DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(wb)));
            steps.add(createStep("截面性质", "B-B截面抗弯模量 Wb",
                "Wb = 2 × IBB / S",
                DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(wb)) + " mm³", 1, null, null));
        });
    }

    // ==================== 截面性质：主吊耳增强板 ====================

    private void calcEnhancedPlateSection(LugCalBo bo, List<BalanceBeamStepVo> steps, LugCalResVo calResVo) {
        safeStep(steps, "截面性质", "B-B截面面积 B",
            "B = 2 × (T2 × (R - 0.5×D) + 2×T1 × (0.5×D1 - 0.5×D))", () -> {
                BigDecimal T2 = DecimalUtils.parseBigDecimal(bo.getM_dT2(), "m_dT2");
                BigDecimal R = DecimalUtils.parseBigDecimal(bo.getM_dR(), "m_dR");
                BigDecimal D = DecimalUtils.parseBigDecimal(bo.getM_dD(), "m_dD");
                BigDecimal T1 = DecimalUtils.parseBigDecimal(bo.getM_dT1(), "m_dT1");
                BigDecimal D1 = DecimalUtils.parseBigDecimal(bo.getM_dD1(), "m_dD1");
                BigDecimal halfD = new BigDecimal("0.5").multiply(D);
                BigDecimal halfD1 = new BigDecimal("0.5").multiply(D1);
                BigDecimal term1 = T2.multiply(R.subtract(halfD));
                BigDecimal term2 = new BigDecimal("2").multiply(T1).multiply(halfD1.subtract(halfD));
                BigDecimal B = new BigDecimal("2").multiply(term1.add(term2));
                calResVo.setB(DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(B)));
                steps.add(createStep("截面性质", "B-B截面面积 B", "",
                    DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(B)) + " mm²", 1, null, null));
            });

        safeStep(steps, "截面性质", "A-A截面面积 A",
            "A = L2 × (L4 - L3) + L3 × (L6 - L1)", () -> {
                BigDecimal L2 = DecimalUtils.parseBigDecimal(bo.getM_dL2(), "m_dL2");
                BigDecimal L4 = DecimalUtils.parseBigDecimal(bo.getM_dL4(), "m_dL4");
                BigDecimal L3 = DecimalUtils.parseBigDecimal(bo.getM_dL3(), "m_dL3");
                BigDecimal L6 = DecimalUtils.parseBigDecimal(bo.getM_dL6(), "m_dL6");
                BigDecimal L1 = DecimalUtils.parseBigDecimal(bo.getM_dL1(), "m_dL1");
                BigDecimal A = L2.multiply(L4.subtract(L3))
                    .add(L3.multiply(L6.subtract(L1)));
                calResVo.setA(DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(A)));
                steps.add(createStep("截面性质", "A-A截面面积 A", "",
                    DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(A)) + " mm²", 1, null, null));
            });

        // 吊耳孔挤压面积
        safeStep(steps, "截面性质", "吊耳孔挤压面积 AD", "AD = D × (T1 + T2)", () -> {
            BigDecimal D = DecimalUtils.parseBigDecimal(bo.getM_dD(), "m_dD");
            BigDecimal T1 = DecimalUtils.parseBigDecimal(bo.getM_dT1(), "m_dT1");
            BigDecimal T2 = DecimalUtils.parseBigDecimal(bo.getM_dT2(), "m_dT2");
            BigDecimal ad = D.multiply(T1.add(T2));
            calResVo.setAD(DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(ad)));
            steps.add(createStep("截面性质", "吊耳孔挤压面积 AD",
                "AD = D × (T1 + T2)",
                DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(ad)) + " mm²", 1, null, null));
        });
    }

    // ==================== 截面性质：溜尾吊耳 ====================

    private void calcTailLugSection(LugCalBo bo, List<BalanceBeamStepVo> steps, LugCalResVo calResVo) {
        calResVo.setM_dR2(bo.getLugRadius());

        safeStep(steps, "截面性质", "B-B截面面积 B", "B = 2 × S × (R2 - D/2)", () -> {
            BigDecimal S = DecimalUtils.parseBigDecimal(bo.getM_dS(), "m_dS");
            BigDecimal R2 = DecimalUtils.parseBigDecimal(bo.getLugRadius(), "R2");
            BigDecimal D = DecimalUtils.parseBigDecimal(bo.getM_dD(), "m_dD");
            BigDecimal B = new BigDecimal("2").multiply(S)
                .multiply(R2.subtract(D.divide(new BigDecimal("2"), 10, RoundingMode.HALF_UP)));
            calResVo.setB(DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(B)));
            steps.add(createStep("截面性质", "B-B截面面积 B", "",
                DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(B)) + " mm²", 1, null, null));
        });

        safeStep(steps, "截面性质", "吊耳孔挤压面积 AD", "AD = D × S", () -> {
            BigDecimal D = DecimalUtils.parseBigDecimal(bo.getM_dD(), "m_dD");
            BigDecimal S = DecimalUtils.parseBigDecimal(bo.getM_dS(), "m_dS");
            BigDecimal ad = D.multiply(S);
            calResVo.setAD(DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(ad)));
            steps.add(createStep("截面性质", "吊耳孔挤压面积 AD", "",
                DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(ad)) + " mm²", 1, null, null));
        });

        // C-C截面：有筋板时 C = (L6+L7)×S + (T5+T6)×L10
        safeStep(steps, "截面性质", "C-C截面面积 C",
            "C = (L6+L7)×S + (T5+T6)×L10 (有筋板)",
            () -> {
                BigDecimal L6 = DecimalUtils.parseBigDecimal(bo.getLugEdgeL(), "L6");
                BigDecimal L7 = DecimalUtils.parseBigDecimal(bo.getLugEdgeR(), "L7");
                BigDecimal S = DecimalUtils.parseBigDecimal(bo.getM_dS(), "m_dS");
                BigDecimal C = L6.add(L7).multiply(S);
                // 有筋板时加上筋板贡献
                if ("1".equals(bo.getTailLugRib())) {
                    BigDecimal T5 = nvl(bo.getRibWidthL(), "0");
                    BigDecimal T6 = nvl(bo.getRibWidthR(), "0");
                    BigDecimal L10 = nvl(bo.getRibLenL(), "0");
                    C = C.add(T5.add(T6).multiply(L10));
                }
                calResVo.setC(DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(C)));
                steps.add(createStep("截面性质", "C-C截面面积 C", "",
                    DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(C)) + " mm²", 1, null, null));
            });

        // C-C截面抗弯模量: W = 2×R2²×S/3
        safeStep(steps, "截面性质", "C-C截面抗弯模量 W",
            "W = 2 × R2² × S / 3", () -> {
                BigDecimal R2 = DecimalUtils.parseBigDecimal(bo.getLugRadius(), "R2");
                BigDecimal S = DecimalUtils.parseBigDecimal(bo.getM_dS(), "m_dS");
                BigDecimal W = new BigDecimal("2").multiply(R2.pow(2)).multiply(S)
                    .divide(new BigDecimal("3"), 10, RoundingMode.HALF_UP);
                calResVo.setW(DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(W)));
                steps.add(createStep("截面性质", "C-C截面抗弯模量 W", "",
                    DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(W)) + " mm³", 1, null, null));
            });
    }

    // ==================== 危险截面校核：主吊耳单板（通用，拉/压共用） ====================

    private void calcMainLugSingleCritical(LugCalBo bo, List<BalanceBeamStepVo> steps, LugCalResVo calResVo) {
        // 透传入参到 ResVo
        calResVo.setQ(bo.getRatedLoad());
        calResVo.setSportValue(bo.getDynamicFactor());
        calResVo.setAsymmetryValue(bo.getAsymmetryFactor());

        safeStep(steps, "危险截面校核", "竖直方向载荷 Fv",
            "Fv = Q × 9800 × SportValue × AsymmetryValue / 2", () -> {
                BigDecimal Q = DecimalUtils.parseBigDecimal(bo.getRatedLoad(), "额定载荷");
                BigDecimal sportValue = DecimalUtils.parseBigDecimal(bo.getDynamicFactor(), "动载系数");
                BigDecimal asymmetryValue = DecimalUtils.parseBigDecimal(bo.getAsymmetryFactor(), "不均匀系数");
                BigDecimal fv = Q.multiply(new BigDecimal("9800"))
                    .multiply(sportValue)
                    .multiply(asymmetryValue)
                    .divide(new BigDecimal("2"), 10, RoundingMode.HALF_UP);
                calResVo.setFv(DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(fv)));
                steps.add(createStep("危险截面校核", "竖直方向载荷 Fv",
                    "Fv = Q × 9800 × SportValue × AsymmetryValue / 2",
                    DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(fv)) + " N", 1, null, null));
            });

        safeStep(steps, "危险截面校核", "力臂 L5", "L5 = m_dL4 + m_dS3 / 2", () -> {
            BigDecimal L4 = DecimalUtils.parseBigDecimal(bo.getM_dL4(), "m_dL4");
            BigDecimal S3 = DecimalUtils.parseBigDecimal(bo.getM_dS3(), "m_dS3");
            BigDecimal l5 = L4.add(S3.divide(new BigDecimal("2"), 10, RoundingMode.HALF_UP));
            calResVo.setL5(DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(l5)));
            steps.add(createStep("危险截面校核", "力臂 L5",
                "L5 = m_dL4 + m_dS3 / 2",
                DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(l5)) + " mm", 1, null, null));
        });

        safeStep(steps, "危险截面校核", "有效长度 K", "K = m_dS3 + m_dL2 + 100", () -> {
            BigDecimal S3 = DecimalUtils.parseBigDecimal(bo.getM_dS3(), "m_dS3");
            BigDecimal L2 = DecimalUtils.parseBigDecimal(bo.getM_dL2(), "m_dL2");
            BigDecimal k = S3.add(L2).add(new BigDecimal("100"));
            calResVo.setK(DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(k)));
            steps.add(createStep("危险截面校核", "有效长度 K",
                "K = m_dS3 + m_dL2 + 100",
                DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(k)) + " mm", 1, null, null));
        });

        safeStep(steps, "危险截面校核", "横向载荷 Fh", "Fh = Fv / tan(θ)", () -> {
            BigDecimal fv = DecimalUtils.parseBigDecimal(calResVo.getFv(), "Fv");
            BigDecimal angle = DecimalUtils.parseBigDecimal(bo.getM_dRigAngle(), "m_dRigAngle");
            double tanVal = Math.tan(Math.toRadians(angle.doubleValue()));
            if (Math.abs(tanVal) < 1e-10) {
                calResVo.setFh("0.00");
                calResVo.setFA("0.00");
                calResVo.setFB("0.00");
                calResVo.setM("0.00");
            } else {
                BigDecimal fh = fv.divide(new BigDecimal(String.valueOf(tanVal)), 10, RoundingMode.HALF_UP);
                calResVo.setFh(DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(fh)));
            }
            steps.add(createStep("危险截面校核", "横向载荷 Fh",
                "Fh = Fv / tan(θ)",
                calResVo.getFh() + " N", 1, null, null));
        });

        safeStep(steps, "危险截面校核", "A点受力 FA",
            "FA = Fh × (3 × L5 + 2 × K) / (2 × K)", () -> {
                BigDecimal fh = DecimalUtils.parseBigDecimal(calResVo.getFh(), "Fh");
                BigDecimal l5 = DecimalUtils.parseBigDecimal(calResVo.getL5(), "L5");
                BigDecimal k = DecimalUtils.parseBigDecimal(calResVo.getK(), "K");
                BigDecimal fa = fh
                    .multiply(new BigDecimal("3").multiply(l5).add(new BigDecimal("2").multiply(k)))
                    .divide(new BigDecimal("2").multiply(k), 10, RoundingMode.HALF_UP);
                calResVo.setFA(DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(fa)));
                steps.add(createStep("危险截面校核", "A点受力 FA",
                    "FA = Fh × (3×L5 + 2×K) / (2×K)",
                    DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(fa)) + " N", 1, null, null));
            });

        safeStep(steps, "危险截面校核", "B点受力 FB",
            "FB = Fh × (3 × L5) / (2 × K)", () -> {
                BigDecimal fh = DecimalUtils.parseBigDecimal(calResVo.getFh(), "Fh");
                BigDecimal l5 = DecimalUtils.parseBigDecimal(calResVo.getL5(), "L5");
                BigDecimal k = DecimalUtils.parseBigDecimal(calResVo.getK(), "K");
                BigDecimal fb = fh.multiply(new BigDecimal("3").multiply(l5))
                    .divide(new BigDecimal("2").multiply(k), 10, RoundingMode.HALF_UP);
                calResVo.setFB(DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(fb)));
                steps.add(createStep("危险截面校核", "B点受力 FB",
                    "FB = Fh × (3×L5) / (2×K)",
                    DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(fb)) + " N", 1, null, null));
            });

        safeStep(steps, "危险截面校核", "B-B截面弯矩 M",
            "M = Fh × (m_dL4 + m_dS3 / 2)", () -> {
                BigDecimal fh = DecimalUtils.parseBigDecimal(calResVo.getFh(), "Fh");
                BigDecimal l5 = DecimalUtils.parseBigDecimal(calResVo.getL5(), "L5");
                BigDecimal m = fh.multiply(l5);
                calResVo.setM(DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(m)));
                steps.add(createStep("危险截面校核", "B-B截面弯矩 M",
                    "M = Fh × L5",
                    DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(m)) + " N·mm", 1, null, null));
            });

        // A-A截面拉应力
        safeStep(steps, "危险截面校核", "A-A截面拉应力 PullA",
            "PullA = Fv / A", () -> {
                BigDecimal fv = DecimalUtils.parseBigDecimal(calResVo.getFv(), "Fv");
                BigDecimal a = DecimalUtils.parseBigDecimal(calResVo.getA(), "A");
                BigDecimal pullA = fv.divide(a, 10, RoundingMode.HALF_UP);
                calResVo.setPullA(DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(pullA)));

                BigDecimal permit = DecimalUtils.parseBigDecimal(calResVo.getPermitPullStress(), "PermitPullStress");
                int cmp = pullA.compareTo(permit);
                calResVo.setCA(cmp <= 0 ? "≤" : ">");
                calResVo.setCAR(cmp <= 0 ? "满足强度要求" : "不满足强度要求");
                steps.add(createStep("危险截面校核", "A-A截面拉应力",
                    "PullA = Fv / A",
                    DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(pullA)) + " MPa "
                        + calResVo.getCA() + " " + calResVo.getPermitPullStress() + " MPa",
                    cmp <= 0 ? 1 : 0, calResVo.getPermitPullStress() + " MPa", calResVo.getCAR()));
            });

        // 吊耳孔挤压应力
        safeStep(steps, "危险截面校核", "吊耳孔挤压应力 HoleStress",
            "HoleStress = Fv / AD", () -> {
                BigDecimal fv = DecimalUtils.parseBigDecimal(calResVo.getFv(), "Fv");
                BigDecimal ad = DecimalUtils.parseBigDecimal(calResVo.getAD(), "AD");
                BigDecimal holeStress = fv.divide(ad, 10, RoundingMode.HALF_UP);
                calResVo.setHoleStress(DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(holeStress)));

                BigDecimal bearing = DecimalUtils.parseBigDecimal(calResVo.getBearingStress(), "BearingStress");
                int cmp = holeStress.compareTo(bearing);
                calResVo.setHB(cmp <= 0 ? "≤" : ">");
                calResVo.setHBR(cmp <= 0 ? "满足强度要求" : "不满足强度要求");
                steps.add(createStep("危险截面校核", "吊耳孔挤压应力",
                    "HoleStress = Fv / AD",
                    DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(holeStress)) + " MPa "
                        + calResVo.getHB() + " " + calResVo.getBearingStress() + " MPa",
                    cmp <= 0 ? 1 : 0, calResVo.getBearingStress() + " MPa", calResVo.getHBR()));
            });

        // B-B截面弯曲应力
        safeStep(steps, "危险截面校核", "B-B截面弯曲应力 BendB",
            "BendB = M / Wb", () -> {
                BigDecimal m = DecimalUtils.parseBigDecimal(calResVo.getM(), "M");
                BigDecimal wb = DecimalUtils.parseBigDecimal(calResVo.getWb(), "Wb");
                BigDecimal bendB = m.divide(wb, 10, RoundingMode.HALF_UP);
                calResVo.setBendB(DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(bendB)));
                steps.add(createStep("危险截面校核", "B-B截面弯曲应力",
                    "BendB = M / Wb",
                    DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(bendB)) + " MPa", 1, null, null));
            });

        // B-B截面拉应力
        safeStep(steps, "危险截面校核", "B-B截面拉应力 PullB",
            "PullB = Fv / B", () -> {
                BigDecimal fv = DecimalUtils.parseBigDecimal(calResVo.getFv(), "Fv");
                BigDecimal b = DecimalUtils.parseBigDecimal(calResVo.getB(), "B");
                BigDecimal pullB = fv.divide(b, 10, RoundingMode.HALF_UP);
                calResVo.setPullB(DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(pullB)));
                steps.add(createStep("危险截面校核", "B-B截面拉应力",
                    "PullB = Fv / B",
                    DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(pullB)) + " MPa", 1, null, null));
            });

        // B-B截面合成应力
        safeStep(steps, "危险截面校核", "B-B截面合成应力 ComposeStress",
            "ComposeStress = |BendB| + |PullB|", () -> {
                BigDecimal bendB = DecimalUtils.parseBigDecimal(calResVo.getBendB(), "BendB");
                BigDecimal pullB = DecimalUtils.parseBigDecimal(calResVo.getPullB(), "PullB");
                BigDecimal compose = bendB.abs().add(pullB.abs());
                calResVo.setComposeStress(DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(compose)));

                BigDecimal permit = DecimalUtils.parseBigDecimal(calResVo.getPermitPullStress(), "PermitPullStress");
                int cmp = compose.compareTo(permit);
                calResVo.setZB(cmp <= 0 ? "≤" : ">");
                calResVo.setZBR(cmp <= 0 ? "满足强度要求" : "不满足强度要求");
                steps.add(createStep("危险截面校核", "B-B截面合成应力",
                    "ComposeStress = |BendB| + |PullB|",
                    DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(compose)) + " MPa "
                        + calResVo.getZB() + " " + calResVo.getPermitPullStress() + " MPa",
                    cmp <= 0 ? 1 : 0, calResVo.getPermitPullStress() + " MPa", calResVo.getZBR()));
            });

        // 支撑板拉应力
        safeStep(steps, "危险截面校核", "支撑板拉应力 Pull",
            "Pull = FA / (m_dH × m_dS3)", () -> {
                BigDecimal fa = DecimalUtils.parseBigDecimal(calResVo.getFA(), "FA");
                BigDecimal h = DecimalUtils.parseBigDecimal(bo.getM_dH(), "m_dH");
                BigDecimal s3 = DecimalUtils.parseBigDecimal(bo.getM_dS3(), "m_dS3");
                BigDecimal pull = fa.divide(h.multiply(s3), 10, RoundingMode.HALF_UP);
                calResVo.setPull(DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(pull)));

                BigDecimal permit = DecimalUtils.parseBigDecimal(calResVo.getPermitPullStress(), "PermitPullStress");
                int cmp = pull.compareTo(permit);
                calResVo.setDE(cmp <= 0 ? "≤" : ">");
                calResVo.setDER(cmp <= 0 ? "满足强度要求" : "不满足强度要求");
                steps.add(createStep("危险截面校核", "支撑板拉应力",
                    "Pull = FA / (m_dH × m_dS3)",
                    DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(pull)) + " MPa "
                        + calResVo.getDE() + " " + calResVo.getPermitPullStress() + " MPa",
                    cmp <= 0 ? 1 : 0, calResVo.getPermitPullStress() + " MPa", calResVo.getDER()));
            });
    }

    // ==================== 危险截面校核：主吊耳增强板 ====================

    private void calcEnhancedPlateCritical(LugCalBo bo, List<BalanceBeamStepVo> steps, LugCalResVo calResVo) {
        calResVo.setQ(bo.getRatedLoad());
        calResVo.setSportValue(bo.getDynamicFactor());
        calResVo.setAsymmetryValue(bo.getAsymmetryFactor());

        // 竖直方向载荷
        safeStep(steps, "危险截面校核", "竖直方向载荷 Fv",
            "Fv = Q × 9800 × SportValue × AsymmetryValue / 2", () -> {
                BigDecimal Q = DecimalUtils.parseBigDecimal(bo.getRatedLoad(), "额定载荷");
                BigDecimal fv = Q.multiply(new BigDecimal("9800"))
                    .multiply(DecimalUtils.parseBigDecimal(bo.getDynamicFactor(), "动载系数"))
                    .multiply(DecimalUtils.parseBigDecimal(bo.getAsymmetryFactor(), "不均匀系数"))
                    .divide(new BigDecimal("2"), 10, RoundingMode.HALF_UP);
                calResVo.setFv(DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(fv)));
                steps.add(createStep("危险截面校核", "竖直方向载荷 Fv", "",
                    DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(fv)) + " N", 1, null, null));
            });

        // A-A截面拉应力
        safeStep(steps, "危险截面校核", "A-A截面拉应力",
            "", () -> {
                BigDecimal fv = DecimalUtils.parseBigDecimal(calResVo.getFv(), "Fv");
                BigDecimal A = DecimalUtils.parseBigDecimal(calResVo.getA(), "A");
                BigDecimal pullA = fv.divide(A, 10, RoundingMode.HALF_UP);
                calResVo.setPullA(DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(pullA)));
                BigDecimal permit = DecimalUtils.parseBigDecimal(calResVo.getPermitPullStress(), "PermitPullStress");
                int cmp = pullA.compareTo(permit);
                calResVo.setCA(cmp <= 0 ? "≤" : ">");
                calResVo.setCAR(cmp <= 0 ? "满足强度要求" : "不满足强度要求");
                steps.add(createStep("危险截面校核", "A-A截面拉应力",
                    "PullA = Fv / A",
                    DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(pullA)) + " MPa "
                        + calResVo.getCA() + " " + calResVo.getPermitPullStress() + " MPa",
                    cmp <= 0 ? 1 : 0, calResVo.getPermitPullStress() + " MPa", calResVo.getCAR()));
            });

        // 吊耳孔挤压应力
        safeStep(steps, "危险截面校核", "吊耳孔挤压应力", "", () -> {
            BigDecimal fv = DecimalUtils.parseBigDecimal(calResVo.getFv(), "Fv");
            BigDecimal ad = DecimalUtils.parseBigDecimal(calResVo.getAD(), "AD");
            BigDecimal holeStress = fv.divide(ad, 10, RoundingMode.HALF_UP);
            calResVo.setHoleStress(DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(holeStress)));
            BigDecimal bearing = DecimalUtils.parseBigDecimal(calResVo.getBearingStress(), "BearingStress");
            int cmp = holeStress.compareTo(bearing);
            calResVo.setHB(cmp <= 0 ? "≤" : ">");
            calResVo.setHBR(cmp <= 0 ? "满足强度要求" : "不满足强度要求");
            steps.add(createStep("危险截面校核", "吊耳孔挤压应力", "HoleStress = Fv / AD",
                DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(holeStress)) + " MPa",
                cmp <= 0 ? 1 : 0, calResVo.getBearingStress() + " MPa", calResVo.getHBR()));
        });

        // D-D截面面积: D = T2 × 2R
        safeStep(steps, "危险截面校核", "D-D截面面积 D", "D = T2 × 2R", () -> {
            BigDecimal T2 = nvl(bo.getM_dT2(), "20");
            BigDecimal R = nvl(bo.getM_dR(), "200");
            BigDecimal D = T2.multiply(TWO.multiply(R));
            calResVo.setDDArea(rd(D));
        });

        // 弯矩
        safeStep(steps, "危险截面校核", "弯矩 M", "M = Fv × L5", () -> {
            BigDecimal fv = DecimalUtils.parseBigDecimal(calResVo.getFv(), "Fv");
            BigDecimal L4 = nvl(bo.getM_dL4(), "150");
            BigDecimal S3 = nvl(bo.getM_dS3(), "40");
            BigDecimal L5 = L4.add(S3.divide(TWO, 10, RoundingMode.HALF_UP));
            BigDecimal M = fv.multiply(L5);
            calResVo.setM(rd(M));
        });

        // A-A截面弯曲 + 剪切 + 合成
        safeStep(steps, "危险截面校核", "A-A截面应力", "", () -> {
            BigDecimal M = nvl(calResVo.getM(), "0");
            BigDecimal W = nvl(calResVo.getW(), "1");
            BigDecimal fv = DecimalUtils.parseBigDecimal(calResVo.getFv(), "Fv");
            BigDecimal A = nvl(calResVo.getA(), "1");
            BigDecimal abend = M.divide(W, 10, RoundingMode.HALF_UP);
            BigDecimal acut = new BigDecimal("1.5").multiply(fv).divide(A, 10, RoundingMode.HALF_UP);
            BigDecimal combined = BigDecimal.valueOf(
                Math.sqrt(abend.pow(2).doubleValue() + 4 * acut.pow(2).doubleValue()));
            calResVo.setAbendA(rd(abend));
            calResVo.setAcutA(rd(acut));
            calResVo.setCombinedStessAA(rd(combined));
            calResVo.setCombinedStessA_A(rd(combined));
        });

        // D-D截面剪切 + 弯曲
        safeStep(steps, "危险截面校核", "D-D截面应力", "", () -> {
            BigDecimal fv = DecimalUtils.parseBigDecimal(calResVo.getFv(), "Fv");
            BigDecimal D = nvl(calResVo.getDDArea(), "1");
            BigDecimal H = nvl(bo.getM_dH(), "280");
            BigDecimal dcut = new BigDecimal("0.75").multiply(fv).divide(D, 10, RoundingMode.HALF_UP);
            BigDecimal dbend = SIX.multiply(fv).multiply(H).divide(D, 10, RoundingMode.HALF_UP);
            calResVo.setDcutD(rd(dcut));
            calResVo.setDbendD(rd(dbend));
            BigDecimal permit = DecimalUtils.parseBigDecimal(calResVo.getPermitPullStress(), "PermitPullStress");
            int cmpD = dbend.compareTo(permit);
            calResVo.setCD(cmpD <= 0 ? "≤" : ">");
            calResVo.setCDR(cmpD <= 0 ? "满足强度要求" : "不满足强度要求");
        });
    }

    // ==================== 危险截面校核：溜尾吊耳 ====================

    private void calcTailLugCritical(LugCalBo bo, List<BalanceBeamStepVo> steps, LugCalResVo calResVo) {
        calResVo.setQ(bo.getRatedLoad());
        calResVo.setSportValue(bo.getDynamicFactor());
        calResVo.setAsymmetryValue(bo.getAsymmetryFactor());

        // 载荷分配系数：单板=1, 双板=2, 四板=4
        String plateCount = bo.getTailLugPlies(); // 0=单板,1=双板
        BigDecimal divisor = "4".equals(plateCount) ? new BigDecimal("4")
            : "2".equals(plateCount) ? new BigDecimal("2") : BigDecimal.ONE;
        String fyFormula = "4".equals(plateCount)
            ? "Fy = Q × 9800 × SportValue × AsymmetryValue / 4"
            : "2".equals(plateCount)
                ? "Fy = Q × 9800 × SportValue × AsymmetryValue / 2"
                : "Fy = Q × 9800 × SportValue × AsymmetryValue";

        // 竖直方向的力 Fy
        safeStep(steps, "危险截面校核", "竖直方向的力 Fy", fyFormula, () -> {
            BigDecimal Q = DecimalUtils.parseBigDecimal(bo.getRatedLoad(), "额定载荷");
            BigDecimal fy = Q.multiply(new BigDecimal("9800"))
                .multiply(DecimalUtils.parseBigDecimal(bo.getDynamicFactor(), "动载系数"))
                .multiply(DecimalUtils.parseBigDecimal(bo.getAsymmetryFactor(), "不均匀系数"))
                .divide(divisor, 10, RoundingMode.HALF_UP);
            calResVo.setFy(DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(fy)));
            steps.add(createStep("危险截面校核", "竖直方向的力 Fy", "",
                DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(fy)) + " N", 1, null, null));
        });

        // 吊耳中心轴线的分力 Fv
        safeStep(steps, "危险截面校核", "吊耳中心轴线的分力 Fv",
            "Fv = Fy × sin(θ)", () -> {
                BigDecimal fy = DecimalUtils.parseBigDecimal(calResVo.getFy(), "Fy");
                BigDecimal theta = DecimalUtils.parseBigDecimal(bo.getM_dTheta(), "m_dθ");
                double sinVal = Math.sin(Math.toRadians(theta.doubleValue()));
                BigDecimal fv = fy.multiply(new BigDecimal(String.valueOf(sinVal)));
                calResVo.setFv(DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(fv)));
                steps.add(createStep("危险截面校核", "吊耳中心轴线的分力 Fv",
                    "Fv = Fy × sin(θ)",
                    DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(fv)) + " N", 1, null, null));
            });

        // 平行于吊耳板的分力 Fh
        safeStep(steps, "危险截面校核", "平行于吊耳板的分力 Fh",
            "Fh = Fy × cos(θ)", () -> {
                BigDecimal fy = DecimalUtils.parseBigDecimal(calResVo.getFy(), "Fy");
                BigDecimal theta = DecimalUtils.parseBigDecimal(bo.getM_dTheta(), "m_dθ");
                double cosVal = Math.cos(Math.toRadians(theta.doubleValue()));
                BigDecimal fh = fy.multiply(new BigDecimal(String.valueOf(cosVal)));
                calResVo.setFh(DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(fh)));
                steps.add(createStep("危险截面校核", "平行于吊耳板的分力 Fh", "",
                    DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(fh)) + " N", 1, null, null));
            });

        // 耳板根部弯矩
        safeStep(steps, "危险截面校核", "耳板根部弯矩 M",
            "M = Fh × m_dL1", () -> {
                BigDecimal fh = DecimalUtils.parseBigDecimal(calResVo.getFh(), "Fh");
                BigDecimal L1 = DecimalUtils.parseBigDecimal(bo.getM_dL1(), "m_dL1");
                BigDecimal m = fh.multiply(L1);
                calResVo.setM(DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(m)));
                steps.add(createStep("危险截面校核", "耳板根部弯矩 M", "",
                    DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(m)) + " N·mm", 1, null, null));
            });

        // B-B截面拉应力（起吊工况）
        safeStep(steps, "危险截面校核", "B-B截面拉应力 PullB",
            "PullB = Fy / B", () -> {
                BigDecimal fy = DecimalUtils.parseBigDecimal(calResVo.getFy(), "Fy");
                BigDecimal B = DecimalUtils.parseBigDecimal(calResVo.getB(), "B");
                BigDecimal pullB = fy.divide(B, 10, RoundingMode.HALF_UP);
                calResVo.setPullB(DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(pullB)));
                BigDecimal permit = DecimalUtils.parseBigDecimal(calResVo.getPermitPullStress(), "PermitPullStress");
                int cmp = pullB.compareTo(permit);
                calResVo.setCA(cmp <= 0 ? "≤" : ">");
                calResVo.setCAR(cmp <= 0 ? "满足强度要求" : "不满足强度要求");
                steps.add(createStep("危险截面校核", "B-B截面拉应力",
                    "PullB = Fy / B",
                    DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(pullB)) + " MPa "
                        + calResVo.getCA() + " " + calResVo.getPermitPullStress() + " MPa",
                    cmp <= 0 ? 1 : 0, calResVo.getPermitPullStress() + " MPa", calResVo.getCAR()));
            });

        // 吊耳孔挤压应力
        safeStep(steps, "危险截面校核", "吊耳孔挤压应力", "HoleStress = Fy / AD", () -> {
            BigDecimal fy = DecimalUtils.parseBigDecimal(calResVo.getFy(), "Fy");
            BigDecimal ad = DecimalUtils.parseBigDecimal(calResVo.getAD(), "AD");
            BigDecimal holeStress = fy.divide(ad, 10, RoundingMode.HALF_UP);
            calResVo.setHoleStress(DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(holeStress)));
            BigDecimal bearing = DecimalUtils.parseBigDecimal(calResVo.getBearingStress(), "BearingStress");
            int cmp = holeStress.compareTo(bearing);
            calResVo.setHB(cmp <= 0 ? "≤" : ">");
            calResVo.setHBR(cmp <= 0 ? "满足强度要求" : "不满足强度要求");
            steps.add(createStep("危险截面校核", "吊耳孔挤压应力",
                "HoleStress = Fy / AD",
                DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(holeStress)) + " MPa",
                cmp <= 0 ? 1 : 0, calResVo.getBearingStress() + " MPa", calResVo.getHBR()));
        });

        // C-C截面合成应力（危险角度工况）
        safeStep(steps, "危险截面校核", "C-C截面拉应力 PullC",
            "PullC = Fv / C", () -> {
                BigDecimal fv = DecimalUtils.parseBigDecimal(calResVo.getFv(), "Fv");
                BigDecimal C = DecimalUtils.parseBigDecimal(calResVo.getC(), "C");
                BigDecimal pullC = fv.divide(C, 10, RoundingMode.HALF_UP);
                calResVo.setPullC(DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(pullC)));
                steps.add(createStep("危险截面校核", "C-C截面拉应力",
                    "PullC = Fv / C",
                    DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(pullC)) + " MPa", 1, null, null));
            });

        safeStep(steps, "危险截面校核", "C-C截面剪应力 CcutC",
            "CcutC = Fh / C", () -> {
                BigDecimal fh = DecimalUtils.parseBigDecimal(calResVo.getFh(), "Fh");
                BigDecimal C = DecimalUtils.parseBigDecimal(calResVo.getC(), "C");
                BigDecimal ccutC = fh.divide(C, 10, RoundingMode.HALF_UP);
                calResVo.setCcutC(DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(ccutC)));
                steps.add(createStep("危险截面校核", "C-C截面剪应力", "",
                    DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(ccutC)) + " MPa", 1, null, null));
            });

        safeStep(steps, "危险截面校核", "C-C截面合成应力 ComposeStress",
            "ComposeStress = sqrt((PullC+BendC)² + CcutC²)", () -> {
                BigDecimal pullC = DecimalUtils.parseBigDecimal(calResVo.getPullC(), "PullC");
                BigDecimal ccutC = DecimalUtils.parseBigDecimal(calResVo.getCcutC(), "CcutC");
                BigDecimal compose = new BigDecimal(String.valueOf(
                    Math.sqrt(Math.pow(pullC.doubleValue() + pullC.doubleValue(), 2)
                        + Math.pow(ccutC.doubleValue(), 2))));
                calResVo.setComposeStress(DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(compose)));
                BigDecimal permit = DecimalUtils.parseBigDecimal(calResVo.getPermitPullStress(), "PermitPullStress");
                int cmp = compose.compareTo(permit);
                calResVo.setZB(cmp <= 0 ? "≤" : ">");
                calResVo.setZBR(cmp <= 0 ? "满足强度要求" : "不满足强度要求");
                steps.add(createStep("危险截面校核", "C-C截面合成应力", "",
                    DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(compose)) + " MPa "
                        + calResVo.getZB() + " " + calResVo.getPermitPullStress() + " MPa",
                    cmp <= 0 ? 1 : 0, calResVo.getPermitPullStress() + " MPa", calResVo.getZBR()));
            });

        // 耳板力分解: Fh1=Fy×tanθ, Fh2=Fy×cosθ
        safeStep(steps, "危险截面校核", "耳板力分解", "", () -> {
            BigDecimal fy = DecimalUtils.parseBigDecimal(calResVo.getFy(), "Fy");
            BigDecimal theta = DecimalUtils.parseBigDecimal(bo.getM_dTheta(), "m_dθ");
            double tanVal = Math.tan(Math.toRadians(theta.doubleValue()));
            double cosVal = Math.cos(Math.toRadians(theta.doubleValue()));
            BigDecimal fh1 = fy.multiply(bd(tanVal));
            BigDecimal fh2 = fy.multiply(bd(cosVal));
            calResVo.setFh1(rd(fh1));
            calResVo.setFh2(rd(fh2));

            BigDecimal C = nvl(calResVo.getC(), "1");
            BigDecimal ccut2 = fh2.divide(C, 10, RoundingMode.HALF_UP);
            BigDecimal ccut1 = nvl(calResVo.getCcutC(), "0");
            calResVo.setCcutC2(rd(ccut2));
            BigDecimal ccur = BigDecimal.valueOf(
                Math.sqrt(ccut1.pow(2).doubleValue() + ccut2.pow(2).doubleValue()));
            calResVo.setCcurC(rd(ccur));
            calResVo.setShearStressB_B(calResVo.getBcutB());
        });
    }

    // ==================== 危险截面校核：管式吊耳 ====================

    private void calcTubularCritical(LugCalBo bo, List<BalanceBeamStepVo> steps, LugCalResVo calResVo) {
        calResVo.setQ(bo.getRatedLoad());
        calResVo.setSportValue(bo.getDynamicFactor());
        calResVo.setAsymmetryValue(bo.getAsymmetryFactor());

        // 竖直方向载荷
        safeStep(
            steps,
            "危险截面校核",
            "竖直方向载荷 Fv",
            "Fv = Q × 9800 × ndyna × nasym / 2", () -> {
                BigDecimal Q = DecimalUtils.parseBigDecimal(bo.getRatedLoad(), "额定载荷");
                BigDecimal fv = Q.multiply(new BigDecimal("9800"))
                    .multiply(DecimalUtils.parseBigDecimal(bo.getDynamicFactor(), "动载系数"))
                    .multiply(DecimalUtils.parseBigDecimal(bo.getAsymmetryFactor(), "不均匀系数"))
                    .divide(new BigDecimal("2"), 10, RoundingMode.HALF_UP);
                calResVo.setFv(DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(fv)));
                steps.add(createStep("危险截面校核", "竖直方向载荷 Fv", "",
                    DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(fv)) + " N", 1, null, null));
            });

        // 横向载荷
        safeStep(steps, "危险截面校核", "横向载荷 Fh",
            "Fh = Fv / tan(α)", () -> {

                BigDecimal fv = DecimalUtils.parseBigDecimal(
                    calResVo.getFv(), "Fv"
                );

                BigDecimal angle = DecimalUtils.parseBigDecimal(
                    bo.getRopeAngle(), "ropeAngle"
                );

                double tanVal = Math.tan(
                    Math.toRadians(angle.doubleValue())
                );

                BigDecimal fh = Math.abs(tanVal) < 1e-10
                    ? BigDecimal.ZERO
                    : fv.divide(
                    new BigDecimal(String.valueOf(tanVal)),
                    10,
                    RoundingMode.HALF_UP
                );

                calResVo.setFh(
                    DecimalUtils.roundToString(
                        DecimalUtils.roundToBigDecimal(fh)
                    )
                );

                steps.add(createStep(
                    "危险截面校核",
                    "横向载荷 Fh",
                    "Fh = Fv / tan(α)",
                    DecimalUtils.roundToString(
                        DecimalUtils.roundToBigDecimal(fh)
                    ) + " N",
                    1,
                    null,
                    null
                ));
            });

        // 径向弯矩（管式特有）
        safeStep(steps, "危险截面校核", "径向弯矩 Mb",
            "Mb = Fv × m_dL1", () -> {
                BigDecimal fv = DecimalUtils.parseBigDecimal(calResVo.getFv(), "Fv");
                BigDecimal L1 = DecimalUtils.parseBigDecimal(bo.getM_dL1(), "m_dL1");
                BigDecimal mb = fv.multiply(L1);
                calResVo.setMb(DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(mb)));
                steps.add(createStep("危险截面校核", "径向弯矩 Mb", "",
                    DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(mb)) + " N·mm", 1, null, null));
            });

        // B-B截面剪应力
        safeStep(steps, "危险截面校核", "B-B截面剪应力 BcutB",
            "BcutB = 1.5 × Fv / B", () -> {
                BigDecimal fv = DecimalUtils.parseBigDecimal(calResVo.getFv(), "Fv");
                BigDecimal B = DecimalUtils.parseBigDecimal(calResVo.getB(), "B");
                BigDecimal bcutB = new BigDecimal("1.5").multiply(fv).divide(B, 10, RoundingMode.HALF_UP);
                calResVo.setBcutB(DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(bcutB)));
                steps.add(createStep("危险截面校核", "B-B截面剪应力", "",
                    DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(bcutB)) + " MPa", 1, null, null));
            });

        // 弯曲应力 σ1
        safeStep(steps, "危险截面校核", "弯曲应力 σ1",
            "σ1 = Mb / Wb", () -> {
                BigDecimal mb = DecimalUtils.parseBigDecimal(calResVo.getMb(), "Mb");
                BigDecimal wb = DecimalUtils.parseBigDecimal(calResVo.getWb(), "Wb");
                BigDecimal s1 = mb.divide(wb, 10, RoundingMode.HALF_UP);
                calResVo.setSigma1(DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(s1)));
                steps.add(createStep("危险截面校核", "弯曲应力 σ1", "",
                    DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(s1)) + " MPa", 1, null, null));
            });

        // 轴向应力 σ2
        safeStep(steps, "危险截面校核", "轴向应力 σ2",
            "σ2 = Fh / B", () -> {
                BigDecimal fh = DecimalUtils.parseBigDecimal(calResVo.getFh(), "Fh");
                BigDecimal B = DecimalUtils.parseBigDecimal(calResVo.getB(), "B");
                BigDecimal s2 = fh.divide(B, 10, RoundingMode.HALF_UP);
                calResVo.setSigma2(DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(s2)));
                steps.add(createStep("危险截面校核", "轴向应力 σ2", "",
                    DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(s2)) + " MPa", 1, null, null));
            });

        // 合成应力
        safeStep(steps, "危险截面校核", "合成应力 ComposeStress",
            "ComposeStress = sqrt(σ3² + 4 × BcutB²)", () -> {
                BigDecimal s1 = DecimalUtils.parseBigDecimal(calResVo.getSigma1(), "σ1");
                BigDecimal s2 = DecimalUtils.parseBigDecimal(calResVo.getSigma2(), "σ2");
                BigDecimal bcutB = DecimalUtils.parseBigDecimal(calResVo.getBcutB(), "BcutB");
                BigDecimal s3 = s1.abs().add(s2.abs());
                calResVo.setSigma3(DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(s3)));
                double composeVal = Math.sqrt(Math.pow(s3.doubleValue(), 2)
                    + 4 * Math.pow(bcutB.doubleValue(), 2));
                BigDecimal compose = new BigDecimal(String.valueOf(composeVal));
                calResVo.setComposeStress(DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(compose)));
                BigDecimal permit = DecimalUtils.parseBigDecimal(calResVo.getPermitPullStress(), "PermitPullStress");
                int cmp = compose.compareTo(permit);
                calResVo.setZB(cmp <= 0 ? "≤" : ">");
                calResVo.setZBR(cmp <= 0 ? "满足强度要求" : "不满足强度要求");
                steps.add(createStep("危险截面校核", "合成应力",
                    "ComposeStress = sqrt(σ3² + 4×BcutB²)",
                    DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(compose)) + " MPa "
                        + calResVo.getZB() + " " + calResVo.getPermitPullStress() + " MPa",
                    cmp <= 0 ? 1 : 0, calResVo.getPermitPullStress() + " MPa", calResVo.getZBR()));
            });

        // A-A截面剪应力
        safeStep(steps, "危险截面校核", "A-A截面剪应力 CutStress",
            "CutStress = 1.5 × Fv / A", () -> {
                BigDecimal fv = DecimalUtils.parseBigDecimal(calResVo.getFv(), "Fv");
                BigDecimal A = DecimalUtils.parseBigDecimal(calResVo.getA(), "A");
                BigDecimal cutStress = new BigDecimal("1.5").multiply(fv).divide(A, 10, RoundingMode.HALF_UP);
                calResVo.setCutStress(DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(cutStress)));
                BigDecimal permitCut = DecimalUtils.parseBigDecimal(calResVo.getPermitCutStress(), "PermitCutStress");
                int cmp = cutStress.compareTo(permitCut);
                calResVo.setCA(cmp <= 0 ? "≤" : ">");
                calResVo.setCAR(cmp <= 0 ? "满足强度要求" : "不满足强度要求");
                steps.add(createStep("危险截面校核", "A-A截面剪应力",
                    "CutStress = 1.5 × Fv / A",
                    DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(cutStress)) + " MPa "
                        + calResVo.getCA() + " " + calResVo.getPermitCutStress() + " MPa",
                    cmp <= 0 ? 1 : 0, calResVo.getPermitCutStress() + " MPa", calResVo.getCAR()));
            });
    }

    // ==================== 截面性质：吊盖 ====================

    private void calcCoverSection(LugCalBo bo, List<BalanceBeamStepVo> steps, LugCalResVo calResVo) {
        safeStep(steps, "截面性质", "A-A截面面积 A",
            "A = (R - D0 + e) × T", () -> {
                BigDecimal R = DecimalUtils.parseBigDecimal(bo.getEarRadius(), "R");
                BigDecimal D0 = DecimalUtils.parseBigDecimal(bo.getEarHoleDia(), "D0");
                BigDecimal T = DecimalUtils.parseBigDecimal(bo.getEarThickness(), "T");
                BigDecimal e = nvl(bo.getEccentricity(), "0");
                BigDecimal A = R
                    .subtract(D0.multiply(new BigDecimal("0.5")))
                    .add(e)
                    .multiply(T);
                calResVo.setA(DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(A)));
                steps.add(createStep("截面性质", "A-A截面面积 A", "",
                    DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(A)) + " mm²", 1, null, null));
            });

        safeStep(steps, "截面性质", "B-B截面面积 B",
            "B = (2R - D0) × T", () -> {
                BigDecimal R = DecimalUtils.parseBigDecimal(bo.getEarRadius(), "R");
                BigDecimal D0 = DecimalUtils.parseBigDecimal(bo.getEarHoleDia(), "D0");
                BigDecimal T = DecimalUtils.parseBigDecimal(bo.getEarThickness(), "T");
                BigDecimal B = new BigDecimal("2").multiply(R).subtract(D0).multiply(T);
                calResVo.setB(DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(B)));
                steps.add(createStep("截面性质", "B-B截面面积 B", "",
                    DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(B)) + " mm²", 1, null, null));
            });

        safeStep(steps, "截面性质", "C-C截面抗弯模量 W",
            "W = (2R)² × T / 6", () -> {
                BigDecimal R = DecimalUtils.parseBigDecimal(bo.getEarRadius(), "R");
                BigDecimal T = DecimalUtils.parseBigDecimal(bo.getEarThickness(), "T");
                BigDecimal twoR = new BigDecimal("2").multiply(R);
                BigDecimal W = twoR.pow(2).multiply(T).divide(new BigDecimal("6"), 10, RoundingMode.HALF_UP);
                calResVo.setW(DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(W)));
                steps.add(createStep("截面性质", "C-C截面抗弯模量 W", "",
                    DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(W)) + " mm³", 1, null, null));
            });

        // 销轴截面面积
        safeStep(steps, "截面性质", "销轴截面面积 XZ",
            "XZ = π × d² / 4", () -> {
                BigDecimal d = DecimalUtils.parseBigDecimal(bo.getPinDiameter(), "销轴直径d");
                BigDecimal xz = new BigDecimal(String.valueOf(Math.PI))
                    .multiply(d.pow(2)).divide(new BigDecimal("4"), 10, RoundingMode.HALF_UP);
                calResVo.setXZ(DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(xz)));
                steps.add(createStep("截面性质", "销轴截面面积 XZ", "",
                    DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(xz)) + " mm²", 1, null, null));
            });

        // 透传吊盖结构参数
        calResVo.setM_dR(bo.getEarRadius());
        calResVo.setM_dD0(bo.getEarHoleDia());
        calResVo.setM_dT(bo.getEarThickness());
        calResVo.setM_dT1(bo.getDiscThickness());
        // 吊盖中 m_dD 复用为销轴直径（截面性质XZ），后面危险截面再覆盖为螺栓直径
        calResVo.setM_dD(bo.getPinDiameter());
        calResVo.setM_dRubPara("0.15");
    }

    // ==================== 截面性质：管式吊耳 ====================

    private void calcTubularSection(LugCalBo bo, List<BalanceBeamStepVo> steps, LugCalResVo calResVo) {
        // 管道截面: A = π×(D₀² - d²)/4, d = D₀ - 2×S3(管轴壁厚)
        safeStep(steps, "截面性质", "横截面面积 A",
            "A = π×(D₀² - d²) / 4", () -> {
                BigDecimal D0 = pipeOD(bo);
                String thickStr = (bo.getPipeWallThickness() != null && !bo.getPipeWallThickness().trim().isEmpty())
                    ? bo.getPipeWallThickness() : bo.getM_dS0();
                BigDecimal t = nvl(thickStr, "10");
                BigDecimal inner = D0.subtract(TWO.multiply(t));
                BigDecimal area = PI.multiply(D0.pow(2).subtract(inner.pow(2)))
                    .divide(new BigDecimal("4"), 10, RoundingMode.HALF_UP);
                calResVo.setA(DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(area)));
                calResVo.setB(calResVo.getA()); // 管式 B=A
                calResVo.setPipeInnerDia(rd(inner)); // 内径 d = D0-2S3
                steps.add(createStep("截面性质", "横截面面积 A", "",
                    DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(area)) + " mm²", 1, null, null));
            });

        // 惯性矩: I = π×(D₀⁴ - d⁴) / 64
        safeStep(steps, "截面性质", "惯性矩 IBB",
            "IBB = π×(D₀⁴ - d⁴) / 64", () -> {
                BigDecimal D0 = pipeOD(bo);
                String thickStr2 = (bo.getPipeWallThickness() != null && !bo.getPipeWallThickness().trim().isEmpty())
                    ? bo.getPipeWallThickness() : bo.getM_dS0();
                BigDecimal t = nvl(thickStr2, "10");
                BigDecimal inner = D0.subtract(TWO.multiply(t));
                BigDecimal ibb = new BigDecimal(String.valueOf(Math.PI))
                    .multiply(D0.pow(4).subtract(inner.pow(4)))
                    .divide(new BigDecimal("64"), 10, RoundingMode.HALF_UP);
                calResVo.setIBB(DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(ibb)));
                steps.add(createStep("截面性质", "惯性矩 IBB", "",
                    DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(ibb)) + " mm⁴", 1, null, null));
            });

        // 抗弯模量: W = I / (D₀/2)
        safeStep(steps, "截面性质", "抗弯模量 Wb",
            "Wb = 2 × IBB / D₀", () -> {
                BigDecimal D0 = pipeOD(bo);
                BigDecimal ibb = DecimalUtils.parseBigDecimal(calResVo.getIBB(), "IBB");
                BigDecimal wb = new BigDecimal("2").multiply(ibb)
                    .divide(D0, 10, RoundingMode.HALF_UP);
                calResVo.setWb(DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(wb)));
                steps.add(createStep("截面性质", "抗弯模量 Wb", "",
                    DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(wb)) + " mm³", 1, null, null));
            });

        // 吊耳孔挤压面积: AD = D × (设备厚度+补强板厚度)
        safeStep(steps, "截面性质", "吊耳孔挤压面积 AD",
            "AD = D × t_eff", () -> {
                BigDecimal D = DecimalUtils.parseBigDecimal(bo.getM_dD(), "m_dD");
                BigDecimal teff = nvl(bo.getM_dS0(), "10")
                    .add(nvl(bo.getReinfPlateThickness(), "0"));
                BigDecimal ad = D.multiply(teff);
                calResVo.setAD(DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(ad)));
                steps.add(createStep("截面性质", "吊耳孔挤压面积 AD", "",
                    DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(ad)) + " mm²", 1, null, null));
            });

        // 管式截面补充参数
        safeStep(steps, "截面性质", "外半径 R0", "R0 = D₀/2", () -> {
            BigDecimal D0 = pipeOD(bo);
            BigDecimal r0 = D0.divide(TWO, 10, RoundingMode.HALF_UP);
            calResVo.setR0(rd(r0));
            calResVo.setWa(calResVo.getWb());     // 圆管 Wa = Wb
            calResVo.setIAA(calResVo.getIBB());   // 圆管 IAA = IBB
            calResVo.setIc(calResVo.getIBB());    // 圆管 Ic = IBB
            calResVo.setI1(calResVo.getIBB());    // 圆管 I1 = IBB
            calResVo.setI2(calResVo.getIBB());
            calResVo.setI3(calResVo.getIBB());
            steps.add(createStep("截面性质", "外半径 R0", "",
                rd(r0) + " mm", 1, null, null));
        });
    }

    // ==================== 危险截面校核：吊盖 ====================

    private void calcCoverCritical(LugCalBo bo, List<BalanceBeamStepVo> steps, LugCalResVo calResVo) {
        calResVo.setCapability(bo.getRatedLoad());
        calResVo.setSportValue(bo.getDynamicFactor());
        calResVo.setAsymmetryValue(bo.getAsymmetryFactor());
        calResVo.setSafetyValue(bo.getSafetyFactor());

        String earCount = bo.getHangEars();
        BigDecimal eyeNum = "single".equalsIgnoreCase(bo.getHangEars())
            ? BigDecimal.ONE
            : new BigDecimal("2");
        calResVo.setIEyeNum(DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(eyeNum)));

        // 竖直载荷: Fv = Q × 9.8 × 1000 × (n0×n1×n2) / m
        safeStep(steps, "危险截面校核", "竖直方向载荷 Fv",
            "Fv = Q×9.8×1000×(n0×n1×n2)/m", () -> {
                BigDecimal Q = DecimalUtils.parseBigDecimal(bo.getRatedLoad(), "额定载荷");
                BigDecimal safety = DecimalUtils.parseBigDecimal(bo.getSafetyFactor(), "安全系数");
                BigDecimal sport = DecimalUtils.parseBigDecimal(bo.getDynamicFactor(), "动载系数");
                BigDecimal asym = DecimalUtils.parseBigDecimal(bo.getAsymmetryFactor(), "不均匀系数");
                BigDecimal fv = Q.multiply(new BigDecimal("9800"))
                    .multiply(safety)
                    .multiply(sport)
                    .multiply(asym)
                    .divide(eyeNum, 10, RoundingMode.HALF_UP);
                calResVo.setFv(DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(fv)));
                steps.add(createStep("危险截面校核", "竖直方向载荷 Fv", "",
                    DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(fv)) + " N", 1, null, null));
            });

        // A-A截面剪应力
        safeStep(steps, "危险截面校核", "A-A截面剪应力 VCutStress",
            "τ = 1.5 × 0.5 × Fv / A", () -> {
                BigDecimal fv = DecimalUtils.parseBigDecimal(calResVo.getFv(), "Fv");
                BigDecimal A = DecimalUtils.parseBigDecimal(calResVo.getA(), "A");
                BigDecimal vCut = new BigDecimal("0.75").multiply(fv).divide(A, 10, RoundingMode.HALF_UP);
                calResVo.setVCutStress(DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(vCut)));
                BigDecimal permitCut = DecimalUtils.parseBigDecimal(calResVo.getPermitCutStress(), "PermitCutStress");
                int cmp = vCut.compareTo(permitCut);
                calResVo.setCA(cmp <= 0 ? "≤" : ">");
                calResVo.setCAR(cmp <= 0 ? "满足强度要求" : "不满足强度要求");
                steps.add(createStep("危险截面校核", "A-A截面剪应力",
                    "τ = 0.75 × Fv / A",
                    DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(vCut)) + " MPa "
                        + calResVo.getCA() + " " + calResVo.getPermitCutStress() + " MPa",
                    cmp <= 0 ? 1 : 0, calResVo.getPermitCutStress() + " MPa", calResVo.getCAR()));
            });

        // B-B截面拉应力
        safeStep(steps, "危险截面校核", "B-B截面拉应力 VPullStress",
            "σ = Fv / B", () -> {
                BigDecimal fv = DecimalUtils.parseBigDecimal(calResVo.getFv(), "Fv");
                BigDecimal B = DecimalUtils.parseBigDecimal(calResVo.getB(), "B");
                BigDecimal vPull = fv.divide(B, 10, RoundingMode.HALF_UP);
                calResVo.setVPullStress(DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(vPull)));
                BigDecimal permit = DecimalUtils.parseBigDecimal(calResVo.getPermitPullStress(), "PermitPullStress");
                int cmp = vPull.compareTo(permit);
                calResVo.setCB(cmp <= 0 ? "≤" : ">");
                calResVo.setCBR(cmp <= 0 ? "满足强度要求" : "不满足强度要求");
                steps.add(createStep("危险截面校核", "B-B截面拉应力",
                    "σ = Fv / B",
                    DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(vPull)) + " MPa "
                        + calResVo.getCB() + " " + calResVo.getPermitPullStress() + " MPa",
                    cmp <= 0 ? 1 : 0, calResVo.getPermitPullStress() + " MPa", calResVo.getCBR()));
            });

        // C-C截面中心应力
        safeStep(steps, "危险截面校核", "C-C截面中心应力 CenterStress",
            "σC = 6×Fv×m×Kc/100 / T1²", () -> {
                BigDecimal fv = DecimalUtils.parseBigDecimal(calResVo.getFv(), "Fv");
                BigDecimal T1 = DecimalUtils.parseBigDecimal(bo.getDiscThickness(), "T1");
                // Kc默认值≈螺栓间距/2，简化使用100mm
                BigDecimal Kc = new BigDecimal("100");
                BigDecimal center = new BigDecimal("6")
                    .multiply(fv)
                    .multiply(eyeNum)
                    .multiply(Kc)
                    .divide(new BigDecimal("100"), 10, RoundingMode.HALF_UP)
                    .divide(T1.pow(2), 10, RoundingMode.HALF_UP);
                calResVo.setCenterStress(DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(center)));
                steps.add(createStep("危险截面校核", "C-C截面中心应力", "",
                    DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(center)) + " MPa", 1, null, null));
            });

        // 螺栓预紧力
        safeStep(steps, "危险截面校核", "螺栓预紧力 F0",
            "F0 = (Fv × m) / (N × n)", () -> {
                BigDecimal fv = DecimalUtils.parseBigDecimal(calResVo.getFv(), "Fv");
                BigDecimal nBolt = nvl(bo.getBoltCount(), "4");
                BigDecimal rubPara = new BigDecimal("0.15"); // 摩擦系数默认0.15
                BigDecimal f0 = fv.multiply(eyeNum)
                    .divide(nBolt.multiply(rubPara), 10, RoundingMode.HALF_UP);
                calResVo.setF0(DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(f0)));
                calResVo.setM_iN(DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(nBolt)));
                steps.add(createStep("危险截面校核", "螺栓预紧力 F0", "",
                    DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(f0)) + " N", 1, null, null));
            });

        // 螺栓拉应力
        safeStep(steps, "危险截面校核", "螺栓拉应力 BoltStress",
            "σmax = 4×(Fv/n + F0)/(π×D²)", () -> {
                BigDecimal fv = DecimalUtils.parseBigDecimal(calResVo.getFv(), "Fv");
                BigDecimal f0 = DecimalUtils.parseBigDecimal(calResVo.getF0(), "F0");
                BigDecimal nBolt = nvl(bo.getBoltCount(), "4");
                BigDecimal D = nvl(bo.getBoltDiameter(), "24"); // 螺栓直径mm
                BigDecimal boltStress = new BigDecimal("4")
                    .multiply(fv.divide(nBolt, 10, RoundingMode.HALF_UP).add(f0))
                    .divide(new BigDecimal(String.valueOf(Math.PI)).multiply(D.pow(2)),
                        10, RoundingMode.HALF_UP);
                calResVo.setBoltStress(DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(boltStress)));
                calResVo.setBoltPermitPStress(calResVo.getPermitPullStress());
                BigDecimal permit = DecimalUtils.parseBigDecimal(calResVo.getPermitPullStress(), "PermitPullStress");
                int cmp = boltStress.compareTo(permit);
                calResVo.setCW(cmp <= 0 ? "≤" : ">");
                calResVo.setCWR(cmp <= 0 ? "满足强度要求" : "不满足强度要求");
                steps.add(createStep("危险截面校核", "螺栓拉应力",
                    "σmax = 4×(Fv/N + F0) / (π×D²)",
                    DecimalUtils.roundToString(DecimalUtils.roundToBigDecimal(boltStress)) + " MPa "
                        + calResVo.getCW() + " " + calResVo.getBoltPermitPStress() + " MPa",
                    cmp <= 0 ? 1 : 0, calResVo.getBoltPermitPStress() + " MPa", calResVo.getCWR()));
            });

        // C-C截面弯曲: σmax = 6×FV×H/(T×(2R)²)
        safeStep(steps, "危险截面校核", "C-C截面弯曲应力 Cbend",
            "σ = 6×Fv×H / (T×(2R)²)", () -> {
                BigDecimal fv = DecimalUtils.parseBigDecimal(calResVo.getFv(), "Fv");
                BigDecimal H = nvl(bo.getHoleCenterH(), "280");
                BigDecimal T = nvl(bo.getEarThickness(), "50");
                BigDecimal R = nvl(bo.getEarRadius(), "180");
                BigDecimal cbend = SIX.multiply(fv).multiply(H)
                    .divide(T.multiply(TWO.multiply(R).pow(2)), 10, RoundingMode.HALF_UP);
                calResVo.setCbend(rd(cbend));
                BigDecimal permit = DecimalUtils.parseBigDecimal(calResVo.getPermitPullStress(), "PermitPullStress");
                int cmp = cbend.compareTo(permit);
                calResVo.setCC(cmp <= 0 ? "≤" : ">");
                calResVo.setCCR(cmp <= 0 ? "满足强度要求" : "不满足强度要求");
            });

        // 焊缝相关计算 —— 仅焊接吊盖
        if ("weld".equalsIgnoreCase(bo.getHangProcess())) {

            // 焊缝长度
            safeStep(steps, "危险截面校核", "焊缝长度 L",
                "L = 4(or 8)×(2R+T)", () -> {

                    BigDecimal R = nvl(bo.getEarRadius(), "180");
                    BigDecimal T = nvl(bo.getEarThickness(), "50");

                    BigDecimal weldMultiplier =
                        "single".equalsIgnoreCase(bo.getHangEars())
                            ? new BigDecimal("4")
                            : new BigDecimal("8");

                    BigDecimal L = weldMultiplier.multiply(
                        TWO.multiply(R).add(T)
                    );

                    calResVo.setWeldLength(rd(L));
                });

            // 水平焊缝应力
            safeStep(steps, "危险截面校核", "水平焊缝应力 HWeldStress",
                "τ = Fv / (2×R×T)", () -> {

                    BigDecimal fv = DecimalUtils.parseBigDecimal(calResVo.getFv(), "Fv");
                    BigDecimal R = nvl(bo.getEarRadius(), "180");
                    BigDecimal T = nvl(bo.getEarThickness(), "50");

                    BigDecimal hWs = fv.divide(
                        TWO.multiply(R).multiply(T),
                        10,
                        RoundingMode.HALF_UP
                    );

                    calResVo.setHWeldStress(rd(hWs));
                });

            // 竖直焊缝应力
            safeStep(steps, "危险截面校核", "竖直焊缝应力 VWeldStress",
                "τ = Fv / (0.7×0.707×h×L)", () -> {

                    BigDecimal fv = DecimalUtils.parseBigDecimal(calResVo.getFv(), "Fv");
                    BigDecimal h = nvl(bo.getWeldLegHeight(), "10");
                    BigDecimal L = nvl(calResVo.getWeldLength(), "1");

                    BigDecimal factor = new BigDecimal("0.7")
                        .multiply(new BigDecimal("0.707"))
                        .multiply(h)
                        .multiply(L);

                    BigDecimal vWs = fv.divide(
                        factor,
                        10,
                        RoundingMode.HALF_UP
                    );

                    calResVo.setVWeldStress(rd(vWs));
                });
        }

    }

    // ==================== 销轴校核 ====================

    private void calcSpindleCheck(
        LugCalBo bo,
        List<BalanceBeamStepVo> steps,
        LugCalResVo calResVo) {

        safeStep(
            steps,
            "销轴校核",
            "销轴强度校核",
            "σ = √(σb² + 4τ²)",
            () -> {

                // -------------------- 材料参数 --------------------

                BigDecimal yieldStr = DecimalUtils.parseBigDecimal(
                    bo.getLugYieldStrength(),
                    "销轴屈服强度"
                );

                BigDecimal tensileStr = DecimalUtils.parseBigDecimal(
                    bo.getLugTensileStrength(),
                    "销轴抗拉强度"
                );

                BigDecimal safety = DecimalUtils.parseBigDecimal(
                    bo.getSafetyFactor(),
                    "销轴安全系数"
                );

                BigDecimal ratio = yieldStr.divide(
                    tensileStr,
                    10,
                    RoundingMode.HALF_UP
                );

                BigDecimal permitPull = calcPermitPullStress(
                    yieldStr,
                    tensileStr,
                    safety
                );

                BigDecimal permitCut = permitPull.divide(
                    new BigDecimal("1.732"),
                    10,
                    RoundingMode.HALF_UP
                );

                calResVo.setSpindleMaterial(bo.getLugMaterial());
                calResVo.setSpindledResistSTR(rd(tensileStr));
                calResVo.setSpindleSubmitSTR(rd(yieldStr));
                calResVo.setSpindleSafetyValue(rd(safety));
                calResVo.setSpindleSubResSTR(rd(ratio));
                calResVo.setSpindlePermitPullStress(rd(permitPull));
                calResVo.setSpindlePermitCutStress(rd(permitCut));

                // -------------------- 销轴参数 --------------------

                // F：前面吊盖危险截面中已经算好的单个吊耳载荷
                BigDecimal F = DecimalUtils.parseBigDecimal(
                    calResVo.getFv(),
                    "销轴载荷F"
                );

                // 页面对应：
                // c = 载荷宽度
                // l = 连接板间距
                // d = 销轴直径
                BigDecimal c = DecimalUtils.parseBigDecimal(
                    bo.getLoadWidth(),
                    "载荷宽度c"
                );

                BigDecimal l = DecimalUtils.parseBigDecimal(
                    bo.getConnectPlateSpace(),
                    "连接板间距L"
                );

                BigDecimal d = DecimalUtils.parseBigDecimal(
                    bo.getPinDiameter(),
                    "销轴直径d"
                );

                if (c.compareTo(BigDecimal.ZERO) <= 0) {
                    throw new IllegalArgumentException("载荷宽度c必须大于0");
                }

                if (l.compareTo(BigDecimal.ZERO) <= 0) {
                    throw new IllegalArgumentException("连接板间距L必须大于0");
                }

                if (d.compareTo(BigDecimal.ZERO) <= 0) {
                    throw new IllegalArgumentException("销轴直径d必须大于0");
                }

                calResVo.setSpindleF(rd(F));
                calResVo.setSpindlec(rd(c));
                calResVo.setSpindlel(rd(l));
                calResVo.setSpindled(rd(d));

                // -------------------- q = F / c --------------------

                BigDecimal q = F.divide(
                    c,
                    10,
                    RoundingMode.HALF_UP
                );

                calResVo.setSpindleDistributedLoad(rd(q));

                // -------------------- r = c / l --------------------

                BigDecimal r = c.divide(
                    l,
                    10,
                    RoundingMode.HALF_UP
                );

                calResVo.setSpindler(rd(r));

                // -------------------- 支座反力矩 Mab --------------------
                //
                // Mab = - q*c*l/24 × (3-r²)

                BigDecimal baseMoment = q
                    .multiply(c)
                    .multiply(l)
                    .divide(
                        new BigDecimal("24"),
                        10,
                        RoundingMode.HALF_UP
                    );

                BigDecimal mab = baseMoment
                    .multiply(
                        new BigDecimal("3")
                            .subtract(r.pow(2))
                    )
                    .negate();

                calResVo.setSpindleMab(rd(mab));

                // -------------------- 最大弯矩 --------------------
                //
                // Max = q*c*l/24 × (3-3r+r²)

                BigDecimal maxMoment = baseMoment.multiply(
                    new BigDecimal("3")
                        .subtract(
                            new BigDecimal("3").multiply(r)
                        )
                        .add(r.pow(2))
                );

                calResVo.setSpindleMax(rd(maxMoment));

                // 模板要求：Mab、Max 中较大者为 M
                // 强度校核取弯矩绝对值较大者
                BigDecimal M = mab.abs().compareTo(maxMoment.abs()) >= 0
                    ? mab.abs()
                    : maxMoment.abs();

                calResVo.setSpindleM(rd(M));

                // -------------------- 抗弯模量 --------------------
                //
                // W = 3.14*d³/32

                BigDecimal spindleW = new BigDecimal("3.14")
                    .multiply(d.pow(3))
                    .divide(
                        new BigDecimal("32"),
                        10,
                        RoundingMode.HALF_UP
                    );

                calResVo.setSpindleW(rd(spindleW));

                // -------------------- 弯曲应力 --------------------
                //
                // σb = M / W

                BigDecimal bentW = M.divide(
                    spindleW,
                    10,
                    RoundingMode.HALF_UP
                );

                calResVo.setSpindleBentW(rd(bentW));

                // -------------------- 销轴剪力 --------------------
                //
                // Q = q*c/2

                BigDecimal spindleQ = q
                    .multiply(c)
                    .divide(
                        TWO,
                        10,
                        RoundingMode.HALF_UP
                    );

                calResVo.setSpindleShearForce(rd(spindleQ));

                // -------------------- 剪切面积 --------------------
                //
                // A = 3.14*d²/4

                BigDecimal spindleA = new BigDecimal("3.14")
                    .multiply(d.pow(2))
                    .divide(
                        new BigDecimal("4"),
                        10,
                        RoundingMode.HALF_UP
                    );

                calResVo.setSpindleA(rd(spindleA));

                // -------------------- 最大剪应力 --------------------
                //
                // τmax = 4/3 × Q/A

                BigDecimal maxCut = new BigDecimal("4")
                    .multiply(spindleQ)
                    .divide(
                        new BigDecimal("3"),
                        10,
                        RoundingMode.HALF_UP
                    )
                    .divide(
                        spindleA,
                        10,
                        RoundingMode.HALF_UP
                    );

                calResVo.setSpindleMaxCut(rd(maxCut));

                // -------------------- 合成应力 --------------------
                //
                // σ = √(σb² + 4τ²)

                BigDecimal bentF = sqrt(
                    bentW.pow(2)
                        .add(
                            new BigDecimal("4")
                                .multiply(maxCut.pow(2))
                        )
                );

                calResVo.setSpindleBentF(rd(bentF));

                // -------------------- 强度判断 --------------------

                int cmp = bentF.compareTo(permitPull);

                calResVo.setSpindleZ(
                    cmp <= 0 ? "≤" : ">"
                );

                calResVo.setSpindleZResult(
                    cmp <= 0
                        ? "满足强度要求"
                        : "不满足强度要求"
                );

                steps.add(
                    createStep(
                        "销轴校核",
                        "销轴合成应力",
                        "σ = √(σb² + 4τ²)",
                        rd(bentF)
                            + " MPa "
                            + calResVo.getSpindleZ()
                            + " "
                            + rd(permitPull)
                            + " MPa",
                        cmp <= 0 ? 1 : 0,
                        rd(permitPull) + " MPa",
                        calResVo.getSpindleZResult()
                    )
                );
            }
        );
    }
    // ==================== 模板路由方法 ====================

    /**
     * 模块1 结构参数模板路由 — 按吊耳大类+分支维度选模板
     */
    private String getStructuralTemplate(LugCalBo bo) {
        String cat = bo.getLugCategory();

        if ("hang".equals(cat)) {
            return "struct/" + buildHangStructName(bo);
        }
        if ("tubular".equals(cat)) {
            return "struct/" + buildTubularStructName(bo);
        }
        if ("plate".equals(cat)) {
            return "struct/" + buildPlateStructName(bo);
        }
        return null;
    }

    private String buildHangStructName(LugCalBo bo) {
        StringBuilder sb = new StringBuilder("吊盖");
        if ("single".equalsIgnoreCase(bo.getHangEars())) {
            sb.append("单吊耳");
        } else {
            sb.append("双吊耳");
        }

        if ("forge".equalsIgnoreCase(bo.getHangProcess())) {
            sb.append("锻造");
        } else {
            sb.append("焊接");
        }
        sb.append("结构参数.docx");
        return sb.toString();
    }

    private String buildTubularStructName(LugCalBo bo) {
        StringBuilder sb = new StringBuilder();
        // 内筋板类型: 与前端级联 value / LugCalBo 一致，0~4
        String stiffener = bo.getStiffenerType();
        if ("0".equals(stiffener)) {
            sb.append("无内筋板");
        } else if ("1".equals(stiffener)) {
            sb.append("十字型");
        } else if ("2".equals(stiffener)) {
            sb.append("双十字型");
        } else if ("3".equals(stiffener)) {
            sb.append("井字型");
        } else if ("4".equals(stiffener)) {
            sb.append("双井字型");
        } else {
            return null;
        }
        // 补强板形状: 0无 / 1环形 / 2方形
        String shape = bo.getReinforceShape();
        if ("0".equals(shape)) {
            sb.append("无补强板");
        } else if ("1".equals(shape)) {
            sb.append("环形补强板");
        } else if ("2".equals(shape)) {
            sb.append("方形补强板");
        } else {
            return null;
        }
        // 外筋板: 0无 / 1有；无补强板时前端不传该级，按无外筋板处理
        if ("1".equals(bo.getHasOuterRib())) {
            sb.append("有外筋板");
        } else {
            sb.append("无外筋板");
        }
        sb.append("结构参数.docx");
        return sb.toString();
    }

    private String buildPlateStructName(LugCalBo bo) {
        String subType = bo.getPlateSubType();
        if ("main".equals(subType)) {
            return buildMainLugStructName(bo);
        } else {
            return buildTailLugStructName(bo);
        }
    }

    private String buildMainLugStructName(LugCalBo bo) {
        if ("1".equals(bo.getMainLugTangType())) {
            return "主吊耳增强板结构参数.docx";
        }
        // 单板
        StringBuilder sb = new StringBuilder("主吊耳单板");
        if ("1".equals(bo.getHasReinforceRing())) {
            sb.append("有加强环");
        } else {
            sb.append("无加强环");
        }
        if ("0".equals(bo.getMainLugForceDir())) {
            sb.append("拉力");
        } else {
            sb.append("压力");
        }
        sb.append("结构参数.docx");
        return sb.toString();
    }

    private String buildTailLugStructName(LugCalBo bo) {
        String count = bo.getTailLugPlies(); // 0=单板,1=双板
        if ("2".equals(bo.getTailLugDblType())) {
            return "溜尾吊耳四板结构参数.docx";
        }
        if ("1".equals(bo.getTailLugPlies())) {
            return buildTailDoubleStructName(bo);
        }
        // 单板
        StringBuilder sb = new StringBuilder("溜尾吊耳单板");
        if ("1".equals(bo.getTailLugRib())) {
            sb.append("有筋板");
        } else {
            sb.append("无筋板");
        }
        if ("1".equals(bo.getTailLugReinf())) {
            sb.append("有加强板");
        } else {
            sb.append("无加强板");
        }
        if ("1".equals(bo.getHasReinforceRing())) {
            sb.append("有加强环");
        } else {
            sb.append("无加强环");
        }
        sb.append("结构参数.docx");
        return sb.toString();
    }

    private String buildTailDoubleStructName(LugCalBo bo) {
        String conn = bo.getTailLugDblType(); // 0=焊接,1=穿透,2=四板
        if ("1".equals(conn)) {
            StringBuilder sb = new StringBuilder("溜尾吊耳双板穿透式");
            if ("1".equals(bo.getTailLugReinf())) {
                sb.append("有加强板");
            } else {
                sb.append("无加强板");
            }
            if ("1".equals(bo.getHasReinforceRing())) {
                sb.append("有加强环");
            } else {
                sb.append("无加强环");
            }
            sb.append("结构参数.docx");
            return sb.toString();
        }
        // 焊接式
        StringBuilder sb = new StringBuilder("溜尾吊耳双板焊接式");
        if ("1".equals(bo.getTailLugRib())) {
            sb.append("有筋板");
        } else {
            sb.append("无筋板");
        }
        if ("1".equals(bo.getTailLugReinf())) {
            sb.append("有加强板");
        } else {
            sb.append("无加强板");
        }
        if ("1".equals(bo.getHasReinforceRing())) {
            sb.append("有加强环");
        } else {
            sb.append("无加强环");
        }
        sb.append("结构参数.docx");
        return sb.toString();
    }

    /**
     * 模块2 许用应力模板路由 — 按吊耳类型分组 + 屈强比编号
     */
    private String getStressTemplate(LugCalBo bo, int ratioIndex) {
        String prefix = getStressPrefix(bo);
        return "stress/" + prefix + "吊耳材料及许用应力" + ratioIndex + ".docx";
    }

    private String getStressPrefix(LugCalBo bo) {
        String cat = bo.getLugCategory();
        if ("hang".equals(cat)) return "吊盖";
        if ("plate".equals(cat)) {
            if ("main".equals(bo.getPlateSubType())) {
                if ("1".equals(bo.getMainLugTangType())) {
                    return "主吊耳增强板";
                }
                return "主吊耳单板";
            }
            return "溜尾";
        }
        return "";
    }

    private int getStressTemplateIndex(BigDecimal ratio) {
        int cmp = ratio.compareTo(THRESHOLD);
        if (cmp < 0) return 1;
        if (cmp > 0) return 2;
        return 3;
    }

    /**
     * 模块3 截面性质模板路由
     */
    private String getSectionTemplate(LugCalBo bo) {
        String name = buildSectionName(bo);
        if (name == null) return null;
        return "section/" + name;
    }

    private String buildSectionName(LugCalBo bo) {
        String cat = bo.getLugCategory();
        if ("hang".equals(cat)) {
            return "吊盖截面性质.docx";
        }
        if ("tubular".equals(cat)) {
            // 内筋板类型: 0无 / 1十字 / 2双十字 / 3井字 / 4双井字
            String stiffener = bo.getStiffenerType();
            String prefix;
            if ("0".equals(stiffener)) prefix = "无内筋板";
            else if ("1".equals(stiffener)) prefix = "十字型";
            else if ("2".equals(stiffener)) prefix = "双十字型";
            else if ("3".equals(stiffener)) prefix = "井字型";
            else if ("4".equals(stiffener)) prefix = "双井字型";
            else return null;
            // 外筋板: 0无 / 1有；无补强板时按无外筋板
            String rib = "1".equals(bo.getHasOuterRib()) ? "有外筋板" : "无外筋板";
            return prefix + rib + "截面性质.docx";
        }
        if ("plate".equals(cat)) {
            if ("main".equals(bo.getPlateSubType())) {
                if ("1".equals(bo.getMainLugTangType())) {
                    String dir = "竖直".equals(bo.getHoistingCondition()) ? "竖直" : "水平";
                    return "主吊耳增强板(" + dir + ")截面性质.docx";
                }
                String ring = "1".equals(bo.getHasReinforceRing()) ? "有加强环" : "无加强环";
                return "主吊耳单板" + ring + "截面性质.docx";
            }
            // 溜尾吊耳
            return buildTailSectionName(bo);
        }
        return null;
    }

    private String buildTailSectionName(LugCalBo bo) {

        String count = bo.getTailLugPlies();      // 0=单板，1=双板
        String conn = bo.getTailLugDblType();     // 0=焊接，1=穿透，2=四板

        boolean hasRib = "1".equals(bo.getTailLugRib());
        boolean hasReinf = "1".equals(bo.getTailLugReinf());

        String ring = "1".equals(bo.getHasReinforceRing())
            ? "有加强环"
            : "无加强环";

        // =========================================================
        // 四板
        // =========================================================
        if ("2".equals(conn)) {
            return "溜尾吊耳(穿透)无筋板(单板、双板、四板)"
                + ring
                + "截面性质.docx";
        }

        // =========================================================
        // 单板
        // =========================================================
        if ("0".equals(count)) {

            // 单板有筋板
            if (hasRib) {
                return "溜尾吊耳有筋板(单板)"
                    + ring
                    + "截面性质.docx";
            }

            // 单板无筋板
            // 与焊接双板无筋板共用模板
            return "溜尾吊耳(焊接)无筋板(单板、双板)"
                + ring
                + "截面性质.docx";
        }

        // =========================================================
        // 双板
        // =========================================================
        if ("1".equals(count)) {

            // ---------------- 穿透式 ----------------
            if ("1".equals(conn)) {

                // 有加强板时使用包含四板的公共模板
                if (hasReinf) {
                    return "溜尾吊耳(穿透)无筋板(单板、双板、四板)"
                        + ring
                        + "截面性质.docx";
                }

                // 无加强板
                return "溜尾吊耳(穿透)无筋板(单板、双板)"
                    + ring
                    + "截面性质.docx";
            }

            // ---------------- 焊接式 ----------------

            // 双板焊接 + 有筋板
            if (hasRib) {
                return "溜尾吊耳(焊接)有筋板(双板)"
                    + ring
                    + "截面性质.docx";
            }

            // 双板焊接 + 无筋板
            // 与单板无筋板共用模板
            return "溜尾吊耳(焊接)无筋板(单板、双板)"
                + ring
                + "截面性质.docx";
        }

        return null;
    }

    /**
     * 模块4 危险截面校核模板路由
     */
    private String getCriticalTemplate(LugCalBo bo) {
        String name = buildCriticalName(bo);
        if (name == null) return null;
        return "critical/" + name;
    }

    private String buildCriticalName(LugCalBo bo) {
        String cat = bo.getLugCategory();
        if ("tubular".equals(cat)) {
            return "管式吊耳危险截面校核.docx";
        }
        if ("hang".equals(cat)) {
            String ear = "single".equalsIgnoreCase(bo.getHangEars())
                ? "单耳"
                : "双耳";

            String forge = "forge".equalsIgnoreCase(bo.getHangProcess())
                ? "锻造"
                : "焊接";
            String dir = "竖直".equals(bo.getHoistingCondition()) ? "竖直" : "水平";
            return "吊盖" + ear + forge + "-" + dir + ".docx";
        }
        if ("plate".equals(cat)) {
            if ("main".equals(bo.getPlateSubType())) {
                if ("1".equals(bo.getMainLugTangType())) {
                    String dir = "竖直".equals(bo.getHoistingCondition()) ? "竖直" : "水平";
                    return "主吊耳增强板(" + dir + ")危险截面校核.docx";
                }
                String force = "0".equals(bo.getMainLugForceDir()) ? "拉力" : "压力";
                return "主吊耳单板" + force + "危险截面校核.docx";
            }
            // 溜尾
            String count = bo.getTailLugPlies();     // 0=单板, 1=双板
            String conn = bo.getTailLugDblType();    // 0=焊接, 1=穿透, 2=四板

// 四板优先判断
            if ("2".equals(conn)) {
                return "溜尾吊耳四板危险截面校核.docx";
            }

// 单板
            if ("0".equals(count)) {
                return "溜尾吊耳单板危险截面校核.docx";
            }

// 双板
            if ("1".equals(count)) {
                if ("1".equals(conn)) {
                    return "溜尾吊耳双板穿透式危险截面校核.docx";
                }

                return "溜尾吊耳双板焊接式危险截面校核.docx";
            }
        }
            return null;
        }

    /**
     * 模块5 局部应力模板路由 — 严格按 C++ 第五部分条件
     * <pre>
     * if( atof(m_strWWidthSBoard) &lt;= 0.01)      → 局部应力无补强板.doc
     * else if( w - 1.65*sqrt(thk*dia/2) &lt; 0.01) → 局部应力有补强板不考虑厚度.doc
     * else                                       → 局部应力有补强板考虑厚度.doc
     * </pre>
     */
    /**
     * 销轴校核模板路由
     * 1：屈强比 < 0.7
     * 2：屈强比 > 0.7
     * 3：屈强比 = 0.7
     */
    private String getSpindleTemplate(LugCalResVo calResVo) {

        BigDecimal ratio = safeParseFromResVo(
            calResVo.getSpindleSubResSTR(),
            "销轴屈强比"
        );

        int cmp = ratio.compareTo(THRESHOLD);

        if (cmp < 0) {
            return "pin/销轴校核计算1.docx";
        }

        if (cmp > 0) {
            return "pin/销轴校核计算2.docx";
        }

        return "pin/销轴校核计算3.docx";
    }
    private String getLocalStressTemplate(LugCalBo bo) {
        // C++: atof(m_strWWidthSBoard) <= 0.01
        BigDecimal wWidth = parseOrZero(bo.getReinfPlateWidth());
        if (wWidth.compareTo(new BigDecimal("0.01")) <= 0) {
            return "local/局部应力无补强板.docx";
        }

        // C++: 1.65 * sqrt( atof(m_strThkEquipS) * atof(m_strDiaEquip) / 2 )
        BigDecimal thk = parseOrZero(bo.getM_dS0());
        BigDecimal dia = parseOrZero(bo.getM_dD0());
        if (thk.compareTo(BigDecimal.ZERO) > 0 && dia.compareTo(BigDecimal.ZERO) > 0) {
            BigDecimal threshold = new BigDecimal("1.65")
                .multiply(sqrt(thk.multiply(dia).divide(new BigDecimal("2"), 10, RoundingMode.HALF_UP)));
            // C++: atof(m_strWWidthSBoard) - 1.65*sqrt(...) < 0.01
            if (wWidth.subtract(threshold).compareTo(new BigDecimal("0.01")) < 0) {
                return "local/局部应力有补强板不考虑厚度.docx";
            }
        }
        return "local/局部应力有补强板考虑厚度.docx";
    }

    private BigDecimal parseOrZero(String val) {
        if (val == null || val.trim().isEmpty()) return BigDecimal.ZERO;
        try {
            return new BigDecimal(val.trim());
        } catch (Exception e) {
            return BigDecimal.ZERO;
        }
    }

    private BigDecimal sqrt(BigDecimal val) {
        return new BigDecimal(String.valueOf(Math.sqrt(val.doubleValue())));
    }

    // ==================== Word 导出 ====================

    @Override
    public byte[] exportToWord(LugCalBo bo) throws Exception {
        return downloadLugDetail(bo);
    }

    /**
     * 下载吊耳详细计算书
     * <p>渲染5个模块的计算结果到主模板</p>
     *
     * @param bo 吊耳参数
     * @return Word文档字节数组
     */
    @Override
    public byte[] downloadLugDetail(LugCalBo bo) throws Exception {
        LugCalResVo calResVo = calculateForExport(bo);

        Map<String, Object> data = DecimalUtils.beanToMapByFields(calResVo);
        addTemplateMappings(data, calResVo);

        // 获取 m1~m5 对应的模块模板
        List<String> modulePaths = collectModuleTemplatePaths(bo, calResVo);
        String[] placeholderNames = {
            "m1", "m2", "m3", "m4", "m5", "m6"
        };

        Map<String, Object> masterData = new HashMap<>(data);

        // 先把所有模块占位符置空
        // 吊盖跳过 m3 时，{{m3}} 不会残留在最终 Word 中
        for (String placeholderName : placeholderNames) {
            masterData.put(placeholderName, "");
        }

        // 渲染各子模板
        for (int m = 0; m < modulePaths.size(); m++) {
            String path = modulePaths.get(m);

            if (path != null && !path.isEmpty()) {
                byte[] bytes = renderTemplate(path, data);

                if (bytes != null) {
                    masterData.put(
                        placeholderNames[m],
                        new DocxRenderData(new ByteArrayInputStream(bytes))
                    );
                }
            }
        }

        // 渲染总模板
        InputStream masterStream = new ClassPathResource(
            TEMPLATE_BASE + "master.docx"
        ).getInputStream();

        Configure config = buildMasterConfig(masterData);

        XWPFTemplate master = XWPFTemplate
            .compile(masterStream, config)
            .render(masterData);

        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        master.write(bos);

        master.close();
        masterStream.close();

        return bos.toByteArray();
    }
    private static Configure buildMasterConfig(Map<String, Object> masterData) {
        ConfigureBuilder builder = Configure.builder();

        for (Map.Entry<String, Object> entry : masterData.entrySet()) {
            if (entry.getValue() instanceof DocxRenderData) {
                builder.bind(entry.getKey(), new DocxRenderPolicy());
            }
        }

        return builder.build();
    }
    @Override
    public byte[] exportSubTemplates(LugCalBo bo) throws Exception {
        LugCalResVo calResVo = calculateForExport(bo);
        Map<String, Object> data = DecimalUtils.beanToMapByFields(calResVo);
        addTemplateMappings(data, calResVo);
        List<String> modulePaths = collectModuleTemplatePaths(bo, calResVo);
        String[] moduleNames = {"module1-结构参数", "module2-许用应力", "module3-截面性质",
            "module4-危险截面校核", "module5-局部应力"};

        ByteArrayOutputStream zipBos = new ByteArrayOutputStream();
        try (java.util.zip.ZipOutputStream zos = new java.util.zip.ZipOutputStream(zipBos)) {
            for (int m = 0; m < modulePaths.size(); m++) {
                String path = modulePaths.get(m);
                if (path == null || path.isEmpty()) continue;
                byte[] bytes = renderTemplate(path, data);
                if (bytes != null) {
                    java.util.zip.ZipEntry entry = new java.util.zip.ZipEntry(moduleNames[m] + ".docx");
                    zos.putNextEntry(entry);
                    zos.write(bytes);
                    zos.closeEntry();
                }
            }
        }
        return zipBos.toByteArray();
    }

    /**
     * 添加模板占位符名映射 — 解决 ResVo 拉丁字段名与模板希腊字母占位符不匹配的问题。
     */
    /**
     * 模板占位符名映射 — 将模板中的别名映射到 ResVo 已计算的值。
     */
    private void addTemplateMappings(Map<String, Object> data, LugCalResVo calResVo) {
        // 结构图占位符 → 空字符串（计算书不嵌入图片）
        data.put("pic", "");

        // 吊盖螺栓：{{F}}=F0, 比较符映射
        data.put("F", calResVo.getF0());
        data.put("PA", calResVo.getCA());
        data.put("PAR", calResVo.getCAR());
        data.put("PB", calResVo.getCB());
        data.put("PBR", calResVo.getCBR());
        data.put("BoltPermitPullStress", calResVo.getPermitPullStress());

        // 增强板：{{D}}=DDArea, 应力及比较
        data.put("D", calResVo.getDDArea());
        data.put("AbendA", calResVo.getAbendA());
        data.put("AcutA", calResVo.getAcutA());
        data.put("CombinedStessAA", calResVo.getCombinedStessAA());
        data.put("CombinedStessA_A", calResVo.getCombinedStessA_A());
        data.put("DcutD", calResVo.getDcutD());
        data.put("DbendD", calResVo.getDbendD());
        data.put("CD", calResVo.getCD());
        data.put("CDR", calResVo.getCDR());

        // 吊盖：C-C截面弯曲/比较, 焊缝长度
        data.put("Cbend", calResVo.getCbend());
        data.put("CC", calResVo.getCC());
        data.put("CCR", calResVo.getCCR());
        data.put("BoltZE", calResVo.getBoltZE());
        data.put("BoltZER", calResVo.getBoltZER());
        data.put("L", calResVo.getWeldLength());

        // 溜尾：力分解 + C-C剪切
        data.put("Fh1", calResVo.getFh1());
        data.put("Fh2", calResVo.getFh2());
        data.put("CcutC2", calResVo.getCcutC2());
        data.put("CcurC", calResVo.getCcurC());
        data.put("TensStressBB", calResVo.getPullB());
        data.put("ShearStressCC", calResVo.getCcurC());
        data.put("ShearStressB_B", calResVo.getBcutB());
        data.put("CcutC1", calResVo.getCcutC());

        // 管式：内径, Wa
        data.put("d", calResVo.getPipeInnerDia());
        data.put("Wa", calResVo.getWa());

        // 吊盖螺栓组
        data.put("FixMoment", calResVo.getFixMoment());
        data.put("MaxDist", calResVo.getMaxDist());
        data.put("LiSquereSum", calResVo.getLiSquereSum());
        // 焊缝
        data.put("HWeldStress", calResVo.getHWeldStress());
        data.put("VWeldStress", calResVo.getVWeldStress());
        data.put("m_dWeldingHeight", calResVo.getM_dWeldingHeight());

        data.put("spindleq", calResVo.getSpindleDistributedLoad());
        data.put("spindleQ", calResVo.getSpindleShearForce());

        // 表4 表面应力：模板希腊字母占位符的兜底映射
        data.put("Sigma_thetaFi", calResVo.getSigma_thetaFi());
        data.put("Sigma_thetaFo", calResVo.getSigma_thetaFo());
        data.put("Sigma_thetaM0i", calResVo.getSigma_thetaM0i());
        data.put("Sigma_thetaM0o", calResVo.getSigma_thetaM0o());
        data.put("Sigma_thetaM180i", calResVo.getSigma_thetaM180i());
        data.put("Sigma_thetaM180o", calResVo.getSigma_thetaM180o());
        data.put("Sigma_theta0i", calResVo.getSigma_theta0i());
        data.put("Sigma_theta0o", calResVo.getSigma_theta0o());
        data.put("Sigma_theta180i", calResVo.getSigma_theta180i());
        data.put("Sigma_theta180o", calResVo.getSigma_theta180o());
    }

    private List<String> collectModuleTemplatePaths(LugCalBo bo, LugCalResVo calResVo) {
        List<String> paths = new ArrayList<>();

        // m1：结构参数
        paths.add(getStructuralTemplate(bo));

        // m2：许用应力
        BigDecimal ratio = safeParseFromResVo(calResVo.getSubResSTR(), "屈强比");
        paths.add(getStressTemplate(bo, getStressTemplateIndex(ratio)));

        // m3：截面性质
        // 吊盖计算书该部分与后面内容重复，因此不插入
        if ("hang".equals(bo.getLugCategory())) {
            paths.add(null);
        } else {
            paths.add(getSectionTemplate(bo));
        }

        // m4：危险截面校核
        paths.add(getCriticalTemplate(bo));

        if ("hang".equals(bo.getLugCategory())) {

            // m5：销轴校核
            paths.add(getSpindleTemplate(calResVo));

            // m6：局部应力
            paths.add(getLocalStressTemplate(bo));

        } else {

            // 非吊盖 m5 仍然是局部应力
            paths.add(getLocalStressTemplate(bo));

            // m6 留空
            paths.add(null);
        }

        return paths;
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
        if (ratio.compareTo(THRESHOLD) < 0) {
            permitStress = yieldStr.divide(safetyValue, 10, RoundingMode.HALF_UP);
        } else {
            BigDecimal part1 = new BigDecimal("0.5").multiply(yieldStr);
            BigDecimal part2 = new BigDecimal("0.35").multiply(tensileStr);
            permitStress = part1.add(part2).divide(safetyValue, 10, RoundingMode.HALF_UP);
        }
        return DecimalUtils.roundToBigDecimal(permitStress);
    }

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

    private BigDecimal safeParseFromResVo(String value, String fieldName) {
        try {
            return DecimalUtils.parseBigDecimal(value, fieldName);
        } catch (Exception e) {
            log.warn("从计算结果读取 '{}' 失败，使用默认值 0.7: {}", fieldName, e.getMessage());
            return new BigDecimal("0.7");
        }
    }

    /** 管轴外径：优先取 lugOuterDia，为空时回退到 m_dD0 */
    private BigDecimal pipeOD(LugCalBo bo) {
        String val = bo.getLugOuterDia();
        if (val != null && !val.trim().isEmpty()) return new BigDecimal(val.trim());
        return nvl(bo.getM_dD0(), "1000");
    }

    private BigDecimal nvl(String value, String defaultVal) {
        if (value == null || value.trim().isEmpty()) {
            return new BigDecimal(defaultVal);
        }
        return new BigDecimal(value.trim());
    }

    private String firstNonBlank(String... values) {
        if (values == null) {
            return null;
        }
        for (String value : values) {
            if (value != null && !value.trim().isEmpty()) {
                return value;
            }
        }
        return null;
    }

    private byte[] renderTemplate(String templatePath, Map<String, Object> data) {
        String fullPath = TEMPLATE_BASE + templatePath;
        log.info("渲染子模板: {}", fullPath);
        try (InputStream is = new ClassPathResource(fullPath).getInputStream()) {
            byte[] bytes = is.readAllBytes();
            // 所有模板：将希腊字母占位符替换为 ResVo 的 ASCII 字段名
            bytes = preprocessGreekPlaceholders(bytes);
            XWPFTemplate template = XWPFTemplate.compile(new ByteArrayInputStream(bytes)).render(data);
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
     * 将模板 XML 中不兼容的占位符替换为 ResVo 字段名：
     * - 希腊字母 → ASCII（σ→Sigma_, θ→theta, τ→Tau, λ→localLambda）
     * - 短名占位符 → 全名 Java 字段（SS→localSS, D0SS→localD0SS 等）
     */
    private byte[] preprocessGreekPlaceholders(byte[] docxBytes) {
        try (java.util.zip.ZipInputStream zis = new java.util.zip.ZipInputStream(
                new ByteArrayInputStream(docxBytes));
             ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            java.util.zip.ZipOutputStream zos = new java.util.zip.ZipOutputStream(bos);

            java.util.zip.ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                byte[] entryBytes = zis.readAllBytes();
                String name = entry.getName();

                if ("word/document.xml".equals(name) || (name.startsWith("word/") && name.endsWith(".xml"))) {
                    String xml = new String(entryBytes, java.nio.charset.StandardCharsets.UTF_8);

                    // ==================== 只处理占位符，不修改正文公式符号 ====================

                    // σ 开头的占位符，例如 {{σ1}}、{{σ_rFi}}
                    xml = xml.replace("{{σ", "{{Sigma_");
                    // {{σθFi}} → {{Sigma_θFi}} 后再落到 ResVo 的 Sigma_thetaFi
                    xml = xml.replace("{{Sigma_θ", "{{Sigma_theta");

                   // 特殊字段 {{m_dθ}}
                    xml = xml.replace("{{m_dθ}}", "{{m_dTheta}}");

                   // θ 占位符
                    xml = xml.replace("{{θ", "{{theta");

                  // τ 占位符
                    xml = xml.replace("{{τ", "{{Tau");

                   // λ 占位符
                    xml = xml.replace("{{λ}}", "{{localLambda}}");
                    // β
                    xml = xml.replace("{{m_dβ}}", "{{m_dBeta}}");
                    xml = xml.replace("{{β", "{{Beta");

                 // 管式 {{σ1}} {{σ2}} {{σ3}}
                    xml = xml.replace("{{Sigma_1}}", "{{Sigma1}}");
                    xml = xml.replace("{{Sigma_2}}", "{{Sigma2}}");
                    xml = xml.replace("{{Sigma_3}}", "{{Sigma3}}");

                    // SS 系列短名 → ResVo localXxx 字段名
                    xml = xml.replace("{{SS}}", "{{localSS}}");
                    xml = xml.replace("{{S0SSS}}", "{{localS0SSS}}");
                    xml = xml.replace("{{S0SS}}", "{{localS0SS}}");
                    xml = xml.replace("{{S0S}}", "{{localS0S}}");
                    xml = xml.replace("{{MS}}", "{{localMS}}");
                    xml = xml.replace("{{D0SS}}", "{{localD0SS}}");
                    xml = xml.replace("{{m_dWW}}", "{{localM_dWW}}");

                    entryBytes = xml.getBytes(java.nio.charset.StandardCharsets.UTF_8);
                    entry.setCompressedSize(-1);
                }

                java.util.zip.ZipEntry newEntry = new java.util.zip.ZipEntry(name);
                zos.putNextEntry(newEntry);
                zos.write(entryBytes);
                zos.closeEntry();
                zis.closeEntry();
            }
            zos.close();
            return bos.toByteArray();
        } catch (Exception e) {
            log.warn("预处理占位符失败: {}", e.getMessage());
            return docxBytes;
        }
    }

    /**
     * 预处理模板：将 #|xxx| 占位符替换为 poi-tl 的 {{xxx}} 语法
     * <p>
     * 旧模板使用 #|变量名| 格式，且可能被 Word XML 的 &lt;w:r&gt; 标签分割。
     * 此方法在 text() 级别执行替换，保证 XML 结构完整。
     */
    private byte[] preprocessPlaceholders(byte[] docxBytes) throws Exception {
        java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
        java.util.zip.ZipOutputStream zos = new java.util.zip.ZipOutputStream(bos);
        java.util.zip.ZipInputStream zis = new java.util.zip.ZipInputStream(new java.io.ByteArrayInputStream(docxBytes));

        // 匹配 #| 到 | 之间的任意内容（含XML标签），非贪婪
        java.util.regex.Pattern pHolder = java.util.regex.Pattern.compile(
            "#\\|((?:[^#|{}<]|<[^>]+>)*?)\\|");

        java.util.zip.ZipEntry entry;
        while ((entry = zis.getNextEntry()) != null) {
            byte[] entryBytes = zis.readAllBytes();
            String name = entry.getName();

            if ("word/document.xml".equals(name) || (name.startsWith("word/") && name.endsWith(".xml"))) {
                String xml = new String(entryBytes, java.nio.charset.StandardCharsets.UTF_8);
                java.util.regex.Matcher m = pHolder.matcher(xml);
                StringBuffer sb = new StringBuffer();
                while (m.find()) {
                    // 从捕获组中剥离所有XML标签，得到纯净的变量名
                    String varName = m.group(1).replaceAll("<[^>]+>", "").trim();
                    if (!varName.isEmpty()) {
                        m.appendReplacement(sb, "{{" + varName + "}}");
                    }
                }
                m.appendTail(sb);
                xml = sb.toString();
                entryBytes = xml.getBytes(java.nio.charset.StandardCharsets.UTF_8);
                entry.setCompressedSize(-1);
            }

            java.util.zip.ZipEntry newEntry = new java.util.zip.ZipEntry(name);
            zos.putNextEntry(newEntry);
            zos.write(entryBytes);
            zos.closeEntry();
            zis.closeEntry();
        }
        zis.close();
        zos.close();
        return bos.toByteArray();
    }
}
