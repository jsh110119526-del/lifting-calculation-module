package org.lifting.admin.service.impl;

import cn.hutool.core.io.FileUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.apache.dubbo.config.annotation.DubboReference;
import org.lifting.admin.domain.StandardFile;
import org.lifting.admin.domain.bo.StandardBatchImportBo;
import org.lifting.admin.domain.bo.StandardFileQueryBo;
import org.lifting.admin.domain.bo.StandardFileSaveBo;
import org.lifting.admin.domain.vo.StandardBatchImportVo;
import org.lifting.admin.domain.vo.StandardFileVo;
import org.lifting.admin.domain.vo.StandardFilterOptionsVo;
import org.lifting.admin.mapper.StandardFileMapper;
import org.lifting.admin.service.IStandardFileService;
import org.lifting.common.core.enums.OssFileType;
import org.lifting.common.core.exception.ServiceException;
import org.lifting.common.mybatis.core.page.PageQuery;
import org.lifting.common.mybatis.core.page.TableDataInfo;
import org.lifting.resource.api.RemoteFileService;
import org.lifting.resource.api.domain.RemoteFile;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.Semaphore;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * 标准文件管理服务。
 *
 * <p>统一走 OSS 链路：
 * <ul>
 *   <li>新增/替换 PDF/封面：直接调 {@link RemoteFileService#upload} 上传到 OSS，库表存 {@code pdfOssId/coverOssId}。</li>
 *   <li>批量导入：扫描本地目录 → 逐条调 Dubbo 上传 OSS → 写库。dryRun=true 仅预览不真传。</li>
 *   <li>VO 端通过 {@code @Translation(OSS_ID_TO_URL)} 在序列化时把 ossId 翻译成可访问 URL。</li>
 * </ul>
 */
@Slf4j
@RequiredArgsConstructor
@Service
public class StandardFileServiceImpl implements IStandardFileService {

    private static final Pattern STANDARD_PREFIX_PATTERN = Pattern.compile("^\\s*([A-Za-z]+)");

    /** 批量导入 OSS 上传串行化，避免并发 multipart 打爆连接池 */
    private static final Semaphore BATCH_UPLOAD_SEMAPHORE = new Semaphore(1);

    private final StandardFileMapper standardFileMapper;

    @DubboReference(timeout = 600000, retries = 1)
    private final RemoteFileService remoteFileService;

    @Override
    public StandardFilterOptionsVo queryOptions() {
        LambdaQueryWrapper<StandardFile> codeWrapper = Wrappers.lambdaQuery();
        codeWrapper.select(StandardFile::getStandardCode)
            .isNotNull(StandardFile::getStandardCode)
            .groupBy(StandardFile::getStandardCode);
        List<String> prefixes = standardFileMapper.selectList(codeWrapper).stream()
            .map(StandardFile::getStandardCode)
            .map(this::extractStandardPrefix)
            .filter(StringUtils::isNotBlank)
            .distinct()
            .sorted()
            .toList();

        LambdaQueryWrapper<StandardFile> categoryWrapper = Wrappers.lambdaQuery();
        categoryWrapper.select(StandardFile::getCategory)
            .isNotNull(StandardFile::getCategory)
            .groupBy(StandardFile::getCategory)
            .orderByAsc(StandardFile::getCategory);
        List<String> categories = standardFileMapper.selectList(categoryWrapper).stream()
            .map(StandardFile::getCategory)
            .filter(StringUtils::isNotBlank)
            .toList();

        StandardFilterOptionsVo vo = new StandardFilterOptionsVo();
        vo.setStandardPrefixes(prefixes);
        vo.setCategories(categories);
        return vo;
    }

    @Override
    public TableDataInfo<StandardFileVo> queryList(StandardFileQueryBo bo, PageQuery pageQuery) {
        LambdaQueryWrapper<StandardFile> lqw = Wrappers.lambdaQuery();
        lqw.likeRight(StringUtils.isNotBlank(bo.getStandardPrefix()),
                StandardFile::getStandardCode, bo.getStandardPrefix())
            .eq(StringUtils.isNotBlank(bo.getCategory()),
                StandardFile::getCategory, bo.getCategory())
            // 只列已上传 PDF 的记录，避免前端拿到空链接
            .isNotNull(StandardFile::getPdfOssId)
            .orderByAsc(StandardFile::getStandardCode)
            .orderByAsc(StandardFile::getId);
        Page<StandardFileVo> page = standardFileMapper.selectVoPage(pageQuery.build(), lqw);
        return TableDataInfo.build(page);
    }

    @Override
    public TableDataInfo<StandardFileVo> managePageList(StandardFileQueryBo bo, PageQuery pageQuery) {
        LambdaQueryWrapper<StandardFile> lqw = Wrappers.lambdaQuery();
        lqw.eq(StringUtils.isNotBlank(bo.getCategory()), StandardFile::getCategory, bo.getCategory())
            .like(StringUtils.isNotBlank(bo.getStandardPrefix()),
                StandardFile::getStandardCode, bo.getStandardPrefix())
            .like(StringUtils.isNotBlank(bo.getStandardNameLike()),
                StandardFile::getStandardName, bo.getStandardNameLike())
            .orderByAsc(StandardFile::getStandardCode)
            .orderByAsc(StandardFile::getId);
        Page<StandardFileVo> page = standardFileMapper.selectVoPage(pageQuery.build(), lqw);
        return TableDataInfo.build(page);
    }

    @Override
    public StandardFileVo getById(Long id) {
        if (id == null) {
            throw new ServiceException("ID 不能为空");
        }
        StandardFileVo vo = standardFileMapper.selectVoById(id);
        if (vo == null) {
            throw new ServiceException("记录不存在: id=" + id);
        }
        return vo;
    }

    @Override
    public Long insertWithFile(StandardFileSaveBo bo, MultipartFile pdf, MultipartFile cover) {
        if (bo == null) {
            throw new ServiceException("表单数据不能为空");
        }
        StandardFile entity = new StandardFile();
        entity.setCategory(bo.getCategory());
        entity.setStandardName(bo.getStandardName());
        entity.setStandardCode(bo.getStandardCode());
        standardFileMapper.insert(entity);
        Long id = entity.getId();

        boolean touched = false;
        if (pdf != null && !pdf.isEmpty()) {
            entity.setPdfOssId(uploadToOss(id, pdf, OssFileType.STANDARD_DOC));
            touched = true;
        }
        if (cover != null && !cover.isEmpty()) {
            entity.setCoverOssId(uploadToOss(id, cover, OssFileType.STANDARD_DOC));
            touched = true;
        }
        if (touched) {
            if (standardFileMapper.updateById(entity) != 1) {
                throw new ServiceException("ossId 写回失败");
            }
        }
        return id;
    }

    @Override
    public void updateRecord(StandardFileSaveBo bo) {
        if (bo == null || bo.getId() == null) {
            throw new ServiceException("ID 不能为空");
        }
        StandardFile exist = standardFileMapper.selectById(bo.getId());
        if (exist == null) {
            throw new ServiceException("记录不存在: id=" + bo.getId());
        }
        exist.setCategory(bo.getCategory());
        exist.setStandardName(bo.getStandardName());
        exist.setStandardCode(bo.getStandardCode());
        if (standardFileMapper.updateById(exist) != 1) {
            throw new ServiceException("更新失败");
        }
    }

    @Override
    public void replacePdfFile(Long id, MultipartFile pdf) {
        if (id == null) {
            throw new ServiceException("ID 不能为空");
        }
        if (pdf == null || pdf.isEmpty()) {
            throw new ServiceException("文件不能为空");
        }
        StandardFile exist = standardFileMapper.selectById(id);
        if (exist == null) {
            throw new ServiceException("记录不存在: id=" + id);
        }
        exist.setPdfOssId(uploadToOss(id, pdf, OssFileType.STANDARD_DOC));
        if (standardFileMapper.updateById(exist) != 1) {
            throw new ServiceException("ossId 写回失败");
        }
    }

    @Override
    public void replaceCover(Long id, MultipartFile cover) {
        if (id == null) {
            throw new ServiceException("ID 不能为空");
        }
        if (cover == null || cover.isEmpty()) {
            throw new ServiceException("文件不能为空");
        }
        StandardFile exist = standardFileMapper.selectById(id);
        if (exist == null) {
            throw new ServiceException("记录不存在: id=" + id);
        }
        exist.setCoverOssId(uploadToOss(id, cover, OssFileType.STANDARD_DOC));
        if (standardFileMapper.updateById(exist) != 1) {
            throw new ServiceException("ossId 写回失败");
        }
    }

    @Override
    public void applyReplaceUrl(Long id, String url, int fileKind) {
        // 已废弃：URL 替换链路下线，改走 multipart 上传 + OSS。如有调用方残留请改用 upload-pdf/upload-cover。
        throw new ServiceException("URL 替换已下线，请改用上传文件接口");
    }

    @Override
    public Boolean deleteWithValidByIds(Collection<Long> ids, Boolean isValid) {
        if (ids == null || ids.isEmpty()) {
            return Boolean.FALSE;
        }
        return standardFileMapper.deleteByIds(ids) > 0;
    }

    @Override
    public StandardBatchImportVo batchImportFromLocal(StandardBatchImportBo bo) {
        File pdfDir = new File(bo.getPdfDir());
        if (!pdfDir.isDirectory()) {
            throw new ServiceException("PDF 目录不存在: " + bo.getPdfDir());
        }
        File coverDir = StringUtils.isNotBlank(bo.getCoverDir()) ? new File(bo.getCoverDir()) : null;
        if (coverDir != null && !coverDir.isDirectory()) {
            throw new ServiceException("封面目录不存在: " + bo.getCoverDir());
        }
        boolean dryRun = bo.getDryRun() == null || bo.getDryRun();

        File[] pdfArr = pdfDir.listFiles(f -> f.isFile()
            && f.getName().toLowerCase(Locale.ROOT).endsWith(".pdf"));
        List<File> pdfs = pdfArr == null ? List.of() : Arrays.asList(pdfArr);

        List<StandardFile> records = standardFileMapper.selectList(
            Wrappers.<StandardFile>lambdaQuery().isNotNull(StandardFile::getStandardCode));

        List<StandardBatchImportVo.Item> items = new ArrayList<>();
        int successCount = 0;
        int failedCount = 0;

        for (StandardFile record : records) {
            StandardBatchImportVo.Item item = new StandardBatchImportVo.Item();
            item.setId(record.getId());
            item.setStandardCode(record.getStandardCode());
            item.setStandardName(record.getStandardName());

            String normCode = normalizeCode(record.getStandardCode());
            if (normCode.isEmpty()) {
                item.setStatus("UNMATCHED");
                item.setMessage("标准代号为空，无法匹配");
                items.add(item);
                continue;
            }

            List<File> candidates = pdfs.stream()
                .filter(f -> normalizeCode(FileUtil.mainName(f)).contains(normCode))
                .toList();
            if (candidates.isEmpty()) {
                item.setStatus("UNMATCHED");
                item.setMessage("未找到匹配的 PDF");
                items.add(item);
                continue;
            }
            if (candidates.size() > 1) {
                item.setStatus("AMBIGUOUS");
                item.setPdfFile(candidates.stream().map(File::getName).collect(Collectors.joining(" | ")));
                item.setMessage("匹配到多个 PDF，需人工确认");
                items.add(item);
                continue;
            }

            File pdf = candidates.get(0);
            item.setPdfFile(pdf.getName());
            File cover = coverDir == null ? null : findCover(coverDir, FileUtil.mainName(pdf));
            if (cover != null) {
                item.setCoverFile(cover.getName());
            }

            // 幂等保护：已有 ossId 的记录不重复上传，避免 OSS 产生孤儿对象
            if (record.getPdfOssId() != null) {
                item.setStatus("SKIPPED");
                item.setMessage("已有 ossId，跳过（重复上传会创建 OSS 孤儿对象）");
                items.add(item);
                continue;
            }

            if (dryRun) {
                item.setStatus("MATCHED");
                item.setMessage("预览：将上传 PDF"
                    + (cover != null ? " + 封面" : "（未找到封面）")
                    + " 到 OSS 并写入 ossId");
                items.add(item);
                continue;
            }

            // dryRun=false：单条短事务，逐条上传 OSS 后写库；任何单条失败不影响其他记录
            BATCH_UPLOAD_SEMAPHORE.acquireUninterruptibly();
            try {
                try {
                    byte[] pdfBytes = Files.readAllBytes(pdf.toPath());
                    Long pdfOssId = doUpload(pdf.getName(), pdfBytes, "application/pdf");
                    record.setPdfOssId(pdfOssId);

                    if (cover != null) {
                        byte[] coverBytes = Files.readAllBytes(cover.toPath());
                        String contentType = guessImageContentType(cover.getName());
                        Long coverOssId = doUpload(cover.getName(), coverBytes, contentType);
                        record.setCoverOssId(coverOssId);
                    }

                    if (standardFileMapper.updateById(record) != 1) {
                        throw new ServiceException("ossId 写回数据库失败");
                    }
                    item.setStatus("IMPORTED");
                    item.setMessage(cover != null ? "已上传 PDF + 封面到 OSS" : "已上传 PDF 到 OSS（未找到封面）");
                    successCount++;
                } catch (Exception e) {
                    log.error("批量导入单条失败: id={}, pdf={}", record.getId(), pdf.getName(), e);
                    item.setStatus("FAILED");
                    item.setMessage("OSS 上传/写库失败: " + e.getMessage());
                    failedCount++;
                }
            } finally {
                BATCH_UPLOAD_SEMAPHORE.release();
            }
            items.add(item);
        }

        StandardBatchImportVo result = new StandardBatchImportVo();
        result.setDryRun(dryRun);
        result.setTotalRecords(records.size());
        result.setItems(items);
        result.setMatchedCount(countByStatus(items, "MATCHED"));
        result.setImportedCount(successCount);
        result.setFailedCount(failedCount);
        result.setUnmatchedCount(countByStatus(items, "UNMATCHED"));
        result.setAmbiguousCount(countByStatus(items, "AMBIGUOUS"));

        log.info("批量导入完成: total={}, dryRun={}, imported={}, failed={}, unmatched={}, ambiguous={}",
            records.size(), dryRun, successCount, failedCount,
            result.getUnmatchedCount(), result.getAmbiguousCount());

        return result;
    }

    /**
     * 把 MultipartFile 通过 Dubbo {@link RemoteFileService#upload} 上传到 OSS，返回 ossId。
     */
    private Long uploadToOss(Long id, MultipartFile file, OssFileType fileType) {
        if (file == null || file.isEmpty()) {
            throw new ServiceException("上传文件不能为空");
        }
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
            originalName = id + (fileType == OssFileType.STANDARD_DOC ? ".bin" : ".bin");
        }
        if (StringUtils.isBlank(contentType)) {
            contentType = "application/octet-stream";
        }
        return doUpload(originalName, bytes, contentType, fileType);
    }

    /**
     * 上传字节到 OSS（默认 OssFileType=STANDARD_DOC）。
     */
    private Long doUpload(String originalName, byte[] bytes, String contentType) {
        return doUpload(originalName, bytes, contentType, OssFileType.STANDARD_DOC);
    }

    /**
     * 上传字节到 OSS。
     */
    private Long doUpload(String originalName, byte[] bytes, String contentType, OssFileType fileType) {
        try {
            String name = originalName == null ? "standard" : originalName;
            RemoteFile rf = remoteFileService.upload(
                name, originalName, contentType, bytes, fileType.getCode());
            if (rf == null || rf.getOssId() == null) {
                throw new ServiceException("OSS 上传未返回 ossId");
            }
            log.info("OSS 上传成功: name={}, size={}B, ossId={}", originalName, bytes.length, rf.getOssId());
            return rf.getOssId();
        } catch (ServiceException e) {
            throw e;
        } catch (Exception e) {
            log.error("OSS 上传失败: name={}", originalName, e);
            throw new ServiceException("OSS 上传失败: " + e.getMessage());
        }
    }

    /**
     * 按扩展名猜测图片 MIME。
     */
    private static String guessImageContentType(String filename) {
        String lower = filename == null ? "" : filename.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".png")) {
            return "image/png";
        }
        if (lower.endsWith(".jpg") || lower.endsWith(".jpeg")) {
            return "image/jpeg";
        }
        if (lower.endsWith(".gif")) {
            return "image/gif";
        }
        if (lower.endsWith(".webp")) {
            return "image/webp";
        }
        if (lower.endsWith(".bmp")) {
            return "image/bmp";
        }
        return "application/octet-stream";
    }

    /**
     * 在封面目录下按 PDF 主文件名找同名封面（.png/.jpg/.jpeg）。
     */
    private File findCover(File coverDir, String stem) {
        for (String ext : new String[]{".png", ".jpg", ".jpeg"}) {
            File f = new File(coverDir, stem + ext);
            if (f.isFile()) {
                return f;
            }
        }
        return null;
    }

    private static String normalizeCode(String s) {
        if (s == null) {
            return "";
        }
        return s.replaceAll("[\\s/／∕\\\\]", "").toUpperCase(Locale.ROOT);
    }

    private static int countByStatus(List<StandardBatchImportVo.Item> items, String status) {
        return (int) items.stream().filter(i -> status.equals(i.getStatus())).count();
    }

    private String extractStandardPrefix(String standardCode) {
        if (StringUtils.isBlank(standardCode)) {
            return null;
        }
        Matcher matcher = STANDARD_PREFIX_PATTERN.matcher(standardCode);
        if (!matcher.find()) {
            return null;
        }
        String letters = matcher.group(1).toUpperCase(Locale.ROOT);
        return letters.length() > 2 ? letters.substring(0, 2) : letters;
    }
}