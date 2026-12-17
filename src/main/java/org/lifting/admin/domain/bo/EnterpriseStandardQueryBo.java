package org.lifting.admin.domain.bo;

import lombok.Data;

/**
 * 企业标准查询参数
 */
@Data
public class EnterpriseStandardQueryBo {

    /** 题目模糊查询 */
    private String titleLike;

    /** 分类 */
    private String category;
}
