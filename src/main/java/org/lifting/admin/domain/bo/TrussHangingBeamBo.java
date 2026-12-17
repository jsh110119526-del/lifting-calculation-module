package org.lifting.admin.domain.bo;

import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
/**
 * 桁架式平衡梁业务参数实体类 (BO)
 */
@Data
public class TrussHangingBeamBo implements Serializable {
    @Serial
    private static final long serialVersionUID = 1L;
    /**
     * 上下弦杆位圆形管材
     */
    private String circularTubeMaterial;

    /**
     * 圆形管材材料标准名
     */
    private String circularTubeMaterialStandard;

    /**
     * 圆形管材屈服强度 σs (MPa)
     */
    private String circularTubeYieldStrength;
    /**
     * 上弦杆外径 Ds（mm）
     */
    private String upperOuterDiameterDs;

    /**
     * 上弦杆内径 ds（mm）
     */
    private String upperInnerDiameterDs;

    /**
     * 下弦杆外径 Dx（mm）
     */
    private String lowerOuterDiameterDx;

    /**
     * 下弦杆内径 dx（mm）
     */
    private String lowerInnerDiameterDx;

    /**
     * 截面宽 B（mm）
     */
    private String sectionWidthB;

    /**
     * 截面高 H（mm）
     */
    private String sectionHeightH;

    /**
     * 主钢丝绳受力 F（N）
     */
    private String mainRopeForceF;

    /**
     * 吊装角度（°）
     */
    private String hoistingAngle;

    /**
     * 支撑梁受压部分的长度 L（mm）
     */
    private String compressionPartLengthL;
}
