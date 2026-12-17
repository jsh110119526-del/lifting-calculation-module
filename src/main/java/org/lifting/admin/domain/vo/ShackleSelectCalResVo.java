package org.lifting.admin.domain.vo;

import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/** 卸扣计算书导出数据。 */
@Data
public class ShackleSelectCalResVo implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    private String liftingMassG;
    private String dynamicLoadFactorKd;
    private String unevenFactorKu;
    private String liftingPointCountN;
    private String angle;
    private String singleShackleLoadT;
    private String brandName;
    private String seriesName;
    private String productName;
    private String ratedLoad;
}
