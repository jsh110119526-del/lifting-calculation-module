package org.lifting.admin.domain.vo;

import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * 简易平衡梁计算书所需的完整中间结果。
 * 字段名与 Word 模板占位符保持一致。
 */
@Data
public class BriefBalanceCalResVo implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    private String G;
    private String L;
    private String D;
    private String T;
    private String ang;
    private String H;
    private String k;
    private String n;
    private String data7;
    private String data8;
    private String inside;
    private String Area;
    private String inertia;
    private String Modulus;
    private String radius;
    private String lamda;
    private String ultimate;
    private String axial;
    private String bending;
    private String pullRodBSF;
    private String Phi;
    private String staStrength;
    private String sigma;
    private String lamdah;
}
