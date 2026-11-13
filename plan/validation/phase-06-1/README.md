# P6-1：实数域正确性

日期：2026-11-13。范围见[P6计划](../../phase-06-math-kernel.md)。**插件标量/精确与几何输入路径：符号复数结果及含无实数值根式/对数/反正弦反余弦子式的输入一律Undefined，与采样绘图路径一致。API契约、宿主未改。**

## 版本

| 项 | 值 |
| --- | --- |
| lava_plugin_api | 仅文档（PROTOCOL_POC的engine说明）；契约、能力2/5、制品未变 |
| lava_math_plugin | engine `symja-core-3.2.0/scalar-input-4/graph-input-3` |
| lava_note | 未改（`e766975e`） |
| 设备 | Samsung SM-S948W，Android17/API37，无线adb |

## 缺陷与修改

| 输入 | 修改前 | 修改后 | 原因 |
| --- | --- | --- | --- |
| `(-8)^(1/3)` | Exact `2·(-1)^(1/3)`，无近似值 | Undefined | Core取主值复根；`isComplex`只识别数值复数，符号复数被当作实数精确值显示与导出 |
| `log(-1)` | Unsupported（"I"） | Undefined | `I·π`无法转为结果节点时报不支持，而它在实数域没有值 |
| `sqrt(-2)*sqrt(-2)` | Exact `-2` | Undefined | 复数中间值相乘得实数；采样绘图对同一式得到NaN，两条路径不一致 |

`MathExactEvaluator`：求值前检查每个非整数次幂、`Log`、`ArcSin`、`ArcCos`子式有实数值（Core能判定时精确判定虚部为0，否则数值判定）；求值后没有有限double近似值时再检查虚部，`10^400`这类无double近似的实数仍为Exact。`MathGeometryEvaluator`对原文操作数使用同一检查，无实数值时不给出候选。奇数次根不按实根改写（`(-8)^(1/3)`不为`-2`），与迁移前exp4j的NaN一致；需要实根时另行设计。

## 结果

| 检查 | 结果 |
| --- | --- |
| 探测语料32项（[前](probe-before.tsv)/[后](probe-after.tsv)） | 仅上表`log(-1)`、`(-8)^(1/3)`状态改变，其余30项状态与结构不变 |
| plugin `testDebugUnitTest` | 33/33（新增`MathRealDomainTest`2项、`MathGeometryEvaluatorTest.aTypedOperandWithoutARealValueGivesNoExactAnswer`） |
| 真机`@install-plugin :math`（联合组+C3/C4生产用例） | 29/29步、71项用例通过 |

宿主未改，未重跑宿主JVM与`:absent`/`:recovery`（不经过插件求值语义）。
