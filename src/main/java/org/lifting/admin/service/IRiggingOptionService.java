package org.lifting.admin.service;

import org.lifting.admin.domain.vo.RiggingOptionVo;

import java.util.List;

public interface IRiggingOptionService {

    List<RiggingOptionVo> queryOptions(Integer deviceId, String rigPosition);
}
