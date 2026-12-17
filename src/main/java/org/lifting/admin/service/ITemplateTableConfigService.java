package org.lifting.admin.service;

import org.lifting.admin.domain.bo.TemplateTableConfigBo;
import org.lifting.admin.domain.vo.TemplateTableConfigVo;
import org.lifting.common.mybatis.core.page.PageQuery;
import org.lifting.common.mybatis.core.page.TableDataInfo;

import java.io.InputStream;
import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * 表格模板配置Service接口
 *
 * @author Lifting
 */
public interface ITemplateTableConfigService {

    /**
     * 分页查询表格模板
     */
    TableDataInfo<TemplateTableConfigVo> queryPageList(TemplateTableConfigBo bo, PageQuery pageQuery);

    /**
     * 查询表格模板列表（无分页）
     */
    List<TemplateTableConfigVo> queryList(TemplateTableConfigBo bo);

    /**
     * 查询全部表格模板（用于下拉选择）
     */
    List<TemplateTableConfigVo> listAll();

    /**
     * 查询表格模板详情
     */
    TemplateTableConfigVo queryById(Long tableConfigId);

    /**
     * 新增表格模板
     */
    Boolean insertByBo(TemplateTableConfigBo bo);

    /**
     * 修改表格模板
     */
    Boolean updateByBo(TemplateTableConfigBo bo);

    /**
     * 批量删除表格模板
     */
    Boolean deleteWithValidByIds(Collection<Long> ids, Boolean isValid);

    /**
     * 统计引用此表模板的变量数量
     */
    Long countReferences(Long tableConfigId);

    /**
     * 从指定目录批量导入表格模板（自动探测表头行数）
     *
     * @param baseDir 基础目录路径
     * @param headerRowCount 表头行数（可选，传null则自动探测）
     * @return 导入结果统计
     */
    Map<String, Object> batchImportFromDirectory(String baseDir, Integer headerRowCount);

    /**
     * 更新表格模板的列标签（手动修正）
     *
     * @param tableConfigId 表格模板ID
     * @param columns 列定义 JSON 字符串 [{"name":"col1","label":"列1"}]
     * @return 是否成功
     */
    Boolean updateColumnLabels(Long tableConfigId, String columns);

    /**
     * 从模板重新提取列标签（模板更新后使用）
     *
     * @param tableConfigId 表格模板ID
     * @return 提取的列定义 [{"name":"col1","label":"列1"}]
     */
    List<Map<String, String>> reExtractColumnLabels(Long tableConfigId);

    /**
     * 解析Excel，根据表格模板配置将中文表头转换为字段名
     *
     * @param inputStream Excel输入流
     * @param tableConfigId 表格模板ID
     * @return 解析后的数据列表
     */
    List<Map<String, Object>> parseExcel(InputStream inputStream, Long tableConfigId);
}

