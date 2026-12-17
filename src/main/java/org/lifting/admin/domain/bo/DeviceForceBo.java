package org.lifting.admin.domain.bo;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * 设备受力计算输入参数 BO。
 *
 * <p>长度单位均为 mm，质量单位为 t，屈服强度单位为 MPa（N/mm²）。</p>
 */
@Data
public class DeviceForceBo implements Serializable {
    @Serial
    private static final long serialVersionUID = 1L;

    /** 设备吊装质量 Q (t) */
    @NotBlank(message = "设备吊装质量 Q 不能为空")
    private String liftingMassQ;

    /** 动载荷系数 Kd */
    @NotBlank(message = "动载荷系数 Kd 不能为空")
    private String dynamicLoadFactorKd;

    /** 不均匀系数 Ku */
    @NotBlank(message = "不均匀系数 Ku 不能为空")
    private String unevenFactorKu;

    /** L1：主吊耳到溜尾吊耳水平距离 (mm) */
    @NotBlank(message = "L1 不能为空")
    private String distanceL1;

    /** L2：主吊耳到重心水平距离 (mm) */
    @NotBlank(message = "L2 不能为空")
    private String distanceL2;

    /** L3：溜尾吊耳到重心水平距离 (mm) */
    @NotBlank(message = "L3 不能为空")
    private String distanceL3;

    /** L4：溜尾吊耳到重心竖直距离 (mm) */
    @NotBlank(message = "L4 不能为空")
    private String distanceL4;

    /** L5：设备总长度 (mm) */
    @NotBlank(message = "L5 不能为空")
    private String totalLengthL5;

    /** L6：主吊耳到设备顶部距离 (mm) */
    @NotBlank(message = "L6 不能为空")
    private String distanceL6;

    /** L7：溜尾吊耳到设备底部距离 (mm) */
    @NotBlank(message = "L7 不能为空")
    private String distanceL7;

    /** 设备内径 Dm (mm) */
    @NotBlank(message = "设备内径 Dm 不能为空")
    private String innerDiameterDm;

    /** 设备壁厚 t (mm) */
    @NotBlank(message = "设备壁厚 t 不能为空")
    private String wallThicknessT;

    /** 设备材料，如 Q355B */
    @NotBlank(message = "设备材料不能为空")
    private String material;

    /** 材料屈服强度 (MPa=N/mm²) */
    @NotBlank(message = "材料屈服强度不能为空")
    private String yieldStrength;
}
