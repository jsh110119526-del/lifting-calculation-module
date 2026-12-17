package org.lifting.admin.domain.vo;

import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.util.List;

/**
 * 单台设备的完整吊装配置聚合结果。
 *
 * <p>以设备信息为主，组合设备本体设置、主吊/溜尾起重机、索具和吊耳卸扣数据，
 * 供吊装工艺参数表 Word 导出使用。</p>
 */
@Data
public class CDeviceLiftingConfigVo implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 设备信息，其中已包含设备本体设置。 */
    private CDeviceInfoVo device;

    /** 主吊和溜尾起重机配置。 */
    private CraneBindingVo craneConfig;

    /** 索具配置，通过 rigPosition 区分主吊、溜尾及上下位置。 */
    private List<DRiggingVo> riggings;

    /** 分配器配置（双主吊有分配器形态）。 */
    private DDistributorVo distributor;

    /** 设备配件（平衡梁/连接件/卸扣等），用于工艺表补充说明。 */
    private List<DDeviceComponentVo> components;
}
