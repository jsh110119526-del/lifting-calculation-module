package org.lifting.admin.domain.bo;

import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
/**
 * 临时钢架计算输入参数 BO
 */
@Data
public class TempSteelFrameBo  implements Serializable {
    @Serial
    private static final long serialVersionUID = 1L;
    // ==========================================
    // 1. 几何参数
    // ==========================================
    /**
     * 支架跨度 L (mm)
     */
    private String spanL;

    /**
     * 立柱高度 H (mm)
     */
    private String heightH;

    /**
     * 纵向柱距 B (mm) - 受荷宽度
     */
    private String spacingB;

    // ==========================================
    // 2. 材料与截面参数
    // ==========================================
    /**
     * 钢材牌号
     */
    private String steelGrade;

    /**
     * 抗弯/压设计强度 f (N/mm²)
     */
    private String designStrengthF;

    /**
     * 抗剪设计强度 fv (N/mm²)
     */
    private String shearStrengthFv;

    /**
     * 弹性模量 E (N/mm²)
     */
    private String elasticModulusE;

    // --- 横梁参数 ---
    /**
     * 横梁截面模量(强轴) Wx (mm³)
     */
    private String beamWx;

    /**
     * 横梁惯性矩 Ix (mm⁴)
     */
    private String beamIx;

    // --- 立柱参数 ---
    /**
     * 立柱截面积 A (mm²)
     */
    private String columnA;

    /**
     * 立柱对弱轴回转半径 iy (mm)
     */
    private String columnIy;

    /**
     * 立柱对强轴截面模量 W1x (mm³)
     */
    private String columnW1x;

    /**
     * 立柱对强轴惯性矩 I1x (mm⁴)
     */
    private String columnI1x;
    /**
     * 横梁翼缘宽 B (mm)
     */
    private String beamWidth;

    /**
     * 横梁总高 H (mm)
     */
    private String beamHeight;

    /**
     * 横梁翼缘厚 tf (mm)
     */
    private String beamFlangeThickness;

    /**
     * 横梁腹板厚 tw (mm)
     */
    private String beamWebThickness;

    // ==========================================
    // 3. 载荷参数
    // ==========================================
    /**
     * 永久荷载标准值 Gk (kN/m²)
     */
    private String deadLoadGk;

    /**
     * 施工活荷载标准值 Qk (kN/m²)
     */
    private String liveLoadQk;

    /**
     * 基本风压 w0 (kN/m²)
     */
    private String windPressureW0;

    /**
     * 风荷载体型系数 μs
     */
    private String windShapeFactorUs;

    /**
     * 风压高度变化系数 μz
     */
    private String windHeightFactorUz;

    /**
     * 风振系数 βz
     */
    private String windVibrationFactorBz;

    /**
     * 动载系数 Kd
     */
    private String dynamicFactorKd;

    // --- 荷载分项系数 ---
    /**
     * 永久荷载分项系数 γG (例如: 1.2)
     */
    private String gammaG;

    /**
     * 可变荷载分项系数 γQ (例如: 1.4)
     */
    private String gammaQ;

    /**
     * 风荷载分项系数 γw (例如: 1.4)
     */
    private String gammaW;
}
