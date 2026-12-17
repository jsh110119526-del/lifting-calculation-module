package org.lifting.admin.service.impl;

import lombok.RequiredArgsConstructor;
import org.lifting.admin.domain.vo.RiggingOptionVo;
import org.lifting.admin.mapper.DRiggingMapper;
import org.lifting.admin.service.IRiggingOptionService;
import org.springframework.stereotype.Service;

import java.util.List;

@RequiredArgsConstructor
@Service
public class RiggingOptionServiceImpl implements IRiggingOptionService {

    private final DRiggingMapper dRiggingMapper;

    @Override
    public List<RiggingOptionVo> queryOptions(Integer deviceId, String rigPosition) {
        return dRiggingMapper.selectOptions(deviceId, rigPosition);
    }
}
