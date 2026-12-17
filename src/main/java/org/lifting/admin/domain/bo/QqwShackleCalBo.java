package org.lifting.admin.domain.bo;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * 卸扣/钢丝绳计算业务参数对象
 */
@Data
public class QqwShackleCalBo implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 吊装总载荷 */
    @NotNull(message = "吊装总载荷 不能为空")
    @JsonProperty("g")
    @JsonAlias({"G"})
    private Float G;

    /** 动载系数 */
    @NotNull(message = "系数 Kd 不能为空")
    @JsonProperty("kd")
    @JsonAlias({"Kd"})
    private Float Kd;

    /** 不均匀系数 */
    @NotNull(message = "不均匀系数不能为空")
    @JsonProperty("ku")
    @JsonAlias({"Ku"})
    private Float Ku;

    /** 钢丝绳安全系数 */
    @NotNull(message = "钢丝绳安全系数 不能为空")
    private Float k;

    /** 钢丝绳根数 */
    @NotNull(message = "钢丝绳根数 不能为空")
    private Integer m;

    /** 钢丝绳弯曲股数 */
    @NotNull(message = "钢丝绳弯曲股数 不能为空")
    private Float n;

    /** 钢丝绳缠绕直径 */
    @NotNull(message = "钢丝绳缠绕直径不能为空")
    @JsonProperty("d")
    @JsonAlias({"D"})
    private Float D;

    /** 钢丝绳与水平面夹角 */
    @NotNull(message = "钢丝绳与水平面夹角 不能为空")
    private Float angA;

    /** 选中的钢丝绳型号 */
    private String selectedType;

    /** 选中的公称抗拉强度 */
    private String selectedStrength;

    /** 选中的钢丝绳公称直径 */
    private String selectedDiameter;

    /** 选中的单根最小破断拉力 */
    private String selectedBreakForce;
}
