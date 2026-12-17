package org.lifting.admin.service;

import org.lifting.admin.domain.vo.NameValueVo;

import java.util.List;

public interface IRiggingStatisticsService {

    /**
     * 每种吊索具数量。
     */
    List<NameValueVo> countByRiggingType();

    /**
     * 每个品牌下的吊索具总数量。
     * 会汇总卸扣、平衡梁、成品索具三类数据。
     */
    List<NameValueVo> countByBrand();
}
