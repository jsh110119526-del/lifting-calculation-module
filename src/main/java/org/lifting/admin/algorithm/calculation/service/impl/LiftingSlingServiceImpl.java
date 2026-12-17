package org.lifting.admin.algorithm.calculation.service.impl;

import com.deepoove.poi.XWPFTemplate;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.lifting.admin.algorithm.calculation.service.ILiftingSlingService;
import org.lifting.admin.domain.bo.QqwShackleCalBo;
import org.lifting.admin.domain.vo.CalcResultVo;
import org.lifting.admin.domain.vo.CalcStepVo;
import org.lifting.admin.domain.vo.QqWCabledetailsVo;
import org.lifting.admin.mapper.QqwCableMapper;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.*;
import java.util.stream.Collectors;

/**
 * 吊索具计算服务实现。
 *
 * <p>n 为钢丝绳弯曲股数：</p>
 * <ul>
 *     <li>n = 1：不计弯曲折减，使用《索具计算书1》；</li>
 *     <li>n ≠ 1：计入弯曲折减，使用《索具计算书2》。</li>
 * </ul>
 */
@Slf4j
@RequiredArgsConstructor
@Service
public class LiftingSlingServiceImpl implements ILiftingSlingService {

    private static final String TEMPLATE_ONE = "template/lifting/索具计算书1.docx";
    private static final String TEMPLATE_TWO = "template/lifting/索具计算书2.docx";

    /**
     * 保持原先查询顺序：每种钢丝绳结构、强度等级各推荐一条满足要求的最小规格。
     */
    private static final List<RopeSeries> ROPE_SERIES = List.of(
        new RopeSeries("6X19+FC", "1570"), new RopeSeries("6X19+FC", "1670"),
        new RopeSeries("6X19+FC", "1770"), new RopeSeries("6X19+FC", "1870"),
        new RopeSeries("6X19+IWR", "1570"), new RopeSeries("6X19+IWR", "1670"),
        new RopeSeries("6X19+IWR", "1770"), new RopeSeries("6X19+IWR", "1870"),
        new RopeSeries("6X37+FC", "1570"), new RopeSeries("6X37+FC", "1670"),
        new RopeSeries("6X37+FC", "1770"), new RopeSeries("6X37+FC", "1870"),
        new RopeSeries("6X37+IWR", "1570"), new RopeSeries("6X37+IWR", "1670"),
        new RopeSeries("6X37+IWR", "1770"), new RopeSeries("6X37+IWR", "1870"),
        new RopeSeries("6X61+FC", "1570"), new RopeSeries("6X61+FC", "1670"),
        new RopeSeries("6X61+FC", "1770"), new RopeSeries("6X61+FC", "1870"),
        new RopeSeries("6X61+FC", "1960"),
        new RopeSeries("6X61+IWR", "1570"), new RopeSeries("6X61+IWR", "1670"),
        new RopeSeries("6X61+IWR", "1770"), new RopeSeries("6X61+IWR", "1870"),
        new RopeSeries("6X61+IWR", "1960")
    );

    private final QqwCableMapper cableMapper;

    @Override
    public List<String> listModes() {
        return listTypes(null).stream()
            .map(t -> {
                int idx = t.indexOf('+');
                return idx > 0 ? t.substring(0, idx) : t;
            })
            .distinct()
            .collect(Collectors.toList());
    }

    @Override
    public List<String> listTypes(String mode) {
        return ROPE_SERIES.stream()
            .map(RopeSeries::type)
            .filter(t -> isBlank(mode) || t.startsWith(mode))
            .distinct()
            .collect(Collectors.toList());
    }

    @Override
    public List<String> listDiameters(String type, String strength) {
        if (isBlank(type)) {
            return List.of();
        }
        if (!isBlank(strength)) {
            List<QqWCabledetailsVo> cables = cableMapper.getCable3(type, strength);
            if (cables == null || cables.isEmpty()) {
                return List.of();
            }
            return cables.stream()
                .map(QqWCabledetailsVo::getDiameter)
                .filter(d -> !isBlank(d))
                .distinct()
                .collect(Collectors.toList());
        }
        // 兼容常规钢丝绳：仅按型号汇总全部直径
        LinkedHashSet<String> diameters = new LinkedHashSet<>();
        for (RopeSeries series : ROPE_SERIES) {
            if (!Objects.equals(series.type(), type)) {
                continue;
            }
            List<QqWCabledetailsVo> cables = cableMapper.getCable3(series.type(), series.strength());
            if (cables == null) {
                continue;
            }
            for (QqWCabledetailsVo cable : cables) {
                if (!isBlank(cable.getDiameter())) {
                    diameters.add(cable.getDiameter());
                }
            }
        }
        return new ArrayList<>(diameters);
    }

    @Override
    public List<String> listStrengths(String type) {
        return ROPE_SERIES.stream()
            .filter(s -> isBlank(type) || Objects.equals(s.type(), type))
            .map(RopeSeries::strength)
            .distinct()
            .collect(Collectors.toList());
    }

    /** 兼容：按型号+直径汇总抗拉强度（常规钢丝绳画面顺序） */
    @Override
    public List<String> listStrengthsByDiameter(String type, String diameter) {
        if (isBlank(type)) {
            return listStrengths(type);
        }
        if (isBlank(diameter)) {
            return listStrengths(type);
        }
        LinkedHashSet<String> strengths = new LinkedHashSet<>();
        for (RopeSeries series : ROPE_SERIES) {
            if (!Objects.equals(series.type(), type)) {
                continue;
            }
            List<QqWCabledetailsVo> cables = cableMapper.getCable3(series.type(), series.strength());
            if (cables == null) {
                continue;
            }
            boolean matched = cables.stream().anyMatch(r -> sameNumber(r.getDiameter(), diameter));
            if (matched) {
                strengths.add(series.strength());
            }
        }
        return new ArrayList<>(strengths);
    }

    @Override
    public List<String> listBreakForces(String type, String strength, String diameter) {
        if (isBlank(type) || isBlank(strength) || isBlank(diameter)) {
            return List.of();
        }
        List<QqWCabledetailsVo> cables = cableMapper.getCable3(type, strength);
        if (cables == null || cables.isEmpty()) {
            return List.of();
        }
        return cables.stream()
            .filter(r -> sameNumber(r.getDiameter(), diameter))
            .map(QqWCabledetailsVo::getBreakForce)
            .filter(b -> !isBlank(b))
            .distinct()
            .collect(Collectors.toList());
    }

    private QqWCabledetailsVo buildSelectedRope(QqwShackleCalBo bo) {
        if (isBlank(bo.getSelectedType())
            || isBlank(bo.getSelectedStrength())
            || isBlank(bo.getSelectedDiameter())
            || isBlank(bo.getSelectedBreakForce())) {
            throw new IllegalArgumentException("请先选择钢丝绳型号、抗拉强度、直径和最小破断拉力");
        }

        QqWCabledetailsVo rope = new QqWCabledetailsVo();
        rope.setType(bo.getSelectedType());
        rope.setStrength(bo.getSelectedStrength());
        rope.setDiameter(bo.getSelectedDiameter());
        rope.setBreakForce(bo.getSelectedBreakForce());
        return rope;
    }

    private boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }

    private boolean sameNumber(String left, String right) {
        if (isBlank(left) || isBlank(right)) {
            return false;
        }
        try {
            return Double.compare(Double.parseDouble(left), Double.parseDouble(right)) == 0;
        } catch (Exception e) {
            return Objects.equals(left, right);
        }
    }

    @Override
    public CalcResultVo calculateSteps(QqwShackleCalBo bo) {
        validateParameters(bo);
        QqWCabledetailsVo rope = buildSelectedRope(bo);

        double tensionT = calculateSingleRopeTension(bo);
        double ropeDiameter = parsePositive(rope.getDiameter(), "钢丝绳直径");
        double breakingForceP = parsePositive(rope.getBreakForce(), "钢丝绳最小破断拉力");
        double requiredK = bo.getK();

        List<CalcStepVo> steps = new ArrayList<>();
        CalcResultVo resultVo = new CalcResultVo();

        CalcStepVo stepT = new CalcStepVo();
        stepT.setStepName("步骤 (1)");
        stepT.setItemName("单根钢丝绳计算破断拉力");
        stepT.setFormula("T = G × Kd × Ku × 9.8 / (m × sinα)");
        stepT.setResult(format(tensionT) + " kN");
        stepT.setPassed(2);
        steps.add(stepT);

        double pn;
        if (Float.compare(bo.getN(), 1F) == 0) {
            pn = bo.getN() * breakingForceP;
            CalcStepVo stepPn = new CalcStepVo();
            stepPn.setStepName("步骤 (2)");
            stepPn.setItemName("钢丝绳有效破断拉力");
            stepPn.setFormula("Pn = n × P");
            stepPn.setResult(format(pn) + " kN");
            stepPn.setPassed(2);
            stepPn.setRemark("P = " + format(breakingForceP) + " kN");
            steps.add(stepPn);
        } else {
            double rRatio = bo.getD() / ropeDiameter;
            double e = rRatio <= 6D ? 50D : 76D;
            double fa = rRatio <= 6D ? 0.5D : 0.734D;
            double efficiency = (100D - e / Math.pow(rRatio, fa)) / 100D;
            pn = bo.getN() * breakingForceP * efficiency;

            CalcStepVo stepR = new CalcStepVo();
            stepR.setStepName("步骤 (2)");
            stepR.setItemName("弯曲直径比");
            stepR.setFormula("R = D / r");
            stepR.setResult(format(rRatio));
            stepR.setPassed(2);
            steps.add(stepR);

            CalcStepVo stepE = new CalcStepVo();
            stepE.setStepName("步骤 (3)");
            stepE.setItemName("弯曲效率系数");
            stepE.setFormula("E = (100 - e / R^fa) %");
            stepE.setResult(format(efficiency * 100D) + "%");
            stepE.setPassed(2);
            steps.add(stepE);

            CalcStepVo stepPn = new CalcStepVo();
            stepPn.setStepName("步骤 (4)");
            stepPn.setItemName("钢丝绳有效破断拉力");
            stepPn.setFormula("Pn = n × P × E");
            stepPn.setResult(format(pn) + " kN");
            stepPn.setPassed(2);
            steps.add(stepPn);
        }

        double calculatedK = pn / tensionT;
        boolean isSafe = calculatedK >= requiredK;
        CalcStepVo stepK = new CalcStepVo();
        stepK.setStepName(Float.compare(bo.getN(), 1F) == 0 ? "步骤 (3)" : "步骤 (5)");
        stepK.setItemName("安全系数校核");
        stepK.setFormula("k = Pn / T ≥ [K]");
        stepK.setResult(format(calculatedK));
        stepK.setAllowableValue("≥ " + format(requiredK));
        stepK.setPassed(isSafe ? 1 : 0);
        stepK.setRemark(isSafe ? "满足安全要求" : "安全系数低于许用值");
        steps.add(stepK);

        resultVo.setSteps(steps);
        resultVo.setPassed(isSafe ? 1 : 0);
        return resultVo;
    }

    /**
     * 计算单根钢丝绳受力，并按原有规则推荐每个系列满足要求的最小规格钢丝绳。
     */
    @Override
    public List<QqWCabledetailsVo> shackleCal(QqwShackleCalBo bo) {
        validateParameters(bo);

        double tensionT = calculateSingleRopeTension(bo);
        double requiredBreakingForce = bo.getK() * tensionT;
        List<QqWCabledetailsVo> result = new ArrayList<>();

        for (RopeSeries series : ROPE_SERIES) {
            List<QqWCabledetailsVo> candidates = cableMapper.getCable3(series.type(), series.strength());
            if (candidates == null || candidates.isEmpty()) {
                continue;
            }

            for (QqWCabledetailsVo rope : candidates) {
                double effectiveBreakingForce = calculateEffectiveBreakingForce(bo, rope);
                if (effectiveBreakingForce > requiredBreakingForce) {
                    result.add(rope);
                    break;
                }
            }
        }

        return result;
    }

    /**
     * 导出吊索具计算书（Word）。
     * n=1 使用索具计算书1；n≠1 使用索具计算书2。
     */
    @Override
    public byte[] downloadLiftingSling(QqwShackleCalBo bo) throws Exception {
        validateParameters(bo);

        QqWCabledetailsVo rope = buildSelectedRope(bo);
        Map<String, Object> dataModel = buildDataModel(bo, rope);
        String templatePath = Float.compare(bo.getN(), 1F) == 0 ? TEMPLATE_ONE : TEMPLATE_TWO;
        ClassPathResource resource = new ClassPathResource(templatePath);
        if (!resource.exists()) {
            throw new IllegalStateException("找不到索具计算书模板：" + templatePath);
        }

        try (InputStream inputStream = resource.getInputStream();
             ByteArrayOutputStream outputStream = new ByteArrayOutputStream();
             XWPFTemplate template = XWPFTemplate.compile(inputStream).render(dataModel)) {
            template.write(outputStream);
            return outputStream.toByteArray();
        }
    }

    /**
     * 组装 Word 模板数据。模板采用项目当前的单括号占位符，例如 {T}、{Pn}。
     */
    private Map<String, Object> buildDataModel(QqwShackleCalBo bo, QqWCabledetailsVo rope) {
        double tensionT = calculateSingleRopeTension(bo);
        double ropeDiameter = parsePositive(rope.getDiameter(), "钢丝绳直径");
        double breakingForceP = parsePositive(rope.getBreakForce(), "钢丝绳最小破断拉力");

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("G", format(bo.getG()));
        data.put("Kd", format(bo.getKd()));
        data.put("Ku", format(bo.getKu()));
        data.put("m", format(bo.getM()));
        data.put("n", format(bo.getN()));
        data.put("D", format(bo.getD()));
        data.put("angA", format(bo.getAngA()));
        data.put("T", format(tensionT));

        data.put("type", rope.getType());
        data.put("strength", rope.getStrength());
        data.put("r", format(ropeDiameter));
        data.put("P", format(breakingForceP));

        // aqxs 是模板中“要求的安全系数”；k 是 Pn/T 得到的实际安全系数。
        data.put("aqxs", format(bo.getK()));

        if (Float.compare(bo.getN(), 1F) == 0) {
            // 计算书1：Pn = n × P；n=1 时即为原始最小破断拉力 P。
            double pn = bo.getN() * breakingForceP;
            data.put("Pn", format(pn));
            data.put("k", format(pn / tensionT));
        } else {
            // 计算书2：R=D/r；E=(100-e/R^fa)%，Pn=n×P×E。
            double rRatio = bo.getD() / ropeDiameter;
            double e = rRatio <= 6D ? 50D : 76D;
            double fa = rRatio <= 6D ? 0.5D : 0.734D;
            double efficiency = (100D - e / Math.pow(rRatio, fa)) / 100D;
            double pn = bo.getN() * breakingForceP * efficiency;

            data.put("R", format(rRatio));
            data.put("e", format(e));
            data.put("fa", format(fa));
            // 模板公式中的 E 带百分号，因此这里按百分数展示。
            data.put("tempE", format(efficiency * 100D) + "%");
            data.put("Pn", format(pn));
            data.put("k", format(pn / tensionT));
        }
        return data;
    }

    /** 单根钢丝绳计算破断拉力 T，单位 kN。 */
    private double calculateSingleRopeTension(QqwShackleCalBo bo) {
        return bo.getG() * bo.getKd() * bo.getKu() * 9.8D
            / (bo.getM() * Math.sin(Math.toRadians(bo.getAngA())));
    }

    /**
     * 推荐阶段使用的有效最小破断拉力。
     * n=1 时不折减；n≠1 时按弯曲折减系数 E 折减。
     */
    private double calculateEffectiveBreakingForce(QqwShackleCalBo bo, QqWCabledetailsVo rope) {
        double breakingForce = parsePositive(rope.getBreakForce(), "钢丝绳最小破断拉力");
        if (Float.compare(bo.getN(), 1F) == 0) {
            return bo.getN() * breakingForce;
        }

        double diameter = parsePositive(rope.getDiameter(), "钢丝绳直径");
        double rRatio = bo.getD() / diameter;
        double e = rRatio <= 6D ? 50D : 76D;
        double fa = rRatio <= 6D ? 0.5D : 0.734D;
        double efficiency = (100D - e / Math.pow(rRatio, fa)) / 100D;
        return bo.getN() * breakingForce * efficiency;
    }

    private void validateParameters(QqwShackleCalBo bo) {
        if (bo.getG() == null || bo.getG() <= 0F
            || bo.getKd() == null || bo.getKd() <= 0F
            || bo.getKu() == null || bo.getKu() <= 0F
            || bo.getK() == null || bo.getK() <= 0F
            || bo.getM() == null || bo.getM() <= 0
            || bo.getN() == null || bo.getN() <= 0F
            || bo.getD() == null || bo.getD() <= 0F
            || bo.getAngA() == null || bo.getAngA() <= 0F || bo.getAngA() >= 180F) {
            throw new IllegalArgumentException("吊索具计算参数必须大于 0，且钢丝绳夹角必须在 0° 到 180° 之间");
        }
    }

    private double parsePositive(String value, String fieldName) {
        try {
            double number = Double.parseDouble(value);
            if (number <= 0D) {
                throw new IllegalArgumentException();
            }
            return number;
        } catch (Exception e) {
            throw new IllegalArgumentException(fieldName + "必须为大于 0 的数字：" + value, e);
        }
    }

    private String format(Number value) {
        return String.format(Locale.ROOT, "%.2f", value.doubleValue());
    }

    private record RopeSeries(String type, String strength) {
    }
}
