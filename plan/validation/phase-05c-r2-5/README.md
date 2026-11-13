# C2-R2-5：联合回归与C2关闭

日期：2026-11-12。范围见[R2计划](../../phase-05c-r2-constructions-and-cutover.md)的R2-5。**api → plugin → note从clean构建，三仓库JVM、6个APK边界、数学联合组、卸载插件、进程死亡恢复及全量设备套件回归通过（已知基线失败与需人工的用例除外，见下）。R2完成，C2关闭；C3与P5-C整体仍待执行。**

按用户要求只做真机、不做API24专项。本轮无代码修改。

## 版本

| 项 | 值 |
| --- | --- |
| lava_plugin_api | `1275246`；api制品0.5.0-poc.1、math制品0.9.0-poc.1；基础wire3/0、math能力2/5 |
| lava_math_plugin | `fc8788f`；versionName0.9.0-poc.1（本轮clean构建并安装） |
| lava_note | `feat/math-plugin-migration` `be8154ab`；源v9 |
| 设备 | Samsung SM-S948W，Android17/API37；全量套件期间系统语言切为英文（用户操作），之后由用户切回 |

## 构建与JVM（api → plugin → note顺序）

| 仓库 | 结果 |
| --- | --- |
| api | `clean test assembleRelease lint`：18项JVM通过，lint无错误，api/math两个AAR |
| plugin | `clean testDebugUnitTest assembleDebug/Profile/Release lintDebug`：28项JVM通过，lint 0错误 |
| note | `clean`后Debug/Profile/Release与AndroidTest构建；2248项JVM通过；lint NewApi为0，仅原有4项lint错误（WrongConstant 1、RestrictedApi 3） |

## 职责与制品核查

边界脚本对新构建的6个APK与2个AAR：宿主3个变体无Core，插件3个变体含Core；6个APK都没有exp4j；基础wire3/0、math能力2/5、已有事务顺序保留；GraphResult1/GraphSolve1/GeometryEval1/ScalarBatch1/MathResult1格式；宿主源格式v9独立于传输；插件不创建文件、无保存协议，API无持久化类型；函数绘制/命中/标签无求值器或IPC，构造使用插件求解。

代码核查：宿主main中唯一的数学求值入口是插件客户端`MathInputClient`（evaluate/evaluateGraph/solveGraphs/evaluateGeometry）。`LatexPreviewParser`只把用户原文排版为输入预览，不求值。宿主保留的Double几何只作绘制、命中与交互投影（R2计划第2步的既定分工），精确结果由插件Core给出。

## 真机

| 检查 | 结果 |
| --- | --- |
| 数学联合组（R2-4的57项） | 57/57，连续两次（英文系统语言） |
| `PluginDocumentRecoveryDeviceTest` kill→verify（BeforeCommit、AfterCommit） | 2次按预期进程死亡，2次新进程恢复通过 |
| 卸载插件组（R2-1的5类） | 5/5，之后重装插件0.9.0-poc.1 |
| `RecentNotesProcessRecovery` prepare→force-stop→recover + Persistence | 通过 |
| `TaskPhase3Upgrade` 升级→force-stop→新进程校验 | 3/3 |
| 全量`connectedDebugAndroidTest`（排除卸载插件5类与`PluginDocumentRecoveryDeviceTest`） | 431项：345通过、14跳过、72失败；按下方分类复跑 |

### 全量套件失败的分类

全量运行37分钟期间手机重新进入安全锁屏，此后的Compose界面测试报"No compose hierarchies found"。解锁后逐类复跑：

| 类 | 复跑 |
| --- | --- |
| LavaComponents、FloatingNoteToolbar、ExternalPdfPlacementAction、WorkspaceChromeHost、WorkspaceTabBar | 9/9、16/16、5/5、12/12、4/4 |
| ImageStationaryConvergence、HistoryEditHardwareCost | 2/2、1/1 |
| TaskSidebar | 首次因前面测试清空数据库缺少task bootstrap失败；按Orchestrator方式清数据后2/2 |
| TaskNavigation（phase8参数） | 6/7，唯一失败（拖动15秒超时）清数据后单独复跑通过 |

与R1 Linux记录一致的既有基线失败（与数学迁移无关）：`HistoryCachedHighPanDeviceTest`（1/3）、`PdfFastScrollTapStopConvergenceDeviceTest`自然停止、`PageThumbnailNavigationDeviceTest.reopenCentersLatestPageAndReorderUsesStableId`。

未运行：`TaskShortcutDeviceTest`/`TaskShortcutColdDeviceTest`需要人工确认系统"添加"对话框（R1同样未覆盖）；landscape套件（R1已知横屏失败，本轮未跑）。

## C2出口

- 几何契约先到api：math2/4 solveGraphs（R2-1）、2/5 evaluateGeometry（R2-2），能力按次版本协商，已有事务与格式不变。
- 已用计算消费者切换Core：数值/函数输入（C2-1/C2-2）、函数几何（R1）、函数求解构造（R2-1）、精确几何与测量（R2-2）、标签/导出（R2-3）、约束与依赖链（R2-4）；宿主无第二套求值器。
- 六个精确例子进入真实工作区/embed源、重开与PNG/PDF（R2-3）。
- main/runtime无exp4j；API无Core/文档格式，插件无存储/UI（本轮边界脚本）。

## 未覆盖（转C3或已知）

- C3：真实键盘/toolbox入口、选择/拖动（数学页几何当前不可拖动）/resize/旋转、多pane、Undo/Redo、后台/重连、跨分支共享源/复制/回收站/备份、故障与高频编辑的整体验收。
- API24设备与物理笔（受维护目标；本轮按用户要求只用真机）。
- 已知基线失败与上述未运行用例。

## 真机注意事项（补充）

- 全量套件运行时间长，需关闭自动锁屏或保持解锁；锁屏后Compose测试成批报"No compose hierarchies found"。
- 不经Orchestrator逐类复跑时，先`pm clear`调试包，否则前一个测试清空的数据库会使task相关测试缺少bootstrap。
- `connectedDebugAndroidTest`结束会卸载宿主Debug与测试APK，之后需重装。
