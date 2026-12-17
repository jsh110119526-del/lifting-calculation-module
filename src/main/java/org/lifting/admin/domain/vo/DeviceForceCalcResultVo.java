package org.lifting.admin.domain.vo;

import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;

/**
 * 设备受力计算接口返回结果。
 * 在公共验算结果的基础上增加提升角—吊装力列表，供页面中间表格直接展示。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class DeviceForceCalcResultVo extends CalcResultVo implements Serializable {
    @Serial
    private static final long serialVersionUID = 1L;

    private List<DeviceForceAngleVo> tandFList = new ArrayList<>();
}
