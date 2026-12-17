package org.lifting.admin.service.impl;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.lifting.admin.domain.bo.GroundTreatmentBo;
import org.lifting.admin.domain.vo.CalcStepVo;
import org.lifting.admin.domain.vo.GroundTreatmentCalResVo;
import org.lifting.admin.domain.vo.GroundTreatmentVo;
import org.lifting.admin.service.IGroundTreatmentService;
import org.lifting.admin.util.DocExportUtil;
import org.lifting.common.core.exception.ServiceException;
import org.lifting.common.core.utils.DecimalUtils;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 地基处理（换填垫层法）计算 Service实现
 *
 * <p>算法来源于 API-CNCESC GroundTreatment 模块 + 《吊装地基设计计算书》：
 * 1. F = K × (设备 + 吊装机具 + 超起配重 + 起重机自重 + 单板重 × 数量)；
 * 2. pz = b·l·(kp - pc) / [(b + 2z·tanθ)(l + 2z·tanθ)]；
 * 3. pcz = γ垫层·z；
 * 4. fa = fak + ηb·γ·(b-3) + ηd·γm·(z-0.5)，b 限制在 3~6m；
 * 5. 最终验算按 Pz + Pcz ≤ fa 判定；
 * 6. 输出单位与计算书统一为 t、m、t/m²、t/m³。</p>
 *
 * @author Lifting
 */
@Slf4j
@RequiredArgsConstructor
@Service
public class GroundTreatmentServiceImpl implements IGroundTreatmentService {

    // 常量定义 (全部使用 String 初始化，确保绝对精度)
    private static final BigDecimal TRIAL_Z_START = new BigDecimal("0.5"); // 试算起始厚度 m
    private static final BigDecimal TRIAL_Z_END = new BigDecimal("5.0"); // 试算终止厚度 m
    private static final BigDecimal TRIAL_Z_STEP = new BigDecimal("0.1"); // 试算步长 m
    private static final BigDecimal B_MIN = new BigDecimal("3"); // 承载力修正最小宽度 m
    private static final BigDecimal B_MAX = new BigDecimal("6"); // 承载力修正最大宽度 m
    private static final BigDecimal ZB_LOWER = new BigDecimal("0.25"); // 扩散角插值下限 z/b
    private static final BigDecimal ZB_UPPER = new BigDecimal("0.5"); // 扩散角插值上限 z/b
    private static final BigDecimal HALF = new BigDecimal("0.5"); // 埋深修正起点 m
    private static final BigDecimal TWO = new BigDecimal("2");

    /** Word 计算书模板（poi-tl，占位符 {{key}} = bo/calResVo 字段名） */
    private static final String REPORT_TEMPLATE_PATH = "template/foundation/换填垫层法吊装地基计算书.docx";

    /** 计算地基处理（换填垫层法） */
    @Override
    public GroundTreatmentVo calculate(GroundTreatmentBo bo) {
        GroundTreatmentVo resultVo = new GroundTreatmentVo();
        GroundTreatmentCalResVo calResVo = new GroundTreatmentCalResVo();
        //调用核心计算逻辑
        performCalculation(bo, resultVo, calResVo);
        return resultVo;
    }

    @Override
    public GroundTreatmentCalResVo calculateForExport(GroundTreatmentBo bo) {
        GroundTreatmentVo resultVo = new GroundTreatmentVo();
        GroundTreatmentCalResVo calResVo = new GroundTreatmentCalResVo();
        //调用核心计算逻辑
        performCalculation(bo, resultVo, calResVo);
        return calResVo;
    }

    /** 核心计算逻辑封装 */
    private void performCalculation(GroundTreatmentBo bo, GroundTreatmentVo resultVo, GroundTreatmentCalResVo calResVo) {
        log.info("地基处理（换填垫层法）计算，参数：{}", bo);
        List<CalcStepVo> resultList = new ArrayList<>();

        // ==========================================
        // 1. 输入校验与解析（严格模式：无默认值，格式错误即熔断）
        // ==========================================
        String direction = normalizeDirection(bo.getLayingDirection());
        boolean horizontal = "横向".equals(direction);

        String backfillName = bo.getBackfillName();
        BigDecimal[] angleRange = diffusionRange(backfillName);

        BigDecimal installWeight = DecimalUtils.parseBigDecimal(bo.getInstallWeight(), "设备重量"); // t
        BigDecimal hoistingWeight = DecimalUtils.parseBigDecimal(bo.getHoistingWeight(), "吊装机具重量"); // t
        BigDecimal superWeight = DecimalUtils.parseBigDecimal(bo.getSuperWeight(), "超起配重"); // t
        BigDecimal craneWeight = DecimalUtils.parseBigDecimal(bo.getCraneWeight(), "起重机自重"); // t
        BigDecimal dynamicLoad = DecimalUtils.parseBigDecimal(bo.getDynamicLoad(), "偏载和动载综合系数");
        BigDecimal laidNum = DecimalUtils.parseBigDecimal(bo.getLaidNum(), "铺设数量");
        BigDecimal singleWeight = DecimalUtils.parseBigDecimal(bo.getSingleWeight(), "单个路基箱重量"); // t
        BigDecimal singleLength = DecimalUtils.parseBigDecimal(bo.getSingleLength(), "单个路基箱长度"); // m
        BigDecimal singleWidth = DecimalUtils.parseBigDecimal(bo.getSingleWidth(), "单个路基箱宽度"); // m
        BigDecimal backfillWeight = DecimalUtils.parseBigDecimal(bo.getBackfillWeight(), "换填材料自重"); // t/m³
        BigDecimal fak = DecimalUtils.parseBigDecimal(bo.getEigenvalue(), "地基承载力特征值 fak"); // t/m²
        BigDecimal correctionFactorb = DecimalUtils.parseBigDecimal(bo.getCorrectionFactorb(), "地基承载力修正系数ηb");
        BigDecimal correctionFactord = DecimalUtils.parseBigDecimal(bo.getCorrectionFactord(), "地基承载力修正系数ηd");
        BigDecimal soilWeight = DecimalUtils.parseBigDecimal(bo.getSoilWeight(), "换填以下土的自重"); // t/m³
        BigDecimal soilWMSA = DecimalUtils.parseBigDecimal(bo.getSoilWMSA(), "换填以上土的加权平均自重"); // t/m³

        // pc 可不传，默认 0（支垫物位于地表时为 0）
        BigDecimal pc = parseOptional(bo.getPadSoilPressure());
        if (pc == null) {
            pc = BigDecimal.ZERO;
        }
        // 页面明确传压力扩散角时优先使用；否则按材料和 z/b 自动计算
        BigDecimal inputTheta = parseOptional(bo.getPressureExpansionAngle());
        if (inputTheta != null && (inputTheta.compareTo(BigDecimal.ZERO) < 0 || inputTheta.compareTo(BigDecimal.valueOf(90)) >= 0)) {
            throw new ServiceException("压力扩散角必须在[0,90)范围内");
        }
        // calFlag=false 时必须传入换填厚度
        if (!Boolean.TRUE.equals(bo.getCalFlag()) && isBlank(bo.getCushionThickness())) {
            throw new ServiceException("按给定厚度验算时，换填厚度必须大于0");
        }

        // ==========================================
        // 提前提取公共中间变量
        // ==========================================
        BigDecimal F = null;
        BigDecimal A = null;
        BigDecimal kp = null;
        BigDecimal z = null;
        BigDecimal theta = null;
        BigDecimal b = null;
        BigDecimal bClamped = null;
        BigDecimal l = null;
        BigDecimal pz = null;
        BigDecimal pcz = null;
        BigDecimal fa = null;
        BigDecimal totalPressure = null;
        boolean isPassed = false;

        // ========== 步骤1: 吊装总对地压力与对地压强计算 ==========
        try {
            //1. 吊装总对地压力：F = K × (设备 + 吊装机具 + 超起配重 + 起重机自重 + 单板重 × 数量)
            BigDecimal sumWeight = installWeight.add(hoistingWeight).add(superWeight).add(craneWeight);
            BigDecimal boardTotalWeight = singleWeight.multiply(laidNum);
            calResVo.setSumWeight(DecimalUtils.roundToString(sumWeight));
            calResVo.setBoardTotalWeight(DecimalUtils.roundToString(boardTotalWeight));

            F = dynamicLoad.multiply(sumWeight.add(boardTotalWeight)).setScale(10, RoundingMode.HALF_UP);
            calResVo.setF(DecimalUtils.roundToString(F));

            //2. 路基箱总面积：A = 长 × 宽 × 数量
            A = singleLength.multiply(singleWidth).multiply(laidNum).setScale(10, RoundingMode.HALF_UP);
            calResVo.setA(DecimalUtils.roundToString(A));

            //3. 对地压强：kp = F / A（A 为 0 时自然抛错熔断）
            kp = F.divide(A, 10, RoundingMode.HALF_UP);
            calResVo.setKp(DecimalUtils.roundToString(kp));

            CalcStepVo stepKp = new CalcStepVo();
            stepKp.setStepName("步骤1: 吊装总对地压力与对地压强计算");
            stepKp.setItemName("吊装时路基板对地压强 kp");
            stepKp.setFormula("kp = F / A");
            stepKp.setResult(DecimalUtils.roundToString(kp) + " t/m²");
            stepKp.setPassed(1);
            stepKp.setRemark("F = K × (设备重量 + 吊装机具重量 + 超起配重 + 起重机自重 + 单板重 × 数量)");
            resultList.add(stepKp);
        } catch (Exception e) {
            CalcStepVo stepKp = new CalcStepVo();
            stepKp.setStepName("步骤1: 吊装总对地压力与对地压强计算");
            stepKp.setItemName("吊装时路基板对地压强 kp");
            stepKp.setFormula("kp = F / A");
            stepKp.setResult("计算未通过");
            stepKp.setPassed(0);
            resultList.add(stepKp);
        }

        // ========== 步骤2: 换填厚度与压力扩散角确定 ==========
        try {
            if (Boolean.TRUE.equals(bo.getCalFlag())) {
                // 自动试算：换填厚度从 0.5m 到 5.0m，步长 0.1m，首次满足 Pz + Pcz ≤ fa 时采用
                // （试算时扩散角始终按 z/b 动态计算，依赖 kp；kp 为 null 时自然抛错熔断）
                for (BigDecimal trial = TRIAL_Z_START; trial.compareTo(TRIAL_Z_END) <= 0; trial = trial.add(TRIAL_Z_STEP)) {
                    if (isThicknessPassed(trial, horizontal, singleLength, singleWidth, laidNum,
                        kp, pc, backfillWeight, fak, correctionFactorb, soilWeight,
                        correctionFactord, soilWMSA, backfillName, angleRange)) {
                        z = trial;
                        break;
                    }
                }
                if (z == null) {
                    throw new ServiceException("换填厚度在 0.5~5.0m 范围内试算无解");
                }
                thetaSource(calResVo, null);
            } else {
                z = DecimalUtils.parseBigDecimal(bo.getCushionThickness(), "换填厚度 Z");
                thetaSource(calResVo, inputTheta);
            }

            // 压力扩散角：z/b 分段取值
            b = horizontal ? singleLength : singleWidth;
            BigDecimal zbRatio = z.divide(b, 10, RoundingMode.HALF_UP);
            theta = inputTheta != null && !Boolean.TRUE.equals(bo.getCalFlag())
                ? inputTheta
                : diffusionAngle(zbRatio, backfillName, angleRange);
            calResVo.setZ(DecimalUtils.roundToString(z));
            calResVo.setTheta(DecimalUtils.roundToString(theta));
            calResVo.setZbRatio(DecimalUtils.roundToString(zbRatio));
            calResVo.setB(DecimalUtils.roundToString(b));

            CalcStepVo stepTheta = new CalcStepVo();
            stepTheta.setStepName("步骤2: 换填厚度与压力扩散角确定");
            stepTheta.setItemName("压力扩散角 θ");
            stepTheta.setFormula("z/b ≥ 0.5 取上限；0.25 < z/b < 0.5 线性插值；z/b ≤ 0.25 灰土取28°、其它取0°");
            stepTheta.setResult(DecimalUtils.roundToString(theta) + " °");
            stepTheta.setPassed(1);
            stepTheta.setRemark("换填材料：" + backfillName + "，z/b = " + DecimalUtils.roundToString(zbRatio)
                + "，换填厚度 z = " + DecimalUtils.roundToString(z) + " m");
            resultList.add(stepTheta);
        } catch (Exception e) {
            CalcStepVo stepTheta = new CalcStepVo();
            stepTheta.setStepName("步骤2: 换填厚度与压力扩散角确定");
            stepTheta.setItemName("压力扩散角 θ");
            stepTheta.setFormula("z/b 分段取值");
            stepTheta.setResult("计算未通过");
            stepTheta.setPassed(0);
            resultList.add(stepTheta);
        }

        // ========== 步骤3: 基础计算尺寸确定 ==========
        try {
            // 计算书：路基箱沿另一方向的等效长度 = 单个边长 × 铺设数量 / 2
            BigDecimal otherSide = horizontal ? singleWidth : singleLength;
            l = otherSide.multiply(laidNum).divide(TWO, 10, RoundingMode.HALF_UP);

            // 承载力修正计算宽度：小于3m按3m，大于6m按6m
            bClamped = clampB(b);
            calResVo.setL(DecimalUtils.roundToString(l));
            calResVo.setBClamped(DecimalUtils.roundToString(bClamped));

            CalcStepVo stepSize = new CalcStepVo();
            stepSize.setStepName("步骤3: 基础计算尺寸确定");
            stepSize.setItemName("基础宽度 b 与计算长度 l");
            stepSize.setFormula("l = 单个边长 × 数量 / 2；b 取 3~6m 限值");
            stepSize.setResult("b = " + DecimalUtils.roundToString(b) + " m，l = " + DecimalUtils.roundToString(l) + " m");
            stepSize.setPassed(1);
            stepSize.setRemark("铺设方向：" + direction + "；承载力修正用宽度 " + DecimalUtils.roundToString(bClamped) + " m");
            resultList.add(stepSize);
        } catch (Exception e) {
            CalcStepVo stepSize = new CalcStepVo();
            stepSize.setStepName("步骤3: 基础计算尺寸确定");
            stepSize.setItemName("基础宽度 b 与计算长度 l");
            stepSize.setFormula("l = 单个边长 × 数量 / 2");
            stepSize.setResult("计算未通过");
            stepSize.setPassed(0);
            resultList.add(stepSize);
        }

        // ========== 步骤4: 换填层底面附加压力计算 ==========
        try {
            // 计算书 2.3：pz = b·l·(kp - pc) / [(b + 2z·tanθ)(l + 2z·tanθ)]
            BigDecimal tanTheta = BigDecimal.valueOf(Math.tan(Math.toRadians(theta.doubleValue())));
            calResVo.setTanTheta(tanTheta.setScale(4, RoundingMode.HALF_UP).toString());
            calResVo.setPc(DecimalUtils.roundToString(pc));

            // 公共变量提取：2 * z * tanθ
            BigDecimal twoZTanTheta = TWO.multiply(z).multiply(tanTheta);
            BigDecimal pzNumerator = b.multiply(l).multiply(kp.subtract(pc));
            pz = pzNumerator.divide(
                b.add(twoZTanTheta).multiply(l.add(twoZTanTheta)), 10, RoundingMode.HALF_UP);
            calResVo.setPz(DecimalUtils.roundToString(pz));

            // 计算书 1.2 第3条：换填层底面宽度 b' = b + 2z·tanθ
            BigDecimal bottomWidth = b.add(twoZTanTheta);
            calResVo.setBottomWidth(DecimalUtils.roundToString(bottomWidth));

            CalcStepVo stepPz = new CalcStepVo();
            stepPz.setStepName("步骤4: 换填层底面附加压力计算");
            stepPz.setItemName("附加压力值 Pz");
            stepPz.setFormula("Pz = b·l·(kp - pc) / [(b + 2z·tanθ)(l + 2z·tanθ)]");
            stepPz.setResult(DecimalUtils.roundToString(pz) + " t/m²");
            stepPz.setPassed(1);
            stepPz.setRemark("换填层底面宽度 b' = " + DecimalUtils.roundToString(bottomWidth) + " m");
            resultList.add(stepPz);
        } catch (Exception e) {
            CalcStepVo stepPz = new CalcStepVo();
            stepPz.setStepName("步骤4: 换填层底面附加压力计算");
            stepPz.setItemName("附加压力值 Pz");
            stepPz.setFormula("Pz = b·l·(kp - pc) / [(b + 2z·tanθ)(l + 2z·tanθ)]");
            stepPz.setResult("计算未通过");
            stepPz.setPassed(0);
            resultList.add(stepPz);
        }

        // ========== 步骤5: 换填层底面自重压力计算 ==========
        try {
            // 计算书 2.4：pcz = γ垫层 · z
            pcz = backfillWeight.multiply(z).setScale(10, RoundingMode.HALF_UP);
            calResVo.setPcz(DecimalUtils.roundToString(pcz));

            CalcStepVo stepPcz = new CalcStepVo();
            stepPcz.setStepName("步骤5: 换填层底面自重压力计算");
            stepPcz.setItemName("自重压力值 Pcz");
            stepPcz.setFormula("Pcz = γ垫层 · z");
            stepPcz.setResult(DecimalUtils.roundToString(pcz) + " t/m²");
            stepPcz.setPassed(1);
            resultList.add(stepPcz);
        } catch (Exception e) {
            CalcStepVo stepPcz = new CalcStepVo();
            stepPcz.setStepName("步骤5: 换填层底面自重压力计算");
            stepPcz.setItemName("自重压力值 Pcz");
            stepPcz.setFormula("Pcz = γ垫层 · z");
            stepPcz.setResult("计算未通过");
            stepPcz.setPassed(0);
            resultList.add(stepPcz);
        }

        // ========== 步骤6: 地基承载力修正计算 ==========
        try {
            // 计算书 2.5：fa = fak + ηb·γ·(b - 3) + ηd·γm·(z - 0.5)，b 限 3~6m
            BigDecimal termB = correctionFactorb.multiply(soilWeight).multiply(bClamped.subtract(B_MIN));
            BigDecimal termD = correctionFactord.multiply(soilWMSA).multiply(z.subtract(HALF));
            fa = fak.add(termB).add(termD).setScale(10, RoundingMode.HALF_UP);
            calResVo.setFa(DecimalUtils.roundToString(fa));

            CalcStepVo stepFa = new CalcStepVo();
            stepFa.setStepName("步骤6: 地基承载力修正计算");
            stepFa.setItemName("修正后的地基承载力 fa");
            stepFa.setFormula("fa = fak + ηb·γ·(b - 3) + ηd·γm·(z - 0.5)");
            stepFa.setResult(DecimalUtils.roundToString(fa) + " t/m²");
            stepFa.setPassed(1);
            resultList.add(stepFa);
        } catch (Exception e) {
            CalcStepVo stepFa = new CalcStepVo();
            stepFa.setStepName("步骤6: 地基承载力修正计算");
            stepFa.setItemName("修正后的地基承载力 fa");
            stepFa.setFormula("fa = fak + ηb·γ·(b - 3) + ηd·γm·(z - 0.5)");
            stepFa.setResult("计算未通过");
            stepFa.setPassed(0);
            resultList.add(stepFa);
        }

        // ========== 步骤7: 垫层底面承载力验算 ==========
        try {
            // 计算书判定条件：Pz + Pcz ≤ fa（pz/fa 为 null 时自然抛错熔断）
            totalPressure = pz.add(pcz).setScale(10, RoundingMode.HALF_UP);
            calResVo.setTotalPressure(DecimalUtils.roundToString(totalPressure));

            isPassed = totalPressure.compareTo(fa) <= 0;
            String totalText = DecimalUtils.roundToString(totalPressure);
            String faText = DecimalUtils.roundToString(fa);
            calResVo.setVerifySymbol(isPassed ? "≤" : "＞");
            calResVo.setConclusion(isPassed ? "地基承载满足要求！" : "地基承载不满足要求！");

            CalcStepVo stepFinal = new CalcStepVo();
            stepFinal.setStepName("步骤7: 垫层底面承载力验算");
            stepFinal.setItemName("总压力 (Pz + Pcz)");
            stepFinal.setFormula("Pz + Pcz ≤ fa");
            stepFinal.setResult(totalText + " t/m²");
            stepFinal.setAllowableValue((isPassed ? "≤ " : "＞ ") + faText + " t/m²");
            stepFinal.setPassed(isPassed ? 1 : 0);
            stepFinal.setRemark(isPassed
                ? "Pz + Pcz = " + totalText + " ≤ fa = " + faText + "，地基承载满足要求"
                : "Pz + Pcz = " + totalText + " ＞ fa = " + faText + "，地基承载不满足要求，建议增加垫层厚度");
            resultList.add(stepFinal);
        } catch (Exception e) {
            CalcStepVo stepFinal = new CalcStepVo();
            stepFinal.setStepName("步骤7: 垫层底面承载力验算");
            stepFinal.setItemName("总压力 (Pz + Pcz)");
            stepFinal.setFormula("Pz + Pcz ≤ fa");
            stepFinal.setResult("计算未通过");
            stepFinal.setPassed(0);
            resultList.add(stepFinal);
        }

        // ==========================================
        // 全局通过状态判定：动态遍历 steps 结果
        // ==========================================
        boolean allPassed = true;
        for (CalcStepVo step : resultList) {
            if (step.getPassed() != null && step.getPassed() == 0) {
                allPassed = false;
                break;
            }
        }

        resultVo.setSteps(resultList);
        resultVo.setPassed(allPassed ? 1 : 0);
        resultVo.setData(calResVo);
    }

    /** 下载地基处理计算书 */
    @Override
    public byte[] downloadReplacementMethod(GroundTreatmentBo bo) {
        // 1. 调用已有的计算接口，拿到全量计算结果 vo
        GroundTreatmentCalResVo vo = calculateForExport(bo);

        // 2. 组装数据模型（bo + vo 扁平化合并，字段名即 Word 模板占位符）
        Map<String, Object> dataModel = new HashMap<>();
        dataModel.putAll(DecimalUtils.beanToMapByFields(bo));
        dataModel.putAll(DecimalUtils.beanToMapByFields(vo));

        // 3. poi-tl 渲染
        return DocExportUtil.renderWordToBytes(dataModel, REPORT_TEMPLATE_PATH);
    }

    // ==========================================
    // 私有辅助方法
    // ==========================================

    /** 试算判定：给定换填厚度下 Pz + Pcz ≤ fa 是否成立（扩散角按 z/b 动态计算） */
    private boolean isThicknessPassed(BigDecimal z, boolean horizontal,
                                      BigDecimal singleLength, BigDecimal singleWidth, BigDecimal laidNum,
                                      BigDecimal kp, BigDecimal pc, BigDecimal backfillWeight,
                                      BigDecimal fak, BigDecimal correctionFactorb, BigDecimal soilWeight,
                                      BigDecimal correctionFactord, BigDecimal soilWMSA,
                                      String backfillName, BigDecimal[] angleRange) {
        BigDecimal b = horizontal ? singleLength : singleWidth;
        BigDecimal l = (horizontal ? singleWidth : singleLength).multiply(laidNum).divide(TWO, 10, RoundingMode.HALF_UP);

        BigDecimal theta = diffusionAngle(z.divide(b, 10, RoundingMode.HALF_UP), backfillName, angleRange);
        BigDecimal tanTheta = BigDecimal.valueOf(Math.tan(Math.toRadians(theta.doubleValue())));
        BigDecimal twoZTanTheta = TWO.multiply(z).multiply(tanTheta);

        BigDecimal pz = b.multiply(l).multiply(kp.subtract(pc))
            .divide(b.add(twoZTanTheta).multiply(l.add(twoZTanTheta)), 10, RoundingMode.HALF_UP);
        BigDecimal pcz = backfillWeight.multiply(z);
        BigDecimal fa = fak
            .add(correctionFactorb.multiply(soilWeight).multiply(clampB(b).subtract(B_MIN)))
            .add(correctionFactord.multiply(soilWMSA).multiply(z.subtract(HALF)));

        return pz.add(pcz).compareTo(fa) <= 0;
    }

    /** 换填材料压力扩散角取值区间 [上限, 下限] */
    private BigDecimal[] diffusionRange(String backfillName) {
        if ("灰土".equals(backfillName)) {
            return new BigDecimal[]{new BigDecimal("28"), new BigDecimal("28")};
        }
        if ("粉质黏土".equals(backfillName)) {
            return new BigDecimal[]{new BigDecimal("23"), new BigDecimal("6")};
        }
        if ("毛石".equals(backfillName)) {
            return new BigDecimal[]{new BigDecimal("30"), new BigDecimal("20")};
        }
        throw new ServiceException("暂不支持的换填材料：" + backfillName);
    }

    /**
     * 压力扩散角：
     * z/b ≥ 0.5 取上限；
     * 0.25 < z/b < 0.5 线性插值；
     * z/b ≤ 0.25 时灰土取28°，其它材料取0°。
     */
    private BigDecimal diffusionAngle(BigDecimal ratio, String backfillName, BigDecimal[] range) {
        if (ratio.compareTo(ZB_UPPER) >= 0) {
            return range[0];
        }
        if (ratio.compareTo(ZB_LOWER) > 0) {
            return range[1].add(
                range[0].subtract(range[1])
                    .multiply(ratio.subtract(ZB_LOWER))
                    .divide(ZB_UPPER.subtract(ZB_LOWER), 10, RoundingMode.HALF_UP));
        }
        return "灰土".equals(backfillName) ? new BigDecimal("28") : BigDecimal.ZERO;
    }

    /** 承载力修正计算宽度：小于3m按3m，大于6m按6m */
    private BigDecimal clampB(BigDecimal value) {
        if (value.compareTo(B_MAX) > 0) {
            return B_MAX;
        }
        if (value.compareTo(B_MIN) < 0) {
            return B_MIN;
        }
        return value;
    }

    /** 记录扩散角来源 */
    private void thetaSource(GroundTreatmentCalResVo calResVo, BigDecimal inputTheta) {
        calResVo.setThetaSource(inputTheta != null ? "页面输入值" : "按材料和 z/b 自动计算");
    }

    /** 铺设方向归一化：兼容旧值“竖向” */
    private String normalizeDirection(String direction) {
        if ("横向".equals(direction)) {
            return "横向";
        }
        if ("纵向".equals(direction) || "竖向".equals(direction)) {
            return "纵向";
        }
        throw new ServiceException("铺设方向仅支持：横向、纵向");
    }

    /** 可选参数解析：空返回 null */
    private static BigDecimal parseOptional(String value) {
        if (isBlank(value)) {
            return null;
        }
        try {
            return new BigDecimal(value.trim());
        } catch (NumberFormatException e) {
            throw new ServiceException("可选参数 [" + value + "] 格式不正确，请输入有效的数字！");
        }
    }

    private static boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }
}
