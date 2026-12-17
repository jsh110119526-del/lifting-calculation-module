package org.lifting.admin.service;

import org.lifting.admin.domain.bo.StandardBatchImportBo;
import org.lifting.admin.domain.bo.StandardFileQueryBo;
import org.lifting.admin.domain.bo.StandardFileSaveBo;
import org.lifting.admin.domain.vo.StandardBatchImportVo;
import org.lifting.admin.domain.vo.StandardFileVo;
import org.lifting.admin.domain.vo.StandardFilterOptionsVo;
import org.lifting.common.mybatis.core.page.PageQuery;
import org.lifting.common.mybatis.core.page.TableDataInfo;
import org.springframework.web.multipart.MultipartFile;

import java.util.Collection;

/**
 * 标准文件 Service（查询 + 管理）
 */
public interface IStandardFileService {

    /**
     * 查询页面第一行标准前缀和第二行分类。
     */
    StandardFilterOptionsVo queryOptions();

    /**
     * 标准查询页：根据标准前缀和分类分页查询已上传 PDF 的卡片列表。
     */
    TableDataInfo<StandardFileVo> queryList(StandardFileQueryBo bo, PageQuery pageQuery);

    /**
     * 管理页：分页查询全部标准（不限定 pdfOssId），含未上传文件的记录。
     */
    TableDataInfo<StandardFileVo> managePageList(StandardFileQueryBo bo, PageQuery pageQuery);

    /**
     * 管理页：查询单条记录详情。
     */
    StandardFileVo getById(Long id);

    /**
     * 管理页：新增一条标准记录。可选同时上传 PDF / 封面（内部走 OSS）。
     * MultipartFile 参数兼容旧签名，传 null 表示仅插入基本字段。
     */
    Long insertWithFile(StandardFileSaveBo bo, MultipartFile pdf, MultipartFile cover);

    /**
     * 管理页：修改记录基本字段。
     */
    void updateRecord(StandardFileSaveBo bo);

    /**
     * 管理页：替换 PDF（multipart 上传，内部走 OSS）。
     */
    void replacePdfFile(Long id, MultipartFile pdf);

    /**
     * 管理页：替换封面（multipart 上传，内部走 OSS）。
     */
    void replaceCover(Long id, MultipartFile cover);

    /**
     * 已废弃：URL 替换链路下线，改走 multipart 上传 + OSS。
     * 保留仅为兼容旧调用方；调用将抛出 ServiceException 提示改用 upload-pdf/upload-cover。
     */
    @Deprecated
    void applyReplaceUrl(Long id, String url, int fileKind);

    /**
     * 管理页：批量删除记录（不清理 OSS 上的资源文件，按需另开清理接口）。
     */
    Boolean deleteWithValidByIds(Collection<Long> ids, Boolean isValid);

    /**
     * 从本地目录批量导入标准文档：扫描 pdfDir 下的 PDF，按标准代号归一化后与
     * yly_standard_query 记录匹配，封面从 coverDir 按 PDF 同名文件查找。
     * PDF/封面由管理员预先放到服务器本地目录，接口逐条调 Dubbo 上传到 OSS
     * 并写回 {@code pdfOssId/coverOssId}。
     * <p>
     * dryRun=true 时仅返回匹配预览，不上传、不写库。
     *
     * @param bo 批量导入参数（pdfDir / coverDir / dryRun）
     * @return 匹配与导入结果报告
     */
    StandardBatchImportVo batchImportFromLocal(StandardBatchImportBo bo);
}
