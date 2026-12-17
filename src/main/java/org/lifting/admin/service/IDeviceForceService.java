package org.lifting.admin.service;

import org.lifting.admin.domain.bo.DeviceForceBo;
import org.lifting.admin.domain.vo.DeviceForceCalResVo;
import org.lifting.admin.domain.vo.DeviceForceCalcResultVo;

/**
 * 设备受力计算 Service。
 */
public interface IDeviceForceService {

    /** 页面计算 */
    DeviceForceCalcResultVo calculate(DeviceForceBo bo);

    /** 计算书导出数据 */
    DeviceForceCalResVo calculateForExport(DeviceForceBo bo);
}
