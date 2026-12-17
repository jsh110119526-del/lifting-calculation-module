package org.lifting.admin.domain.vo;

import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * 吊耳校核全量计算结果（Word导出用）
 * 字段名对应模板 #|xxx| 占位符
 *
 * @author Lifting
 * @date 2026-06-11
 */
@Data
public class LugCalResVo implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    // ==================== 模块1: 结构参数（透传输入+简单计算） ====================

    // 通用结构代号
    private String m_dL1;
    private String m_dL2;
    private String m_dL3;
    private String m_dL4;
    private String m_dL5;
    private String m_dL6;
    private String m_dL7;      // 耳板右边缘距离 — 溜尾吊耳
    private String m_dS;
    private String m_dS2;
    private String m_dS3;
    private String m_dD;
    private String m_dD1;
    private String m_dc;
    private String m_dH;
    private String m_dR;
    private String m_dRigAngle;
    private String m_dTheta;
    private String m_dBeta;    // 受力方向与耳板平面夹角 β
    private String m_dT1;
    private String m_dT2;
    private String m_dT5;
    private String m_dT6;
    private String m_dL8;      // 左筋板距吊耳中心
    private String m_dL9;      // 右筋板距吊耳中心
    private String m_dL10;
    private String m_dL11;     // 右侧筋板长度
    private String m_dR2;      // 吊耳半径 R2 — 溜尾吊耳
    private String m_dS5;      // 外筋板厚
    private String m_db;       // 外筋板高
    private String m_dn;       // 螺栓数量
    private String m_dSlotH;   // 耳板下部开槽高度
    private String m_dEarPadH; // 耳板下端至垫板下端
    private String m_dHeadH;   // 封头线至连接板
    private String m_dPadLen;  // 垫板长度
    private String m_dD2;      // 加强环内径
    private String m_dWebGap;  // 腹板间距
    private String m_dWebDist; // 腹板外边缘距离

    // 管式吊耳
    private String m_dL;       // 容绳宽度
    private String m_dD0;      // 设备外径
    private String m_dS0;      // 设备壁厚
    private String m_dS1;      // 补强板厚度

    // 管式吊耳截面补充
    private String R0;         // 外半径 D0/2
    private String Wa;         // 抗弯模量(另一轴)
    private String IAA;        // A-A轴惯性矩
    private String Ic;         // 组合惯性矩
    private String I1;         // 组件惯性矩1
    private String I2;         // 组件惯性矩2
    private String I3;         // 组件惯性矩3

    // ==================== 模块2: 许用应力 ====================

    /** 吊耳材料 */
    private String LugMaterial;
    /** 抗拉强度 σb (MPa) */
    private String dResistSTR;
    /** 屈服强度 σs (MPa) */
    private String SubmitSTR;
    /** 安全系数 */
    private String SafetyValue;
    /** 屈强比 σs/σb */
    private String SubResSTR;
    /** 许用拉应力 [σ] (MPa) */
    private String PermitPullStress;
    /** 许用剪应力 [τ] (MPa) */
    private String PermitCutStress;
    /** 许用挤压应力 [σ_bs] (MPa) */
    private String BearingStress;
    /** 弹性模量 E (MPa) */
    private String E;
    /** 支撑板许用压缩应力 (MPa) */
    private String PlankBearingStress;
    /**
     * 局部应力：圆筒壳体厚度 S0
     */
    private String localS0;

    /**
     * 局部应力：圆筒壳体直径 D0
     */
    private String localD0;

    // ==================== 模块3: 截面性质 ====================

    /** A-A截面面积 (mm²) */
    private String A;
    /** B-B截面面积 (mm²) */
    private String B;
    /** C-C截面面积 (mm²) — 溜尾吊耳 */
    private String C;
    /** 吊耳孔挤压面积 (mm²) */
    private String AD;
    /** B-B截面惯性矩 (mm⁴) */
    private String IBB;
    /** B-B截面抗弯模量 (mm³) */
    private String Wb;
    /** C-C截面抗弯模量 (mm³) */
    private String W;

    // ==================== 模块4: 危险截面校核 ====================

    /** 额定载荷 (t) */
    private String Q;
    /** 动载系数 */
    private String SportValue;
    /** 不均匀系数 */
    private String AsymmetryValue;
    /** 竖直方向载荷 (N) */
    private String Fv;
    /** 横向载荷 (N) */
    private String Fh;
    /** 竖直方向的力 (N) — 溜尾吊耳 */
    private String Fy;
    /** 力臂 L5 (mm) */
    private String L5;
    /** 有效长度 K (mm) */
    private String K;
    /** A点受力 (N) */
    private String FA;
    /** B点受力 (N) */
    private String FB;
    /** 弯矩 (N·mm) */
    private String M;
    /** 径向弯矩 (N·mm) — 管式 */
    private String Mb;

    // 应力分量
    /** A-A截面拉应力 (MPa) */
    private String PullA;
    /** B-B截面拉应力 (MPa) */
    private String PullB;
    /** C-C截面拉应力 (MPa) */
    private String PullC;
    /** B-B截面弯曲应力 (MPa) */
    private String BendB;
    /** C-C截面弯曲应力 (MPa) */
    private String BendC;
    /** 合成应力 (MPa) */
    private String ComposeStress;
    /** 孔挤压应力 (MPa) */
    private String HoleStress;
    /** 支撑板拉应力 (MPa) */
    private String Pull;
    /** 剪切应力 (MPa) — 管式 */
    private String CutStress;
    /** B-B截面剪应力 (MPa) */
    private String BcutB;
    /** C-C截面剪应力 (MPa) */
    private String CcutC;
    /** 弯曲应力 σ1 (MPa) */
    private String Sigma1;
    /** 轴向应力 σ2 (MPa) */
    private String Sigma2;
    /** 组合应力 σ3 (MPa) */
    private String Sigma3;

    // 比较符号和结果文字
    /** A-A截面比较符 */
    private String CA;
    /** A-A截面校核结果 */
    private String CAR;
    /** 孔挤压比较符 */
    private String HB;
    /** 孔挤压校核结果 */
    private String HBR;
    /** B-B截面比较符 */
    private String ZB;
    /** B-B截面校核结果 */
    private String ZBR;
    /** C-C截面比较符 */
    private String ZC;
    /** C-C截面校核结果 */
    private String ZCR;
    /** 支撑板比较符 */
    private String DE;
    /** 支撑板校核结果 */
    private String DER;

    // ==================== 吊盖专用字段 ====================

    /** 耳板厚度 T (mm) */
    private String m_dT;
    /** 销轴直径 d (mm) */
    private String m_dd;
    /** 偏心距 e (mm) */
    private String EDistance;
    /** 吊耳数量 */
    private String iEyeNum;
    /** 螺栓数量 N */
    private String m_iN;
    /** 载荷系数 Kc */
    private String Kc;
    /** 销轴截面面积 XZ (mm²) */
    private String XZ;
    /** A-A截面剪应力 VCutStress (MPa) */
    private String VCutStress;
    /** B-B截面拉应力 VPullStress (MPa) */
    private String VPullStress;
    /** C-C截面中心应力 CenterStress (MPa) */
    private String CenterStress;
    /** 螺栓预紧力 F0 (N) */
    private String F0;
    /** 螺栓应力 BoltStress (MPa) */
    private String BoltStress;
    /** 螺栓许用拉应力 (MPa) */
    private String BoltPermitPStress;
    /** B-B比较符 */
    private String CB;
    /** B-B校核结果 */
    private String CBR;
    /** 螺栓比较符 */
    private String CW;
    /** 螺栓校核结果 */
    private String CWR;
    /** 额定载荷(t) — 吊盖用 */
    private String Capability;
    /** 偏心距 — 吊盖截面 */
    private String m_de;
    /** 摩擦系数 — 吊盖螺栓 */
    private String m_dRubPara;

    // ==================== 模块5: 局部应力（WRC297） ====================

    /** 局部应力校核结果文字 */
    private String LocalcheckResult;

    // ==================== 销轴校核 ====================

    /** 销轴材料 */
    private String spindleMaterial;

    /** 销轴抗拉强度 */
    private String spindledResistSTR;

    /** 销轴屈服强度 */
    private String spindleSubmitSTR;

    /** 销轴安全系数 */
    private String spindleSafetyValue;

    /** 销轴屈强比 */
    private String spindleSubResSTR;

    /** 销轴许用拉应力 */
    private String spindlePermitPullStress;

    /** 销轴许用剪应力 */
    private String spindlePermitCutStress;

    /** 销轴载荷 F */
    private String spindleF;

    /** 载荷宽度 c */
    private String spindlec;

    /** 连接板间距 l */
    private String spindlel;

    /** c/l */
    private String spindler;

    /** 分布载荷 q */
    private String spindleDistributedLoad;

    /** 支座反力矩 Mab */
    private String spindleMab;

    /** 最大弯矩 */
    private String spindleMax;

    /** 最终弯矩 M */
    private String spindleM;

    /** 销轴直径 d */
    private String spindled;

    /** 销轴抗弯模量 W */
    private String spindleW;

    /** 销轴弯曲应力 */
    private String spindleBentW;

    /** 销轴剪力 */
    private String spindleShearForce;
    /** 销轴剪切面积 */
    private String spindleA;

    /** 销轴最大剪应力 */
    private String spindleMaxCut;

    /** 销轴合成应力 */
    private String spindleBentF;

    /** 比较符 */
    private String spindleZ;

    /** 校核结果 */
    private String spindleZResult;
    /** WRC局部应力：设备圆筒直径 D */
    private String localD;

    /** WRC局部应力：水平载荷 FH */
    private String localFh;

    /** WRC局部应力：补强板直径/宽度 D1 */
    private String localD1;
    // WRC297 无量纲参数
    private String mrF;
    private String nrF;
    private String mthitF;
    private String nthitF;
    private String mrM;
    private String nrM;
    private String mthitM;
    private String nthitM;

    // 0°方向
    private String Sigma_rFi;
    private String Sigma_rFo;
    private String Sigma_thetaFi;
    private String Sigma_thetaFo;
    private String Sigma_rM0i;
    private String Sigma_rM0o;
    private String Sigma_thetaM0i;
    private String Sigma_thetaM0o;
    private String Sigma_r0i;
    private String Sigma_theta0i;
    private String Tau0i;
    private String S0i1;
    private String S0i2;
    private String S0i3;
    private String S0imax;
    private String Sigma_r0o;
    private String Sigma_theta0o;
    private String Tau0o;
    private String S0o1;
    private String S0o2;
    private String S0o3;
    private String S0omax;

    // 180°方向
    private String Sigma_rM180i;
    private String Sigma_rM180o;
    private String Sigma_thetaM180i;
    private String Sigma_thetaM180o;
    private String Sigma_r180i;
    private String Sigma_theta180i;
    private String Tau180i;
    private String S180i1;
    private String S180i2;
    private String S180i3;
    private String S180imax;
    private String Sigma_r180o;
    private String Sigma_theta180o;
    private String Tau180o;
    private String S180o1;
    private String S180o2;
    private String S180o3;
    private String S180omax;

    // ==================== 补充应力/截面字段（增强板/吊盖/溜尾/管式） ====================
    private String pipeInnerDia;      // 管开孔内径 d = D0-2S3 (模板 {{d}})
    private String DDArea;            // D-D截面剪切面积 (模板 {{D}})
    private String AbendA;            // A-A截面弯曲应力 (模板 {{AbendA}})
    private String AcutA;             // A-A截面剪切应力 (模板 {{AcutA}})
    private String CombinedStessAA;   // A-A截面合成应力 (模板 {{CombinedStessAA}})
    private String CombinedStessA_A;  // A-A截面合成应力别名 (模板 {{CombinedStessA_A}})
    private String DcutD;             // D-D截面剪切应力 (模板 {{DcutD}})
    private String DbendD;            // D-D截面弯曲应力 (模板 {{DbendD}})
    private String CD;                // D-D比较符 (模板 {{CD}})
    private String CDR;               // D-D校核结果 (模板 {{CDR}})
    private String CC;                // C-C比较符(吊盖) (模板 {{CC}})
    private String CCR;               // C-C校核结果(吊盖) (模板 {{CCR}})
    private String Cbend;             // C-C截面弯曲应力(吊盖) (模板 {{Cbend}})
    private String BoltZE;            // 螺栓合成比较符 (模板 {{BoltZE}})
    private String BoltZER;           // 螺栓合成校核结果 (模板 {{BoltZER}})
    private String CcutC2;            // C-C剪切分量2 (模板 {{CcutC2}})
    private String CcurC;             // C-C合成剪切 (模板 {{CcurC}})
    private String ShearStressB_B;    // B-B剪切应力 (模板 {{ShearStressB_B}})
    private String ShearStressCC;     // C-C剪切应力 (模板 {{ShearStressCC}})
    private String Fh1;               // 水平分力1 (模板 {{Fh1}})
    private String Fh2;               // 水平分力2 (模板 {{Fh2}})
    private String weldLength;        // 焊缝长度 L (模板 {{L}})
    private String FixMoment;         // 固定力矩 (模板 {{FixMoment}})
    private String MaxDist;           // 最大距离 (模板 {{MaxDist}})
    private String LiSquereSum;       // 距离平方和 (模板 {{LiSquereSum}})
    private String HWeldStress;       // 水平焊缝应力 (模板 {{HWeldStress}})
    private String VWeldStress;       // 竖直焊缝应力 (模板 {{VWeldStress}})

    private String m_dWeldingHeight; // 焊脚高度 h (mm)

    // 局部应力中间参数（WRC297 查表输入 + 显示用）
    private String localSS;
    private String localD0SS;
    private String localS0SS;
    private String localS0SSS;
    private String localS0S;      // (模板 {{S0S}}) — 有补强板
    private String localMS;       // 弯曲应力参数 (模板 {{MS}}) — 有补强板
    private String localM_dWW;    // 等效宽度 (模板 {{m_dWW}})
    private String localLambda;   // λ = d/√(D·T) (模板 {{λ}})
}
