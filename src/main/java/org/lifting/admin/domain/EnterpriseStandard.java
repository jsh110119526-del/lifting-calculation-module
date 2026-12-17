package org.lifting.admin.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.EqualsAndHashCode;
import org.lifting.common.tenant.core.TenantEntity;

import java.io.Serial;

/**
 * 企业标准对象 yly_enterprise_standard
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("yly_enterprise_standard")
public class EnterpriseStandard extends TenantEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 主键ID */
    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    /** 题目 */
    private String title;

    /** 详细 */
    private String detail;

    /** 分类 */
    private String category;

    /** PDF 在 sys_oss 中的 oss_id */
    private Long pdfOssId;

    /** 封面图片在 sys_oss 中的 oss_id */
    private Long coverOssId;

    /** 删除标志 */
    @TableLogic
    private Integer delFlag;
}
