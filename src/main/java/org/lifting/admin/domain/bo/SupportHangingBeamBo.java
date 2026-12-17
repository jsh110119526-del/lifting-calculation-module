package org.lifting.admin.domain.bo;

import lombok.Data;
import org.lifting.admin.domain.enums.SectionTypeEnum;

import java.io.Serial;
import java.io.Serializable;

/**
 * 支撑式平衡梁输入参数业务类
 */
@Data
public class SupportHangingBeamBo implements Serializable {
    @Serial
    private static final long serialVersionUID = 1L;
    /**
     * 截面类型 (复用之前定义的枚举类)
     */
    private SectionTypeEnum sectionType;

    /**
     * 平衡梁材质
     */
    private String beamMaterial;

    /**
     * 平衡梁材质牌号
     */
    private String beamMaterialGrade;

    /**
     * 平衡梁材料标准名
     */
    private String beamMaterialStandard;

    /**
     * 平衡梁屈服强度 σs (MPa)
     */
    private String beamYieldStrength;

    /**
     * 吊耳材质
     */
    private String lugMaterial;

    /**
     * 吊耳材质牌号
     */
    private String lugMaterialGrade;

    /**
     * 吊耳材料标准名
     */
    private String lugMaterialStandard;

    /**
     * 吊耳屈服强度 σs (MPa)
     */
    private String lugYieldStrength;

    /**
     * 主钢丝绳受力 (N)
     */
    private String mainRopeForce;

    /**
     * 梁外直径 D (mm)
     */
    private String beamOuterDiameterD;

    /**
     * 梁内直径 D0 (mm)
     */
    private String beamInnerDiameterD0;

    /**
     * 吊耳板厚度 S (mm)
     */
    private String lugPlateThicknessS;

    /**
     * 吊耳板圆弧半径 R (mm)
     */
    private String lugPlateArcRadiusR;

    /**
     * 吊耳板开孔直径 H (mm)
     */
    private String lugPlateHoleDiameterH;

    /**
     * 支撑梁受压部分的长度 L (mm)
     */
    private String beamCompressionPartLengthL;

    /**
     * 耳板孔心距梁中心高度 H0 (mm)
     */
    private String lugHoleToBeamCenterHeightH0;

    /**
     * 平衡梁钢丝绳距梁中心距离 H2 (mm)
     */
    private String ropeToBeamCenterDistanceH2;

    /**
     * 焊缝高度 hf (mm)
     */
    private String weldHeightHf;

    /**
     * 主钢丝绳与水平夹角 α (°)
     */
    private String mainRopeHorizontalAngleAlpha;

    /**
     * 平衡梁钢丝绳与水平夹角 β (°)
     */
    private String spreaderRopeHorizontalAngleBeta;

}
