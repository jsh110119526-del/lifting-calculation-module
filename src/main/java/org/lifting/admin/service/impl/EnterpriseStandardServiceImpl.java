package org.lifting.admin.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.apache.dubbo.config.annotation.DubboReference;
import org.lifting.admin.domain.EnterpriseStandard;
import org.lifting.admin.domain.bo.EnterpriseStandardQueryBo;
import org.lifting.admin.domain.bo.EnterpriseStandardSaveBo;
import org.lifting.admin.domain.vo.EnterpriseStandardVo;
import org.lifting.admin.mapper.EnterpriseStandardMapper;
import org.lifting.admin.service.IEnterpriseStandardService;
import org.lifting.common.core.enums.OssFileType;
import org.lifting.common.core.exception.ServiceException;
import org.lifting.common.mybatis.core.page.PageQuery;
import org.lifting.common.mybatis.core.page.TableDataInfo;
import org.lifting.resource.api.RemoteFileService;
import org.lifting.resource.api.domain.RemoteFile;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.Collection;
import java.util.List;

/**
 * 企业标准 Service 实现
 */
@Slf4j
@RequiredArgsConstructor
@Service
public class EnterpriseStandardServiceImpl implements IEnterpriseStandardService {

    private final EnterpriseStandardMapper enterpriseStandardMapper;

    @DubboReference(timeout = 600000, retries = 1)
    private final RemoteFileService remoteFileService;

    @Override
    public TableDataInfo<EnterpriseStandardVo> queryList(EnterpriseStandardQueryBo bo, PageQuery pageQuery) {
        EnterpriseStandardQueryBo queryBo = bo == null ? new EnterpriseStandardQueryBo() : bo;

        LambdaQueryWrapper<EnterpriseStandard> lqw = Wrappers.lambdaQuery();
        lqw.like(StringUtils.isNotBlank(queryBo.getTitleLike()),
                EnterpriseStandard::getTitle, queryBo.getTitleLike())
            .eq(StringUtils.isNotBlank(queryBo.getCategory()),
                EnterpriseStandard::getCategory, queryBo.getCategory())
            // 查询页只展示已经有 PDF 的数据
            .isNotNull(EnterpriseStandard::getPdfOssId)
            .orderByDesc(EnterpriseStandard::getCreateTime)
            .orderByDesc(EnterpriseStandard::getId);

        Page<EnterpriseStandardVo> page =
            enterpriseStandardMapper.selectVoPage(pageQuery.build(), lqw);
        return TableDataInfo.build(page);
    }

    @Override
    public TableDataInfo<EnterpriseStandardVo> managePageList(EnterpriseStandardQueryBo bo, PageQuery pageQuery) {
        EnterpriseStandardQueryBo queryBo = bo == null ? new EnterpriseStandardQueryBo() : bo;

        LambdaQueryWrapper<EnterpriseStandard> lqw = Wrappers.lambdaQuery();
        lqw.like(StringUtils.isNotBlank(queryBo.getTitleLike()),
                EnterpriseStandard::getTitle, queryBo.getTitleLike())
            .eq(StringUtils.isNotBlank(queryBo.getCategory()),
                EnterpriseStandard::getCategory, queryBo.getCategory())
            .orderByDesc(EnterpriseStandard::getCreateTime)
            .orderByDesc(EnterpriseStandard::getId);

        Page<EnterpriseStandardVo> page =
            enterpriseStandardMapper.selectVoPage(pageQuery.build(), lqw);
        return TableDataInfo.build(page);
    }

    @Override
    public EnterpriseStandardVo getById(Long id) {
        if (id == null) {
            throw new ServiceException("ID 不能为空");
        }
        EnterpriseStandardVo vo = enterpriseStandardMapper.selectVoById(id);
        if (vo == null) {
            throw new ServiceException("企业标准不存在: id=" + id);
        }
        return vo;
    }

    @Override
    public Long insertRecord(EnterpriseStandardSaveBo bo) {
        if (bo == null) {
            throw new ServiceException("表单数据不能为空");
        }

        EnterpriseStandard entity = new EnterpriseStandard();
        entity.setTitle(bo.getTitle());
        entity.setDetail(bo.getDetail());
        entity.setCategory(bo.getCategory());

        if (enterpriseStandardMapper.insert(entity) != 1) {
            throw new ServiceException("新增企业标准失败");
        }
        return entity.getId();
    }

    @Override
    public void updateRecord(EnterpriseStandardSaveBo bo) {
        if (bo == null || bo.getId() == null) {
            throw new ServiceException("ID 不能为空");
        }

        EnterpriseStandard exist = enterpriseStandardMapper.selectById(bo.getId());
        if (exist == null) {
            throw new ServiceException("企业标准不存在: id=" + bo.getId());
        }

        exist.setTitle(bo.getTitle());
        exist.setDetail(bo.getDetail());
        exist.setCategory(bo.getCategory());

        if (enterpriseStandardMapper.updateById(exist) != 1) {
            throw new ServiceException("企业标准修改失败");
        }
    }

    @Override
    public void replacePdfFile(Long id, MultipartFile pdf) {
        if (id == null) {
            throw new ServiceException("ID 不能为空");
        }
        if (pdf == null || pdf.isEmpty()) {
            throw new ServiceException("PDF 文件不能为空");
        }

        EnterpriseStandard exist = enterpriseStandardMapper.selectById(id);
        if (exist == null) {
            throw new ServiceException("企业标准不存在: id=" + id);
        }

        Long ossId = uploadToOss(pdf);
        exist.setPdfOssId(ossId);

        if (enterpriseStandardMapper.updateById(exist) != 1) {
            throw new ServiceException("PDF ossId 写回失败");
        }
    }

    @Override
    public void replaceCover(Long id, MultipartFile cover) {
        if (id == null) {
            throw new ServiceException("ID 不能为空");
        }
        if (cover == null || cover.isEmpty()) {
            throw new ServiceException("封面图片不能为空");
        }

        EnterpriseStandard exist = enterpriseStandardMapper.selectById(id);
        if (exist == null) {
            throw new ServiceException("企业标准不存在: id=" + id);
        }

        Long ossId = uploadCoverToOss(cover);
        exist.setCoverOssId(ossId);

        if (enterpriseStandardMapper.updateById(exist) != 1) {
            throw new ServiceException("封面 ossId 写回失败");
        }
    }

    @Override
    public Boolean deleteWithValidByIds(Collection<Long> ids, Boolean isValid) {
        if (ids == null || ids.isEmpty()) {
            return Boolean.FALSE;
        }
        // 与现有标准文件管理保持一致：删除业务记录，不级联删除 OSS 对象。
        return enterpriseStandardMapper.deleteByIds(ids) > 0;
    }

    @Override
    public List<String> queryCategories() {
        LambdaQueryWrapper<EnterpriseStandard> lqw = Wrappers.lambdaQuery();
        lqw.select(EnterpriseStandard::getCategory)
            .isNotNull(EnterpriseStandard::getCategory)
            .groupBy(EnterpriseStandard::getCategory)
            .orderByAsc(EnterpriseStandard::getCategory);

        return enterpriseStandardMapper.selectList(lqw).stream()
            .map(EnterpriseStandard::getCategory)
            .filter(StringUtils::isNotBlank)
            .distinct()
            .toList();
    }

    /** 上传 PDF 到 OSS，返回 sys_oss 的 ossId */
    private Long uploadToOss(MultipartFile file) {
        return uploadFileToOss(file, "enterprise-standard.pdf", "application/pdf");
    }

    /** 上传封面图片到 OSS，返回 sys_oss 的 ossId */
    private Long uploadCoverToOss(MultipartFile file) {
        return uploadFileToOss(file, "enterprise-standard-cover.bin", "application/octet-stream");
    }

    private Long uploadFileToOss(MultipartFile file, String defaultName, String defaultContentType) {
        byte[] bytes;
        String originalName;
        String contentType;

        try {
            bytes = file.getBytes();
            originalName = file.getOriginalFilename();
            contentType = file.getContentType();
        } catch (IOException e) {
            throw new ServiceException("读取上传文件失败: " + e.getMessage());
        }

        if (StringUtils.isBlank(originalName)) {
            originalName = defaultName;
        }
        if (StringUtils.isBlank(contentType)) {
            contentType = defaultContentType;
        }

        try {
            RemoteFile remoteFile = remoteFileService.upload(
                originalName,
                originalName,
                contentType,
                bytes,
                OssFileType.STANDARD_DOC.getCode()
            );

            if (remoteFile == null || remoteFile.getOssId() == null) {
                throw new ServiceException("OSS 上传未返回 ossId");
            }

            log.info("企业标准文件上传成功: name={}, size={}B, ossId={}",
                originalName, bytes.length, remoteFile.getOssId());
            return remoteFile.getOssId();
        } catch (ServiceException e) {
            throw e;
        } catch (Exception e) {
            log.error("企业标准文件 OSS 上传失败: name={}", originalName, e);
            throw new ServiceException("OSS 上传失败: " + e.getMessage());
        }
    }

}
