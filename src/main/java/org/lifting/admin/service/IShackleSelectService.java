package org.lifting.admin.service;

import org.lifting.admin.domain.bo.ShackleSelectBo;
import org.lifting.admin.domain.vo.ShackleSelectCalResVo;
import org.lifting.admin.domain.vo.ShackleSelectCalcResultVo;

/** 卸扣选型计算服务。 */
public interface IShackleSelectService {

    ShackleSelectCalcResultVo calculate(ShackleSelectBo bo);

    ShackleSelectCalResVo calculateForExport(ShackleSelectBo bo);
}
