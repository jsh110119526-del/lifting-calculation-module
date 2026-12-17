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
 * 标准查询对象 yly_standard_query
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("yly_standard_query")
public class StandardFile extends TenantEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 主键ID（库表 id 为 AUTO_INCREMENT，MP 走 AUTO 即可由 MySQL 自增） */
    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    /** 分类，例如：起重机、吊具、索具、地锚 */
    private String category;

    /** 标准名称 */
    private String standardName;

    /** 标准代号 */
    private String standardCode;

    /**
     * 标准 PDF 在 sys_oss 的 oss_id（OssFileType=8）。
     * 字段名与列名一致：java {@code pdfOssId} ↔ column {@code pdf_oss_id}，
     * 依赖 MyBatis-Plus 全局 {@code mapUnderscoreToCamelCase=true} 自动映射。
     * VO 端通过 {@code @Translation(OSS_ID_TO_URL, mapper="pdfOssId")} 翻译成可访问 URL。
     */
    private Long pdfOssId;

    /**
     * 标准封面在 sys_oss 的 oss_id（OssFileType=8）。
     * 字段名与列名一致：java {@code coverOssId} ↔ column {@code cover_oss_id}。
     */
    private Long coverOssId;

    /** 删除标志 */
    @TableLogic
    private Integer delFlag;
}