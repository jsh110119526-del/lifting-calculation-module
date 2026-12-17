package org.lifting.admin.domain.bo;

import lombok.Data;

/**
 * 标准文件查询参数
 */
@Data
public class StandardFileQueryBo {

    /** 标准代号前缀，例如：GB、SH、HG */
    private String standardPrefix;

    /** 分类，例如：起重机、吊具、索具 */
    private String category;

    /** 标准名称模糊（管理页可选） */
    private String standardNameLike;
}
