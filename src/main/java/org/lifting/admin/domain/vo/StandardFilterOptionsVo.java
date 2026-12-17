package org.lifting.admin.domain.vo;

import lombok.Data;

import java.util.List;

/**
 * 标准查询页面筛选项
 */
@Data
public class StandardFilterOptionsVo {

    /** 第一行：标准代号前缀，例如 GB、SH、HG */
    private List<String> standardPrefixes;

    /** 第二行：分类，例如 起重机、吊具、索具 */
    private List<String> categories;
}
