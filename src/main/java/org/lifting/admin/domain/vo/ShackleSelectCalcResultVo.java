package org.lifting.admin.domain.vo;

import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.util.List;

/** 卸扣选型计算结果。 */
@Data
public class ShackleSelectCalcResultVo implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 整体是否通过：0 未通过，1 通过，2 仅信息 */
    private Integer passed;

    /** 与计算书一致的公式步骤 */
    private List<CalcStepVo> steps;

    /** 卸扣与水平面的夹角 */
    private String angle;

    /** 单个卸扣计算载荷 T（t） */
    private String singleShackleLoadT;
}
