package org.lifting.admin.algorithm.calculation.service;

import org.lifting.admin.domain.bo.BriefBalanceBo;
import org.lifting.admin.domain.vo.BriefBalanceCalcResultVo;
import org.lifting.admin.domain.vo.BriefBalanceVo;

import java.util.List;

/** 简易平衡梁计算服务。 */
public interface IBriefBalanceService {

    /** 钢管外径列表（产品库规格） */
    List<String> listPipeDiameters();

    /** 按外径联动壁厚列表 */
    List<String> listPipeThicknesses(String diameter);

    /**
     * 兼容旧逻辑：按载荷推荐钢管列表。
     */
    List<BriefBalanceVo> calculate(BriefBalanceBo bo);

    /**
     * 按已选钢管校核，返回公式步骤。
     */
    BriefBalanceCalcResultVo calculateSteps(BriefBalanceBo bo);

    /** 根据选定钢管生成计算书。 */
    byte[] download(BriefBalanceBo bo) throws Exception;
}
