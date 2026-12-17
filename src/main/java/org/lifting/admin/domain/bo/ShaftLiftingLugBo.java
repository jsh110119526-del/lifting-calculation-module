package org.lifting.admin.domain.bo;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * 轴式吊耳（AXA/AXB/AXC）计算输入参数 BO。
 *
 * 字段名与现有前端及 Word 模板占位符保持一致，避免额外转换。
 */
@Data
public class ShaftLiftingLugBo implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 吊耳型式：兼容 AXA、AXB、AXC 及前端下拉框中文选项 */
    @NotBlank(message = "吊耳型式不能为空")
    @Pattern(
        regexp = "(?i)AXA|AXB|AXC|无内筋板|十字内筋板|井字内筋板",
        message = "吊耳型式仅支持：无内筋板、十字内筋板、井字内筋板"
    )
    private String data1;

    /** 吊耳系列 */
    @NotBlank(message = "吊耳系列不能为空")
    private String data2;

    /** 吊耳材料 */
    @NotBlank(message = "吊耳材料不能为空")
    private String data3;

    /** 材料屈服强度（MPa） */
    @NotBlank(message = "材料屈服强度不能为空")
    private String data4;

    /** 单个吊耳设计载荷（t） */
    @NotBlank(message = "单个吊耳设计载荷不能为空")
    private String data5;

    /** 动载荷系数 */
    @NotBlank(message = "动载荷系数不能为空")
    private String data6;

    /** 不平衡系数 */
    @NotBlank(message = "不平衡系数不能为空")
    private String data7;

    /** 吊索张角（°），应小于 15° */
    @NotBlank(message = "吊索张角不能为空")
    private String data8;

    /** AXC 型筋板间距 T（mm）；AXA、AXB 可为空 */
    private String tab1;

    /** 管轴外径 D0（mm） */
    @NotBlank(message = "管轴外径不能为空")
    private String tab2;

    /** 垫板外径 D1（mm） */
    @NotBlank(message = "垫板外径不能为空")
    private String tab3;

    /** 挡板外径 D2（mm） */
    @NotBlank(message = "挡板外径不能为空")
    private String tab4;

    /** 吊耳长度 L（mm） */
    @NotBlank(message = "吊耳长度不能为空")
    private String tab5;

    /** 管轴厚度 S（mm） */
    @NotBlank(message = "管轴厚度不能为空")
    private String tab6;

    /** 挡板厚度 S0（mm） */
    @NotBlank(message = "挡板厚度不能为空")
    private String tab7;

    /** 垫板厚度 S1（mm） */
    @NotBlank(message = "垫板厚度不能为空")
    private String tab8;

    /** 受力中心点到垫板表面距离 L0（mm） */
    @NotBlank(message = "受力中心距离不能为空")
    private String tab9;

    /**
     * 角焊缝系数 φn。
     * 前端不传时，后端默认取 0.7。
     */
    private String Phi;
}
