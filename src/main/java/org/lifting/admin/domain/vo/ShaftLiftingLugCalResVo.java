package org.lifting.admin.domain.vo;

import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * 轴式吊耳计算结果 VO。
 *
 * 字段名与 AXA/AXB/AXC Word 模板中的占位符完全一致。
 */
@Data
public class ShaftLiftingLugCalResVo implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 计算载荷 */
    private String Qd;
    private String Fv;
    private String Fh;

    /** 吊耳本体计算 */
    private String d;
    private String H;
    private String A;
    private String Sigmah;
    private String Tau;
    private String J;
    private String W;
    private String M;
    private String Sigmab;
    private String QDZH1;
    private String QDZH2;
    private String SigmaX;
    private String TauX;

    /** 耳轴与端板连接焊缝 */
    private String Tauh;
    private String TauX07;

    /** 垫板与筒节连接焊缝 */
    private String Tauv;
    private String Sigmaph;
    private String Sigmapb;
    private String HFZH1;
    private String HFZH2;
    private String hWidth;
    private String Phi;

    /** 模板条件判断 */
    private Boolean QDJH1;
    private Boolean QDJH2;
    private Boolean QDJH3;
    private Boolean HFJH0;
    private Boolean HFJH1;
    private Boolean HFJH2;
    private Boolean HFJH3;
    private Boolean HFJH4;

    /** 结论 */
    private Boolean result1;
    private Boolean result2;
    private Boolean result3;
    private Boolean result4;
}
