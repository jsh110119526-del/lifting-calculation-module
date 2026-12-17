package org.lifting.admin.domain.bo;

import com.fasterxml.jackson.annotation.JsonAlias;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * 地基处理（换填垫层法）吊装参数入参
 *
 * <p>兼容擎起网迁移代码中的历史拼写：
 * dymanicLoad -> dynamicLoad；
 * singleLenght -> singleLength。</p>
 *
 * @author Lifting
 */
@Data
public class GroundTreatmentBo implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 设备重量 (t)
     */
    @NotBlank(message = "设备重量不能为空")
    private String installWeight;

    /**
     * 吊装机具重量 (t)
     */
    @NotBlank(message = "吊装机具重量不能为空")
    private String hoistingWeight;

    /**
     * 超起配重 (t)
     */
    @NotBlank(message = "超起配重不能为空")
    private String superWeight;

    /**
     * 起重机自重 (t)
     */
    @NotBlank(message = "起重机自重不能为空")
    private String craneWeight;

    /**
     * 偏载和动载综合系数
     */
    @NotBlank(message = "偏载和动载综合系数不能为空")
    @JsonAlias("dymanicLoad")
    private String dynamicLoad;

    /**
     * 铺设方向：横向 / 纵向（兼容旧值“竖向”）
     */
    @NotBlank(message = "铺设方向不能为空")
    private String layingDirection;

    /**
     * 铺设数量
     */
    @NotBlank(message = "铺设数量不能为空")
    private String laidNum;

    /**
     * 单个路基箱重量 (t)
     */
    @NotBlank(message = "单个路基箱重量不能为空")
    private String singleWeight;

    /**
     * 单个路基箱长度 (m)
     */
    @NotBlank(message = "单个路基箱长度不能为空")
    @JsonAlias("singleLenght")
    private String singleLength;

    /**
     * 单个路基箱宽度 (m)
     */
    @NotBlank(message = "单个路基箱宽度不能为空")
    private String singleWidth;

    /**
     * 换填材料名称（灰土 / 粉质黏土 / 毛石）
     */
    @NotBlank(message = "换填材料名称不能为空")
    private String backfillName;

    /**
     * 换填材料自重 (t/m³)
     */
    @NotBlank(message = "换填材料自重不能为空")
    private String backfillWeight;

    /**
     * 地基承载力特征值 fak (t/m²)
     */
    @NotBlank(message = "地基承载力特征值不能为空")
    private String eigenvalue;

    /**
     * 地基承载力修正系数 ηb
     */
    @NotBlank(message = "地基承载力修正系数ηb不能为空")
    private String correctionFactorb;

    /**
     * 地基承载力修正系数 ηd
     */
    @NotBlank(message = "地基承载力修正系数ηd不能为空")
    private String correctionFactord;

    /**
     * 换填以下土的自重 γ (t/m³)
     */
    @NotBlank(message = "换填以下土的自重不能为空")
    private String soilWeight;

    /**
     * 换填以上土的加权平均自重 γm (t/m³)
     */
    @NotBlank(message = "换填以上土的加权平均自重不能为空")
    private String soilWMSA;

    /**
     * 支垫物底面处土的自重压力 pc (t/m²)。
     * 计算书 2.3 式 pz = b·l·(kp-pc)/[(b+2z·tanθ)(l+2z·tanθ)] 中的 pc；
     * 可不传，默认 0（支垫物位于地表时为 0）。
     */
    private String padSoilPressure;

    /**
     * 换填厚度 Z (m)。
     * calFlag=false 时必填；calFlag=true 时由后端从 0.5m 开始试算。
     */
    private String cushionThickness;

    /**
     * 压力扩散角 θ (°)。
     * 页面直接传值时可填写；为空时后端按换填材料和 z/b 自动计算。
     * calFlag=true 试算厚度时始终按 z/b 自动计算。
     */
    private String pressureExpansionAngle;

    /**
     * true：自动试算换填厚度；false：按页面传入的 cushionThickness 直接验算。
     */
    private Boolean calFlag = false;
}
