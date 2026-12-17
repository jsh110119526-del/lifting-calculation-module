package org.lifting.admin.service;

import org.lifting.admin.domain.bo.EnterpriseStandardQueryBo;
import org.lifting.admin.domain.bo.EnterpriseStandardSaveBo;
import org.lifting.admin.domain.vo.EnterpriseStandardVo;
import org.lifting.common.mybatis.core.page.PageQuery;
import org.lifting.common.mybatis.core.page.TableDataInfo;
import org.springframework.web.multipart.MultipartFile;

import java.util.Collection;
import java.util.List;

/**
 * 企业标准 Service（查询 + 管理）
 */
public interface IEnterpriseStandardService {

    /** 查询页：仅返回已上传 PDF 的记录 */
    TableDataInfo<EnterpriseStandardVo> queryList(EnterpriseStandardQueryBo bo, PageQuery pageQuery);

    /** 管理页：返回全部记录，包含尚未上传 PDF 的记录 */
    TableDataInfo<EnterpriseStandardVo> managePageList(EnterpriseStandardQueryBo bo, PageQuery pageQuery);

    /** 查询详情 */
    EnterpriseStandardVo getById(Long id);

    /** 新增基本信息 */
    Long insertRecord(EnterpriseStandardSaveBo bo);

    /** 修改基本信息 */
    void updateRecord(EnterpriseStandardSaveBo bo);

    /** 上传/替换 PDF，上传成功后回写 pdfOssId */
    void replacePdfFile(Long id, MultipartFile pdf);

    /** 上传/替换封面图片，上传成功后回写 coverOssId */
    void replaceCover(Long id, MultipartFile cover);

    /** 批量删除 */
    Boolean deleteWithValidByIds(Collection<Long> ids, Boolean isValid);

    /** 查询分类下拉项 */
    List<String> queryCategories();
}
