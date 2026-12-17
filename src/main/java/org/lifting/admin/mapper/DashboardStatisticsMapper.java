package org.lifting.admin.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.lifting.admin.domain.vo.DashboardStatisticsVo;
import org.lifting.admin.domain.vo.NameValueVo;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 首页统计 Mapper。
 */
@Mapper
public interface DashboardStatisticsMapper {

    /**
     * 按天统计成功登录记录数。
     */
    @Select("""
        SELECT CAST(login_time AS DATE) AS date,
               COUNT(*) AS online_users
        FROM yly_sys_logininfor
        WHERE login_time BETWEEN #{startTime} AND #{endTime}
          AND status = '0'
        GROUP BY CAST(login_time AS DATE)
        ORDER BY CAST(login_time AS DATE)
        """)
    List<DashboardStatisticsVo> countOnlineUsersByDay(
        @Param("startTime") LocalDateTime startTime,
        @Param("endTime") LocalDateTime endTime
    );

    /**
     * 按天统计成功执行的计算接口次数。
     */
    @Select("""
        SELECT CAST(oper_time AS DATE) AS date,
               COUNT(*) AS calculation_count
        FROM yly_sys_oper_log
        WHERE oper_time BETWEEN #{startTime} AND #{endTime}
          AND status = 0
          AND oper_url LIKE '%/calculate%'
        GROUP BY CAST(oper_time AS DATE)
        ORDER BY CAST(oper_time AS DATE)
        """)
    List<DashboardStatisticsVo> countCalculationsByDay(
        @Param("startTime") LocalDateTime startTime,
        @Param("endTime") LocalDateTime endTime
    );

    /**
     * 按天统计有效的整体吊装方案输出历史数量。
     */
    @Select("""
        SELECT CAST(create_time AS DATE) AS date,
               COUNT(*) AS scheme_count
        FROM overall_hoisting_scheme_output
        WHERE create_time BETWEEN #{startTime} AND #{endTime}
          AND del_flag = 0
        GROUP BY CAST(create_time AS DATE)
        ORDER BY CAST(create_time AS DATE)
        """)
    List<DashboardStatisticsVo> countSchemesByDay(
        @Param("startTime") LocalDateTime startTime,
        @Param("endTime") LocalDateTime endTime
    );

    /**
     * 按计算模块统计使用频率。
     * title 来自各计算接口的 @Log(title = "...")。
     */
    @Select("""
        SELECT title AS name, COUNT(*) AS value
        FROM yly_sys_oper_log
        WHERE oper_time BETWEEN #{startTime} AND #{endTime}
          AND status = 0
          AND oper_url LIKE '%/calculate%'
          AND title IS NOT NULL
          AND title <> ''
        GROUP BY title
        ORDER BY COUNT(*) DESC, title ASC
        """)
    List<NameValueVo> countCalculationFrequency(
        @Param("startTime") LocalDateTime startTime,
        @Param("endTime") LocalDateTime endTime
    );
}
