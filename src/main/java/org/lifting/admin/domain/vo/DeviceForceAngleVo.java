package org.lifting.admin.domain.vo;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serial;
import java.io.Serializable;

/**
 * 不同提升角下的主吊力、溜尾力。
 * 字段名 ang、F、T 与 Word 模板循环占位符保持一致。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class DeviceForceAngleVo implements Serializable {
    @Serial
    private static final long serialVersionUID = 1L;

    /** 提升角 (°) */
    private String ang;

    /** 主吊力 F (t) */
    @JsonProperty("F")
    private String F;

    /** 溜尾力 T (t) */
    @JsonProperty("T")
    private String T;
}
