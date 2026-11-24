# P8-3：宿主复查

日期：2026-11-23。范围见[P8计划](../../phase-08-release.md)仓库执行顺序第3步：宿主升级到同一API版本，复查P5已完成的生产exp4j移除与计算消费者切换，确认数学工作区/embed UI、renderer、存储/格式迁移、placement、缓存与导出保留，并复查宿主APK的第三方声明。**宿主计算职责与边界均符合；边界脚本补上P7-D新增的公式输入/排版代码；三个仓库的过时状态说明已更正。宿主APK没有任何许可/第三方声明界面（upstream也没有），本迁移只把exp4j换成同为Apache-2.0的协议库；是否给宿主加许可界面由用户决定。**

## 版本

| 项 | 值 |
| --- | --- |
| lava_plugin_api | `47ddf19`：README过时的“消费者待迁移”说明更正 |
| lava_math_plugin | README开头的P5-C状态段落替换为当前状态 |
| lava_note | `feat/math-plugin-migration` `f901057f`：依赖`com.lavacrafter.plugins:math:1.0.0-alpha.1`（P8-1）；边界脚本新增公式输入检查；架构文档状态更正 |

## 复查

- **API版本**：宿主`implementation("com.lavacrafter.plugins:math:1.0.0-alpha.1")`，由`settings.gradle.kts`的`includeBuild("../lava_plugin_api")`替换为并排源码构建（宿主单独检出无法构建，与插件相同）。相对分支起点`3858d44b`，宿主依赖的变化只有：加入math（及api）、删除`net.objecthunter:exp4j:0.4.8`。
- **exp4j**：宿主源码（含注释）、运行时类路径与6个APK均无exp4j；宿主APK无Symja Core。
- **计算消费者**：调用插件客户端的只有`math/compute/`（`MathInputClient`、`MathFunctionPreparer`、`MathFunctionInputs`、`MathNumericInputs`、`MathConstructionSolver`、`MathExactGeometrySolver`、`MathComputeConfig`）、`AppContainer`与`MathPageScreen`。宿主Double几何（`MathGeometry`/`MathConstruction`/`MathIntersections`等）按R2设计只作绘制、命中与交互投影，构造读取已完成的求解结果（同步查表）。
- **绘制热路径**：所有含`onDraw`/`draw`的文件都不引用插件客户端，宿主数学/画布代码无`runBlocking`或阻塞Future；边界脚本对绘制/命中/标签与构造文件的检查通过。
- **新增边界检查**：P7-D的`math/input/`（公式模型、解析、排版、键盘、输入框）与`MathLatexPreview`不得引用`com.lavacrafter.plugin`、插件客户端、`suspend fun`或`runBlocking`——它们只编辑与排版原文，不计算。
- **保留的宿主功能**：宿主主代码自P7收尾回归（真机联合组59步）以来只有P8-1的依赖版本变化，工作区/embed UI、renderer、源v9与迁移、placement、缓存、PNG/PDF导出的覆盖沿用该回归；本步重跑宿主全部JVM测试。双APK安装/升级/卸载/备份恢复在第4步。
- **过时说明**：宿主架构文档的状态行（仍写“R2与exp4j删除未开始”）、问题表中的C3出口与exp4j行、依赖段落；API README（“函数/几何/采样消费者仍待迁移”）；插件README开头（P5-C C2-1时的状态与“exp4j删除仍待”）。均改为当前状态，按日期的历史段落不改。

## 宿主APK许可

- 宿主自身为Apache-2.0（`LICENSE`：Copyright 2026 Muchen Jiang (lava-crafter)）。release运行时类路径185个模块（[清单](host-runtime-licenses.txt)，由[脚本](host_runtime_licenses.py)复用插件的声明生成器得出）：Apache-2.0 180、BSD 5（commonmark 4个BSD-2-Clause、datastore内嵌protobuf BSD-3-Clause），另有本项目的协议库（Apache-2.0）。**没有GPL/LGPL组件，宿主不含Symja、插件代码或exp4j**，宿主Apache-2.0不受插件GPL-3.0影响（两者是独立APK，只经AIDL通信）。
- 宿主APK内的许可材料只有10个AndroidX jar随带的`META-INF/androidx/.../LICENSE.txt`；没有宿主自身许可、Apache-2.0全文、commonmark/protobuf的BSD版权声明或原生库（pdfium、ink等）的声明，也没有任何显示许可的界面。`origin/main`同样如此（仓库中除`LICENSE`外没有许可/声明文件），属于宿主既有情况。
- 本迁移带来的变化：删除exp4j（Apache-2.0）、加入lava_plugin_api（Apache-2.0，无NOTICE文件）。Apache-2.0对再分发的要求（附许可副本、保留NOTICE）与此前的exp4j相同，迁移没有新增义务种类。

## 结果

| 检查 | 结果 |
| --- | --- |
| api `clean test assembleRelease lint` | 34/34，lint 0错误 |
| plugin `clean testDebugUnitTest lintDebug assembleDebug/Profile/Release` | 72/72，lint 0错误 |
| note `clean testDebugUnitTest assembleDebug/Profile/Release` | 2323/2323 |
| note `lintDebug` | 仍是4个既有错误（WrongConstant 1：debug专用`HistoryEditCostActivity`；RestrictedApi 3：upstream墨迹渲染有意`@OptIn(InkInternalOnlyApi)`调用`CanvasStrokeRenderer.create`），NewApi 0 |
| note `lintRelease`（首次运行） | 同样3个RestrictedApi错误（不含debug源集的WrongConstant）；与数学无关，文件在`origin/main`上相同，本分支只把其中一处`quickReject`换成API24兼容写法 |
| 边界脚本（6个APK、2个AAR，含新增的公式输入检查） | 通过（[结果](contract-boundaries.json)） |

构建时三个仓库的工作区有本步的文档修改，所以插件APK的源码提交带`-dirty`；第4步的发布验收在提交后重新构建。

## 需要用户决定

- **宿主APK的许可声明**：宿主没有许可界面或第三方声明（upstream亦然）。可选：在本分支给宿主加“开源许可”页（随APK附带Apache-2.0全文与按类路径生成的声明，类似插件的生成器与`--check`）；或作为宿主既有问题留给upstream处理，本迁移只记录。
- P8-2遗留：两个源码仓库是私有的，向他人分发插件APK前须公开或以其他方式提供源码。
