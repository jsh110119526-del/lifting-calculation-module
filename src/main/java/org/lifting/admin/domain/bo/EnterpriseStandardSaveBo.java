package org.lifting.admin.domain.bo;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;
import org.lifting.common.core.validate.AddGroup;
import org.lifting.common.core.validate.EditGroup;

import java.io.Serial;
import java.io.Serializable;

/**
 * 企业标准新增/修改 BO
 */
@Data
public class EnterpriseStandardSaveBo implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 主键（修改时必填） */
    @NotNull(message = "ID 不能为空", groups = {EditGroup.class})
    private Long id;

    /** 题目 */
    @NotBlank(message = "题目不能为空", groups = {AddGroup.class, EditGroup.class})
    private String title;

    /** 详细 */
    @NotBlank(message = "详细不能为空", groups = {AddGroup.class, EditGroup.class})
    private String detail;

    /** 分类 */
    @NotBlank(message = "分类不能为空", groups = {AddGroup.class, EditGroup.class})
    private String category;

    // PDF 不在本 BO 中提交，文件单独走 /{id}/upload-pdf 接口。
}
