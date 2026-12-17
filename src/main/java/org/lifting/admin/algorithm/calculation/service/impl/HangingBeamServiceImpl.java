package org.lifting.admin.algorithm.calculation.service.impl;

import lombok.RequiredArgsConstructor;
import org.lifting.admin.domain.bo.*;
import org.lifting.admin.domain.enums.CompressionTypeEnum;
import org.lifting.admin.domain.enums.SectionTypeEnum;
import org.lifting.admin.domain.vo.*;
import org.lifting.admin.algorithm.calculation.service.IHangingBeamService;
import org.lifting.admin.service.IPipeParaService;
import org.lifting.common.core.utils.DecimalUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.DecimalFormat;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
@Service
@RequiredArgsConstructor
public class HangingBeamServiceImpl implements IHangingBeamService {
    private  final IPipeParaService pipeParaService;
    private final BigDecimal PI = BigDecimal.valueOf(Math.PI);
    private final BigDecimal elasticModulusE = new BigDecimal("210000");
    /** 平衡梁计算 */
    @Override
    public List<ResPipeVo> calculate(HangingCalBo bo) {
        List<PipeParametersVo> pipeParametersList = pipeParaService.getAllPipePara(23);
        HangingBeamBo hangingBeam = new HangingBeamBo();
        hangingBeam.setMiu1(1);
        hangingBeam.setLoadRating(bo.getRateLoad());
        hangingBeam.setPipeLength(bo.getBeamLength());
        hangingBeam.setMaterialsType(bo.getMaterials());
        hangingBeam.setYieldStrength(bo.getYieldStrength());
        hangingBeam.setTensileStrength(bo.getTensileStrength());
        hangingBeam.setElasticModulus(206000);
        double PI = Math.PI;
        /*
         * 钢管外径
         */
        double pipeOutDia;
        /*
         * 壁厚
         */
        double wallThi;
        /*
         *回转半径
         */
        double turnRad;
        /*
         * 长细比
         */
        double lamda;
        /*
         * 圆管内径
         */
        double pipeInDia;
        /*
         * 惯性矩
         */
        double momentIner;
        /*
         * 截面积
         */
        double secArea;
        /*
         * 系数
         */
        double miu = 1;
        /*
         * 管长度
         */
        double pipeLength = hangingBeam.getPipeLength();
        /*
         * 计算长度
         */
        double calLength = miu * pipeLength;

        /*
         * 材料的长细比
         * 机械设计手册优质碳钢   1-178页
         */
        double lamda1 = 100;
        /*
         * 系数a
         * 机械设计手册优质碳钢   1-178页
         */
        double miua = 461;
        /*
         * 系数b
         * 机械设计手册优质碳钢   1-178页
         */
        double miub = 2.568;
        /*
         * 系数长细比
         * 机械设计手册优质碳钢   1-178页
         */
        double lamda2 = 60;
        /*
         * 临界载荷
         */
        double criticalLoad = 0;
        /*
         * 容许长细比
         */
        double allowLamda = 150;
        /*
         * 材料
         */
        String materials = hangingBeam.getMaterialsType();
        /*
         *屈服强度
         */
        double yieldStrength = hangingBeam.getYieldStrength();
        /*
         * 抗拉强度
         */
        double extensionStrength = hangingBeam.getTensileStrength();
        /*
         * 钢的弹性模量
         */
        double elastictyModulus = hangingBeam.getElasticModulus();

        /*
         * 额定载荷
         */
        double ratedLoad = hangingBeam.getLoadRating();
        /*
         * 载荷试验系数
         */
        double loadTestMiu = bo.getTestFactor();
        /*
         * 钢丝绳与吊梁夹角
         */
        double angle = bo.getJiajiao();
        /*
         * 管的轴向力
         */
        double pipeAxialForce = ratedLoad * 9800 * loadTestMiu / 2 / Math.tan(Math.toRadians(angle));
        /*
         * 压杆稳定安全系数
         */
        double pullRodBSF;
        /*
         * 假想长细比
         */
        double lamdah;
        /*
         * 材料许用应力
         */
        double matPermissibleStress = hangingBeam.getAllowStress();
        /*
         * 稳定性系数
         * 需要传递假想长细比到数据库查表查询稳定性强度
         */
        double staCoefficient;
        /*
         * 稳定性强度
         */
        double staStrength;

        HashMap<String,HashMap<String,String>> map = pipeParaService.getCoefficient(22);
        List<ResPipeVo> resPipeList = new ArrayList<ResPipeVo>();
        DecimalFormat decimalFormat = new DecimalFormat("###################.###########");
        for (PipeParametersVo pipePara : pipeParametersList){
            pipeOutDia = pipePara.getPipeExternal();
            wallThi = pipePara.getPipeWallThickness();
            /*
                pipeInDia = pipePara.getPipe_InDia();
                momentIner = pipePara.getPipe_MomentIner();
                secArea = pipePara.getPipe_SecArea();
                turnRad = pipePara.getPipe_turnRad();
            */
            pipeInDia = pipeOutDia - 2 * wallThi;
            momentIner = PI * (Math.pow( pipeOutDia,4) - Math.pow(pipeInDia,4)) / 64;
            secArea = PI * (Math.pow(pipeOutDia,2) - Math.pow(pipeInDia,2)) / 4;
            turnRad = Math.sqrt((Math.pow(pipeOutDia,2) + Math.pow((pipeOutDia - 2 * wallThi),2))/16);
            lamda = calLength / turnRad;
            if (lamda>lamda1){
                criticalLoad = Math.pow(PI,2) * elastictyModulus * momentIner / Math.pow(calLength,2);
            }
            else if(lamda1>lamda&lamda>lamda2){
                criticalLoad = (miua - miub * lamda) * secArea;
            }
            else if(lamda2>lamda){
                criticalLoad = yieldStrength * secArea;
            }

            double n = bo.getSafeFactor();
            double miu6 =  yieldStrength / n;
            lamdah = lamda * Math.sqrt(yieldStrength / 235);
            String tempbetween = Long.toString(Math.round(lamdah));
            if(lamdah>250){
                staCoefficient = 0.13;
            }
            else{
                staCoefficient = Double.parseDouble(map.get(tempbetween).get("data"));
            }


            pullRodBSF = criticalLoad / pipeAxialForce;
            double H = bo.getDistance();

            double W = momentIner / (pipeOutDia/2);
            double M = pipeAxialForce * H;
            if (H > 0){
                staStrength = (pipeAxialForce / (staCoefficient * secArea)) + (M / W);
            }
            else {
                staStrength = pipeAxialForce / (staCoefficient * secArea);
            }


            if (pullRodBSF > 5& staStrength<miu6)
            {
                ResPipeVo resPipe = new ResPipeVo();
                resPipe.setPipeOutDia(pipeOutDia);
                resPipe.setWallThi(wallThi);
                resPipe.setPipeType(pipePara.getPipeType());
                resPipe.setPipePara("φ"+decimalFormat.format(pipeOutDia) + "X" + decimalFormat.format(wallThi)+"mm");
                resPipe.setPipeWeight(pipePara.getPipeWeight());
                resPipe.setInside(pipeInDia);
                resPipe.setArea(secArea);
                resPipe.setInertia(momentIner);
                resPipe.setModulus(W);
                resPipe.setRadius(turnRad);
                resPipe.setLamda(lamda);
                resPipe.setPhi(staCoefficient);
                resPipe.setUltimate(criticalLoad);
                resPipe.setAxial(pipeAxialForce);
                resPipe.setBending(M );
                resPipe.setPullRodBSF(pullRodBSF);
                resPipe.setStaStrength(staStrength);

                resPipe.setPriority(pipePara.getPriority());
                resPipe.setMaterialsType(materials);
                resPipeList.add(resPipe);
            }
        }
        return resPipeList;
    }
    /** 管板式平衡梁计算 */
    @Override
    public CalcResultVo tubePlateCalculate(TubePlateHangingBeamBo bo) {
        CalcResultVo resultVo = new CalcResultVo();
        TubePlateCalResVo calResVo = new TubePlateCalResVo();
        performTubePlateCalculation(bo, resultVo, calResVo);
        return resultVo;
    }
    /** 支撑式平衡梁计算 */
    @Override
    public CalcResultVo supportCalculate(SupportHangingBeamBo bo) {
        CalcResultVo resultVo = new CalcResultVo();
        SupportCalResVo calResVo = new SupportCalResVo();
        performSupportCalculation(bo, resultVo, calResVo);
        return resultVo;
    }
    /** 夹板式平衡梁计算 */
    @Override
    public CalcResultVo splintCalculate(SplintHangingBeamBo bo) {
        CalcResultVo resultVo = new CalcResultVo();
        SplintCalResVo calResVo = new SplintCalResVo();
        performSplintCalculation(bo, resultVo, calResVo);
        return resultVo;


    }
    /** 桁架式平衡梁计算 */
    @Override
    public CalcResultVo trussCalculate(TrussHangingBeamBo bo) {
        CalcResultVo resultVo = new CalcResultVo();
        TrussCalResVo calResVo = new TrussCalResVo();
        performTrussCalculation(bo, resultVo, calResVo);
        return resultVo;
    }

    @Override
    public SplintCalResVo calculateSplintForExport(SplintHangingBeamBo bo) {
        CalcResultVo resultVo = new CalcResultVo();
        SplintCalResVo calResVo = new SplintCalResVo();
        performSplintCalculation(bo, resultVo, calResVo);
        return calResVo;
    }
    /** 下载桁架式平衡梁计算模板 */
    @Override
    public TrussCalResVo calculateTrussForExport(TrussHangingBeamBo bo) {
        CalcResultVo resultVo = new CalcResultVo();
        TrussCalResVo calResVo = new TrussCalResVo();
        performTrussCalculation(bo, resultVo, calResVo);
        return calResVo;
    }

    private void performTrussCalculation(TrussHangingBeamBo bo, CalcResultVo resultVo, TrussCalResVo calResVo) {
        // 解析输入参数（严格模式：无默认值，格式错误即熔断）
        BigDecimal upperOuterDs = DecimalUtils.parseBigDecimal(bo.getUpperOuterDiameterDs(), "上弦杆外径 Ds");
        BigDecimal upperInnerDs = DecimalUtils.parseBigDecimal(bo.getUpperInnerDiameterDs(), "上弦杆内径 ds");
        BigDecimal lowerOuterDx = DecimalUtils.parseBigDecimal(bo.getLowerOuterDiameterDx(), "下弦杆外径 Dx");
        BigDecimal lowerInnerDx = DecimalUtils.parseBigDecimal(bo.getLowerInnerDiameterDx(), "下弦杆内径 dx");
        BigDecimal sectionHeightH = DecimalUtils.parseBigDecimal(bo.getSectionHeightH(), "截面高 H");
        BigDecimal mainRopeForceF = DecimalUtils.parseBigDecimal(bo.getMainRopeForceF(), "主钢丝绳受力 F");
        BigDecimal hoistingAngle = DecimalUtils.parseBigDecimal(bo.getHoistingAngle(), "吊装角度"); // α
        BigDecimal lengthL = DecimalUtils.parseBigDecimal(bo.getCompressionPartLengthL(), "支撑梁受压部分的长度 L");// mm
        // ==========================================
        // 2. 常量与前置参数准备
        // ==========================================
        BigDecimal PI = BigDecimal.valueOf(Math.PI);
        int scale = 4; // 全局精度保留4位小数
        RoundingMode rm = RoundingMode.HALF_UP;

        List<CalcStepVo> steps = resultVo.getSteps();
        if (steps == null) {
            steps = new ArrayList<>();
            resultVo.setSteps(steps);
        }

        // ==========================================
        // 3. 核心计算步骤 (统一异常拦截)
        // ==========================================
        try {
            // 假设查表获取材料屈服极限 (Mpa)，此处以 235 为例
            BigDecimal sigmaS = DecimalUtils.parseBigDecimal(bo.getCircularTubeYieldStrength(), "圆形管材屈服强度");
            calResVo.setSigmaS(DecimalUtils.roundToString(sigmaS));
            BigDecimal E = new BigDecimal("210000"); // 弹性模量

            // todo:查表截面分类系数 (假设为 a 类截面)
            BigDecimal alpha1 = new BigDecimal("0.410");
            calResVo.setAlpha1(DecimalUtils.roundToString(alpha1));
            BigDecimal alpha2 = new BigDecimal("0.986");
            calResVo.setAlpha2(DecimalUtils.roundToString(alpha2));
            BigDecimal alpha3 = new BigDecimal("0.152");
            calResVo.setAlpha3(DecimalUtils.roundToString(alpha3));

            // 预计算常用的平方和四次方
            BigDecimal upperOuterDs2 = upperOuterDs.pow(2);
            BigDecimal upperInnerDs2 = upperInnerDs.pow(2);
            BigDecimal lowerOuterDx2 = lowerOuterDx.pow(2);
            BigDecimal lowerInnerDx2 = lowerInnerDx.pow(2);

            BigDecimal upperOuterDs4 = upperOuterDs.pow(4);
            BigDecimal upperInnerDs4 = upperInnerDs.pow(4);
            BigDecimal lowerOuterDx4 = lowerOuterDx.pow(4);
            BigDecimal lowerInnerDx4 = lowerInnerDx.pow(4);

            BigDecimal piOver4 = PI.divide(new BigDecimal("4"), scale, rm);
            BigDecimal piOver64 = PI.divide(new BigDecimal("64"), scale, rm);

            // (1) 上、下弦杆钢管的截面积
            BigDecimal areaAs = piOver4.multiply(upperOuterDs2.subtract(upperInnerDs2)).setScale(scale, rm);
            calResVo.setAreaAs(DecimalUtils.roundToString(areaAs));

            BigDecimal areaAx = piOver4.multiply(lowerOuterDx2.subtract(lowerInnerDx2)).setScale(scale, rm);
            calResVo.setAreaAx(DecimalUtils.roundToString(areaAx));

            // (2) 上、下弦杆钢管的惯性矩
            BigDecimal inertiaJs = piOver64.multiply(upperOuterDs4.subtract(upperInnerDs4)).setScale(scale, rm);
            calResVo.setInertiaJs(DecimalUtils.roundToString(inertiaJs));

            BigDecimal inertiaJx = piOver64.multiply(lowerOuterDx4.subtract(lowerInnerDx4)).setScale(scale, rm);
            calResVo.setInertiaJx(DecimalUtils.roundToString(inertiaJx));

            // (3) 上、下弦杆钢管的惯性半径
            double isDouble = Math.sqrt(inertiaJs.divide(areaAs, scale, rm).doubleValue());
            BigDecimal radiusIs = BigDecimal.valueOf(isDouble).setScale(scale, rm);
            calResVo.setRadiusOfGyrationIs(DecimalUtils.roundToString(radiusIs));

            double ixDouble = Math.sqrt(inertiaJx.divide(areaAx, scale, rm).doubleValue());
            BigDecimal radiusIx = BigDecimal.valueOf(ixDouble).setScale(scale, rm);
            calResVo.setRadiusOfGyrationIx(DecimalUtils.roundToString(radiusIx));

            // (4) 总截面惯性矩与总面积
            BigDecimal sumDiff4 = upperOuterDs4.subtract(upperInnerDs4).add(lowerOuterDx4.subtract(lowerInnerDx4));
            BigDecimal sumDiff2 = upperOuterDs2.subtract(upperInnerDs2).add(lowerOuterDx2.subtract(lowerInnerDx2));

            BigDecimal piOver32 = PI.divide(new BigDecimal("32"), scale, rm);
            BigDecimal piOver8 = PI.divide(new BigDecimal("8"), scale, rm);
            BigDecimal heightH2 = sectionHeightH.pow(2);

            BigDecimal term1 = piOver32.multiply(sumDiff4);
            BigDecimal term2 = piOver8.multiply(heightH2).multiply(sumDiff2);
            BigDecimal totalInertiaIxx = term1.add(term2).setScale(scale, rm);
            calResVo.setTotalInertiaIxx(DecimalUtils.roundToString(totalInertiaIxx));

            BigDecimal piOver2 = PI.divide(new BigDecimal("2"), scale, rm);
            BigDecimal totalAreaA = piOver2.multiply(sumDiff2).setScale(scale, rm);
            calResVo.setTotalAreaA(DecimalUtils.roundToString(totalAreaA));

            double iDouble = Math.sqrt(totalInertiaIxx.divide(totalAreaA, scale, rm).doubleValue());
            BigDecimal overallRadiusI = BigDecimal.valueOf(iDouble).setScale(scale, rm);
            calResVo.setOverallRadiusOfGyrationI(DecimalUtils.roundToString(overallRadiusI));

            // (5) 平衡梁支撑梁的长细比 λ
            BigDecimal slendernessLambda = lengthL.divide(overallRadiusI, scale, rm);
            calResVo.setSlendernessLambda(DecimalUtils.roundToString(slendernessLambda));

            // (6) 系数 λn 及 折减系数 φ
            double sqrtRatio = Math.sqrt(sigmaS.divide(E, 8, rm).doubleValue());
            BigDecimal lambdaN = slendernessLambda.divide(PI, scale, rm)
                .multiply(BigDecimal.valueOf(sqrtRatio))
                .setScale(scale, rm);
            calResVo.setLambdaN(DecimalUtils.roundToString(lambdaN));

            BigDecimal phi;
            BigDecimal limitValue = new BigDecimal("0.215");
            if (lambdaN.compareTo(limitValue) <= 0) {
                BigDecimal lambdaNSquare = lambdaN.pow(2);
                phi = BigDecimal.ONE.subtract(alpha1.multiply(lambdaNSquare)).setScale(scale, rm);
            } else {
                BigDecimal lambdaNSquare = lambdaN.pow(2);
                BigDecimal partZ = alpha2.add(alpha3.multiply(lambdaN)).add(lambdaNSquare);
                BigDecimal zSquare = partZ.pow(2);
                BigDecimal fourLambdaNSquare = new BigDecimal("4").multiply(lambdaNSquare);
                double rootVal = Math.sqrt(zSquare.subtract(fourLambdaNSquare).doubleValue());

                BigDecimal twoLambdaNSquare = new BigDecimal("2").multiply(lambdaNSquare);
                phi = partZ.subtract(BigDecimal.valueOf(rootVal)).divide(twoLambdaNSquare, scale, rm);
            }
            calResVo.setPhi(DecimalUtils.roundToString(phi));

            // (7) 支撑梁水平受力 Q
            double alphaRad = Math.toRadians(hoistingAngle.doubleValue());
            BigDecimal tanAlpha = BigDecimal.valueOf(Math.tan(alphaRad));
            BigDecimal horizontalForceQ = mainRopeForceF.divide(tanAlpha, scale, rm);
            calResVo.setHorizontalForceQ(DecimalUtils.roundToString(horizontalForceQ));

            // (8) 支撑梁水平压应力 σ
            BigDecimal phiArea = phi.multiply(totalAreaA);
            BigDecimal compressiveStressSigma = horizontalForceQ.divide(phiArea, scale, rm);
            calResVo.setCompressiveStressSigma(DecimalUtils.roundToString(compressiveStressSigma));

            // (9) 平衡梁支撑梁受压稳定性校核 及 结果封装
            BigDecimal safetyFactorN = new BigDecimal("1.5");
            BigDecimal allowableStress = sigmaS.divide(safetyFactorN, scale, rm);
            calResVo.setAllowableStress(DecimalUtils.roundToString(allowableStress));

            boolean isStable = compressiveStressSigma.compareTo(allowableStress) <= 0;
            calResVo.setIsStableDesc(isStable ? "稳定性满足要求" : "危险：稳定性不满足要求！");

            CalcStepVo stabilityStepVo = new CalcStepVo();
            stabilityStepVo.setStepName("1. 桁架式平衡梁支撑梁受压稳定性校核");
            stabilityStepVo.setItemName("支撑梁受力 σ");
            stabilityStepVo.setFormula("σ = Q / (φA) ≤ [σ]");
            stabilityStepVo.setResult(DecimalUtils.roundToString(compressiveStressSigma) + " MPa");
            stabilityStepVo.setAllowableValue(DecimalUtils.roundToString(allowableStress) + " MPa");
            stabilityStepVo.setPassed(isStable ? 1 : 0);
            stabilityStepVo.setRemark(isStable ? "稳定性满足要求" : "平衡梁支撑梁在轴向压力的作用下，稳定性不满足要求！");
            steps.add(stabilityStepVo);

        } catch (Exception e) {
            // 异常降级处理
            calResVo.setIsStableDesc("危险！参数缺失或计算异常，不满足要求！");

            CalcStepVo errStep = new CalcStepVo();
            errStep.setStepName("1. 桁架式平衡梁支撑梁受压稳定性校核");
            errStep.setItemName("支撑梁受力 σ");
            errStep.setFormula("σ = Q / (φA) ≤ [σ]");
            errStep.setResult("计算未通过");
            errStep.setPassed(0);
            steps.add(errStep);
        }

        // ==========================================
        // 4. 全局通过状态判定：动态遍历 steps 结果
        // ==========================================
        boolean isGlobalSafe = true;
        for (CalcStepVo step : steps) {
            if (step.getPassed() != null && step.getPassed() == 0) {
                isGlobalSafe = false;
                break;
            }
        }

        // 最终状态落库
        Integer currentPassed = resultVo.getPassed();
        if (currentPassed == null || currentPassed == 1) {
            resultVo.setPassed(isGlobalSafe ? 1 : 0);
        }
    }
    /** 下载管板式平衡梁计算模板 */
    @Override
    public TubePlateCalResVo calculateTubePlateForExport(TubePlateHangingBeamBo bo) {
        CalcResultVo resultVo = new CalcResultVo();
        TubePlateCalResVo calResVo = new TubePlateCalResVo();
        performTubePlateCalculation(bo, resultVo, calResVo);
        return calResVo;
    }
    /** 下载支撑式平衡梁计算模板 */
    @Override
    public SupportCalResVo calculateSupportForExport(SupportHangingBeamBo bo) {
        CalcResultVo resultVo = new CalcResultVo();
        SupportCalResVo calResVo = new SupportCalResVo();
        performSupportCalculation(bo, resultVo, calResVo);
        return calResVo;
    }



    private void performSplintCalculation(SplintHangingBeamBo bo, CalcResultVo resultVo, SplintCalResVo calResVo) {
        // 解析输入参数（严格模式：无默认值，格式错误即熔断）
        SectionTypeEnum sectionType = bo.getSectionType(); // 截面类型

        String beamMaterial = bo.getBeamMaterial(); // 平衡梁材质
        String beamMaterialGrade = bo.getBeamMaterialGrade(); // 平衡梁材质牌号

        BigDecimal mainRopeAngleAlpha = DecimalUtils.parseBigDecimal(bo.getMainRopeAngleAlpha(), "主钢丝绳与水平夹角 α"); // °
        BigDecimal mainRopeForce = DecimalUtils.parseBigDecimal(bo.getMainRopeForce(), "主钢丝绳受力"); // N
        BigDecimal outerDiameterD = DecimalUtils.parseBigDecimal(bo.getOuterDiameterD(), "梁外直径 D"); // mm
        BigDecimal innerDiameterD0 = DecimalUtils.parseBigDecimal(bo.getInnerDiameterD0(), "梁内直径 D0"); // mm
        BigDecimal compressedLengthL = DecimalUtils.parseBigDecimal(bo.getCompressedLengthL(), "支撑梁受压部分的长度 L"); // mm
        // ==========================================
        // 2. 常量与前置参数准备
        // ==========================================
        BigDecimal PI = BigDecimal.valueOf(Math.PI);
        int scale = 4; // 全局精度保留4位小数
        RoundingMode rm = RoundingMode.HALF_UP;

        List<CalcStepVo> steps = resultVo.getSteps();
        if (steps == null) {
            steps = new ArrayList<>();
            resultVo.setSteps(steps);
        }

        // ==========================================
        // 3. 开始核心计算步骤 (统一异常拦截)
        // ==========================================
        try {
            // 查表获取材料屈服极限 (Mpa) 与 相关系数
            BigDecimal sigmaS = DecimalUtils.parseBigDecimal(bo.getBeamYieldStrength(), "平衡梁屈服强度");
            calResVo.setSigmaS(DecimalUtils.roundToString(sigmaS));

            // 钢材弹性模量 E = 2.1 * 10^5 Mpa
            BigDecimal E = new BigDecimal("210000");

            // todo :a类截面系数 (查表可得)
            BigDecimal alpha1 = new BigDecimal("0.410");
            calResVo.setAlpha1(DecimalUtils.roundToString(alpha1));
            BigDecimal alpha2 = new BigDecimal("0.986");
            calResVo.setAlpha2(DecimalUtils.roundToString(alpha2));
            BigDecimal alpha3 = new BigDecimal("0.152");
            calResVo.setAlpha3(DecimalUtils.roundToString(alpha3));

            // (1) 支撑梁钢管的截面积 A (mm²)
            BigDecimal outerSquare = outerDiameterD.pow(2);
            BigDecimal innerSquare = innerDiameterD0.pow(2);
            BigDecimal areaA = PI.divide(new BigDecimal("4"), scale, rm)
                .multiply(outerSquare.subtract(innerSquare))
                .setScale(scale, rm);
            calResVo.setAreaA(DecimalUtils.roundToString(areaA));

            // (2) 平衡梁所受水平轴向压力 N (N)
            double alphaRad = Math.toRadians(mainRopeAngleAlpha.doubleValue());
            BigDecimal tanAlpha = BigDecimal.valueOf(Math.tan(alphaRad));
            BigDecimal axialForceN = mainRopeForce.divide(tanAlpha, scale, rm);
            calResVo.setAxialForceN(DecimalUtils.roundToString(axialForceN));

            // (3) 平衡梁所受水平轴向应力 σ (MPa)
            BigDecimal axialStressSigma = axialForceN.divide(areaA, scale, rm);
            calResVo.setAxialStressSigma(DecimalUtils.roundToString(axialStressSigma));

            // (4) 支撑梁钢管的惯性矩 J (mm⁴)
            BigDecimal outerPow4 = outerDiameterD.pow(4);
            BigDecimal innerPow4 = innerDiameterD0.pow(4);
            BigDecimal inertiaJ = PI.divide(new BigDecimal("64"), scale, rm)
                .multiply(outerPow4.subtract(innerPow4))
                .setScale(scale, rm);
            calResVo.setInertiaJ(DecimalUtils.roundToString(inertiaJ));

            // (5) 支撑梁钢管的惯性半径 i (mm)
            double iDouble = Math.sqrt(inertiaJ.divide(areaA, scale, rm).doubleValue());
            BigDecimal radiusOfGyrationI = BigDecimal.valueOf(iDouble).setScale(scale, rm);
            calResVo.setRadiusOfGyrationI(DecimalUtils.roundToString(radiusOfGyrationI));

            // (6) 平衡梁支撑梁的长细比 λ
            BigDecimal mu = BigDecimal.ONE;
            BigDecimal slendernessLambda = mu.multiply(compressedLengthL).divide(radiusOfGyrationI, scale, rm);
            calResVo.setSlendernessLambda(DecimalUtils.roundToString(slendernessLambda));

            // (7) 系数 λn
            double sqrtRatio = Math.sqrt(sigmaS.divide(E, 8, rm).doubleValue());
            BigDecimal lambdaN = slendernessLambda.divide(PI, scale, rm)
                .multiply(BigDecimal.valueOf(sqrtRatio))
                .setScale(scale, rm);
            calResVo.setLambdaN(DecimalUtils.roundToString(lambdaN));

            // (8) 折减系数 φ
            BigDecimal phi;
            BigDecimal limitValue = new BigDecimal("0.215");

            if (lambdaN.compareTo(limitValue) <= 0) {
                BigDecimal lambdaNSquare = lambdaN.pow(2);
                phi = BigDecimal.ONE.subtract(alpha1.multiply(lambdaNSquare)).setScale(scale, rm);
            } else {
                BigDecimal lambdaNSquare = lambdaN.pow(2);
                BigDecimal partZ = alpha2.add(alpha3.multiply(lambdaN)).add(lambdaNSquare);
                BigDecimal zSquare = partZ.pow(2);
                BigDecimal fourLambdaNSquare = new BigDecimal("4").multiply(lambdaNSquare);
                double rootVal = Math.sqrt(zSquare.subtract(fourLambdaNSquare).doubleValue());

                BigDecimal twoLambdaNSquare = new BigDecimal("2").multiply(lambdaNSquare);
                phi = partZ.subtract(BigDecimal.valueOf(rootVal))
                    .divide(twoLambdaNSquare, scale, rm);
            }
            calResVo.setPhi(DecimalUtils.roundToString(phi));

            // (9) 平衡梁稳定性应力 σ_stab (MPa)
            BigDecimal phiArea = phi.multiply(areaA);
            BigDecimal stabilityStressSigma = axialForceN.divide(phiArea, scale, rm);
            calResVo.setStabilityStressSigma(DecimalUtils.roundToString(stabilityStressSigma));

            // (10) 平衡梁受压稳定性校核
            BigDecimal safetyFactorN = new BigDecimal("1.5");
            BigDecimal allowableStress = sigmaS.divide(safetyFactorN, scale, rm);
            calResVo.setAllowableStress(DecimalUtils.roundToString(allowableStress));

            // 校验判定与结果封装
            boolean isStable = stabilityStressSigma.compareTo(allowableStress) <= 0;
            calResVo.setIsStableDesc(isStable ? "稳定性满足要求" : "危险：稳定性不满足要求！");

            CalcStepVo stabilityStepVo = new CalcStepVo();
            stabilityStepVo.setStepName("1.平衡梁受压稳定性校核");
            stabilityStepVo.setItemName("平衡梁稳定性应力 σ");
            stabilityStepVo.setFormula("σ = N / (φA) ≤ [σ]");
            stabilityStepVo.setResult(DecimalUtils.roundToString(stabilityStressSigma) + " MPa");
            stabilityStepVo.setAllowableValue(DecimalUtils.roundToString(allowableStress) + " MPa");
            stabilityStepVo.setPassed(isStable ? 1 : 0);
            stabilityStepVo.setRemark(isStable ? "稳定性满足要求" : "平衡梁支撑梁在轴向压力的作用下，稳定性不满足要求！");
            steps.add(stabilityStepVo);

        } catch (Exception e) {
            // 如果计算过程中缺少关键参数，直接进入此逻辑
            calResVo.setIsStableDesc("危险！参数缺失或计算异常，不满足要求！");

            CalcStepVo errStep = new CalcStepVo();
            errStep.setStepName("1.平衡梁受压稳定性校核");
            errStep.setItemName("平衡梁稳定性应力 σ");
            errStep.setFormula("σ = N / (φA) ≤ [σ]");
            errStep.setResult("计算未通过");
            errStep.setPassed(0);
            steps.add(errStep);
        }

        // ==========================================
        // 4. 全局通过状态判定：动态遍历 steps 结果
        // ==========================================
        boolean isGlobalSafe = true;
        for (CalcStepVo step : steps) {
            if (step.getPassed() != null && step.getPassed() == 0) {
                isGlobalSafe = false;
                break;
            }
        }

        // 最终状态落库
        Integer currentPassed = resultVo.getPassed();
        if (currentPassed == null || currentPassed == 1) {
            resultVo.setPassed(isGlobalSafe ? 1 : 0);
        }
    }

    private void performSupportCalculation(SupportHangingBeamBo bo, CalcResultVo resultVo, SupportCalResVo calResVo) {
        // 解析输入参数（严格模式：无默认值，格式错误即熔断）
        SectionTypeEnum sectionType = bo.getSectionType(); // 截面类型

        String beamMaterial = bo.getBeamMaterial(); // 平衡梁材质
        String beamMaterialGrade = bo.getBeamMaterialGrade(); // 平衡梁材质牌号
        String lugMaterial = bo.getLugMaterial(); // 吊耳材质
        String lugMaterialGrade = bo.getLugMaterialGrade(); // 吊耳材质牌号

        BigDecimal mainRopeForce = DecimalUtils.parseBigDecimal(bo.getMainRopeForce(), "主钢丝绳受力"); // N
        BigDecimal beamOuterDiameterD = DecimalUtils.parseBigDecimal(bo.getBeamOuterDiameterD(), "梁外直径 D"); // mm
        BigDecimal beamInnerDiameterD0 = DecimalUtils.parseBigDecimal(bo.getBeamInnerDiameterD0(), "梁内直径 D0"); // mm
        BigDecimal lugPlateThicknessS = DecimalUtils.parseBigDecimal(bo.getLugPlateThicknessS(), "吊耳板厚度 S"); // mm
        BigDecimal lugPlateArcRadiusR = DecimalUtils.parseBigDecimal(bo.getLugPlateArcRadiusR(), "吊耳板圆弧半径 R"); // mm
        BigDecimal lugPlateHoleDiameterH = DecimalUtils.parseBigDecimal(bo.getLugPlateHoleDiameterH(), "吊耳板开孔直径 H"); // mm
        BigDecimal beamCompressionPartLengthL = DecimalUtils.parseBigDecimal(bo.getBeamCompressionPartLengthL(), "支撑梁受压部分的长度 L"); // mm

        // 支撑式平衡梁特有参数
        BigDecimal lugHoleToBeamCenterHeightH0 = DecimalUtils.parseBigDecimal(bo.getLugHoleToBeamCenterHeightH0(), "耳板孔心距梁中心高度 H0"); // mm
        BigDecimal ropeToBeamCenterDistanceH2 = DecimalUtils.parseBigDecimal(bo.getRopeToBeamCenterDistanceH2(), "平衡梁钢丝绳距梁中心距离 H2"); // mm
        BigDecimal weldHeightHf = DecimalUtils.parseBigDecimal(bo.getWeldHeightHf(), "焊缝高度 hf"); // mm
        BigDecimal mainRopeHorizontalAngleAlpha = DecimalUtils.parseBigDecimal(bo.getMainRopeHorizontalAngleAlpha(), "主钢丝绳与水平夹角 α"); // °
        BigDecimal spreaderRopeHorizontalAngleBeta = DecimalUtils.parseBigDecimal(bo.getSpreaderRopeHorizontalAngleBeta(), "平衡梁钢丝绳与水平夹角 β"); // °
// ==========================================
        // 2. 常量与前置配置准备
        // ==========================================
        BigDecimal PI = BigDecimal.valueOf(Math.PI);
        BigDecimal safetyFactorN = new BigDecimal("1.5");

        List<CalcStepVo> steps = resultVo.getSteps();
        if (steps == null) {
            steps = new ArrayList<>();
            resultVo.setSteps(steps);
        }

        // ---------------------------------------------------------
        // 提前声明跨步骤依赖的公共变量 (空壳)
        // ---------------------------------------------------------
        BigDecimal fMinusFsinAlpha = null;      // 公共分子: F - F*sinα
        BigDecimal tanBeta = null;              // 公共分母: tgβ
        BigDecimal sinBeta = null;              // 步骤6挤压力用到: sinβ
        BigDecimal allowableStressSigma = null; // 支撑梁许用应力 (步骤1, 7使用)
        BigDecimal allowableStressLug = null;   // 吊耳许用应力
        BigDecimal limit07Lug = null;           // 0.7倍吊耳许用应力
        BigDecimal sigmaA = null;               // a-a拉应力 (供当量应力使用)
        BigDecimal tau = null;                  // a-a剪应力 (供当量应力使用)

        // ==========================================
        // 3. 步骤一: 支撑梁的受压稳定性校核计算
        // ==========================================
        try {
            // 先计算公共三角函数项并暴露给外部
            double alphaRad = Math.toRadians(mainRopeHorizontalAngleAlpha.doubleValue());
            double betaRad = Math.toRadians(spreaderRopeHorizontalAngleBeta.doubleValue());
            BigDecimal cosAlpha = BigDecimal.valueOf(Math.cos(alphaRad));
            BigDecimal sinAlpha = BigDecimal.valueOf(Math.sin(alphaRad));
            tanBeta = BigDecimal.valueOf(Math.tan(betaRad));
            sinBeta = BigDecimal.valueOf(Math.sin(betaRad));

            // 公共受力项: F - F*sinα
            fMinusFsinAlpha = mainRopeForce.subtract(mainRopeForce.multiply(sinAlpha));

            // (1) 面积与压力计算
            BigDecimal dSquare = beamOuterDiameterD.pow(2);
            BigDecimal d0Square = beamInnerDiameterD0.pow(2);
            BigDecimal areaA = PI.divide(new BigDecimal("4"), 10, RoundingMode.HALF_UP)
                .multiply(dSquare.subtract(d0Square)).setScale(10, RoundingMode.HALF_UP);
            calResVo.setAreaA(DecimalUtils.roundToString(areaA));

            BigDecimal term1 = mainRopeForce.multiply(cosAlpha);
            BigDecimal term2 = fMinusFsinAlpha.divide(tanBeta, 10, RoundingMode.HALF_UP);
            BigDecimal forceN = term1.add(term2).setScale(10, RoundingMode.HALF_UP);
            calResVo.setForceN(DecimalUtils.roundToString(forceN));

            BigDecimal sigmaInitial = forceN.divide(areaA, 10, RoundingMode.HALF_UP);
            calResVo.setSigmaInitial(DecimalUtils.roundToString(sigmaInitial));

            // (2) 惯性矩与长细比计算
            BigDecimal dPow4 = beamOuterDiameterD.pow(4);
            BigDecimal d0Pow4 = beamInnerDiameterD0.pow(4);
            BigDecimal momentOfInertiaJ = PI.divide(new BigDecimal("64"), 10, RoundingMode.HALF_UP)
                .multiply(dPow4.subtract(d0Pow4)).setScale(10, RoundingMode.HALF_UP);
            calResVo.setMomentOfInertiaJ(DecimalUtils.roundToString(momentOfInertiaJ));

            double jDivA = momentOfInertiaJ.divide(areaA, 4, RoundingMode.HALF_UP).doubleValue();
            BigDecimal radiusOfGyrationI = BigDecimal.valueOf(Math.sqrt(jDivA)).setScale(10, RoundingMode.HALF_UP);
            calResVo.setRadiusOfGyrationI(DecimalUtils.roundToString(radiusOfGyrationI));

            BigDecimal mu = new BigDecimal("1");
            BigDecimal slendernessRatioLambda = mu.multiply(beamCompressionPartLengthL)
                .divide(radiusOfGyrationI, 10, RoundingMode.HALF_UP);
            calResVo.setSlendernessRatioLambda(DecimalUtils.roundToString(slendernessRatioLambda));

            // (3) 折减系数计算
            BigDecimal yieldStrengthSigmaS = DecimalUtils.parseBigDecimal(bo.getBeamYieldStrength(), "平衡梁屈服强度");
            calResVo.setYieldStrengthSigmaS(DecimalUtils.roundToString(yieldStrengthSigmaS));

            double sigmaSDivE = yieldStrengthSigmaS.divide(elasticModulusE, 4, RoundingMode.HALF_UP).doubleValue();
            BigDecimal sqrtTerm = BigDecimal.valueOf(Math.sqrt(sigmaSDivE));
            BigDecimal lambdaDivPi = slendernessRatioLambda.divide(PI, 4, RoundingMode.HALF_UP);
            BigDecimal coefficientLambdaN = lambdaDivPi.multiply(sqrtTerm).setScale(10, RoundingMode.HALF_UP);
            calResVo.setCoefficientLambdaN(DecimalUtils.roundToString(coefficientLambdaN));

            BigDecimal threshold = new BigDecimal("0.215");
            BigDecimal reductionFactorPhi;
            BigDecimal alpha1 = new BigDecimal("0.41");  // TODO: 查表
            BigDecimal alpha2 = new BigDecimal("0.986"); // TODO: 查表
            BigDecimal alpha3 = new BigDecimal("0.152"); // TODO: 查表

            BigDecimal lambdaNSquare = coefficientLambdaN.pow(2);
            if (coefficientLambdaN.compareTo(threshold) <= 0) {
                BigDecimal subtractTerm = alpha1.multiply(lambdaNSquare);
                reductionFactorPhi = BigDecimal.ONE.subtract(subtractTerm).setScale(10, RoundingMode.HALF_UP);
            } else {
                BigDecimal innerSum = alpha2.add(alpha3.multiply(coefficientLambdaN)).add(lambdaNSquare);
                BigDecimal innerSumSquare = innerSum.pow(2);
                BigDecimal fourLambdaNSquare = new BigDecimal("4").multiply(lambdaNSquare);
                double sqrtValue = Math.sqrt(innerSumSquare.subtract(fourLambdaNSquare).doubleValue());
                BigDecimal phiSqrtTerm = BigDecimal.valueOf(sqrtValue);
                BigDecimal numerator = innerSum.subtract(phiSqrtTerm);
                BigDecimal denominator = new BigDecimal("2").multiply(lambdaNSquare);
                reductionFactorPhi = numerator.divide(denominator, 10, RoundingMode.HALF_UP);
            }
            calResVo.setReductionFactorPhi(DecimalUtils.roundToString(reductionFactorPhi));

            // (4) 综合应力计算
            BigDecimal phiMultiplyA = reductionFactorPhi.multiply(areaA);
            BigDecimal sigma1 = forceN.divide(phiMultiplyA, 10, RoundingMode.HALF_UP);
            calResVo.setSigma1(DecimalUtils.roundToString(sigma1));

            BigDecimal halfD = beamOuterDiameterD.divide(new BigDecimal("2"), 10, RoundingMode.HALF_UP);
            BigDecimal sectionModulusW = momentOfInertiaJ.divide(halfD, 10, RoundingMode.HALF_UP);
            calResVo.setSectionModulusW(DecimalUtils.roundToString(sectionModulusW));

            BigDecimal bendingMomentM = term2.multiply(lugHoleToBeamCenterHeightH0);
            BigDecimal sigma2 = bendingMomentM.divide(sectionModulusW, 10, RoundingMode.HALF_UP);
            calResVo.setSigma2(DecimalUtils.roundToString(sigma2));

            BigDecimal totalSigma = sigma1.add(sigma2).setScale(10, RoundingMode.HALF_UP);
            calResVo.setTotalSigma(DecimalUtils.roundToString(totalSigma));

            allowableStressSigma = yieldStrengthSigmaS.divide(safetyFactorN, 2, RoundingMode.HALF_UP);
            calResVo.setAllowableStressSigma(DecimalUtils.roundToString(allowableStressSigma));

            boolean isStabilitySatisfied = totalSigma.compareTo(allowableStressSigma) <= 0;

            CalcStepVo step1 = new CalcStepVo();
            step1.setStepName("1. 支撑梁受压稳定性校核");
            step1.setItemName("平衡梁综合应力 σ");
            step1.setFormula("σ ≤ [σ]");
            step1.setResult(totalSigma.setScale(2, RoundingMode.HALF_UP).toPlainString() + " MPa");
            step1.setAllowableValue(allowableStressSigma.toPlainString() + " MPa");
            step1.setPassed(isStabilitySatisfied ? 1 : 0);
            step1.setRemark(isStabilitySatisfied ? "稳定满足要求" : "危险：稳定不满足要求");
            steps.add(step1);
        } catch (Exception e) {
            CalcStepVo errStep1 = new CalcStepVo();
            errStep1.setStepName("1. 支撑梁受压稳定性校核");
            errStep1.setItemName("平衡梁综合应力 σ");
            errStep1.setFormula("σ ≤ [σ]");
            errStep1.setResult("计算未通过");
            errStep1.setPassed(0);
            steps.add(errStep1);
        }

        // ==========================================
        // 预先准备吊耳的许用应力 (供后续步骤复用)
        // ==========================================
        try {
            BigDecimal yieldStrengthLug = DecimalUtils.parseBigDecimal(bo.getLugYieldStrength(), "吊耳屈服强度");
            allowableStressLug = yieldStrengthLug.divide(safetyFactorN, 2, RoundingMode.HALF_UP);
            calResVo.setAllowableStressLug(DecimalUtils.roundToString(allowableStressLug));

            limit07Lug = new BigDecimal("0.7").multiply(allowableStressLug).setScale(2, RoundingMode.HALF_UP);
            calResVo.setLimit07Lug(DecimalUtils.roundToString(limit07Lug));
        } catch (Exception e) {
            // 静默处理，若异常保持为 null
        }

        // ==========================================
        // 4. 步骤二: 吊耳板 a-a 截面拉应力
        // ==========================================
        try {
            BigDecimal twoR = new BigDecimal("2").multiply(lugPlateArcRadiusR);
            BigDecimal twoRMinusH = twoR.subtract(lugPlateHoleDiameterH);
            BigDecimal aaDenominatorBase = twoRMinusH.multiply(lugPlateThicknessS); // (2R - h)δ

            sigmaA = fMinusFsinAlpha.divide(aaDenominatorBase, 10, RoundingMode.HALF_UP);
            calResVo.setSigmaA(DecimalUtils.roundToString(sigmaA));

            boolean checkSigmaA = sigmaA.compareTo(allowableStressLug) <= 0;

            CalcStepVo step2 = new CalcStepVo();
            step2.setStepName("2. 吊耳板强度校核");
            step2.setItemName("a-a 截面拉应力 σ_a");
            step2.setFormula("σ_a ≤ [σ]");
            step2.setResult(sigmaA.setScale(2, RoundingMode.HALF_UP).toPlainString() + " MPa");
            step2.setAllowableValue(allowableStressLug.toPlainString() + " MPa");
            step2.setPassed(checkSigmaA ? 1 : 0);
            step2.setRemark(checkSigmaA ? "满足要求" : "危险：不满足要求");
            steps.add(step2);
        } catch (Exception e) {
            CalcStepVo errStep2 = new CalcStepVo();
            errStep2.setStepName("2. 吊耳板强度校核");
            errStep2.setItemName("a-a 截面拉应力 σ_a");
            errStep2.setFormula("σ_a ≤ [σ]");
            errStep2.setResult("计算未通过");
            errStep2.setPassed(0);
            steps.add(errStep2);
        }

        // ==========================================
        // 5. 步骤三: 吊耳板 a-a 截面剪应力
        // ==========================================
        try {
            BigDecimal twoR = new BigDecimal("2").multiply(lugPlateArcRadiusR);
            BigDecimal twoRMinusH = twoR.subtract(lugPlateHoleDiameterH);
            BigDecimal aaDenominatorBase = twoRMinusH.multiply(lugPlateThicknessS);

            BigDecimal tauDenominator = tanBeta.multiply(aaDenominatorBase);
            tau = fMinusFsinAlpha.divide(tauDenominator, 10, RoundingMode.HALF_UP);
            calResVo.setTau(DecimalUtils.roundToString(tau));

            boolean checkTau = tau.compareTo(limit07Lug) <= 0;

            CalcStepVo step3 = new CalcStepVo();
            step3.setStepName("2. 吊耳板强度校核");
            step3.setItemName("a-a 截面剪应力 τ");
            step3.setFormula("τ ≤ 0.7[σ]");
            step3.setResult(tau.setScale(2, RoundingMode.HALF_UP).toPlainString() + " MPa");
            step3.setAllowableValue(limit07Lug.toPlainString() + " MPa");
            step3.setPassed(checkTau ? 1 : 0);
            step3.setRemark(checkTau ? "满足要求" : "危险：不满足要求");
            steps.add(step3);
        } catch (Exception e) {
            CalcStepVo errStep3 = new CalcStepVo();
            errStep3.setStepName("2. 吊耳板强度校核");
            errStep3.setItemName("a-a 截面剪应力 τ");
            errStep3.setFormula("τ ≤ 0.7[σ]");
            errStep3.setResult("计算未通过");
            errStep3.setPassed(0);
            steps.add(errStep3);
        }

        // ==========================================
        // 6. 步骤四: 吊耳板 a-a 截面当量应力
        // ==========================================
        try {
            BigDecimal sigmaASquare = sigmaA.pow(2);
            BigDecimal threeTauSquare = new BigDecimal("3").multiply(tau.pow(2));
            double sigmaDlInner = sigmaASquare.add(threeTauSquare).doubleValue();
            BigDecimal sigmaDl = BigDecimal.valueOf(Math.sqrt(sigmaDlInner)).setScale(10, RoundingMode.HALF_UP);
            calResVo.setSigmaDl(DecimalUtils.roundToString(sigmaDl));

            boolean checkSigmaDl = sigmaDl.compareTo(allowableStressLug) <= 0;

            CalcStepVo step4 = new CalcStepVo();
            step4.setStepName("2. 吊耳板强度校核");
            step4.setItemName("a-a 截面当量应力 σ_dl");
            step4.setFormula("σ_dl ≤ [σ]");
            step4.setResult(sigmaDl.setScale(2, RoundingMode.HALF_UP).toPlainString() + " MPa");
            step4.setAllowableValue(allowableStressLug.toPlainString() + " MPa");
            step4.setPassed(checkSigmaDl ? 1 : 0);
            step4.setRemark(checkSigmaDl ? "满足要求" : "危险：不满足要求");
            steps.add(step4);
        } catch (Exception e) {
            CalcStepVo errStep4 = new CalcStepVo();
            errStep4.setStepName("2. 吊耳板强度校核");
            errStep4.setItemName("a-a 截面当量应力 σ_dl");
            errStep4.setFormula("σ_dl ≤ [σ]");
            errStep4.setResult("计算未通过");
            errStep4.setPassed(0);
            steps.add(errStep4);
        }

        // ==========================================
        // 7. 步骤五: 吊耳板 b-b 截面应力
        // ==========================================
        try {
            BigDecimal hMultiplyDelta = lugPlateHoleDiameterH.multiply(lugPlateThicknessS);
            BigDecimal bbTerm1 = fMinusFsinAlpha.divide(hMultiplyDelta, 10, RoundingMode.HALF_UP);

            BigDecimal fourRSquare = new BigDecimal("4").multiply(lugPlateArcRadiusR.pow(2));
            BigDecimal hSquare = lugPlateHoleDiameterH.pow(2);
            BigDecimal bbNumerator = fourRSquare.add(hSquare);
            BigDecimal bbDenominator = fourRSquare.subtract(hSquare);
            BigDecimal bbTerm2 = bbNumerator.divide(bbDenominator, 10, RoundingMode.HALF_UP);

            BigDecimal sigmaB = bbTerm1.multiply(bbTerm2).setScale(10, RoundingMode.HALF_UP);
            calResVo.setSigmaB(DecimalUtils.roundToString(sigmaB));

            boolean checkSigmaB = sigmaB.compareTo(allowableStressLug) <= 0;

            CalcStepVo step5 = new CalcStepVo();
            step5.setStepName("2. 吊耳板强度校核");
            step5.setItemName("b-b 截面应力 σ_b");
            step5.setFormula("σ_b ≤ [σ]");
            step5.setResult(sigmaB.setScale(2, RoundingMode.HALF_UP).toPlainString() + " MPa");
            step5.setAllowableValue(allowableStressLug.toPlainString() + " MPa");
            step5.setPassed(checkSigmaB ? 1 : 0);
            step5.setRemark(checkSigmaB ? "满足要求" : "危险：不满足要求");
            steps.add(step5);
        } catch (Exception e) {
            CalcStepVo errStep5 = new CalcStepVo();
            errStep5.setStepName("2. 吊耳板强度校核");
            errStep5.setItemName("b-b 截面应力 σ_b");
            errStep5.setFormula("σ_b ≤ [σ]");
            errStep5.setResult("计算未通过");
            errStep5.setPassed(0);
            steps.add(errStep5);
        }

        // ==========================================
        // 8. 步骤六: 吊耳板孔挤压力
        // ==========================================
        try {
            BigDecimal hMultiplyDelta = lugPlateHoleDiameterH.multiply(lugPlateThicknessS);
            BigDecimal jDenominator = hMultiplyDelta.multiply(sinBeta);
            BigDecimal sigmaJ = fMinusFsinAlpha.divide(jDenominator, 10, RoundingMode.HALF_UP);
            calResVo.setSigmaJ(DecimalUtils.roundToString(sigmaJ));

            boolean checkSigmaJ = sigmaJ.compareTo(allowableStressLug) <= 0;

            CalcStepVo step6 = new CalcStepVo();
            step6.setStepName("2. 吊耳板强度校核");
            step6.setItemName("吊耳板孔挤压力 σ_j");
            step6.setFormula("σ_j ≤ [σ]");
            step6.setResult(sigmaJ.setScale(2, RoundingMode.HALF_UP).toPlainString() + " MPa");
            step6.setAllowableValue(allowableStressLug.toPlainString() + " MPa");
            step6.setPassed(checkSigmaJ ? 1 : 0);
            step6.setRemark(checkSigmaJ ? "满足要求" : "危险：不满足要求");
            steps.add(step6);
        } catch (Exception e) {
            CalcStepVo errStep6 = new CalcStepVo();
            errStep6.setStepName("2. 吊耳板强度校核");
            errStep6.setItemName("吊耳板孔挤压力 σ_j");
            errStep6.setFormula("σ_j ≤ [σ]");
            errStep6.setResult("计算未通过");
            errStep6.setPassed(0);
            steps.add(errStep6);
        }

        // ==========================================
        // 9. 步骤七: 焊缝强度计算
        // ==========================================
        try {
            BigDecimal weldDenominator = new BigDecimal("4").multiply(lugPlateArcRadiusR).multiply(weldHeightHf).multiply(tanBeta);
            BigDecimal tauH = fMinusFsinAlpha.divide(weldDenominator, 10, RoundingMode.HALF_UP);
            calResVo.setTauH(DecimalUtils.roundToString(tauH));

            BigDecimal weldLimit = new BigDecimal("0.7").multiply(new BigDecimal("0.85"))
                .multiply(allowableStressSigma).setScale(2, RoundingMode.HALF_UP);
            calResVo.setWeldLimit(DecimalUtils.roundToString(weldLimit));

            boolean isWeldStrengthSatisfied = tauH.compareTo(weldLimit) <= 0;

            CalcStepVo step7 = new CalcStepVo();
            step7.setStepName("3. 焊缝强度计算");
            step7.setItemName("焊缝强度 τ_h");
            step7.setFormula("τ_h ≤ 0.7 × 0.85[σ]");
            step7.setResult(tauH.setScale(2, RoundingMode.HALF_UP).toPlainString() + " MPa");
            step7.setAllowableValue(weldLimit.toPlainString() + " MPa");
            step7.setPassed(isWeldStrengthSatisfied ? 1 : 0);
            step7.setRemark(isWeldStrengthSatisfied ? "满足要求" : "危险：不满足要求");
            steps.add(step7);
        } catch (Exception e) {
            CalcStepVo errStep7 = new CalcStepVo();
            errStep7.setStepName("3. 焊缝强度计算");
            errStep7.setItemName("焊缝强度 τ_h");
            errStep7.setFormula("τ_h ≤ 0.7 × 0.85[σ]");
            errStep7.setResult("计算未通过");
            errStep7.setPassed(0);
            steps.add(errStep7);
        }

        // ==========================================
        // 10. 全局通过状态判定：动态遍历 steps 结果
        // ==========================================
        boolean isGlobalSafe = true;
        for (CalcStepVo step : steps) {
            if (step.getPassed() != null && step.getPassed() == 0) {
                isGlobalSafe = false;
                break;
            }
        }

        // 最终状态落库
        Integer currentPassed = resultVo.getPassed();
        if (currentPassed == null || currentPassed == 1) {
            resultVo.setPassed(isGlobalSafe ? 1 : 0);
        }
    }
    private void performTubePlateCalculation(TubePlateHangingBeamBo bo, CalcResultVo resultVo, TubePlateCalResVo calResVo) {
        // 解析输入参数（严格模式：无默认值，格式错误即熔断）
        CompressionTypeEnum compressionType = bo.getCompressionType(); // 平衡梁受压类型
        SectionTypeEnum sectionType = bo.getSectionType(); // 截面类型

        String beamMaterial = bo.getBeamMaterial(); // 平衡梁材质
        String beamMaterialGrade = bo.getBeamMaterialGrade(); // 平衡梁材质牌号
        String lugMaterial = bo.getLugMaterial(); // 吊耳材质
        String lugMaterialGrade = bo.getLugMaterialGrade(); // 吊耳材质牌号

        BigDecimal mainRopeForceF = DecimalUtils.parseBigDecimal(bo.getMainRopeForceF(), "主钢丝绳受力 F"); // N
        BigDecimal beamOuterDiameterD = DecimalUtils.parseBigDecimal(bo.getBeamOuterDiameterD(), "梁外直径 D"); // mm
        BigDecimal beamInnerDiameterD0 = DecimalUtils.parseBigDecimal(bo.getBeamInnerDiameterD0(), "梁内直径 D0"); // mm
        BigDecimal lugPlateThicknessS = DecimalUtils.parseBigDecimal(bo.getLugPlateThicknessS(), "吊耳板厚度 S"); // mm
        BigDecimal lugPlateArcRadiusR = DecimalUtils.parseBigDecimal(bo.getLugPlateArcRadiusR(), "吊耳板圆弧半径 R"); // mm
        BigDecimal lugPlateHoleDiameterH = DecimalUtils.parseBigDecimal(bo.getLugPlateHoleDiameterH(), "吊耳板开孔直径 h"); // mm
        BigDecimal lowerLugHoleCenterDistanceL = DecimalUtils.parseBigDecimal(bo.getLowerLugHoleCenterDistanceL(), "梁下吊耳孔心距离 L"); // mm
        BigDecimal upperWeldLengthL1 = DecimalUtils.parseBigDecimal(bo.getUpperWeldLengthL1(), "梁上焊缝长度 L1"); // mm
        BigDecimal lowerWeldLengthL2 = DecimalUtils.parseBigDecimal(bo.getLowerWeldLengthL2(), "梁下焊缝长度 L2"); // mm
        BigDecimal liftingAngle = DecimalUtils.parseBigDecimal(bo.getLiftingAngle(), "吊装角度"); // °
        BigDecimal beamCompressionPartLengthL= DecimalUtils.parseBigDecimal(bo.getBeamCompressionPartLengthL(), "支撑梁受压部分的长度 l");

// ==========================================
        // 2. 常量与前置配置准备
        // ==========================================
        BigDecimal PI = BigDecimal.valueOf(Math.PI);
        BigDecimal safetyFactorN = new BigDecimal("1.5");

        List<CalcStepVo> steps = resultVo.getSteps();
        if (steps == null) {
            steps = new ArrayList<>();
            resultVo.setSteps(steps);
        }

        // ---------------------------------------------------------
        // 提前声明跨步骤依赖的公共变量 (空壳)
        // ---------------------------------------------------------
        BigDecimal horizontalForceQ = null;       // 步骤1计算，步骤3、7使用
        BigDecimal allowableStressSigma = null;   // 步骤1计算，步骤7使用
        BigDecimal allowableStressLug = null;     // 吊耳专属许用应力
        BigDecimal limit07 = null;                // 0.7倍吊耳许用应力
        BigDecimal sigmaA = null;                 // 步骤2计算，步骤4使用
        BigDecimal tau = null;                    // 步骤3计算，步骤4使用

        // ==========================================
        // 3. 步骤一: 支撑梁受压稳定性校核
        // ==========================================
        try {
            BigDecimal dSquare = beamOuterDiameterD.pow(2);
            BigDecimal d0Square = beamInnerDiameterD0.pow(2);
            BigDecimal areaA = PI.divide(new BigDecimal("4"), 10, RoundingMode.HALF_UP)
                .multiply(dSquare.subtract(d0Square)).setScale(10, RoundingMode.HALF_UP);
            calResVo.setAreaA(DecimalUtils.roundToString(areaA));

            BigDecimal dPow4 = beamOuterDiameterD.pow(4);
            BigDecimal d0Pow4 = beamInnerDiameterD0.pow(4);
            BigDecimal momentOfInertiaJ = PI.divide(new BigDecimal("64"), 10, RoundingMode.HALF_UP)
                .multiply(dPow4.subtract(d0Pow4)).setScale(10, RoundingMode.HALF_UP);
            calResVo.setMomentOfInertiaJ(DecimalUtils.roundToString(momentOfInertiaJ));

            double jDivA = momentOfInertiaJ.divide(areaA, 4, RoundingMode.HALF_UP).doubleValue();
            BigDecimal radiusOfGyrationI = BigDecimal.valueOf(Math.sqrt(jDivA)).setScale(10, RoundingMode.HALF_UP);
            calResVo.setRadiusOfGyrationI(DecimalUtils.roundToString(radiusOfGyrationI));

            BigDecimal mu = new BigDecimal("1");
            BigDecimal slendernessRatioLambda = mu.multiply(beamCompressionPartLengthL)
                .divide(radiusOfGyrationI, 10, RoundingMode.HALF_UP);
            calResVo.setSlendernessRatioLambda(DecimalUtils.roundToString(slendernessRatioLambda));

            BigDecimal yieldStrengthSigmaS = DecimalUtils.parseBigDecimal(bo.getBeamYieldStrength(), "平衡梁屈服强度");
            calResVo.setYieldStrengthSigmaS(DecimalUtils.roundToString(yieldStrengthSigmaS));

            double sigmaSDivE = yieldStrengthSigmaS.divide(elasticModulusE, 10, RoundingMode.HALF_UP).doubleValue();
            BigDecimal sqrtTerm = BigDecimal.valueOf(Math.sqrt(sigmaSDivE));
            BigDecimal lambdaDivPi = slendernessRatioLambda.divide(PI, 10, RoundingMode.HALF_UP);
            BigDecimal coefficientLambdaN = lambdaDivPi.multiply(sqrtTerm).setScale(10, RoundingMode.HALF_UP);
            calResVo.setCoefficientLambdaN(DecimalUtils.roundToString(coefficientLambdaN));

            BigDecimal threshold = new BigDecimal("0.215");
            BigDecimal reductionFactorPhi;
            BigDecimal alpha1 = new BigDecimal("0.41");  // TODO: 根据截面类型查表
            BigDecimal alpha2 = new BigDecimal("0.986"); // TODO: 根据截面类型查表
            BigDecimal alpha3 = new BigDecimal("0.152"); // TODO: 根据截面类型查表
            calResVo.setAlpha1(DecimalUtils.roundToString(alpha1));
            calResVo.setAlpha2(DecimalUtils.roundToString(alpha2));
            calResVo.setAlpha3(DecimalUtils.roundToString(alpha3));

            BigDecimal lambdaNSquare = coefficientLambdaN.pow(2);
            if (coefficientLambdaN.compareTo(threshold) <= 0) {
                BigDecimal subtractTerm = alpha1.multiply(lambdaNSquare);
                reductionFactorPhi = BigDecimal.ONE.subtract(subtractTerm).setScale(10, RoundingMode.HALF_UP);
            } else {
                BigDecimal innerSum = alpha2.add(alpha3.multiply(coefficientLambdaN)).add(lambdaNSquare);
                BigDecimal innerSumSquare = innerSum.pow(2);
                BigDecimal fourLambdaNSquare = new BigDecimal("4").multiply(lambdaNSquare);
                double sqrtValue = Math.sqrt(innerSumSquare.subtract(fourLambdaNSquare).doubleValue());
                BigDecimal phiSqrtTerm = BigDecimal.valueOf(sqrtValue);
                BigDecimal numerator = innerSum.subtract(phiSqrtTerm);
                BigDecimal denominator = new BigDecimal("2").multiply(lambdaNSquare);
                reductionFactorPhi = numerator.divide(denominator, 10, RoundingMode.HALF_UP);
            }
            calResVo.setReductionFactorPhi(DecimalUtils.roundToString(reductionFactorPhi));

            double angleInRadians = Math.toRadians(liftingAngle.doubleValue());
            double tanAlpha = Math.tan(angleInRadians);
            horizontalForceQ = mainRopeForceF.divide(BigDecimal.valueOf(tanAlpha), 10, RoundingMode.HALF_UP);
            calResVo.setHorizontalForceQ(DecimalUtils.roundToString(horizontalForceQ));

            BigDecimal horizontalCompressiveStressSigma;
            if (CompressionTypeEnum.AXIAL.equals(compressionType)) {
                BigDecimal phiMultiplyA = reductionFactorPhi.multiply(areaA);
                horizontalCompressiveStressSigma = horizontalForceQ.divide(phiMultiplyA, 10, RoundingMode.HALF_UP);
            } else if (CompressionTypeEnum.ECCENTRIC.equals(compressionType)) {
                BigDecimal halfD = beamOuterDiameterD.divide(new BigDecimal("2"), 10, RoundingMode.HALF_UP);
                BigDecimal sectionModulusW = momentOfInertiaJ.divide(halfD, 10, RoundingMode.HALF_UP);
                calResVo.setSectionModulusW(DecimalUtils.roundToString(sectionModulusW));

                BigDecimal eccentricityE = new BigDecimal("0"); // TODO: 确认偏心距来源
                BigDecimal bendingMomentM = horizontalForceQ.multiply(eccentricityE).setScale(10, RoundingMode.HALF_UP);
                calResVo.setBendingMomentM(DecimalUtils.roundToString(bendingMomentM));

                BigDecimal phiMultiplyA = reductionFactorPhi.multiply(areaA);
                BigDecimal axialTerm = horizontalForceQ.divide(phiMultiplyA, 10, RoundingMode.HALF_UP);
                BigDecimal bendingTerm = bendingMomentM.divide(sectionModulusW, 10, RoundingMode.HALF_UP);
                horizontalCompressiveStressSigma = axialTerm.add(bendingTerm).setScale(10, RoundingMode.HALF_UP);
            } else {
                throw new IllegalArgumentException("未知的受压类型");
            }
            calResVo.setHorizontalCompressiveStressSigma(DecimalUtils.roundToString(horizontalCompressiveStressSigma));

            allowableStressSigma = yieldStrengthSigmaS.divide(safetyFactorN, 10, RoundingMode.HALF_UP);
            calResVo.setAllowableStressSigma(DecimalUtils.roundToString(allowableStressSigma));

            boolean isStabilitySatisfied = horizontalCompressiveStressSigma.compareTo(allowableStressSigma) <= 0;

            CalcStepVo step1 = new CalcStepVo();
            step1.setStepName("1. 支撑梁受压稳定性校核");
            step1.setItemName("支撑梁水平压应力 σ");
            step1.setFormula("σ ≤ [σ]");
            step1.setResult(horizontalCompressiveStressSigma.setScale(2, RoundingMode.HALF_UP).toPlainString() + " MPa");
            step1.setAllowableValue(allowableStressSigma.setScale(2, RoundingMode.HALF_UP).toPlainString() + " MPa");
            step1.setPassed(isStabilitySatisfied ? 1 : 0);
            step1.setRemark(isStabilitySatisfied ? "满足要求" : "危险：不满足要求");
            steps.add(step1);
        } catch (Exception e) {
            CalcStepVo errStep1 = new CalcStepVo();
            errStep1.setStepName("1. 支撑梁受压稳定性校核");
            errStep1.setItemName("支撑梁水平压应力 σ");
            errStep1.setFormula("σ ≤ [σ]");
            errStep1.setResult("计算未通过");
            errStep1.setPassed(0);
            steps.add(errStep1);
        }

        // ==========================================
        // 预先准备吊耳的许用应力 (供后续吊耳板相关的步骤复用)
        // ==========================================
        try {
            BigDecimal yieldStrengthLug = DecimalUtils.parseBigDecimal(bo.getLugYieldStrength(), "吊耳屈服强度");
            allowableStressLug = yieldStrengthLug.divide(safetyFactorN, 10, RoundingMode.HALF_UP);
            calResVo.setAllowableStressLug(DecimalUtils.roundToString(allowableStressLug));

            limit07 = new BigDecimal("0.7").multiply(allowableStressLug).setScale(10, RoundingMode.HALF_UP);
            calResVo.setLimit07(DecimalUtils.roundToString(limit07));
        } catch (Exception e) {
            // 静默处理，若异常保持为 null，后续依赖步骤自然会抛错熔断
        }

        // ==========================================
        // 4. 步骤二: 吊耳板 a-a 截面拉应力
        // ==========================================
        try {
            BigDecimal twoR = new BigDecimal("2").multiply(lugPlateArcRadiusR);
            BigDecimal twoRMinusH = twoR.subtract(lugPlateHoleDiameterH);
            BigDecimal aaDenominator = twoRMinusH.multiply(lugPlateThicknessS);

            sigmaA = mainRopeForceF.divide(aaDenominator, 10, RoundingMode.HALF_UP);
            calResVo.setSigmaA(DecimalUtils.roundToString(sigmaA));

            boolean checkSigmaA = sigmaA.compareTo(allowableStressLug) <= 0;

            CalcStepVo step2 = new CalcStepVo();
            step2.setStepName("2. 吊耳板强度校核");
            step2.setItemName("a-a 截面拉应力 σ_a");
            step2.setFormula("σ_a ≤ [σ]");
            step2.setResult(sigmaA.setScale(2, RoundingMode.HALF_UP).toPlainString() + " MPa");
            step2.setAllowableValue(allowableStressLug.setScale(2, RoundingMode.HALF_UP).toPlainString() + " MPa");
            step2.setPassed(checkSigmaA ? 1 : 0);
            step2.setRemark(checkSigmaA ? "满足要求" : "危险：不满足要求");
            steps.add(step2);
        } catch (Exception e) {
            CalcStepVo errStep2 = new CalcStepVo();
            errStep2.setStepName("2. 吊耳板强度校核");
            errStep2.setItemName("a-a 截面拉应力 σ_a");
            errStep2.setFormula("σ_a ≤ [σ]");
            errStep2.setResult("计算未通过");
            errStep2.setPassed(0);
            steps.add(errStep2);
        }

        // ==========================================
        // 5. 步骤三: 吊耳板 a-a 截面剪应力
        // ==========================================
        try {
            BigDecimal twoR = new BigDecimal("2").multiply(lugPlateArcRadiusR);
            BigDecimal twoRMinusH = twoR.subtract(lugPlateHoleDiameterH);
            BigDecimal aaDenominator = twoRMinusH.multiply(lugPlateThicknessS);

            // 这里如果 horizontalForceQ 是 null，自然抛错
            tau = horizontalForceQ.divide(aaDenominator, 10, RoundingMode.HALF_UP);
            calResVo.setTau(DecimalUtils.roundToString(tau));

            boolean checkTau = tau.compareTo(limit07) <= 0;

            CalcStepVo step3 = new CalcStepVo();
            step3.setStepName("2. 吊耳板强度校核");
            step3.setItemName("a-a 截面剪应力 τ");
            step3.setFormula("τ ≤ 0.7[σ]");
            step3.setResult(tau.setScale(2, RoundingMode.HALF_UP).toPlainString() + " MPa");
            step3.setAllowableValue(limit07.setScale(2, RoundingMode.HALF_UP).toPlainString() + " MPa");
            step3.setPassed(checkTau ? 1 : 0);
            step3.setRemark(checkTau ? "满足要求" : "危险：不满足要求");
            steps.add(step3);
        } catch (Exception e) {
            CalcStepVo errStep3 = new CalcStepVo();
            errStep3.setStepName("2. 吊耳板强度校核");
            errStep3.setItemName("a-a 截面剪应力 τ");
            errStep3.setFormula("τ ≤ 0.7[σ]");
            errStep3.setResult("计算未通过");
            errStep3.setPassed(0);
            steps.add(errStep3);
        }

        // ==========================================
        // 6. 步骤四: 吊耳板 a-a 截面当量应力
        // ==========================================
        try {
            // 依赖 sigmaA 和 tau，若其中有 null 则熔断
            BigDecimal sigmaASquare = sigmaA.pow(2);
            BigDecimal threeTauSquare = new BigDecimal("3").multiply(tau.pow(2));
            double sigmaDlInner = sigmaASquare.add(threeTauSquare).doubleValue();
            BigDecimal sigmaDl = BigDecimal.valueOf(Math.sqrt(sigmaDlInner)).setScale(2, RoundingMode.HALF_UP);
            calResVo.setSigmaDl(DecimalUtils.roundToString(sigmaDl));

            boolean checkSigmaDl = sigmaDl.compareTo(allowableStressLug) <= 0;

            CalcStepVo step4 = new CalcStepVo();
            step4.setStepName("2. 吊耳板强度校核");
            step4.setItemName("a-a 截面当量应力 σ_dl");
            step4.setFormula("σ_dl ≤ [σ]");
            step4.setResult(sigmaDl.setScale(2, RoundingMode.HALF_UP).toPlainString() + " MPa");
            step4.setAllowableValue(allowableStressLug.setScale(2, RoundingMode.HALF_UP).toPlainString() + " MPa");
            step4.setPassed(checkSigmaDl ? 1 : 0);
            step4.setRemark(checkSigmaDl ? "满足要求" : "危险：不满足要求");
            steps.add(step4);
        } catch (Exception e) {
            CalcStepVo errStep4 = new CalcStepVo();
            errStep4.setStepName("2. 吊耳板强度校核");
            errStep4.setItemName("a-a 截面当量应力 σ_dl");
            errStep4.setFormula("σ_dl ≤ [σ]");
            errStep4.setResult("计算未通过");
            errStep4.setPassed(0);
            steps.add(errStep4);
        }

        // ==========================================
        // 7. 步骤五: 吊耳板 b-b 截面应力
        // ==========================================
        try {
            BigDecimal hMultiplyDelta = lugPlateHoleDiameterH.multiply(lugPlateThicknessS);
            BigDecimal fourRSquare = new BigDecimal("4").multiply(lugPlateArcRadiusR.pow(2));
            BigDecimal hSquare = lugPlateHoleDiameterH.pow(2);

            BigDecimal bbNumerator = fourRSquare.add(hSquare);
            BigDecimal bbDenominator = fourRSquare.subtract(hSquare);

            BigDecimal bbTerm1 = mainRopeForceF.divide(hMultiplyDelta, 10, RoundingMode.HALF_UP);
            BigDecimal bbTerm2 = bbNumerator.divide(bbDenominator, 10, RoundingMode.HALF_UP);
            BigDecimal sigmaB = bbTerm1.multiply(bbTerm2).setScale(10, RoundingMode.HALF_UP);
            calResVo.setSigmaB(DecimalUtils.roundToString(sigmaB));

            boolean checkSigmaB = sigmaB.compareTo(allowableStressLug) <= 0;

            CalcStepVo step5 = new CalcStepVo();
            step5.setStepName("2. 吊耳板强度校核");
            step5.setItemName("b-b 截面应力 σ_b");
            step5.setFormula("σ_b ≤ [σ]");
            step5.setResult(sigmaB.setScale(2, RoundingMode.HALF_UP).toPlainString() + " MPa");
            step5.setAllowableValue(allowableStressLug.setScale(2, RoundingMode.HALF_UP).toPlainString() + " MPa");
            step5.setPassed(checkSigmaB ? 1 : 0);
            step5.setRemark(checkSigmaB ? "满足要求" : "危险：不满足要求");
            steps.add(step5);
        } catch (Exception e) {
            CalcStepVo errStep5 = new CalcStepVo();
            errStep5.setStepName("2. 吊耳板强度校核");
            errStep5.setItemName("b-b 截面应力 σ_b");
            errStep5.setFormula("σ_b ≤ [σ]");
            errStep5.setResult("计算未通过");
            errStep5.setPassed(0);
            steps.add(errStep5);
        }

        // ==========================================
        // 8. 步骤六: 吊耳板孔挤压力
        // ==========================================
        try {
            double angleInRadians = Math.toRadians(liftingAngle.doubleValue());
            double sinAlpha = Math.sin(angleInRadians);
            BigDecimal hMultiplyDelta = lugPlateHoleDiameterH.multiply(lugPlateThicknessS);

            BigDecimal jDenominator = hMultiplyDelta.multiply(BigDecimal.valueOf(sinAlpha));
            BigDecimal sigmaJ = mainRopeForceF.divide(jDenominator, 10, RoundingMode.HALF_UP);
            calResVo.setSigmaJ(DecimalUtils.roundToString(sigmaJ));

            boolean checkSigmaJ = sigmaJ.compareTo(allowableStressLug) <= 0;

            CalcStepVo step6 = new CalcStepVo();
            step6.setStepName("2. 吊耳板强度校核");
            step6.setItemName("吊耳板孔挤压力 σ_j");
            step6.setFormula("σ_j ≤ [σ]");
            step6.setResult(sigmaJ.setScale(2, RoundingMode.HALF_UP).toPlainString() + " MPa");
            step6.setAllowableValue(allowableStressLug.setScale(2, RoundingMode.HALF_UP).toPlainString() + " MPa");
            step6.setPassed(checkSigmaJ ? 1 : 0);
            step6.setRemark(checkSigmaJ ? "满足要求" : "危险：不满足要求");
            steps.add(step6);
        } catch (Exception e) {
            CalcStepVo errStep6 = new CalcStepVo();
            errStep6.setStepName("2. 吊耳板强度校核");
            errStep6.setItemName("吊耳板孔挤压力 σ_j");
            errStep6.setFormula("σ_j ≤ [σ]");
            errStep6.setResult("计算未通过");
            errStep6.setPassed(0);
            steps.add(errStep6);
        }

        // ==========================================
        // 9. 步骤七: 焊缝强度计算
        // ==========================================
        try {
            BigDecimal lengthSum = upperWeldLengthL1.add(lowerWeldLengthL2);
            BigDecimal diameterDiff = beamOuterDiameterD.subtract(beamInnerDiameterD0);
            BigDecimal weldDenominator = lengthSum.multiply(diameterDiff);

            // 若 horizontalForceQ 为 null，自然熔断
            BigDecimal tauH = horizontalForceQ.divide(weldDenominator, 10, RoundingMode.HALF_UP);
            calResVo.setTauH(DecimalUtils.roundToString(tauH));

            // 若 allowableStressSigma 为 null，自然熔断
            BigDecimal weldLimit = new BigDecimal("0.7").multiply(new BigDecimal("0.85"))
                .multiply(allowableStressSigma).setScale(2, RoundingMode.HALF_UP);
            calResVo.setWeldLimit(DecimalUtils.roundToString(weldLimit));

            boolean isWeldStrengthSatisfied = tauH.compareTo(weldLimit) <= 0;

            CalcStepVo step7 = new CalcStepVo();
            step7.setStepName("3. 焊缝强度计算");
            step7.setItemName("焊缝强度 τ_h");
            step7.setFormula("τ_h ≤ 0.7 × 0.85[σ]");
            step7.setResult(tauH.setScale(2, RoundingMode.HALF_UP).toPlainString() + " MPa");
            step7.setAllowableValue(weldLimit.toPlainString() + " MPa");
            step7.setPassed(isWeldStrengthSatisfied ? 1 : 0);
            step7.setRemark(isWeldStrengthSatisfied ? "满足要求" : "危险：不满足要求");
            steps.add(step7);
        } catch (Exception e) {
            CalcStepVo errStep7 = new CalcStepVo();
            errStep7.setStepName("3. 焊缝强度计算");
            errStep7.setItemName("焊缝强度 τ_h");
            errStep7.setFormula("τ_h ≤ 0.7 × 0.85[σ]");
            errStep7.setResult("计算未通过");
            errStep7.setPassed(0);
            steps.add(errStep7);
        }

        // ==========================================
        // 10. 全局通过状态判定：动态遍历 steps 结果
        // ==========================================
        boolean isGlobalSafe = true;
        for (CalcStepVo step : steps) {
            if (step.getPassed() != null && step.getPassed() == 0) {
                isGlobalSafe = false;
                break;
            }
        }

        // 最终状态落库
        Integer currentPassed = resultVo.getPassed();
        if (currentPassed == null || currentPassed == 1) {
            resultVo.setPassed(isGlobalSafe ? 1 : 0);
        }
    }

    /** 下载简易平衡梁计算书 */
    @Override
    public byte[] downloadSimpleBeam(HangingCalBo bo) throws Exception {
        List<ResPipeVo> voList = calculate(bo);
        Map<String, Object> dataModel = new HashMap<>();
        dataModel.putAll(DecimalUtils.beanToMapByFields(bo));
        dataModel.put("pipes", voList);
        // 注意：简易平衡梁可能没有独立模板，这里仅作为示例
        // 实际需要根据模板路径调整
        return renderTemplate("template/balancebeam/简易平衡梁校核计算.docx", dataModel);
    }

    /** 下载管板式平衡梁计算书 */
    @Override
    public byte[] downloadTubePlateBeam(TubePlateHangingBeamBo bo) throws Exception {
        TubePlateCalResVo vo = calculateTubePlateForExport(bo);
        Map<String, Object> dataModel = new HashMap<>();
        dataModel.putAll(DecimalUtils.beanToMapByFields(bo));
        dataModel.putAll(DecimalUtils.beanToMapByFields(vo));
        // 注入枚举描述和区块控制标识
        if (bo.getCompressionType() != null) {
            dataModel.put("compressionTypeDesc", bo.getCompressionType().getDescription());
            dataModel.put("isAxial", CompressionTypeEnum.AXIAL.equals(bo.getCompressionType()));
            dataModel.put("isEccentric", CompressionTypeEnum.ECCENTRIC.equals(bo.getCompressionType()));
        }
        if (bo.getSectionType() != null) {
            dataModel.put("sectionTypeDesc", bo.getSectionType().getDescription());
        }
        return renderTemplate("template/balancebeam/管板式平衡梁校核计算.docx", dataModel);
    }

    /** 下载支撑式平衡梁计算书 */
    @Override
    public byte[] downloadSupportBeam(SupportHangingBeamBo bo) throws Exception {
        SupportCalResVo vo = calculateSupportForExport(bo);
        Map<String, Object> dataModel = new HashMap<>();
        dataModel.putAll(DecimalUtils.beanToMapByFields(bo));
        dataModel.putAll(DecimalUtils.beanToMapByFields(vo));
        return renderTemplate("template/balancebeam/支撑式平衡梁校核计算.docx", dataModel);
    }

    /** 下载夹板式平衡梁计算书 */
    @Override
    public byte[] downloadSplintBeam(SplintHangingBeamBo bo) throws Exception {
        SplintCalResVo vo = calculateSplintForExport(bo);
        Map<String, Object> dataModel = new HashMap<>();
        dataModel.putAll(DecimalUtils.beanToMapByFields(bo));
        dataModel.putAll(DecimalUtils.beanToMapByFields(vo));
        return renderTemplate("template/balancebeam/夹板式平衡梁校核计算.docx", dataModel);
    }

    /** 下载桁架式平衡梁计算书 */
    @Override
    public byte[] downloadTrussBeam(TrussHangingBeamBo bo) throws Exception {
        TrussCalResVo vo = calculateTrussForExport(bo);
        Map<String, Object> dataModel = new HashMap<>();
        dataModel.putAll(DecimalUtils.beanToMapByFields(bo));
        dataModel.putAll(DecimalUtils.beanToMapByFields(vo));
        return renderTemplate("template/balancebeam/桁架式平衡梁校核计算.docx", dataModel);
    }

    /** 通用模板渲染方法 */
    private byte[] renderTemplate(String templatePath, Map<String, Object> dataModel) throws Exception {
        com.deepoove.poi.XWPFTemplate template = null;
        java.io.InputStream inputStream = null;
        java.io.ByteArrayOutputStream outputStream = null;

        try {
            org.springframework.core.io.ClassPathResource resource =
                new org.springframework.core.io.ClassPathResource(templatePath);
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
