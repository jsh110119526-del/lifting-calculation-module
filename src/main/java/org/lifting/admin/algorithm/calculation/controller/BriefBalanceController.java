package org.lifting.admin.algorithm.calculation.controller;

import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.lifting.admin.algorithm.calculation.service.IBriefBalanceService;
import org.lifting.admin.domain.bo.BriefBalanceBo;
import org.lifting.admin.domain.vo.BriefBalanceCalcResultVo;
import org.lifting.admin.domain.vo.BriefBalanceVo;
import org.lifting.admin.util.DocExportUtil;
import org.lifting.common.core.domain.R;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 简易平衡梁接口。
 * <p>
 */
@Validated
@RestController
@RequiredArgsConstructor
@RequestMapping("/briefBalance")
public class BriefBalanceController {

    private final IBriefBalanceService briefBalanceService;

    /** 钢管外径下拉（产品规格库） */
    @PostMapping("/diameter")
    public List<String> listDiameters() {
        return briefBalanceService.listPipeDiameters();
    }

    /** 按外径联动壁厚下拉 */
    @PostMapping("/thickness")
    public List<String> listThicknesses(@RequestBody(required = false) Map<String, String> body) {
        String diameter = body == null ? null : body.get("diameter");
        return briefBalanceService.listPipeThicknesses(diameter);
    }

    /**
     * 按已选钢管校核，返回公式步骤。
     * 请求体需包含额定载荷等参数，以及 pipeDiameter、pipeThickness。
     */
    @PostMapping("/calculate")
    public R<BriefBalanceCalcResultVo> calculate(@RequestBody BriefBalanceBo bo) {
        return R.ok(briefBalanceService.calculateSteps(bo));
    }

    /** 兼容旧推荐列表接口 */
    @PostMapping("/recommend")
    public R<List<BriefBalanceVo>> recommend(@RequestBody BriefBalanceBo bo) {
        return R.ok(briefBalanceService.calculate(bo));
    }

    /**
     * 下载选定钢管对应的计算书。
     * 请求体除计算参数外，还要传 pipeDiameter、pipeThickness。
     */
    @PostMapping("/download")
    public void download(HttpServletResponse response, @RequestBody BriefBalanceBo bo) throws Exception {
        byte[] document = briefBalanceService.download(bo);
        DocExportUtil.exportWord(response, document, "吊装平衡梁设计计算书_");
    }
}
