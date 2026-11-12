# C2-R2-1：函数求解迁移与exp4j删除

日期：2026-11-11。范围见[R2计划](../../phase-05c-r2-constructions-and-cutover.md)的R2-1进展。**宿主runtime已无exp4j；函数零点/极值/交点构造与依赖重算改由插件Core求解。** R2整体仍进行中：纯坐标构造的精确结果、六个精确例子进入正式源/重开/导出尚未完成。

按用户2026-11-11的要求，本轮只在真机验证、不做API24专项验收；代码层面确认没有高于minSdk24的API调用（见下）。

## 版本

| 项 | 值 |
| --- | --- |
| lava_plugin_api | 基线`514781e`；math制品0.8.0-poc.1、能力2/4，基础api0.5.0-poc.1/wire3/0不变 |
| lava_math_plugin | 基线`e30d651`；versionName0.8.0-poc.1，engine`symja-core-3.2.0/scalar-input-2/graph-input-2`不变 |
| lava_note | `feat/math-plugin-migration`基线`cdd1bae0`；源v9不变 |
| 设备 | Samsung SM-S948W，Android17/API37，无线adb |

## 实现要点

- `solveGraphs`为第9个事务，复用plot lane、`onEvaluated`、`cancel`；GraphSolve1批量最多16题，种类为零点、极小/极大、与线/圆/函数交点、取值。原8个事务顺序不变（边界脚本检查）。
- 插件沿用宿主原有的采样、二分、残差最小化、极值细化与圆容差规则，用Core求值；与`evaluateGraph`共用原文解析。每题最多1024、每批最多4096个候选，超出为Unsupported，不截断。
- 宿主构造保持同步：只读完成的答案，缺答案时返回空并记录待求问题。编辑器和工作区预览等待当前请求的答案后才可创建；依赖重算在页面120ms合并后后台求解再重建。等待、超时或插件缺失时保留原依赖对象，只有确定结果（无交点、Unsupported）才按原规则删除。缓存按问题内容键，只存Ready/Unsupported。
- 删除宿主exp4j依赖、旧解析/求值、旧采样器、函数根查找器和`createFunctionPageWidget`；函数构造只接受插件解释过的输入。Profile的`math-graph-zoom`场景改为测插件graph路径，场景名与字段不变。

## 结果

| 检查 | 结果 |
| --- | --- |
| API JVM | 15通过（新增GraphSolveTest 4项） |
| 插件JVM | 24通过（新增MathGraphSolverTest 7项：大坐标位精确、闭区间端点、两种方向交点、圆、取值、Unsupported/超时/超额/取消、切点与极小残差根） |
| 宿主JVM全量 | 2233通过，0 fail/error/skip（删除旧exp4j采样器/求值测试13项，新增MathGraphSolvingTest 10项） |
| 构建 | API/插件/宿主Debug、Profile、Release及宿主AndroidTest；verifyProfileIsolation、verifyReleaseIsolation、插件lintDebug通过 |
| 边界脚本 | 通过：能力2/4、事务顺序保留，6个APK均无exp4j，构造/几何文件无exp4j/IPC/挂起调用 |
| lint NewApi | 宿主0、插件0；宿主仅有原有的4项lint错误（WrongConstant 1、RestrictedApi 3），InlinedApi警告为既有代码中的编译期常量 |
| 真机：R1联合组+MathLiveFunction+新增MathConstructionSolveDeviceTest | 52/52，最终连续两次 |
| 真机：MathPluginPocDeviceTest | 5/5 |
| 真机：PluginDocumentRecovery kill→verify | BeforeCommit、AfterCommit均按预期进程死亡后恢复通过 |
| 真机：卸载插件组（原4类+新增MathConstructionOfflineDeviceTest） | 5/5，之后重装插件 |

新增设备用例经真实插件验证：零点、极小值、函数与直线交点的预览；不支持的函数不产生点；依赖零点在函数变化后先保持原位置，求解后移到新零点；插件缺失时新函数构造不可创建，已有依赖点保留不删除。`MathPaperDeviceIntegrationTest`原先在宿主计算函数交点，现改为经插件计算同一组端点/不相交/切点用例。

## 过程中的问题

- 首轮新增用例零点y值断言过严（1e-9）。零点返回(根, f(根))，根二分到1e-6，与原宿主求解器相同，改为1e-5。
- 首轮联合组中`MathPluginComputeDeviceTest.cancelCloseAndPluginDeathReclaimOutputWithoutDocumentAccess`超时一次（刚安装插件后的第一组），单独连续4次及之后两次完整组均通过，记为偶发。
- 真机已切回中文。smoke套件73项中2项失败：`SettingsComposeUiTest`与`MainActivityReadingE2eTest`断言英文文案（"Backup"、"More options"），与本轮修改无关；此前英文环境下smoke全部通过。
- 测试期间临时关闭通知气泡，结束后恢复为1。

## 未覆盖

- API24设备（用户要求不做）；物理笔。
- 页面中拖动源对象后依赖函数构造的完整UI交互路径（属C3）；本轮在设备上验证的是页面使用的同一构建/重建/求解流程。
- 纯坐标构造精确结果、六个精确例子进入正式源/重开/导出、约束求解迁移（R2剩余）。
