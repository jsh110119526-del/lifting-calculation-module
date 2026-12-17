package org.lifting.admin.domain.vo;

import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * 常规钢丝绳计算的型号下拉项及回填参数。
 *
 * <p>value 使用 d_finishedrig.id；riggingId 是当前设备的 d_rigging.id。
 * strength（R0）和 unevenFactor（a）暂未加入，因为当前两张表没有对应字段。</p>
 */
@Data
public class RiggingOptionVo implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 下拉值：成品索具ID */
    private Long value;

    /** 下拉显示：成品索具型号，例如“插编钢丝绳索具WDF” */
    private String label;

    /** 当前设备配置ID */
    private Long riggingId;

    private Integer deviceId;
    private String rigPosition;

    /** d_finishedrig 字段 */
    /** 成品索具型号 */
    private String type;
    /** 索具类型/模式，例如“绳索” */
    private String rigMode;
    private String coreType;
    private String diameter;
    private String length;
    private String ratedLoad;
    private String deadWeight;
    private String locus;
    private String remark;

    /** d_rigging 设备配置字段 */
    private String safetyFactor;
    private String dynamicLoadFactor;
    private String reductionFactor;
}
