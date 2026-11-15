# P7-B3：曲线计算能力（math2/7）

日期：2026-11-15。范围见[P7计划](../../phase-07-sampling-solver.md)的P7-B3。**新增可选能力math2/7（制品0.11.0-poc.1）：第10个方法`evaluateCurve`与格式`CurveResult1`。插件从原文识别参数曲线`(x(t), y(t))`、极坐标`r = f(θ)`和隐式方程`F(x,y) = G(x,y)`并按视口采样；请求带两轴各自的像素尺寸。宿主只增加客户端方法（B4才有对象与界面）。**

## 版本

| 项 | 值 |
| --- | --- |
| lava_plugin_api | math能力**2/7**、制品**0.11.0-poc.1**：`evaluateCurve`追加在最后（plot lane、`onEvaluated`、`cancel`），格式`CurveResult1`；原9个方法与顺序、其他格式不变 |
| lava_math_plugin | engine `symja-core-3.2.0/scalar-input-6/graph-input-4/analysis-2/curve-1`；`MathCurveEvaluator.kt`（识别、`ParametricSampler`、`ImplicitTracer`） |
| lava_note | `MathInputClient.evaluateCurve`、`MathCurveQuery/MathCurveResult`（核对hash、revision、回显范围与engine） |
| 设备 | Samsung SM-S948W，Android17/API37，无线adb |

## 契约（`CurveResult1`）

状态READY/UNSUPPORTED/TIMEOUT；类型UNKNOWN（仅失败）/PARAMETRIC/POLAR/IMPLICIT及参数名（`t`、`θ`、空）；回显参数范围与视口；≤16384个点（x、y、是否与前一点相连），不相连的点开始新的一段，所以一个结果可含多支和闭合环、x不必递增；≤300KiB。请求：原文≤2048字符，参数范围有限递增（|t|≤1e6），视口±1e8，两轴每像素的数学单位为正（每轴≤1e5像素），点数2..16384，预算0..2000ms。

## 插件

- 识别：顶层一对括号且有一个顶层逗号为参数曲线（变量t）；左边为`r`或`r(θ)`为极坐标（θ可写`\theta`、`θ`、`theta`）；其他含x、y的单个等式为隐式（`xy`读作x·y）。函数参数需要括号（`\cos(t)`，与整个方言一致）。
- 参数/极坐标：四分之一点数（≤256）在参数上均匀，再按屏幕空间（两轴各自的像素）细分：视口内曲线离弦超过半像素或遇到无定义段处优先，最小宽度为范围的2⁻²⁴。相邻点在弦足够近或二分显示间隙趋于0时相连，`(\tan(t), t)`在±π/2处断开。
- 隐式：marching squares，格子≥6像素（网格点约≤20000），网格偏移无理数比例的一格（原点之类的点不会落在顶点上）；格边上的交点二分细化，交点处残差大（跨极点的变号）不算；鞍点格在4×4子网格上重新追踪（folium的结点），否则按中心符号；交点连成线段与闭合环。小于一格的特征可能漏掉。
- 支持piecewise（隐式用double求值器）。

## 黄金几何（`MathCurveGoldenTest`，[golden.tsv](golden.tsv)）

视口[-4,4]²、800×800px。未覆盖：真曲线（视口内，离边3px以上）到所画线段的最大距离；叠出：所画线段到真曲线的最大距离（错误连线）。真曲线由闭式或已知参数化密集采样。

| 曲线 | 未覆盖 | 叠出 |
| --- | --- | --- |
| 参数圆`(\cos(t), \sin(t))` | 0.14px | 0.01px |
| 利萨如`(3\sin(3t), 3\sin(4t))` | 0.43px | 0.41px |
| 心形线`r = 1 + \cos(\theta)` | 0.24px | 0.02px |
| 玫瑰线`r=3\cos(4\theta)` | 0.41px | 0.39px |
| 螺线`r(\theta)=\frac{\theta}{4}`，θ∈[0,6π] | 0.34px | 0.31px |
| 隐式圆`x^2+y^2=4` | 0.24px | 0.04px |
| 双曲线`x^2-y^2=1`（两支） | 0.25px | 0.05px |
| 笛卡尔叶形线`x^3+y^3=3xy`（结点） | 0.36px | 0.26px |
| `y=\frac{1}{x}`作为隐式（极点） | 0.23px | 0.09px |
| `(\tan(t), t)`（跳跃） | 0.13px | 0.04px |

阈值都是1px；全部在半像素内。

## 结果

| 检查 | 结果 |
| --- | --- |
| api `clean test assembleRelease lint` | 24/24（新增`CurveResultTest`4项），lint 0错误 |
| plugin `testDebugUnitTest`、lint | 53/53（新增`MathCurveGoldenTest`2项），lint 0错误 |
| note `testDebugUnitTest`、lint、Profile/Release隔离 | 2270/2270；仍4个既有lint错误；隔离通过 |
| 边界脚本 | 通过：能力2/7、`evaluateCurve`在最后、AAR导出`CurveResult`（[contract-boundaries.json](contract-boundaries.json)） |
| 真机`MathCurveDeviceTest` | 通过：经Binder识别三类、参数圆的点都在单位圆上、folium的点都在曲线上（残差/梯度<半像素）、`xy=1`与`tan`不跨越连线、未知符号为Unsupported；1440px宽视口耗时（Debug插件）：参数30ms、极坐标20ms、`xy=1` 179ms、folium 585ms（[device-timings.json](device-timings.json)） |
| 真机联合组`@install-plugin :math :absent :recovery` | 48/48步（47步+单独重跑的`MathFunctionInputDeviceTest`；该类在联合组中报“No compose hierarchies found”，即R2-5记录的环境问题，重跑3/3）：86项用例+3次预期进程死亡（[结果](p7b3-joint-results.json)） |

## 过程中发现

- 方言中`\cos t`（无括号）被读成`cost`，`y=\sin x`同样不支持：函数参数需要括号；留给P7-D原生输入框（插入带括号的模板）。
- folium的结点恰在网格顶点（值为0）时鞍点检测不到而抄近路2.5px：网格偏移解决；鞍点格用子网格。
- 隐式曲线的耗时主要是网格求值（约20000次）；全宽视口Debug插件约0.2–0.6s，在预算内。

## 未做

- 宿主对象、输入识别、渲染与保存（P7-B4）。
- 小于一格的闭合环或孤立点；切点处的高阶接触只按网格精度。
