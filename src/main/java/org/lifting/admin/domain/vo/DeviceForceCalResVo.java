package org.lifting.admin.domain.vo;

import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;

/**
 * 设备受力计算书导出结果 VO。
 *
 * <p>属性名严格对应“设备受力计算输出模板.docx”中的占位符。</p>
 */
@Data
public class DeviceForceCalResVo implements Serializable {
    @Serial
    private static final long serialVersionUID = 1L;

    // Word 模板 data1～data14 输入参数回显
    private String data1;
    private String data2;
    private String data3;
    private String data4;
    private String data5;
    private String data6;
    private String data7;
    private String data8;
    private String data9;
    private String data10;
    private String data11;
    private String data12;
    private String data13;
    private String data14;

    /** 计算吊装质量 Qd (t) */
    private String Qd;

    /** 不同提升角对应的主吊力与溜尾力，名称必须与模板的 TandFList 一致 */
    private List<DeviceForceAngleVo> TandFList = new ArrayList<>();

    /** 均布荷载 Q5 (N/mm) */
    private String Q5;

    /** 内侧段最大轴向弯矩 M1max (N·mm) */
    private String M1max;

    /** 外伸段最大轴向弯矩 M2max (N·mm) */
    private String M2max;

    /** 设备截面抗弯模量 W (mm³) */
    private String W;

    /** 内侧段最大弯曲应力 sigma1 (MPa) */
    private String sigma1;

    /** 外伸段最大弯曲应力 sigma2 (MPa) */
    private String sigma2;

    /** 许用应力 sigmah (MPa) */
    private String sigmah;

    // poi-tl 条件块使用的布尔值
    private Boolean WDXJY1;
    private Boolean WDXJY2;
    private Boolean WDXJY;
    private Boolean YLJY1;
    private Boolean YLJY2;
    private Boolean YLJY;
    private Boolean result;
}
