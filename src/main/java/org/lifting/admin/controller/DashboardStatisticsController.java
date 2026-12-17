package org.lifting.admin.controller;

import lombok.RequiredArgsConstructor;
import org.lifting.admin.domain.vo.DashboardStatisticsVo;
import org.lifting.admin.domain.vo.NameValueVo;
import org.lifting.admin.service.IDashboardStatisticsService;
import org.lifting.common.core.domain.R;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 首页统计接口。
 */
@Validated
@RestController
@RequiredArgsConstructor
@RequestMapping("/dashboard-statistics")
public class DashboardStatisticsController {

    private final IDashboardStatisticsService dashboardStatisticsService;

    /**
     * 在线用户 / 计算次数 / 方案生成，按天返回。
     */
    @GetMapping("/overview")
    public R<List<DashboardStatisticsVo>> overview(
            @RequestParam("startTime")
            @DateTimeFormat(pattern = "yyyy-MM-dd HH:mm:ss")
            LocalDateTime startTime,
            @RequestParam("endTime")
            @DateTimeFormat(pattern = "yyyy-MM-dd HH:mm:ss")
            LocalDateTime endTime) {
        return R.ok(dashboardStatisticsService.queryOverview(startTime, endTime));
    }

    /**
     * 计算模块使用频率。
     *
     * 返回示例：
     * [
     *   {"name":"吊耳校核","value":12},
     *   {"name":"设备受力计算","value":8}
     * ]
     */
    @GetMapping("/calculation-frequency")
    public R<List<NameValueVo>> calculationFrequency(
            @RequestParam("startTime")
            @DateTimeFormat(pattern = "yyyy-MM-dd HH:mm:ss")
            LocalDateTime startTime,
            @RequestParam("endTime")
            @DateTimeFormat(pattern = "yyyy-MM-dd HH:mm:ss")
            LocalDateTime endTime) {
        return R.ok(dashboardStatisticsService.queryCalculationFrequency(startTime, endTime));
    }
}
