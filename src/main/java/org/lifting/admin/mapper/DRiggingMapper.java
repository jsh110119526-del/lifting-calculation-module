package org.lifting.admin.mapper;

import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.lifting.admin.domain.DRigging;
import org.lifting.admin.domain.vo.RiggingOptionVo;
import org.lifting.admin.domain.vo.DRiggingVo;
import org.lifting.common.mybatis.core.mapper.BaseMapperPlus;

import java.util.List;

/**
 * 索具配置Mapper接口
 *
 * @author Lifting
 * @date 2026-06-24
 */
public interface DRiggingMapper extends BaseMapperPlus<DRigging, DRiggingVo> {

    @Select("""
        SELECT
            f.id AS value,
            f.type AS label,
            r.id AS rigging_id,
            r.device_id,
            r.rig_position,
            f.type,
            f.rig_mode,
            f.core_type,
            f.diameter,
            f.length,
            f.rated_load,
            f.dead_weight,
            f.locus,
            f.remark,
            r.safety_factor,
            r.dynamic_load_factor,
            r.reduction_factor
        FROM yly_cloud.d_finishedrig f
        LEFT JOIN yly_cloud.d_rigging r
          ON r.finishedrig_id = f.id
         AND r.device_id = #{deviceId}
         AND (#{rigPosition} IS NULL OR r.rig_position = #{rigPosition})
         AND r.del_flag = 0
        WHERE f.del_flag = 0
        ORDER BY f.rig_mode, f.core_type, f.diameter
        """)
    List<RiggingOptionVo> selectOptions(@Param("deviceId") Integer deviceId,
                                         @Param("rigPosition") String rigPosition);
}
