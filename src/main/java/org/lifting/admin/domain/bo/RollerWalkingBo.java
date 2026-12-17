package org.lifting.admin.domain.bo;

import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * 滚杠行走计算输入参数 BO
 */
@Data
public class RollerWalkingBo implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 运输道路坡度角 α (°)
     */
    private String roadSlopeAlpha;

    /**
     * 被牵引的总质量 W (kg)
     */
    private String totalMassW;

    /**
     * 滚杠直径 D (cm)
     */
    private String rollerDiameterD;

    /**
     * 滚杠与下走道之间的滚动摩擦系数 μ1 (cm)
     */
    private String frictionFactorF1;

    /**
     * 滚杠与排子之间的滚动摩擦系数 μ2 (cm)
     */
    private String frictionFactorF2;

    /**
     * 起动附加系数 Kq
     */
    private String startCoefficientK;

    /**
     * 坡度分母 n，坡度表示为 1/n。
     *
     * α < 0.1° 时按小角度公式计算，此参数必须传入。
     * 规范说明一般取 10~20。
     */
    private String slopeDenominatorN;

    /**
     * 每根滚杠上的有效承压长度 L (cm)
     */
    private String bearingLengthL;

    /**
     * 滚杠材料类型 (用于推导允许载荷 w)
     * 可选值: "厚壁无缝钢管" 或 "锻造圆钢"
     */
    private String rollerMaterial;
}
