package org.lifting.admin.domain.vo;

import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDate;

/**
 * 首页按日统计数据。
 */
@Data
public class DashboardStatisticsVo implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 统计日期 */
    private LocalDate date;

    /** 当天成功登录记录数 */
    private Long onlineUsers;

    /** 当天成功执行的计算接口次数 */
    private Long calculationCount;

    /** 当天生成的整体吊装方案数量 */
    private Long schemeCount;
}
