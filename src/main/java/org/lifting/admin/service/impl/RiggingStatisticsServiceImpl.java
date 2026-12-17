package org.lifting.admin.service.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import lombok.RequiredArgsConstructor;
import org.apache.commons.lang3.StringUtils;
import org.lifting.admin.domain.DBalancebeam;
import org.lifting.admin.domain.DFinishedrig;
import org.lifting.admin.domain.DShacledata;
import org.lifting.admin.domain.vo.NameValueVo;
import org.lifting.admin.mapper.DBalancebeamMapper;
import org.lifting.admin.mapper.DFinishedrigMapper;
import org.lifting.admin.mapper.DShacledataMapper;
import org.lifting.admin.service.IRiggingStatisticsService;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class RiggingStatisticsServiceImpl implements IRiggingStatisticsService {

    private final DShacledataMapper dShacledataMapper;
    private final DBalancebeamMapper dBalancebeamMapper;
    private final DFinishedrigMapper dFinishedrigMapper;

    @Override
    public List<NameValueVo> countByRiggingType() {
        Long shackleCount = dShacledataMapper.selectCount(
            Wrappers.<DShacledata>lambdaQuery()
        );
        Long balanceBeamCount = dBalancebeamMapper.selectCount(
            Wrappers.<DBalancebeam>lambdaQuery()
        );
        Long finishedRigCount = dFinishedrigMapper.selectCount(
            Wrappers.<DFinishedrig>lambdaQuery()
        );

        return List.of(
            new NameValueVo("卸扣", shackleCount),
            new NameValueVo("平衡梁", balanceBeamCount),
            new NameValueVo("成品索具", finishedRigCount)
        );
    }

    @Override
    public List<NameValueVo> countByBrand() {
        Map<String, Long> countMap = new LinkedHashMap<>();

        // 卸扣品牌
        dShacledataMapper.selectObjs(
            Wrappers.<DShacledata>lambdaQuery()
                .select(DShacledata::getCompany)
                .isNotNull(DShacledata::getCompany)
        ).stream()
            .map(String::valueOf)
            .filter(StringUtils::isNotBlank)
            .forEach(company -> countMap.merge(company, 1L, Long::sum));

        // 平衡梁品牌
        dBalancebeamMapper.selectObjs(
            Wrappers.<DBalancebeam>lambdaQuery()
                .select(DBalancebeam::getCompany)
                .isNotNull(DBalancebeam::getCompany)
        ).stream()
            .map(String::valueOf)
            .filter(StringUtils::isNotBlank)
            .forEach(company -> countMap.merge(company, 1L, Long::sum));

        // 成品索具品牌
        dFinishedrigMapper.selectObjs(
            Wrappers.<DFinishedrig>lambdaQuery()
                .select(DFinishedrig::getCompany)
                .isNotNull(DFinishedrig::getCompany)
        ).stream()
            .map(String::valueOf)
            .filter(StringUtils::isNotBlank)
            .forEach(company -> countMap.merge(company, 1L, Long::sum));

        return countMap.entrySet().stream()
            .map(entry -> new NameValueVo(entry.getKey(), entry.getValue()))
            .toList();
    }
}
