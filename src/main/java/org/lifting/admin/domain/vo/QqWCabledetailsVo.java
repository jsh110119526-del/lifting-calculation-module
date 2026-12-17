package org.lifting.admin.domain.vo;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serial;
import java.io.Serializable;

/** 钢丝绳数据库参数。 */
@Data
@AllArgsConstructor
@NoArgsConstructor
public class QqWCabledetailsVo implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 钢丝绳结构型号，例如 6X19+FC。 */
    private String type;

    /** 钢丝绳规格，钢丝绳结构型号 取 + 前部分 例如 6*19。 */
    private String mode;

    /** 公称抗拉强度 R0，单位 MPa。 */
    private String strength;

    /** 公称直径 d，单位 mm。 */
    private String diameter;





    /** 最小破断拉力 Fmin，单位 kN。 */
    private String breakForce;

    /** 参考重量 M，单位 kg/100m。 */
    private String weight;
}
