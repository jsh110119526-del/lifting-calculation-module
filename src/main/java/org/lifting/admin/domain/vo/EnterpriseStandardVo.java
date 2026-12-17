package org.lifting.admin.domain.vo;

import io.github.linpeilie.annotations.AutoMapper;
import lombok.Data;
import org.lifting.admin.domain.EnterpriseStandard;
import org.lifting.common.translation.annotation.Translation;
import org.lifting.common.translation.constant.TransConstant;

import java.io.Serial;
import java.io.Serializable;
import java.util.Date;

/**
 * 企业标准查询结果
 */
@Data
@AutoMapper(target = EnterpriseStandard.class)
public class EnterpriseStandardVo implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    private Long id;
    private String title;
    private String detail;
    private String category;

    /** PDF 在 sys_oss 中的 oss_id */
    private Long pdfOssId;

    /**
     * PDF 可访问 URL。
     * 序列化时根据 pdfOssId 自动翻译，无需业务 Service 手写 sys_oss 查询。
     */
    @Translation(type = TransConstant.OSS_ID_TO_URL, mapper = "pdfOssId")
    private String pdfUrl;

    /** 封面图片在 sys_oss 中的 oss_id */
    private Long coverOssId;

    /** 封面图片可访问 URL */
    @Translation(type = TransConstant.OSS_ID_TO_URL, mapper = "coverOssId")
    private String coverUrl;

    /** 公共字段（来源于 TenantEntity/BaseEntity 对应数据库列） */
    private String tenantId;
    private Long createDept;
    private Long createBy;
    private Date createTime;
    private Long updateBy;
    private Date updateTime;
}
