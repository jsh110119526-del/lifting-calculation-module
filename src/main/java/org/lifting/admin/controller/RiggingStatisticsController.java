package org.lifting.admin.controller;

import lombok.RequiredArgsConstructor;
import org.lifting.admin.domain.vo.NameValueVo;
import org.lifting.admin.service.IRiggingStatisticsService;
import org.lifting.common.core.domain.R;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@Validated
@RestController
@RequiredArgsConstructor
@RequestMapping("/rigging-statistics")
public class RiggingStatisticsController {

    private final IRiggingStatisticsService riggingStatisticsService;

    /**
     * 每种吊索具的数量。
     */
    @GetMapping("/type-count")
    public R<List<NameValueVo>> typeCount() {
        return R.ok(riggingStatisticsService.countByRiggingType());
    }

    /**
     * 每个品牌下的吊索具总数量。
     * 同一品牌会汇总卸扣、平衡梁、成品索具三类数据。
     */
    @GetMapping("/brand-count")
    public R<List<NameValueVo>> brandCount() {
        return R.ok(riggingStatisticsService.countByBrand());
    }
}
