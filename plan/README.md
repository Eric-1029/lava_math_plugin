# 数学插件迁移执行计划

日期：2026-11-08。本文管理三个仓库的执行顺序；各 phase 文件管理任务和验收。架构与数据所有权以 `lava_note/docs/ARCHITECTURE_AND_MIGRATION_PLAN.md` 为准。

## 仓库和文档位置

```text
StudioProjects/
├─ lava_note/                    # 原生 UI/renderer、正式源、分支 placement、缓存和导出
│  └─ docs/ARCHITECTURE_AND_MIGRATION_PLAN.md
├─ lava_plugin_api/              # Apache-2.0，通用协议与数学可选能力契约
└─ lava_math_plugin/             # 独立计算 APK、数学引擎、本目录的执行计划
   └─ plan/
```

- 宿主：[lava-crafter/lava_note](https://github.com/lava-crafter/lava_note)。本轮创建分支 `feat/math-plugin-migration`。
- 协议：[Eric-1029/lava_plugin_api](https://github.com/Eric-1029/lava_plugin_api)。
- 插件：[Eric-1029/lava_math_plugin](https://github.com/Eric-1029/lava_math_plugin)。
- 本地三个仓库并排时可打开[架构文档](../../lava_note/docs/ARCHITECTURE_AND_MIGRATION_PLAN.md)；跨仓库相对链接用于本地布局，GitHub 上按前述仓库路径查看。

架构约束在宿主文档维护，执行进度只在本目录维护，API 方法和字段规范随实现写入 API 仓库。修改其中一处时核对其他两处是否需要同步，不维护第二套阶段状态。

## 当前目标与审查结论

用户于2026-11-08明确：**lava_note拥有数学工作区/embed全部UI与全部存储；math_plugin只使用Symja Core计算；API只传输；必须输出精确数学结果。**

[当前代码与目标差异审查](reviews/2026-11-08-goal-alignment.md)：P4文档/保存职责偏差已由P5-A实现纠正：宿主独立模型/codec/保存，插件只计算，API移除持久化和编辑器投影。P5-B已完成有理数/根式/常量/大整数的精确最小链路；宿主生产仍用exp4j，真实入口/v7迁移在P5-C。P4测试通过不是最终目标达成。

## 已确认边界与当前状态

- 用户已确定使用 **Symja Core（matheclipse-core）取代 exp4j**。最小Core集成已在P3；P5-B先验收精确结果最小链路，P6扩展精确语义与符号覆盖，不再留待 P6 选择引擎。旧宿主计算器仅在迁移期间保留作对照，不建立长期自动回退分支。

- 用户在 P2 确认三个模块 minSdk 恢复到 24，compileSdk/targetSdk 维持 37；不再需要远程 Surface UI 的最低版本约束。
- 用户在 P2 明确插件不必负责渲染；改为宿主原生输入/绘图 + 独立 APK 数学计算，不再使用远程 Surface UI。
- 三个仓库已建立最小 Gradle/AIDL/计算 APK 与宿主 Debug 测试入口；完整既有数学功能和正式数据迁移仍待后续阶段。
- 当前三个模块 minSdk 为 24，compileSdk/targetSdk 为 37。P1 曾升级到 30，历史测试事实保留；P2 验收以恢复到 24 后的新产物为准。
- P0、P1、P2 已完成，P3 已按用户要求收尾（部分完成，技术验收未通过），P4完成历史合成事务检查点，现已识别只计算职责偏差；P5-A/B已完成API24验收，P5-C已完成（C1–C4；2026-11-13用户接受API37真机结果代替API24出口），P6已完成（2026-11-13），P7–P8待执行。[P2 验收记录](validation/phase-02-2026-11-07/README.md)：94 项 JVM、API 24/30/37 合计 36 项设备测试通过；三个模块最低版本与 APK/AAR 均为 24。历史记录见 [P0](baselines/2026-11-07/README.md)与 [P1](validation/phase-01-2026-11-07/README.md)。

## 后续平台维护范围

用户于 2026-11-08 确认：后续只保留 **API24** 的运行兼容与验收，不维护 API37 专项测试、性能矩阵或产物。保留共享测试（它们在 API24 运行）、必要的宿主兼容代码及 compileSdk/targetSdk 37 编译配置。P4 API37 专用目录和结果已移出受维护目录；P0–P3 的历史验收/原始元数据保留为归档，不再触发维护义务。物理笔体验仍须在 API24 实机独立验收，当前模拟器的软件注入不能代替。

**更新**：用户2026-11-11决定只在真机（SM-S948W，Android17/API37）验收、不做API24专项；2026-11-13接受以API37真机结果代替P5-C中要求API24与物理笔的出口。此后各阶段的设备验收在该真机上执行；minSdk24与compileSdk/targetSdk37配置保留，API24设备与物理笔未运行时如实记录。P7/P8计划中"仅API24"的平台门槛在开始该阶段时按此核对。

## 仓库执行顺序

第一轮：**note 建分支和基线 → note P1 minSdk 30 → P2 恢复 24 + api 计算契约 → plugin 独立计算 APK → note 原生编辑/渲染 pane → 双 APK 验收**。

| Phase | 仓库内执行顺序 | 完成后才可进入 |
| --- | --- | --- |
| [P0 准备与基线（已完成）](phase-00-preparation.md) | note → plugin（计划）→ api（现状核对） | P1 |
| [P1 宿主 SDK 升级（已完成）](phase-01-host-sdk.md) | note | P2 |
| [P2 最小双 APK PoC（已完成）](phase-02-apk-poc.md) | api → plugin → note → 双 APK 验收 | P3；本阶段是 Go/No-Go |
| [P3 批量计算与宿主渲染（检查点收尾）](phase-03-rendering.md) | api → plugin → note → 联调 | P4-A 承接剩余技术验收 |
| [P4 计算/存储历史检查点（有职责纠偏项）](phase-04-document-save.md) | api → plugin → note → 联调；历史结果保留 | P5-A纠偏 |
| [P5-A/B已完成 / P5-C功能迁移](phase-05-feature-migration.md) | 先api → plugin → note，精确门槛通过后扩大全量 | P6 |
| [P6 精确语义与Core能力扩展](phase-06-math-kernel.md) | plugin → note 回归；契约变更先到 api | P7 |
| [P7 采样与求解扩展](phase-07-sampling-solver.md) | plugin → note 回归；契约变更先到 api | P8 |
| [P8 清理与发布](phase-08-release.md) | api → plugin → note → 联合发布验收 | 发布 |

这里的顺序是实现依赖顺序，不代表每一步都要立即合并或发布。每次只在 API 仓库增加当前 phase 所需的契约，然后实现提供方和消费方；不先做完整插件框架。跨仓库交付记录各仓库 SHA 和所用 API 版本，保持两个应用消费同一份契约。

编译依赖只有 `note → api` 和 `plugin → api`；运行时 `note ↔ plugin` 通过 Binder/FD 交互。宿主不编译链接插件代码，API 不依赖任何应用或数学引擎。

## 阶段验收与记录

先按 P0 → P1 → P2 → P3 → P4 → P5 → P6 → P7 → P8 串行推进。P2 未通过时留在 P2 修正技术方案；P3 按已确认决策接入 Core，但不提前迁移真实笔记。阶段验收通过后才标记通过；本轮 P3 的检查点收尾不代表验收通过。

每个 phase 在对应文件补充：三个仓库的实际分支/SHA/API 版本、测试命令和结果、设备/API、人工交互或截图证据、性能对照（涉及性能时）、未通过项与下一步。未运行、被阻塞和失败分别记录；局部通过不等于全套通过。

2026-11-07 已完成 P0–P2。P1 曾将 SDK 升到 30（`b05619354cc923e6929f58ea6d14970e02db35c7`）；P2 按用户新决策恢复 24，并交付独立计算 APK 与宿主原生 UI PoC。三个仓库的实际构建 SHA/API 版本见 P2 验收记录。P3 于 2026-11-08 按用户要求收尾，未通过的缩略图断言及尚未执行的验收已转入 P4-A。P4-A 随后先于 P4-B 完成；P4-B 也已验收，真实数学工作区迁移仍在 P5。

当前状态：[C4验收记录](validation/phase-05c-c4/README.md)（[C4计划](phase-05c-c4-closure.md)）、[C3验收记录](validation/phase-05c-c3/README.md)；C1、C2（R1/R2）于2026-11-12完成，C3、C4于2026-11-13在真机完成。2026-11-13用户接受API37真机结果代替P5-C出口第5项及C3的"真正API24生产入口""API24物理笔体验"（API24设备与物理笔均未运行），P5-C完成，P6开始。以下为各检查点历史。[C1真实数据基础已完成](validation/phase-05c-c1/README.md)：168项定向JVM、API24的34项唯一设备/恢复用例通过。v7原件保留、v8对象ID/近似来源/精确缓存、并发保存与备份已接入宿主；真实源继续复用既有原子快照，撤销强制迁入PoC SQLite的旧设想。

[P5-A](validation/phase-05a/README.md)和[P5-B](validation/phase-05b/README.md)验收记录保留。[C2-1原始常量批量输入与正式main连接基础已验收](validation/phase-05c-c2-1/README.md)：math2/2 / math制品0.6.0-poc.1，基础api0.5.0-poc.1/wire3/0不变。宿主三个变体均含API客户端，peer/权限按变体配置，计算原文解释与结果仍只在插件；188项定向JVM及API24的20项唯一设备用例通过。当前生产编辑/采样仍依赖exp4j；下一步执行C2-2/C2-3消费者切换与删除runtime依赖，再验收C3交互/生命周期。P5-C整体未完成，P6不能提前开始。

2026-11-09：[C2-2数值输入已验收](validation/phase-05c-c2-numeric/README.md)，创建表单及点/圆数值输入使用异步Core结果，宿主源v9保留原文/精确缓存与v7/v8原件。191项JVM、API24的41项唯一设备用例通过。API契约不变，插件修复指数子式检查并使用scalar-input-2标识。函数/几何、统一几何缓存/导出和exp4j删除仍待完成，C2与P5-C保持进行中。

2026-11-09 / C2-2函数输入：已实现math2/3的函数解释/16384点批量采样契约及宿主异步创建/设置验证。生产函数几何、数学构造/约束、依赖重建、统一绘图/命中/冷导出和exp4j删除仍未完成；C2与P5-C保持进行中。详见[执行计划](phase-05c-production-migration.md)。

函数输入阶段已通过212项JVM及45项API24定向验收，范围与剩余出口见[记录](validation/phase-05c-c2-functions/README.md)。

2026-11-09：按用户要求，剩余C2分为[C2-R1统一函数几何](phase-05c-r1-function-geometry.md)与[C2-R2构造/约束及切换收尾](phase-05c-r2-constructions-and-cutover.md)。R1已完成、R2待执行；两项通过后才结束C2，C3仍独立验收。

C2-R1已通过[实时消费者与联合验收](validation/phase-05c-r1-live/README.md)：198项宿主JVM、17项插件JVM、54项唯一API24用例通过。函数工作区/embed/缩略图、绘图/命中/标签和冷预览/PDF已切Core几何，API2/3及源v9不变。R2负责正式源精确结果、构造/约束、依赖重算及exp4j删除，尚未开始；C2/P5-C保持进行中。

2026-11-11：迁移到Linux后，[真机复验](validation/phase-05c-r1-linux-device/README.md)R1联合组50/50（API37实机，非API24验收）、卸载插件4/4及进程死亡恢复通过；修复宿主API24 Canvas兼容调用和两项过期设备测试。R1状态不变，R2仍未开始。

2026-11-11：R2开始。[R2-1函数求解迁移与exp4j删除](validation/phase-05c-r2-1/README.md)：math能力2/4、制品0.8.0-poc.1追加solveGraphs；函数零点/极值/交点构造与依赖重算改由插件求解，宿主runtime exp4j已删除。真机52项联合组、卸载插件5项通过，按用户要求不做API24专项。纯坐标构造精确结果与六个精确例子进入正式源仍待完成，R2/C2/P5-C保持进行中。

2026-11-11：按最终目标复核后细化R2剩余步骤。[R2-2精确几何值与工作区显示](validation/phase-05c-r2-2/README.md)：math能力2/5、制品0.9.0-poc.1追加evaluateGeometry；构造对象与测量值由插件Core精确计算，工作区标签显示1/2、π、2√2、8π等精确值，保存重开保持。真机54项联合组、卸载插件5项通过。约束/依赖链的真实交互验收（R2-4）与联合回归（R2-5）待完成，R2/C2/P5-C保持进行中。

2026-11-12：[R2-3精确值显示、导出与六个例子](validation/phase-05c-r2-3/README.md)：API/插件不变。六个例子从真实创建表单经数学页求值保存、重开、embed冷预览PNG/PDF保持精确；按用户决定，导出为总是显示的对象绘制坐标/长度/半径标签，舍入或Core近似的小数标`≈`；canvas页面直接放置的数学对象也计算并保存精确值。R2-4约束/依赖链与R2-5联合回归待完成，R2/C2/P5-C保持进行中。

2026-11-12：[R2-4约束与依赖链](validation/phase-05c-r2-4/README.md)：API/插件不变。数学页上几何不能拖动，只经设置与依赖重建改变；按这两条路径，约束点投影、重建的线与中点链在真实点击/设置对话框下全部精确，取消与快改不提交旧答案。修正了链中近似答案挡住精确答案的缺陷（R2-2起）与约束点设置离开线的问题。R2-5联合回归待完成，R2/C2/P5-C保持进行中。

2026-11-12：[R2-5联合回归](validation/phase-05c-r2-5/README.md)：无代码修改。api → plugin → note从clean构建与JVM（18/28/2248）、6个APK边界核查、数学联合组57/57两次、卸载插件5/5、进程死亡恢复及全量设备套件回归通过（锁屏导致的批量失败解锁复跑通过；R1已知基线失败与需人工的TaskShortcut除外）。**R2完成，C2关闭**；下一步C3，P5-C整体仍进行中。

2026-11-13：[C3整体验收](validation/phase-05c-c3/README.md)：从笔记库进入的生产路径真机用例（入口、embed、分屏、画布数学编辑器、撤销/重做、后台/插件被杀/宿主进程死亡/插件卸载、复制/回收站、高频编辑）与联合组40步两轮通过；修复分屏embed不刷新、撤销添加/重做删除不写入存储，放置embed与画布编辑器添加进入历史（宿主`1d38c3ae`，API/插件未改）。三仓库JVM 18/28/2251、边界脚本通过。真机用例改由`lava_note/tools/device-test/run_e2e.py`脚本运行。两项API24出口待用户决定。

2026-11-13：[C4收尾](validation/phase-05c-c4/README.md)（[计划](phase-05c-c4-closure.md)）：修复迁移引入的硬编码中文渲染文字与写入正式源的构造默认名（依赖重建保留已存名称），数学字段请求ASCII键盘并由插件归一全角字符（engine `scalar-input-3/graph-input-3`，契约不变），分屏下编辑面板避让键盘。JVM 18/30/2254、边界脚本、真机联合组41步两轮通过。P5-C出口第1–4项按证据勾选；第5项"仅API24运行验收"与C3两项API24出口待用户决定，P6不能开始。

2026-11-13：用户接受API37真机结果代替API24出口，P5-C完成，P6开始。[P6计划](phase-06-math-kernel.md)按代码与Core探测重写为P6-1实数域正确性、P6-2精确结果规范形式、P6-3函数定义域/空洞/条件（需新能力）、P6-4回归与性能。[P6-1](validation/phase-06-1/README.md)：符号复数及含无实数值子式的输入改为Undefined（`(-8)^(1/3)`此前被标为精确复数），engine `scalar-input-4`；插件33项JVM、真机`:math`29步通过。

2026-11-13：[P6-2精确结果规范形式](validation/phase-06-2/README.md)：插件把由有理数与平方根构成的精确值写成常见最简形（`√2/2`、`√2 − 1`、`(√2 + √6)/4`、`√(10 − 2√5)/4`），保值并以double核对，其他因子不变；engine `scalar-input-5`，API契约与宿主排版不变。插件37项JVM、真机`:math`29步通过。下一步P6-3（函数条件与空洞，需新可选能力）。

2026-11-13：[P6-3函数定义域、空洞与条件](validation/phase-06-3/README.md)：math能力2/6、制品0.10.0-poc.1追加`analyzeGraph`/`GraphAnalysis1`；插件用Core求实数域条件与可去空洞的精确坐标，宿主在数学页、画布embed与导出上画空心圆和条件，数学页悬停预览空洞坐标，函数设置列出定义域与空洞；源格式v9不变，无2/6插件时不显示。JVM 20/43/2260、边界脚本、真机44步通过。下一步P6-4回归与性能。

2026-11-13：[P6-4回归与性能](validation/phase-06-4/README.md)：三仓库clean构建，JVM 20/45/2261、lint（插件0错误，宿主仍4个既有错误）、边界脚本、真机联合组44步（83项+3次预期进程死亡）通过。R2-5/C4没有性能数字，改为同机A/B（P6前插件对当前插件）：采样吞吐与内存在噪声内，冷启动+3–4%，精确lane约+1ms/项，APK +14KB/+18KB。修正插件服务停止时崩溃（`onDestroy`并发复制会话）、P6-2在API24–32上因API33专有`BigInteger`方法静默失效、P6-3分析串行拖慢首帧（冷缓存8个函数+98ms→+15ms）。P6完成，下一阶段[P7](phase-07-sampling-solver.md)。

2026-11-13：P7开始。[P7计划](phase-07-sampling-solver.md)按代码与采样探测重写为P7-A自适应采样与piecewise、P7-B参数/极坐标/隐式曲线（需新能力与宿主新对象，开始前需用户确认入口与源表示）、P7-C求导/方程组/依赖（依赖失去定义时当前被删除）。[P7-A](validation/phase-07-a/README.md)：插件在请求点数内自适应放点，跳跃/极点断开（`floor(x)`无竖线）、端点准确、振荡画带；`\begin{cases}`输入；engine `scalar-input-6/graph-input-4/analysis-2`，契约不变，宿主只改预览。JVM 51/2262、边界脚本、真机46步（85项+3次预期死亡）通过；采样代价+8–12%。

2026-11-15：用户决定P7-B：参数、极坐标、隐式曲线都做，入口沿用函数输入框（后续换成类似Desmos的原生输入框与toolbox，记为P7-D），工作区顶部按钮设置当前页的x/y步进与直角/极坐标，旧版本无需兼容新曲线，主笔记页不出现数学编辑器。P7-B拆为B1–B4。[P7-B1](validation/phase-07-b1/README.md)：去掉画布工具栏的数学编辑器动作（枚举项保留以免ProtoBuf序号错位，读写时移除）和画布上的编辑器与专用状态；笔记页上的旧数学对象照常显示。JVM 2263、真机联合组46步（84项+3次预期死亡）通过。

2026-11-15：[P7-B2数学页坐标设置](validation/phase-07-b2/README.md)：工作区顶部“坐标”按钮设置当前页直角/极坐标与x、y（半径、角度）步进，步进由插件求值并按精确值标注（π/2、1/3），随页面保存；数学页、缩略图与embed（画布、预览、PDF）都按源页设置画网格、坐标轴与数字标签。修正空页embed被当成缺失源、缺失占位文字倒置。JVM 2270、真机联合组47步（85项+3次预期死亡）通过。

2026-11-15：[P7-B3曲线计算能力](validation/phase-07-b3/README.md)：math能力2/7、制品0.11.0-poc.1追加`evaluateCurve`/`CurveResult1`；插件识别参数、极坐标与隐式曲线，参数/极坐标按屏幕空间自适应采样并断开跳跃，隐式用偏移网格的marching squares（交点二分、拒绝极点、鞍点子网格）。10条黄金曲线误差都在半像素内。JVM 24/53/2270、边界脚本、真机48步（86项+3次预期死亡）通过。

2026-11-15：[P7-B4宿主曲线对象](validation/phase-07-b4/README.md)，P7-B完成：`GeoObject.Curve`（原文、识别类型、t/θ范围），工作区函数输入框先读函数、否则由插件识别为曲线并出现范围字段；数学页、embed、缩略图与PDF绘制，点选取最近曲线，设置可改原文/范围；含曲线的源为v10（否则仍v9）；插件无2/7时保留原文、不绘制。修正既有问题：选中其他对象时创建的函数在编辑该对象后被依赖重建删除。JVM 2281、真机联合组50步（88项+3次预期死亡）通过。

2026-11-15：P7-C开始，按代码核对后拆为C1依赖与未定义、C2求导与函数切线、C3精确解集；用户决定未定义对象不显示但在工作区顶部列出、导函数在函数设置里创建、切线也支持函数。[P7-C1](validation/phase-07-c1/README.md)：构造没有结果时保留为未定义（不绘制、不点选、不作来源），依赖者随之未定义，源恢复后同一对象重新出现；来源删除、存储数据中的循环、超时各有状态；未定义状态保存（源v10）；点选取最近的点。JVM 2287、真机联合组51步（89项+3次预期死亡）通过。

2026-11-15：[P7-C2](validation/phase-07-c2/README.md)：可选能力math2/8 `differentiate`（api `0.12.0-poc.1`，engine `…/derivative-1`）：Core `D`给出导函数原文（打印后按方言读回校验）与位置处的精确值、斜率；宿主在函数设置里创建导函数（随原函数更新）和在x值处的切线（y=x²在1/3处斜率精确2/3，标签显示斜率），旧插件或不可求导时用数值斜率、拐角无切线；源v11。修正工作区重建把构造名称换成英文默认名。JVM api 25、plugin 60、note 2295通过；真机联合组53步（91项+3次预期死亡）与旧插件检查通过。

2026-11-16：[数学页性能与崩溃](validation/phase-07-perf/README.md)（开始C3时用户报告）：复杂函数崩溃是宿主绘制宽于屏幕的方程标签时钳制范围为空而抛异常（截断标签）；第一根手指落在对象上时双指缩放/平移无效（第二根手指改为缩放）；插件把函数树编译为机器实数求值（与Core逐点一致，复杂函数取样716ms→20ms，engine `…/graph-input-5/…/curve-2/…`），工作线程深栈并报告栈溢出；宿主共享插件绑定（避免冻结导致的15s超时）、预备视口外各半屏并沿用、合并请求、只在定义变化时半透明、单个函数失败不影响其他、裁剪线段并按路径描边。手势后几何就绪由0.5–1.5s降到≤12ms。JVM plugin 62、note 2298通过。

2026-11-16：[P7-C3精确解集](validation/phase-07-c3/README.md)，P7-C完成：可选能力math2/9 `solveExact`（api `0.13.0-poc.1`，engine `…/solve-1`，engine键各段缩短以满足80字符上限）：零点、极值和函数与函数/直线/圆的交点，方程为有理式时插件给出区间内全部实解（Aberth–Ehrlich＋Newton，次数≤4且有不含i的闭式时精确），带状态、残差与定义域排除值；宿主仍按数值候选选点，再换成解集中对应的精确解（源v12），超越函数与旧插件为标记的数值候选；精确解集是可选答案，拖动与依赖重建不等待。验收中修正中等缩放捏合掉帧（API29+硬件画布改用方头线段、像素列化简，手势p90 25–57ms→13–28ms）与性能测试的捏合手指落在系统边缘手势区。JVM api 28、plugin 68、note 2305，真机联合组58步（96项+3次预期死亡）与旧插件检查通过。
