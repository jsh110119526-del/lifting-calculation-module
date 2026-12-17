package org.lifting.admin.service.impl;

import lombok.RequiredArgsConstructor;
import org.lifting.admin.domain.vo.DashboardStatisticsVo;
import org.lifting.admin.domain.vo.NameValueVo;
import org.lifting.admin.mapper.DashboardStatisticsMapper;
import org.lifting.admin.service.IDashboardStatisticsService;
import org.lifting.common.core.exception.ServiceException;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 首页统计 Service 实现。
 */
@Service
@RequiredArgsConstructor
public class DashboardStatisticsServiceImpl implements IDashboardStatisticsService {

    private final DashboardStatisticsMapper dashboardStatisticsMapper;

    /**
     * 按天返回在线用户 / 计算次数 / 方案生成数量。
     * 无数据的日期也返回，并补 0，方便前端直接绘制连续折线图。
     */
    @Override
    public List<DashboardStatisticsVo> queryOverview(LocalDateTime startTime, LocalDateTime endTime) {
        validateTimeRange(startTime, endTime);

        Map<LocalDate, DashboardStatisticsVo> dailyMap = new LinkedHashMap<>();

        LocalDate startDate = startTime.toLocalDate();
        LocalDate endDate = endTime.toLocalDate();
        for (LocalDate date = startDate; !date.isAfter(endDate); date = date.plusDays(1)) {
            DashboardStatisticsVo vo = new DashboardStatisticsVo();
            vo.setDate(date);
            vo.setOnlineUsers(0L);
            vo.setCalculationCount(0L);
            vo.setSchemeCount(0L);
            dailyMap.put(date, vo);
        }

        for (DashboardStatisticsVo item
                : dashboardStatisticsMapper.countOnlineUsersByDay(startTime, endTime)) {
            DashboardStatisticsVo target = dailyMap.get(item.getDate());
            if (target != null) {
                target.setOnlineUsers(item.getOnlineUsers() == null ? 0L : item.getOnlineUsers());
            }
        }

        for (DashboardStatisticsVo item
                : dashboardStatisticsMapper.countCalculationsByDay(startTime, endTime)) {
            DashboardStatisticsVo target = dailyMap.get(item.getDate());
            if (target != null) {
                target.setCalculationCount(
                    item.getCalculationCount() == null ? 0L : item.getCalculationCount()
                );
            }
        }

        for (DashboardStatisticsVo item
                : dashboardStatisticsMapper.countSchemesByDay(startTime, endTime)) {
            DashboardStatisticsVo target = dailyMap.get(item.getDate());
            if (target != null) {
                target.setSchemeCount(item.getSchemeCount() == null ? 0L : item.getSchemeCount());
            }
        }

        return new ArrayList<>(dailyMap.values());
    }

    @Override
    public List<NameValueVo> queryCalculationFrequency(LocalDateTime startTime, LocalDateTime endTime) {
        validateTimeRange(startTime, endTime);
        return dashboardStatisticsMapper.countCalculationFrequency(startTime, endTime);
    }

    private void validateTimeRange(LocalDateTime startTime, LocalDateTime endTime) {
        if (startTime == null || endTime == null) {
            throw new ServiceException("开始时间和结束时间不能为空");
        }
        if (startTime.isAfter(endTime)) {
            throw new ServiceException("开始时间不能晚于结束时间");
        }
    }
}
