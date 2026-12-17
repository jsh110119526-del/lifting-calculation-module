package org.lifting.admin.service;

import org.lifting.admin.domain.bo.ShaftLiftingLugBo;
import org.lifting.admin.domain.vo.CalcResultVo;
import org.lifting.admin.domain.vo.ShaftLiftingLugCalResVo;

/**
 * 轴式吊耳（AXA/AXB/AXC）计算 Service。
 */
public interface IShaftLiftingLugService {

    /**
     * 页面计算，返回分步骤校核结果。
     */
    CalcResultVo calculate(ShaftLiftingLugBo bo);

    /**
     * 计算书导出，返回全部模板占位符结果。
     */
    ShaftLiftingLugCalResVo calculateForExport(ShaftLiftingLugBo bo);
}
