package org.lifting.admin.domain.vo;

import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/** 常规钢丝绳安全系数计算结果。 */
@Data
public class WireRopeCalResVo implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 最小破断力系数 K'，兼容旧页面字段；新版对应 Kc。 */
    private String minBreakingForceKPrime;

    /** 重量系数 Kz，兼容旧页面字段；新版对应 W。 */
    private String weightCoefficientKz;

    /** 新版标准表中的最小破断力系数 Kc。 */
    private String minBreakingForceKc;

    /** 新版标准表中的重量系数 W。 */
    private String weightCoefficientW;

    /** 钢丝绳吊重 mt，单位 kg。 */
    private String liftingWeightMt;

    /** 沿钢丝绳方向的拉力 T，单位 kN。 */
    private String ropeTensionT;

    /** 钢丝绳最小破断拉力 P/Fmin，单位 kN。 */
    private String minBreakingForceP;

    /** 钢丝绳总股数 N（= 2 × 单边股数 n）。 */
    private String totalStrandsN;

    /** 实际计算得到的钢丝绳安全系数。 */
    private String calculatedSafetyCoefficient;

    /** 要求的许用安全系数。 */
    private String requiredSafetyCoefficient;

    /** 钢丝绳单位长度参考重量 M，单位 kg/100m。 */
    private String referenceWeightM;

    /** 安全校验结果描述。 */
    private String isSafeDesc;
}
