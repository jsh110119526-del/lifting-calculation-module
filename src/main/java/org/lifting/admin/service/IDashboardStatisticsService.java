package org.lifting.admin.service;

import org.lifting.admin.domain.vo.DashboardStatisticsVo;
import org.lifting.admin.domain.vo.NameValueVo;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 首页统计 Service。
 */
public interface IDashboardStatisticsService {

    /**
     * 在线用户 / 计算次数 / 方案生成，按天返回。
     */
    List<DashboardStatisticsVo> queryOverview(LocalDateTime startTime, LocalDateTime endTime);

    /**
     * 查询计算模块使用频率。
     */
    List<NameValueVo> queryCalculationFrequency(LocalDateTime startTime, LocalDateTime endTime);
}
