package org.lifting.admin.domain.bo;

import lombok.Data;
import org.lifting.admin.domain.enums.SectionTypeEnum;

import java.io.Serial;
import java.io.Serializable;

/**
 * 夹板式平衡梁业务类 (实体类)
 */
@Data
public class SplintHangingBeamBo implements Serializable {
    @Serial
    private static final long serialVersionUID = 1L;
    /**
     * 截面类型
     */
    private SectionTypeEnum sectionType;

    /**
     * 主钢丝绳与水平夹角 α（°）
     */
    private String mainRopeAngleAlpha;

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
     * 主钢丝绳受力（N）
     */
    private String mainRopeForce;

    /**
     * 梁外直径 D（mm）
     */
    private String outerDiameterD;

    /**
     * 梁内直径 D0（mm）
     */
    private String innerDiameterD0;

    /**
     * 支撑梁受压部分的长度 L（mm）
     */
    private String compressedLengthL;
}
