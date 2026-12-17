package org.lifting.admin.algorithm.calculation.service.impl;

import com.deepoove.poi.XWPFTemplate;
import com.deepoove.poi.config.Configure;
import lombok.extern.slf4j.Slf4j;
import org.lifting.admin.algorithm.calculation.service.IBriefBalanceService;
import org.lifting.admin.domain.bo.BriefBalanceBo;
import org.lifting.admin.domain.vo.BriefBalanceCalResVo;
import org.lifting.admin.domain.vo.BriefBalanceCalcResultVo;
import org.lifting.admin.domain.vo.BriefBalanceVo;
import org.lifting.admin.domain.vo.CalcStepVo;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.*;
import java.util.stream.Collectors;

/**
 * 简易平衡梁计算服务实现。
 */
@Slf4j
@Service
public class BriefBalanceServiceImpl implements IBriefBalanceService {

    private static final double PI = Math.PI;
    private static final double GRAVITY = 9800D;
    private static final double ELASTIC_MODULUS = 206000D;
    private static final double DEFAULT_YIELD_STRENGTH = 355D;
    private static final double DEFAULT_STABILITY_FACTOR = 0.70D;
    private static final double REQUIRED_STABILITY_SAFETY_FACTOR = 5.0D;

    private static final Configure DOUBLE_BRACE_CONFIG = Configure.builder()
        .buildGramer("{{", "}}")
        .build();

    private static final String TEMPLATE_DIR = "template/lifting/";

    private static final List<PipeSpec> PIPE_SPECS = Collections.unmodifiableList(Arrays.asList(
        new PipeSpec(114D, 9D),
        new PipeSpec(114D, 9.5D),
        new PipeSpec(114D, 10D),
        new PipeSpec(121D, 7.5D),
        new PipeSpec(121D, 8D),
        new PipeSpec(121D, 9D),
        new PipeSpec(133D, 8D),
        new PipeSpec(133D, 9D),
        new PipeSpec(133D, 10D),
        new PipeSpec(140D, 8D),
        new PipeSpec(140D, 9D),
        new PipeSpec(140D, 10D),
        new PipeSpec(159D, 8D),
        new PipeSpec(159D, 10D),
        new PipeSpec(159D, 12D),
        new PipeSpec(168D, 10D),
        new PipeSpec(168D, 12D),
        new PipeSpec(219D, 10D),
        new PipeSpec(219D, 12D),
        new PipeSpec(219D, 16D)
    ));

    /**
     * 计算钢管候选结果。
     * calculate 接口仍然由后端计算推荐列表。
     */
    @Override
    public List<String> listPipeDiameters() {
        return PIPE_SPECS.stream()
            .map(spec -> displayNumber(spec.diameter))
            .distinct()
            .collect(Collectors.toList());
    }

    @Override
    public List<String> listPipeThicknesses(String diameter) {
        if (diameter == null || diameter.trim().isEmpty()) {
            return List.of();
        }
        double target = Double.parseDouble(diameter.trim());
        return PIPE_SPECS.stream()
            .filter(spec -> Math.abs(spec.diameter - target) < 1e-9)
            .map(spec -> displayNumber(spec.thickness))
            .distinct()
            .collect(Collectors.toList());
    }

    @Override
    public List<BriefBalanceVo> calculate(BriefBalanceBo bo) {
        Parameters parameters = parseParameters(bo, false);
        List<BriefBalanceVo> allResults = new ArrayList<>();

        for (PipeSpec pipeSpec : PIPE_SPECS) {
            allResults.add(toVo(calculatePipe(parameters, pipeSpec), parameters.materialGrade, false));
        }

        List<BriefBalanceVo> passedResults = allResults.stream()
            .filter(BriefBalanceVo::getPassed)
            .toList();

        List<BriefBalanceVo> displayResults = passedResults.isEmpty()
            ? allResults.stream().limit(4).toList()
            : passedResults.stream().limit(4).toList();

        if (!displayResults.isEmpty()) {
            displayResults.get(0).setSelected(true);
        }

        return displayResults;
    }

    /**
     * 按已选钢管校核，返回公式步骤与下载明细。
     */
    @Override
    public BriefBalanceCalcResultVo calculateSteps(BriefBalanceBo bo) {
        Parameters parameters = parseParameters(bo, true);
        PipeCalculation calculation = calculatePipe(parameters, parameters.selectedPipe);
        BriefBalanceCalResVo detail = calculation.calculationResult;

        boolean stabilityOk = calculation.stabilitySafetyFactor >= REQUIRED_STABILITY_SAFETY_FACTOR;
        boolean strengthOk = calculation.strengthStress <= calculation.allowableStress;
        boolean passed = stabilityOk && strengthOk;

        List<CalcStepVo> steps = new ArrayList<>();

        CalcStepVo stepAxial = new CalcStepVo();
        stepAxial.setStepName("步骤 (1)");
        stepAxial.setItemName("管轴向力");
        stepAxial.setFormula("N = G × 9800 × k / (2 × tanα)");
        stepAxial.setResult(detail.getAxial() + " N");
        stepAxial.setPassed(2);
        steps.add(stepAxial);

        CalcStepVo stepSection = new CalcStepVo();
        stepSection.setStepName("步骤 (2)");
        stepSection.setItemName("截面几何参数");
        stepSection.setFormula("d = D - 2T；A、I、W、i");
        stepSection.setResult("A=" + detail.getArea() + " mm²，i=" + detail.getRadius() + " mm");
        stepSection.setPassed(2);
        stepSection.setRemark("D=" + detail.getD() + " mm，T=" + detail.getT() + " mm");
        steps.add(stepSection);

        CalcStepVo stepLamda = new CalcStepVo();
        stepLamda.setStepName("步骤 (3)");
        stepLamda.setItemName("长细比");
        stepLamda.setFormula("λ = L / i");
        stepLamda.setResult(detail.getLamda());
        stepLamda.setPassed(2);
        steps.add(stepLamda);

        CalcStepVo stepUltimate = new CalcStepVo();
        stepUltimate.setStepName("步骤 (4)");
        stepUltimate.setItemName("极限承载力与稳定安全系数");
        stepUltimate.setFormula("n_st = N_cr / N ≥ 5");
        stepUltimate.setResult(detail.getPullRodBSF());
        stepUltimate.setAllowableValue("≥ 5");
        stepUltimate.setPassed(stabilityOk ? 1 : 0);
        stepUltimate.setRemark("N_cr = " + detail.getUltimate() + " N");
        steps.add(stepUltimate);

        CalcStepVo stepStrength = new CalcStepVo();
        stepStrength.setStepName("步骤 (5)");
        stepStrength.setItemName("稳定强度校核");
        stepStrength.setFormula("σ = N/(φA) + M/W ≤ [σ]");
        stepStrength.setResult(detail.getStaStrength() + " MPa");
        stepStrength.setAllowableValue("≤ " + detail.getSigma() + " MPa");
        stepStrength.setPassed(strengthOk ? 1 : 0);
        steps.add(stepStrength);

        BriefBalanceCalcResultVo resultVo = new BriefBalanceCalcResultVo();
        resultVo.setPassed(passed ? 1 : 0);
        resultVo.setSteps(steps);
        resultVo.setDetail(detail);
        return resultVo;
    }

    /**
     * 下载计算书。
     * download 接口直接使用前端传来的完整参数，不再重新计算。
     */
    @Override
    public byte[] download(BriefBalanceBo bo) throws Exception {
        if (bo == null) {
            throw new IllegalArgumentException("简易平衡梁下载参数不能为空");
        }

        double lamda = positive(bo.getLamda(), "长细比 lamda");
        String templatePath = resolveTemplatePath(lamda);

        ClassPathResource resource = new ClassPathResource(templatePath);
        if (!resource.exists()) {
            throw new IllegalStateException("未找到简易平衡梁计算书模板：" + templatePath);
        }

        Map<String, Object> dataModel = buildDataModelFromBo(bo);

        log.info("导出简易平衡梁计算书，lamda={}，模板={}", bo.getLamda(), templatePath);

        try (InputStream inputStream = resource.getInputStream();
             ByteArrayOutputStream outputStream = new ByteArrayOutputStream();
             XWPFTemplate template = XWPFTemplate.compile(inputStream, DOUBLE_BRACE_CONFIG)
                 .render(dataModel)) {
            template.write(outputStream);
            return outputStream.toByteArray();
        }
    }

    /**
     * 下载时直接把前端传来的 BO 字段放进模板。
     */
    private Map<String, Object> buildDataModelFromBo(BriefBalanceBo bo) {
        Map<String, Object> data = new LinkedHashMap<>();

        data.put("G", bo.getRatedLoad());
        data.put("L", bo.getBeamLength());
        data.put("D", bo.getPipeDiameter());
        data.put("T", bo.getPipeThickness());
        data.put("ang", bo.getRopeAngle());
        data.put("H", bo.getLugHoleDistance());
        data.put("k", bo.getLoadTestFactor());
        data.put("n", bo.getStrengthSafetyFactor());

        data.put("data7", bo.getMaterialGrade());
        data.put("data8", bo.getYieldStrength());
        data.put("sigma", bo.getSigma());

        data.put("inside", bo.getInside());
        data.put("Area", bo.getArea());
        data.put("inertia", bo.getInertia());
        data.put("Modulus", bo.getModulus());
        data.put("radius", bo.getRadius());
        data.put("lamda", bo.getLamda());
        data.put("Phi", bo.getPhi());
        data.put("lamdah", bo.getLamdah());

        data.put("ultimate", bo.getUltimate());
        data.put("axial", bo.getAxial());
        data.put("bending", bo.getBending());
        data.put("pullRodBSF", bo.getPullRodBSF());
        data.put("staStrength", bo.getStaStrength());

        return data;
    }

    private PipeCalculation calculatePipe(Parameters p, PipeSpec pipe) {
        if (pipe.diameter <= 2D * pipe.thickness) {
            throw new IllegalArgumentException("钢管外径必须大于 2 倍壁厚");
        }

        double inside = pipe.diameter - 2D * pipe.thickness;
        double area = PI / 4D * (pipe.diameter * pipe.diameter - inside * inside);
        double inertia = PI / 64D * (Math.pow(pipe.diameter, 4D) - Math.pow(inside, 4D));
        double modulus = inertia / (pipe.diameter / 2D);
        double radius = Math.sqrt(inertia / area);
        double lamda = p.beamLength / radius;
        double lamdah = lamda * Math.sqrt(p.yieldStrength / 235D);

        double axial = p.ratedLoad * GRAVITY * p.loadTestFactor
            / (2D * Math.tan(Math.toRadians(p.ropeAngle)));

        double bending = axial * p.lugHoleDistance;
        double ultimate = calculateUltimate(lamda, area, inertia, p.yieldStrength, p.beamLength);
        double pullRodBsf = ultimate / axial;
        double sigma = p.yieldStrength / p.strengthSafetyFactor;
        double staStrength = axial / (p.stabilityFactor * area) + bending / modulus;

        BriefBalanceCalResVo result = new BriefBalanceCalResVo();
        result.setG(format(p.ratedLoad));
        result.setL(format(p.beamLength));
        result.setD(format(pipe.diameter));
        result.setT(format(pipe.thickness));
        result.setAng(format(p.ropeAngle));
        result.setH(format(p.lugHoleDistance));
        result.setK(format(p.loadTestFactor));
        result.setN(format(p.strengthSafetyFactor));
        result.setData7(p.materialGrade);
        result.setData8(format(p.yieldStrength));
        result.setInside(format(inside));
        result.setArea(format(area));
        result.setInertia(format(inertia));
        result.setModulus(format(modulus));
        result.setRadius(format(radius));
        result.setLamda(format(lamda));
        result.setLamdah(String.format(Locale.ROOT, "%.0f", lamdah));
        result.setUltimate(format(ultimate));
        result.setAxial(format(axial));
        result.setBending(format(bending));
        result.setPullRodBSF(format(pullRodBsf));
        result.setPhi(format(p.stabilityFactor));
        result.setStaStrength(format(staStrength));
        result.setSigma(format(sigma));

        return new PipeCalculation(pipe, lamda, pullRodBsf, staStrength, sigma, result);
    }

    private double calculateUltimate(double lamda, double area, double inertia,
                                     double yieldStrength, double beamLength) {
        if (lamda <= 100D) {
            return yieldStrength * area;
        }

        return PI * PI * ELASTIC_MODULUS * inertia / (beamLength * beamLength);
    }

    private Parameters parseParameters(BriefBalanceBo bo, boolean requirePipe) {
        if (bo == null) {
            throw new IllegalArgumentException("简易平衡梁计算参数不能为空");
        }

        double ratedLoad = positive(bo.getRatedLoad(), "额定载荷 G");
        double beamLength = positive(bo.getBeamLength(), "平衡梁长度 L");
        double ropeAngle = positive(bo.getRopeAngle(), "钢丝绳夹角 ang");
        double strengthSafetyFactor = positive(bo.getStrengthSafetyFactor(), "强度安全系数 n");
        double loadTestFactor = positive(bo.getLoadTestFactor(), "载荷试验系数 k");
        double lugHoleDistance = nonNegative(bo.getLugHoleDistance(), "吊耳孔到平衡梁轴心距离 H");

        if (ropeAngle <= 0D || ropeAngle >= 90D) {
            throw new IllegalArgumentException("钢丝绳与水平面夹角 ang 必须在 0° 到 90° 之间");
        }

        String materialGrade = bo.getMaterialGrade();
        if (materialGrade == null || materialGrade.trim().isEmpty()) {
            materialGrade = "Q355D";
        }

        double yieldStrength = bo.getYieldStrength() == null || bo.getYieldStrength().trim().isEmpty()
            ? DEFAULT_YIELD_STRENGTH
            : positive(bo.getYieldStrength(), "材料屈服强度 data8");

        double stabilityFactor = bo.getPhi() == null || bo.getPhi().trim().isEmpty()
            ? DEFAULT_STABILITY_FACTOR
            : positive(bo.getPhi(), "稳定系数 Phi");

        PipeSpec selectedPipe = null;
        if (requirePipe) {
            selectedPipe = new PipeSpec(
                positive(bo.getPipeDiameter(), "钢管外径 D"),
                positive(bo.getPipeThickness(), "钢管壁厚 T")
            );
        }

        return new Parameters(
            ratedLoad,
            beamLength,
            ropeAngle,
            strengthSafetyFactor,
            loadTestFactor,
            lugHoleDistance,
            materialGrade,
            yieldStrength,
            stabilityFactor,
            selectedPipe
        );
    }

    private BriefBalanceVo toVo(PipeCalculation calculation, String materialGrade, boolean selected) {
        BriefBalanceVo vo = new BriefBalanceVo();

        BriefBalanceCalResVo result = calculation.calculationResult;

        vo.setPipeOutDia(result.getD());
        vo.setWallThi(result.getT());
        vo.setMaterialGrade(materialGrade);

        vo.setLamda(result.getLamda());
        vo.setPullRodBSF(result.getPullRodBSF());
        vo.setStaStrength(result.getStaStrength());
        vo.setAllowableStress(result.getSigma());

        vo.setStabilitySafe(calculation.stabilitySafetyFactor >= REQUIRED_STABILITY_SAFETY_FACTOR);
        vo.setStrengthSafe(calculation.strengthStress <= calculation.allowableStress);
        vo.setPassed(vo.getStabilitySafe() && vo.getStrengthSafe());
        vo.setSelected(selected);

        vo.setInside(result.getInside());
        vo.setArea(result.getArea());
        vo.setInertia(result.getInertia());
        vo.setModulus(result.getModulus());
        vo.setRadius(result.getRadius());
        vo.setLamdah(result.getLamdah());
        vo.setUltimate(result.getUltimate());
        vo.setAxial(result.getAxial());
        vo.setBending(result.getBending());
        vo.setPhi(result.getPhi());

        return vo;
    }

    private Map<String, Object> buildDataModel(BriefBalanceCalResVo result) {
        Map<String, Object> data = new LinkedHashMap<>();

        data.put("G", result.getG());
        data.put("L", result.getL());
        data.put("D", result.getD());
        data.put("T", result.getT());
        data.put("ang", result.getAng());
        data.put("H", result.getH());
        data.put("k", result.getK());
        data.put("n", result.getN());
        data.put("data7", result.getData7());
        data.put("data8", result.getData8());
        data.put("inside", result.getInside());
        data.put("Area", result.getArea());
        data.put("inertia", result.getInertia());
        data.put("Modulus", result.getModulus());
        data.put("radius", result.getRadius());
        data.put("lamda", result.getLamda());
        data.put("lamdah", result.getLamdah());
        data.put("ultimate", result.getUltimate());
        data.put("axial", result.getAxial());
        data.put("bending", result.getBending());
        data.put("pullRodBSF", result.getPullRodBSF());
        data.put("Phi", result.getPhi());
        data.put("staStrength", result.getStaStrength());
        data.put("sigma", result.getSigma());

        return data;
    }

    private String resolveTemplatePath(double lamda) {
        return TEMPLATE_DIR + templateName(lamda);
    }

    private String templateName(double lamda) {
        return lamda <= 100D
            ? "吊装平衡梁设计计算书1.docx"
            : "吊装平衡梁设计计算书2.docx";
    }

    private double positive(String value, String fieldName) {
        double number = number(value, fieldName);
        if (number <= 0D) {
            throw new IllegalArgumentException(fieldName + "必须大于 0");
        }
        return number;
    }

    private double nonNegative(String value, String fieldName) {
        double number = number(value, fieldName);
        if (number < 0D) {
            throw new IllegalArgumentException(fieldName + "不能小于 0");
        }
        return number;
    }

    private double number(String value, String fieldName) {
        if (value == null || value.trim().isEmpty()) {
            throw new IllegalArgumentException(fieldName + "不能为空");
        }

        try {
            return Double.parseDouble(value.trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(fieldName + "必须为数字：" + value, e);
        }
    }

    private Double number(String value) {
        if (value == null || value.trim().isEmpty()) {
            return null;
        }
        return Double.parseDouble(value.trim());
    }

    private String format(double value) {
        return String.format(Locale.ROOT, "%.2f", value);
    }

    private String displayNumber(double value) {
        if (Math.abs(value - Math.rint(value)) < 1e-9) {
            return String.format(Locale.ROOT, "%.0f", value);
        }
        return String.format(Locale.ROOT, "%.1f", value);
    }

    private static class PipeSpec {
        private final double diameter;
        private final double thickness;

        private PipeSpec(double diameter, double thickness) {
            this.diameter = diameter;
            this.thickness = thickness;
        }
    }

    private static class Parameters {
        private final double ratedLoad;
        private final double beamLength;
        private final double ropeAngle;
        private final double strengthSafetyFactor;
        private final double loadTestFactor;
        private final double lugHoleDistance;
        private final String materialGrade;
        private final double yieldStrength;
        private final double stabilityFactor;
        private final PipeSpec selectedPipe;

        private Parameters(double ratedLoad,
                           double beamLength,
                           double ropeAngle,
                           double strengthSafetyFactor,
                           double loadTestFactor,
                           double lugHoleDistance,
                           String materialGrade,
                           double yieldStrength,
                           double stabilityFactor,
                           PipeSpec selectedPipe) {
            this.ratedLoad = ratedLoad;
            this.beamLength = beamLength;
            this.ropeAngle = ropeAngle;
            this.strengthSafetyFactor = strengthSafetyFactor;
            this.loadTestFactor = loadTestFactor;
            this.lugHoleDistance = lugHoleDistance;
            this.materialGrade = materialGrade;
            this.yieldStrength = yieldStrength;
            this.stabilityFactor = stabilityFactor;
            this.selectedPipe = selectedPipe;
        }
    }

    private static class PipeCalculation {
        private final PipeSpec pipe;
        private final double lamda;
        private final double stabilitySafetyFactor;
        private final double strengthStress;
        private final double allowableStress;
        private final BriefBalanceCalResVo calculationResult;

        private PipeCalculation(PipeSpec pipe,
                                double lamda,
                                double stabilitySafetyFactor,
                                double strengthStress,
                                double allowableStress,
                                BriefBalanceCalResVo calculationResult) {
            this.pipe = pipe;
            this.lamda = lamda;
            this.stabilitySafetyFactor = stabilitySafetyFactor;
            this.strengthStress = strengthStress;
            this.allowableStress = allowableStress;
            this.calculationResult = calculationResult;
        }
    }
}
