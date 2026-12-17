package org.lifting.admin.service;

import org.lifting.admin.domain.CDeviceInfo;
import org.lifting.admin.domain.bo.CDeviceInfoBo;
import org.lifting.admin.domain.vo.CDeviceLiftingConfigVo;
import org.lifting.admin.domain.vo.CDeviceInfoVo;
import org.lifting.common.mybatis.core.page.PageQuery;
import org.lifting.common.mybatis.core.page.TableDataInfo;

import java.util.Collection;
import java.util.List;

/**
 * 设备信息Service接口
 *
 * @author songliang
 * @date 2026-05-26
 */
public interface ICDeviceInfoService {

    /**
     * 根据主键查询设备信息
     *
     * @param id 设备主键ID
     * @return 设备信息VO
     */
    CDeviceInfoVo queryById(Integer id);

    /**
     * 根据设备主键查询吊装配置聚合数据。
     *
     * @param id 设备主键ID
     * @return 设备、本体设置、起重机、索具、吊耳卸扣配置
     */
    CDeviceLiftingConfigVo queryLiftingConfigById(Integer id);

    /**
     * 分页查询设备信息列表
     *
     * @param bo        查询条件
     * @param pageQuery 分页参数
     * @return 设备信息分页数据
     */
    TableDataInfo<CDeviceInfoVo> queryPageList(CDeviceInfoBo bo, PageQuery pageQuery);

    /**
     * 查询符合条件的设备信息列表（不分页）
     *
     * @param bo 查询条件
     * @return 设备信息列表
     */
    List<CDeviceInfoVo> queryList(CDeviceInfoBo bo);

    /**
     * 新增设备信息
     *
     * @param bo 设备信息
     * @return 是否新增成功
     */
    Boolean insertByBo(CDeviceInfoBo bo);

    /**
     * 修改设备信息
     *
     * @param bo 设备信息（id 必填）
     * @return 是否修改成功
     */
    Boolean updateByBo(CDeviceInfoBo bo);

    /**
     * 批量删除设备信息（逻辑删除）
     *
     * @param ids     待删除的主键集合
     * @param isValid 是否进行有效性校验
     * @return 是否删除成功
     */
    Boolean deleteWithValidByIds(Collection<Integer> ids, Boolean isValid);
}
