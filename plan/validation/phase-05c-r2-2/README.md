# C2-R2-2：精确几何值与工作区显示

日期：2026-11-11。范围见[R2计划](../../phase-05c-r2-constructions-and-cutover.md)的"剩余步骤"与R2-2进展。**构造对象与测量值可由插件Core精确计算并在工作区标签显示；六个例子经Core、Binder、宿主保存/重开后保持精确。** R2整体仍进行中。

按用户要求只做真机、不做API24专项；确认没有高于minSdk24的API调用（lint NewApi为0）。

## 为何调整计划

按最终目标（宿主UI/存储、插件只用Core计算、API只传输、输出精确结果）复核：输入值在源v9已有精确缓存，但画布标签由宿主以Double计算并显示小数；派生对象没有任何精确值。计划因此细化为R2-2精确几何值、R2-3显示与六个例子、R2-4约束与依赖链、R2-5联合回归，方向不变。

## 版本

| 项 | 值 |
| --- | --- |
| lava_plugin_api | 基线`5ee9c6f`；math制品0.9.0-poc.1、能力2/5，基础wire3/0不变 |
| lava_math_plugin | 基线`9d0b23b`；versionName0.9.0-poc.1，engine不变 |
| lava_note | `feat/math-plugin-migration`基线`f93a9d4c`；源v9不变（新增可选缓存字段） |
| 设备 | Samsung SM-S948W，Android17/API37，系统语言中文 |

## 实现要点

- `evaluateGeometry`为第10个事务，exact lane、`onExactEvaluated`/`cancelExact`。GeometryEval1含中点、分点、线线/线圆/圆圆交点、三点圆、旋转、镜像、投影、平行/垂线/中垂线/延长/切线/角平分线、长度、角度、圆测量共18种。操作数为原文、先前精确结果的MathValue树或近似Double。
- 插件按宿主几何定义及退化回退计算；任何近似操作数使该项输出为Approximate；节点集外结果（如ArcTan(2)）为Approximate，不发明节点；有理根式超过24位不做因式分解，改为Approximate。受限Core无法求值两参数ArcTan（展开为If），改用单参数ArcTan并按宿主atan2约定选象限。
- 宿主构造时记录配方：种类与构造实际使用的Double操作数。求值时只在本widget及其声明的源widget内按Double位匹配精确来源，歧义视为近似，避免把偶然相等的数当成精确值。数学页在编辑停顿300ms后后台求值，只并入几何未变的对象，不改几何、不算用户编辑；结果作为派生缓存与对应Double位绑定，几何变化即失效。
- 显示：点坐标`(x, y)`、线长、圆半径的屏幕标签及测量列表优先显示精确文本（如`1/2`、`π`、`2√2`、`8π`），无效或近似时保持原小数。
- 修复既有精度问题：中点、平行线、垂线、中垂线、延长线、角平分线从选中点取锚点时经Compose `Offset`（Float）转换，输入的1/3会变为0.33333334；改为Double。

## 结果

| 检查 | 结果 |
| --- | --- |
| API JVM | 18通过（新增GeometryEvalTest 3项） |
| 插件JVM | 28通过（新增MathGeometryEvaluatorTest 4项：分数/根式/π/大整数、链式精确、近似与ArcTan/大根式、退化与失败） |
| 宿主JVM全量 | 2239通过（新增MathExactGeometryTest 5项、源持久化1项） |
| 构建/边界/lint | 三仓库Debug/Profile/Release与宿主AndroidTest、隔离检查通过；边界脚本确认能力2/5、事务顺序保留、6个APK无exp4j；lint NewApi为0，宿主仅有原有4项lint错误 |
| 真机：新增精确几何用例 | 3/3（MathExactGeometryDeviceTest、MathExactLabelsScreenDeviceTest、MathConstructionSolveDeviceTest） |
| 真机：数学联合组（含上述新类） | 54/54，连续两次 |
| 真机：PoC、进程死亡恢复 | 5/5；BeforeCommit、AfterCommit均恢复通过 |
| 真机：卸载插件组 | 5/5，之后重装插件 |

六个例子在真机的检查（MathExactGeometryDeviceTest）：输入经Core得到`1/3+1/6→1/2`、`9007199254740993+1→9007199254740994`、`\sqrt{8}→2√2`（直径`4√2`、面积`8π`）、`\sin(\pi/6)→1/2`、`\pi→π`、`\sqrt{2}→√2`；(1/2, π)与(√2, 0)的中点y为`π/2`、x含√2；`0.1`保持近似小数。经源存储保存与重新读取后仍相同。真实数学页（MathExactLabelsScreenDeviceTest）自行完成求值并保存缓存，重开后为`1/2`、`π`、`2√2`、`8π`，屏幕截图见[workspace-exact-labels.png](workspace-exact-labels.png)：点标签`(1/2, π)`，圆标签`(r=2√2)`。

## 过程中的问题

- 首个设备用例通过`saveMathWorkspaceWidgets`保存测试笔记时，因测试笔记没有画布页内容，预览步骤报错；改用源存储保存/重开和独立的冷预览/PDF生成。
- 导出检查发现：冷预览与PDF本来不绘制点/线/圆测量标签（既有行为，截图只有几何）。因此导出中没有几何精确值可显示，本轮不声称导出显示精确标签；P5-B精确公式渲染不受影响。

## 未覆盖

- 拖动/修改源对象后依赖对象与约束投影的精确重算在真实交互中的验收（R2-4；配方已在依赖重建时随新对象生成，但未做真实拖动验收）。
- canvas中embed编辑路径不主动求值（只显示已保存缓存）。
- 真实键盘/toolbox创建流程、物理笔、API24设备。
