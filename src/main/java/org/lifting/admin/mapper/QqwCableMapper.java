package org.lifting.admin.mapper;

import com.baomidou.mybatisplus.annotation.InterceptorIgnore;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.lifting.admin.domain.QqwSeries;
import org.lifting.admin.domain.vo.QqWCabledetailsVo;
import org.lifting.common.mybatis.core.mapper.BaseMapperPlus;

import java.util.List;

/** 钢丝绳参数查询 Mapper。 */
@Mapper
@InterceptorIgnore(tenantLine = "true")
public interface QqwCableMapper extends BaseMapperPlus<QqwSeries, QqWCabledetailsVo> {

    /** 按结构型号和公称抗拉强度查询钢丝绳参数。 */
    List<QqWCabledetailsVo> getCable3(
        @Param("type") String type,
        @Param("strength") String strength
    );
}
