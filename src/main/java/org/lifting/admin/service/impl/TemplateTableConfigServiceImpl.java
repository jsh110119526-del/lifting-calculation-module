package org.lifting.admin.service.impl;

import cn.hutool.core.io.FileUtil;
import cn.hutool.core.util.StrUtil;
import cn.idev.excel.FastExcel;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.dubbo.config.annotation.DubboReference;
import org.lifting.admin.domain.TemplateTableConfig;
import org.lifting.admin.domain.TemplateVariableConfig;
import org.lifting.admin.domain.bo.TemplateTableConfigBo;
import org.lifting.admin.domain.vo.TemplateTableConfigVo;
import org.lifting.admin.mapper.TemplateTableConfigMapper;
import org.lifting.admin.mapper.TemplateVariableConfigMapper;
import org.lifting.admin.service.ITemplateTableConfigService;
import org.lifting.admin.util.OssDownloader;
import org.lifting.admin.util.UploadedTableRenderer;
import org.lifting.common.core.enums.OssFileType;
import org.lifting.common.core.exception.ServiceException;
import org.lifting.common.core.utils.MapstructUtils;
import org.lifting.common.json.utils.JsonUtils;
import org.lifting.common.mybatis.core.page.PageQuery;
import org.lifting.common.mybatis.core.page.TableDataInfo;
import org.lifting.resource.api.RemoteFileService;
import org.lifting.resource.api.domain.RemoteFile;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.File;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 表格模板配置Service业务层处理
 *
 * @author Lifting
 */
@Slf4j
@RequiredArgsConstructor
@Service
public class TemplateTableConfigServiceImpl implements ITemplateTableConfigService {

    private final TemplateTableConfigMapper baseMapper;
    private final TemplateVariableConfigMapper variableConfigMapper;
    private final OssDownloader ossDownloader;

    @DubboReference
    private final RemoteFileService remoteFileService;

    @Override
    public TableDataInfo<TemplateTableConfigVo> queryPageList(TemplateTableConfigBo bo, PageQuery pageQuery) {
        LambdaQueryWrapper<TemplateTableConfig> lqw = buildQueryWrapper(bo);
        Page<TemplateTableConfigVo> result = baseMapper.selectVoPage(pageQuery.build(), lqw);
        // 填充引用数
        fillRefCounts(result.getRecords());
        return TableDataInfo.build(result);
    }

    @Override
    public List<TemplateTableConfigVo> queryList(TemplateTableConfigBo bo) {
        LambdaQueryWrapper<TemplateTableConfig> lqw = buildQueryWrapper(bo);
        List<TemplateTableConfigVo> records = baseMapper.selectVoList(lqw);
        fillRefCounts(records);
        return records;
    }

    @Override
    public List<TemplateTableConfigVo> listAll() {
        LambdaQueryWrapper<TemplateTableConfig> lqw = Wrappers.lambdaQuery();
        lqw.orderByDesc(TemplateTableConfig::getCreateTime);
        return baseMapper.selectVoList(lqw);
    }

    @Override
    public TemplateTableConfigVo queryById(Long tableConfigId) {
        return baseMapper.selectVoById(tableConfigId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Boolean insertByBo(TemplateTableConfigBo bo) {
        // 验证模板并提取占位符
        validateAndExtractPlaceholders(bo);

        TemplateTableConfig add = MapstructUtils.convert(bo, TemplateTableConfig.class);
        return baseMapper.insert(add) > 0;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Boolean updateByBo(TemplateTableConfigBo bo) {
        // 校验：表格名称不可修改
        TemplateTableConfig existing = baseMapper.selectById(bo.getTableConfigId());
        if (existing == null) {
            throw new ServiceException("表格模板不存在");
        }
        if (StrUtil.isNotBlank(bo.getTableName()) && !bo.getTableName().equals(existing.getTableName())) {
            throw new ServiceException("表格名称不可修改");
        }

        // 验证模板并提取占位符
        validateAndExtractPlaceholders(bo);

        TemplateTableConfig update = MapstructUtils.convert(bo, TemplateTableConfig.class);
        return baseMapper.updateById(update) > 0;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Boolean deleteWithValidByIds(Collection<Long> ids, Boolean isValid) {
        if (ids == null || ids.isEmpty()) {
            return false;
        }
        if (Boolean.TRUE.equals(isValid)) {
            for (Long id : ids) {
                Long count = countReferences(id);
                if (count != null && count > 0) {
                    throw new ServiceException("该表模板被 " + count + " 个变量引用，无法删除");
                }
            }
        }
        return baseMapper.deleteBatchIds(ids) > 0;
    }

    @Override
    public Long countReferences(Long tableConfigId) {
        if (tableConfigId == null) {
            return 0L;
        }
        LambdaQueryWrapper<TemplateVariableConfig> lqw = Wrappers.lambdaQuery();
        lqw.eq(TemplateVariableConfig::getTableConfigId, tableConfigId);
        return variableConfigMapper.selectCount(lqw);
    }

    private LambdaQueryWrapper<TemplateTableConfig> buildQueryWrapper(TemplateTableConfigBo bo) {
        LambdaQueryWrapper<TemplateTableConfig> lqw = Wrappers.lambdaQuery();
        if (bo == null) {
            lqw.orderByDesc(TemplateTableConfig::getCreateTime);
            return lqw;
        }
        lqw.like(StrUtil.isNotBlank(bo.getTableName()), TemplateTableConfig::getTableName, bo.getTableName());
        lqw.like(StrUtil.isNotBlank(bo.getTableCode()), TemplateTableConfig::getTableCode, bo.getTableCode());
        lqw.orderByDesc(TemplateTableConfig::getCreateTime);
        return lqw;
    }

    /**
     * 批量填充引用数（避免 N+1）
     */
    private void fillRefCounts(List<TemplateTableConfigVo> records) {
        if (records == null || records.isEmpty()) {
            return;
        }
        List<Long> ids = records.stream()
            .map(TemplateTableConfigVo::getTableConfigId)
            .collect(Collectors.toList());
        // 单条循环 selectCount 简单可靠；记录数 < 20 时性能可接受
        Map<Long, Long> refMap = new HashMap<>();
        for (Long id : ids) {
            refMap.put(id, countReferences(id));
        }
        for (TemplateTableConfigVo vo : records) {
            vo.setRefCount(refMap.getOrDefault(vo.getTableConfigId(), 0L));
        }
    }

    /**
     * 验证模板并提取占位符
     */
    private void validateAndExtractPlaceholders(TemplateTableConfigBo bo) {
        if (bo.getOssId() == null) {
            throw new ServiceException("请上传Word模板文件");
        }
        if (bo.getHeaderRowCount() == null || bo.getHeaderRowCount() < 1) {
            throw new ServiceException("表头行数必须大于等于1");
        }

        try {
            // 下载模板文件：通过 ossId 走 sysOssService 拿现签 URL
            byte[] templateBytes = ossDownloader.downloadById(bo.getOssId(), "子模板(校验)");
            if (templateBytes == null || templateBytes.length == 0) {
                throw new ServiceException("模板文件下载失败，请检查文件是否可访问");
            }

            // 验证模板并提取占位符
            UploadedTableRenderer.TemplateValidationResult result =
                UploadedTableRenderer.validateTemplate(templateBytes, bo.getHeaderRowCount());

            if (!result.isValid()) {
                throw new ServiceException("模板验证失败：" + result.getMessage());
            }

            // 保存提取的占位符（JSON 格式）
            if (result.getPlaceholders() != null && !result.getPlaceholders().isEmpty()) {
                bo.setExtractedPlaceholders(JsonUtils.toJsonString(result.getPlaceholders()));

                // 提取列定义（包含中文表头）
                List<Map<String, String>> columnDefinitions =
                    UploadedTableRenderer.extractColumnDefinitions(templateBytes, bo.getHeaderRowCount());
                if (columnDefinitions != null && !columnDefinitions.isEmpty()) {
                    bo.setColumns(JsonUtils.toJsonString(columnDefinitions));
                }
            }
        } catch (ServiceException e) {
            throw e;
        } catch (Exception e) {
            log.error("验证模板失败", e);
            throw new ServiceException("验证模板失败：" + e.getMessage());
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> batchImportFromDirectory(String baseDir, Integer headerRowCount) {
        Map<String, Object> result = new HashMap<>();
        List<Map<String, Object>> successList = new ArrayList<>();
        List<Map<String, Object>> failedList = new ArrayList<>();

        if (StrUtil.isBlank(baseDir)) {
            throw new ServiceException("基础目录不能为空");
        }

        File directory = new File(baseDir);
        if (!directory.exists() || !directory.isDirectory()) {
            throw new ServiceException("目录不存在或不是有效目录：" + baseDir);
        }

        // 获取目录下所有.docx文件
        List<File> docxFiles = FileUtil.loopFiles(directory, file -> file.getName().endsWith(".docx"));
        if (docxFiles.isEmpty()) {
            throw new ServiceException("目录中没有找到.docx文件");
        }

        log.info("开始批量导入表格模板，共{}个文件", docxFiles.size());

        for (File file : docxFiles) {
            String fileName = file.getName();
            Map<String, Object> fileResult = new HashMap<>();
            fileResult.put("fileName", fileName);

            try {
                // 解析文件名：中文名-英文code.docx
                String baseName = fileName.substring(0, fileName.lastIndexOf(".docx"));
                String[] parts = baseName.split("-");
                if (parts.length < 2) {
                    fileResult.put("error", "文件名格式错误，应为'中文名-英文code.docx'");
                    failedList.add(fileResult);
                    continue;
                }

                String tableName = parts[0].trim();
                String tableCode = parts[1].trim();

                // 读取文件内容
                byte[] fileBytes = Files.readAllBytes(Paths.get(file.getAbsolutePath()));

                // 自动探测表头行数
                Map<String, Object> detectResult = UploadedTableRenderer.detectHeaderRowCount(fileBytes);
                if (!(Boolean) detectResult.get("valid")) {
                    String errorMessage = (String) detectResult.get("message");
                    fileResult.put("error", "自动探测表头行数失败：" + errorMessage);
                    fileResult.put("suggestion", "请检查文件是否包含 {{varName}} 或 [varName] 格式的占位符");
                    failedList.add(fileResult);
                    log.warn("文件 {} 探测失败: {}", fileName, errorMessage);
                    continue;
                }

                Integer detectedHeaderRowCount = (Integer) detectResult.get("headerRowCount");
                List<String> detectedPlaceholders = (List<String>) detectResult.get("placeholders");

                log.info("自动探测结果：fileName={}, headerRowCount={}, placeholders={}",
                    fileName, detectedHeaderRowCount, detectedPlaceholders);

                // 提取列定义（包含中文表头）
                List<Map<String, String>> columnDefinitions =
                    UploadedTableRenderer.extractColumnDefinitions(fileBytes, detectedHeaderRowCount);

                log.info("提取的列定义：fileName={}, columns={}",
                    fileName, columnDefinitions);

                // 上传到OSS
                RemoteFile remoteFile = remoteFileService.upload(
                    tableCode,
                    fileName,
                    "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                    fileBytes,
                    OssFileType.WORD_TEMPLATE.getCode()
                );

                if (remoteFile == null || remoteFile.getOssId() == null) {
                    fileResult.put("error", "文件上传到OSS失败");
                    failedList.add(fileResult);
                    continue;
                }

                // 检查是否已存在（按tableCode）
                LambdaQueryWrapper<TemplateTableConfig> lqw = Wrappers.lambdaQuery();
                lqw.eq(TemplateTableConfig::getTableCode, tableCode);
                TemplateTableConfig existing = baseMapper.selectOne(lqw);

                if (existing != null) {
                    // 更新现有记录
                    existing.setOssId(remoteFile.getOssId());
                    existing.setHeaderRowCount(detectedHeaderRowCount);
                    existing.setExtractedPlaceholders(JsonUtils.toJsonString(detectedPlaceholders));
                    // 保存列定义（包含中文表头）
                    existing.setColumns(JsonUtils.toJsonString(columnDefinitions));
                    baseMapper.updateById(existing);
                    fileResult.put("status", "updated");
                    fileResult.put("tableName", tableName);
                    fileResult.put("tableCode", tableCode);
                    fileResult.put("headerRowCount", detectedHeaderRowCount);
                    fileResult.put("placeholders", detectedPlaceholders);
                    fileResult.put("columns", columnDefinitions);
                } else {
                    // 插入新记录
                    TemplateTableConfig config = new TemplateTableConfig();
                    config.setTableName(tableName);
                    config.setTableCode(tableCode);
                    config.setOssId(remoteFile.getOssId());
                    config.setHeaderRowCount(detectedHeaderRowCount);
                    config.setExtractedPlaceholders(JsonUtils.toJsonString(detectedPlaceholders));
                    // 保存列定义（包含中文表头）
                    config.setColumns(JsonUtils.toJsonString(columnDefinitions));
                    config.setRemark("批量导入自动生成");
                    baseMapper.insert(config);
                    fileResult.put("status", "created");
                    fileResult.put("tableName", tableName);
                    fileResult.put("tableCode", tableCode);
                    fileResult.put("headerRowCount", detectedHeaderRowCount);
                    fileResult.put("placeholders", detectedPlaceholders);
                    fileResult.put("columns", columnDefinitions);
                }

                successList.add(fileResult);
                log.info("成功导入模板：{}", fileName);

            } catch (Exception e) {
                log.error("导入文件失败：{}", fileName, e);
                fileResult.put("error", e.getMessage());
                failedList.add(fileResult);
            }
        }

        result.put("total", docxFiles.size());
        result.put("successCount", successList.size());
        result.put("failedCount", failedList.size());
        result.put("successList", successList);
        result.put("failedList", failedList);

        log.info("批量导入完成，成功{}个，失败{}个", successList.size(), failedList.size());

        // 打印失败的文件列表
        if (!failedList.isEmpty()) {
            log.warn("失败的文件列表：");
            for (Map<String, Object> failed : failedList) {
                log.warn("  - {} : {}", failed.get("fileName"), failed.get("error"));
            }
        }

        return result;
    }

    @Override
    public Boolean updateColumnLabels(Long tableConfigId, String columns) {
        if (tableConfigId == null) {
            throw new ServiceException("表格模板ID不能为空");
        }
        TemplateTableConfig config = baseMapper.selectById(tableConfigId);
        if (config == null) {
            throw new ServiceException("表格模板不存在");
        }
        // 验证 JSON 格式
        try {
            if (columns != null && !columns.trim().isEmpty()) {
                JsonUtils.parseArray(columns, Map.class);
            }
        } catch (Exception e) {
            throw new ServiceException("列定义JSON格式错误：" + e.getMessage());
        }
        config.setColumns(columns);
        return baseMapper.updateById(config) > 0;
    }

    @Override
    public List<Map<String, String>> reExtractColumnLabels(Long tableConfigId) {
        if (tableConfigId == null) {
            throw new ServiceException("表格模板ID不能为空");
        }
        TemplateTableConfig config = baseMapper.selectById(tableConfigId);
        if (config == null) {
            throw new ServiceException("表格模板不存在");
        }
        if (config.getOssId() == null) {
            throw new ServiceException("模板未上传文件");
        }

        try {
            // 下载模板文件
            byte[] templateBytes = ossDownloader.downloadById(config.getOssId(), "重新提取列标签");
            if (templateBytes == null || templateBytes.length == 0) {
                throw new ServiceException("模板文件下载失败");
            }

            // 提取列定义
            List<Map<String, String>> columnDefinitions =
                UploadedTableRenderer.extractColumnDefinitions(templateBytes, config.getHeaderRowCount());

            if (columnDefinitions == null || columnDefinitions.isEmpty()) {
                throw new ServiceException("未从模板中提取到列定义");
            }

            // 更新到数据库
            config.setColumns(JsonUtils.toJsonString(columnDefinitions));
            baseMapper.updateById(config);

            return columnDefinitions;
        } catch (ServiceException e) {
            throw e;
        } catch (Exception e) {
            log.error("重新提取列标签失败", e);
            throw new ServiceException("重新提取列标签失败：" + e.getMessage());
        }
    }

    /**
     * 解析上传的Excel，通过 template_table_config.columns 中的 label -> name 映射
     * 将中文表头转换为业务字段名后返回。
     */
    @Override
    public List<Map<String, Object>> parseExcel(InputStream inputStream, Long tableConfigId) {
        if (inputStream == null) {
            throw new ServiceException("Excel文件不能为空");
        }
        if (tableConfigId == null) {
            throw new ServiceException("表格模板ID不能为空");
        }

        // 1. 根据 table_config_id 查询模板配置
        TemplateTableConfig config = baseMapper.selectById(tableConfigId);
        if (config == null) {
            throw new ServiceException("表格模板不存在：" + tableConfigId);
        }
        if (StrUtil.isBlank(config.getColumns())) {
            throw new ServiceException("表格模板未配置columns：" + tableConfigId);
        }

        try {
            // 2. 解析 columns，构建：中文label -> 英文字段name
            List<Map> columnList = JsonUtils.parseArray(config.getColumns(), Map.class);
            if (columnList == null || columnList.isEmpty()) {
                throw new ServiceException("表格模板columns配置为空");
            }

            Map<String, String> labelNameMap = new HashMap<>();
            for (Map column : columnList) {
                Object labelObj = column.get("label");
                Object nameObj = column.get("name");
                if (labelObj == null || nameObj == null) {
                    continue;
                }

                String label = String.valueOf(labelObj).trim();
                String name = String.valueOf(nameObj).trim();
                if (StrUtil.isNotBlank(label) && StrUtil.isNotBlank(name)) {
                    labelNameMap.put(label, name);
                }
            }

            if (labelNameMap.isEmpty()) {
                throw new ServiceException("表格模板columns中未找到有效的label/name配置");
            }

            // 3. 不绑定固定VO，按列下标读取Excel。
            // headRowNumber(0)：第一行也作为普通数据读取，后面自行把第一行当作表头。
            List<Map<Integer, String>> excelRows = FastExcel.read(inputStream)
                .headRowNumber(0)
                .autoCloseStream(false)
                .sheet()
                .doReadSync();

            if (excelRows == null || excelRows.isEmpty()) {
                throw new ServiceException("Excel内容为空");
            }

            // 4. 第一行为Excel中文表头，建立：Excel列下标 -> 业务字段name
            Map<Integer, String> headerRow = excelRows.get(0);
            Map<Integer, String> indexNameMap = new LinkedHashMap<>();

            for (Map.Entry<Integer, String> entry : headerRow.entrySet()) {
                String label = entry.getValue();
                if (StrUtil.isBlank(label)) {
                    continue;
                }

                String name = labelNameMap.get(label.trim());
                if (StrUtil.isNotBlank(name)) {
                    indexNameMap.put(entry.getKey(), name);
                }
            }

            if (indexNameMap.isEmpty()) {
                throw new ServiceException("Excel表头与模板columns没有匹配的字段");
            }

            // 5. 从第二行开始读取数据，按name作为返回Map的key
            List<Map<String, Object>> result = new ArrayList<>();
            for (int i = 1; i < excelRows.size(); i++) {
                Map<Integer, String> excelRow = excelRows.get(i);
                if (excelRow == null || excelRow.isEmpty()) {
                    continue;
                }

                Map<String, Object> row = new LinkedHashMap<>();
                boolean hasValue = false;

                for (Map.Entry<Integer, String> mapping : indexNameMap.entrySet()) {
                    String value = excelRow.get(mapping.getKey());
                    if (StrUtil.isNotBlank(value)) {
                        hasValue = true;
                    }
                    row.put(mapping.getValue(), value);
                }

                // 整行为空则忽略
                if (hasValue) {
                    result.add(row);
                }
            }

            return result;
        } catch (ServiceException e) {
            throw e;
        } catch (Exception e) {
            log.error("解析Excel失败，tableConfigId={}", tableConfigId, e);
            throw new ServiceException("解析Excel失败：" + e.getMessage());
        }
    }

}
