package org.lifting.admin.domain.bo;
import lombok.Data;
import org.lifting.admin.domain.enums.CompressionTypeEnum;
import org.lifting.admin.domain.enums.SectionTypeEnum;

import java.io.Serial;
import java.io.Serializable;
@Data
public class TubePlateHangingBeamBo implements Serializable{
    @Serial
    private static final long serialVersionUID = 1L;
    /**
     * 平衡梁受压类型
     */
    private CompressionTypeEnum compressionType;

    /**
     * 截面类型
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
     * 主钢丝绳受力 F (N)
     */
    private String mainRopeForceF;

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
     * 吊耳板开孔直径 h (mm)
     */
    private String lugPlateHoleDiameterH;

    /**
     * 梁下吊耳孔心距离 L (mm)
     */
    private String lowerLugHoleCenterDistanceL;

    /**
     * 梁上焊缝长度 L1 (mm)
     */
    private String upperWeldLengthL1;

    /**
     * 梁下焊缝长度 L2 (mm)
     */
    private String lowerWeldLengthL2;

    /**
     * 吊装角度 (°)
     */
    private String liftingAngle;
    /**
     * 支撑梁受压部分的长度 l (mm)
     */
    private String beamCompressionPartLengthL;


}
