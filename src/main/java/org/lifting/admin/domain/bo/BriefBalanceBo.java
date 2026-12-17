package org.lifting.admin.domain.bo;

import com.fasterxml.jackson.annotation.JsonAlias;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * 简易平衡梁下载计算书参数。
 * 字段名与前端传参/模板占位符保持一致。
 */
@Data
public class BriefBalanceBo implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @JsonAlias("G")
    private String ratedLoad;

    @JsonAlias("L")
    private String beamLength;

    @JsonAlias("D")
    private String pipeDiameter;

    @JsonAlias("T")
    private String pipeThickness;

    @JsonAlias("ang")
    private String ropeAngle;

    @JsonAlias("H")
    private String lugHoleDistance;

    @JsonAlias("k")
    private String loadTestFactor;

    @JsonAlias("n")
    private String strengthSafetyFactor;

    @JsonAlias("data7")
    private String materialGrade;

    @JsonAlias("data8")
    private String yieldStrength;

    private String sigma;

    private String inside;

    @JsonAlias("Area")
    private String area;

    private String inertia;

    @JsonAlias("Modulus")
    private String modulus;

    private String radius;

    private String lamda;

    @JsonAlias("Phi")
    private String phi;

    private String lamdah;

    private String ultimate;

    private String axial;

    private String bending;

    private String pullRodBSF;

    private String staStrength;
}
