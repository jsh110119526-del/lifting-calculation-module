package org.lifting.admin.domain.vo;

import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * 简易平衡梁计算候选结果。
 */
@Data
public class BriefBalanceVo implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 钢管外径 D
     */
    private String pipeOutDia;

    /**
     * 钢管壁厚 T
     */
    private String wallThi;

    /**
     * 材料牌号
     */
    private String materialGrade;

    /**
     * 长细比 λ
     */
    private String lamda;

    /**
     * 稳定安全系数
     */
    private String pullRodBSF;

    /**
     * 稳定强度
     */
    private String staStrength;

    /**
     * 许用应力
     */
    private String allowableStress;

    /**
     * 稳定性是否满足
     */
    private Boolean stabilitySafe;

    /**
     * 强度是否满足
     */
    private Boolean strengthSafe;

    /**
     * 是否通过
     */
    private Boolean passed;

    /**
     * 是否默认选中
     */
    private Boolean selected;

    /**
     * 钢管内径
     */
    private String inside;

    /**
     * 截面积
     */
    private String area;

    /**
     * 惯性矩
     */
    private String inertia;

    /**
     * 截面模量
     */
    private String modulus;

    /**
     * 回转半径
     */
    private String radius;

    /**
     * 换算长细比
     */
    private String lamdah;

    /**
     * 极限承载力
     */
    private String ultimate;

    /**
     * 轴向力
     */
    private String axial;

    /**
     * 弯矩
     */
    private String bending;

    /**
     * 稳定系数 φ
     */
    private String phi;
}
