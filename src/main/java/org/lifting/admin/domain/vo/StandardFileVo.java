package org.lifting.admin.domain.vo;

import io.github.linpeilie.annotations.AutoMapper;
import lombok.Data;
import org.lifting.admin.domain.StandardFile;
import org.lifting.common.translation.annotation.Translation;
import org.lifting.common.translation.constant.TransConstant;

import java.io.Serial;
import java.io.Serializable;

/**
 * 标准文件查询结果
 */
@Data
@AutoMapper(target = StandardFile.class)
public class StandardFileVo implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    private Long id;
    private String category;
    private String standardName;
    private String standardCode;

    /**
     * 标准 PDF 在 sys_oss 的 oss_id（OssFileType=8）
     */
    private Long pdfOssId;

    /**
     * 标准 PDF 浏览器可访问 URL（OSS 公开桶直链 / 私有桶 1h 签名 URL）。
     * 由 {@link Translation} 在序列化时根据 {@link #pdfOssId} 自动翻译得到。
     */
    @Translation(type = TransConstant.OSS_ID_TO_URL, mapper = "pdfOssId")
    private String pdfUrl;

    /**
     * 标准封面在 sys_oss 的 oss_id（OssFileType=8）
     */
    private Long coverOssId;

    /**
     * 标准封面浏览器可访问 URL。由 {@link Translation} 在序列化时根据 {@link #coverOssId} 自动翻译得到。
     */
    @Translation(type = TransConstant.OSS_ID_TO_URL, mapper = "coverOssId")
    private String coverUrl;
}