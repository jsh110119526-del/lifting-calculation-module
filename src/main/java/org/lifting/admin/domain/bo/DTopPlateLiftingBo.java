package org.lifting.admin.domain.bo;

import org.lifting.admin.domain.DTopPlateLifting;
import org.lifting.common.core.validate.EditGroup;
import org.lifting.common.mybatis.core.domain.BaseEntity;
import io.github.linpeilie.annotations.AutoMapper;
import lombok.Data;
import lombok.EqualsAndHashCode;
import jakarta.validation.constraints.*;

/**
 * 顶部板式吊耳业务对象 d_top_plate_lifting
 *
 * @author Lifting
 * @date 2026-03-27
 */
@Data
@EqualsAndHashCode(callSuper = true)
@AutoMapper(target = DTopPlateLifting.class, reverseConvertGenerate = false)
public class DTopPlateLiftingBo extends BaseEntity {

    /**
     * Id
     */
    @NotNull(message = "Id不能为空", groups = { EditGroup.class })
    private Long id;

    /**
     * 公司
     */
    private String company;

    /**
     * 吊耳材质
     */
    private String material;

    /**
     * 材质牌号
     */
    private String materialGrade;
    /**
     * 材料标准名
     */
    private String materialStandard;

    /**
     * 材料屈服强度 σs (MPa)
     */
    private String yieldStrength;
    /**
     * 竖向载荷(N)
     */
    private String verticalLoad;

    /**
     * 吊耳板厚度S(mm)
     */
    private String plateThickness;

    /**
     * 吊耳板圆弧半径R(mm)
     */
    private String arcRadius;

    /**
     * 吊耳板开孔直径D(mm)
     */
    private String holeDiameter;

    /**
     * 吊耳板与加强板间的垂直距离L(mm)
     */
    private String verticalDistance;

    /**
     * 焊缝高度Hf(mm)
     */
    private String weldHeight;

    /**
     * 吊索与竖直方向的夹角α(°)
     */
    private String loadAngle;

    /**
     * 吊耳类型 (0=无垫板, 1=有垫板)
     */
    private Integer liftingType;

    /**
     * 垫板的宽度Htp(mm) - 有垫板时需要
     */
    private String padWidth;

    /**
     * 垫板的长度Ltp(mm) - 有垫板时需要
     */
    private String padLength;

    /**
     * 备注
     */
    private String remark;

}
