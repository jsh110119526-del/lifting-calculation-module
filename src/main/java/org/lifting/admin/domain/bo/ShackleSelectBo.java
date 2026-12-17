package org.lifting.admin.domain.bo;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/** 卸扣选型计算入参。 */
@Data
public class ShackleSelectBo implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 吊物重量 G（t） */
    @NotBlank(message = "吊物重量不能为空")
    private String liftingMassG;

    /** 动载系数 Kd */
    @NotBlank(message = "动载系数不能为空")
    private String dynamicLoadFactorKd;

    /** 不均匀系数 Ku */
    @NotBlank(message = "不均匀系数不能为空")
    private String unevenFactorKu;

    /** 吊点数量 n */
    @NotBlank(message = "吊点数量不能为空")
    private String liftingPointCountN;

    /** 卸扣与水平面夹角（°），缺省按 60° */
    private String angle;

    /** 选中卸扣厂家（计算与下载均需要） */
    @NotBlank(message = "厂家不能为空")
    private String brandName;

    /** 选中卸扣类型 */
    @NotBlank(message = "类型不能为空")
    private String seriesName;

    /** 选中卸扣型号 */
    @NotBlank(message = "型号不能为空")
    private String productName;

    /** 选中卸扣额定荷载（t） */
    @NotBlank(message = "额定荷载不能为空")
    private String ratedLoad;
}
