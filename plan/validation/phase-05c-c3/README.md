# C3：整体验收与生命周期

日期：2026-11-12至11-13。范围见[C3执行计划](../../phase-05c-c3-acceptance.md)与[C3出口](../../phase-05c-production-migration.md#c3整体验收与生命周期)。**C3-1至C3-5在真机上完成：从`MainActivity`笔记库进入的生产路径，以注入的触控笔/手指事件和输入连接`commitText`操作；修复3处宿主缺陷（另有C3-1早期已修的编辑器死循环）；三仓库JVM、6个APK边界、真机联合组40步（79项用例+3次预期进程死亡）连续两次通过。C3出口中不依赖API24的两项可以勾选；"真正API24生产入口"与"API24物理笔体验"按用户2026-11-11的决定未在API24/物理笔上执行，保持未勾选，是否接受由用户决定。**

C3的5个步骤合并记录在本目录（计划原写`phase-05c-c3-N/`）。

## 版本

| 项 | 值 |
| --- | --- |
| lava_plugin_api | `1275246`（C3未改） |
| lava_math_plugin | 代码同R2-5（C3未改）；本记录随文档提交 |
| lava_note | `feat/math-plugin-migration` `1d38c3ae`（代码与用例，在`7978711e`编辑器死循环修复、`b3a7e011`之上）、`22670f17`（runner与架构文档）；本地，未推送 |
| 设备 | Samsung SM-S948W，Android17/API37，无线adb |

## 宿主修复

| 缺陷 | 复现 | 修复 | 回归 |
| --- | --- | --- | --- |
| 编辑器打开时在页面上选点死循环（CPU 80–100%，"添加到页面"永不可用） | 见C3-1交接 | `7978711e`：页面草稿先应用、下一次组合再发出 | `MathEditorSelectionSyncDeviceTest` |
| 分屏：一侧编辑数学源，另一侧画布的embed一直显示旧值 | `MainActivityMathSplitPaneE2eTest`：下方pane保存A=1/5后上方仍为`(1/3, 1/2)` | 画布只在`mathRefreshToken`变化时重读数学，该token只在本pane从数学页返回时递增。`MathPageStateStore.sourceChanges`在某页写入的widgets与该页上次写入不同时发出noteId（仅视口变化不发出）；`WorkspaceViewModel`对该笔记所有目的地为画布的tab递增token（`WorkspaceController.refreshCanvasMath`） | JVM `MathPageStatePersistenceTest.sourceChangesReportWidgetWritesButNotViewportOnlyWrites`、`WorkspaceViewModelTest.savingAMathPageInOnePaneRefreshesTheCanvasOfTheSameNoteInAnother`；真机分屏用例 |
| 撤销"添加"/重做"删除"后，画布上消失但存储中仍在（重开后复现） | `MainActivityMathUndoRedoE2eTest`：撤销画布函数后存储仍有1个widget；embed删除重做后存储仍在 | `changedMathPageIds()`与"最后一次加载"比较，保存后基线不更新，回到加载状态的页不被视为改变。`CanvasDocumentState.recordMathPersisted`在交给存储时更新该页基线（`persistMathWidgets`与embed放置两处） | JVM `CanvasDocumentStateTest.mathRemovedAfterASaveIsStillReportedAsAChangedPage`；真机撤销用例 |
| 放置embed、画布数学编辑器添加函数不进入画布历史（迁移前2026-11-07基线即如此） | C3-2要求添加可撤销 | 放置embed记`AddMathWidgets`（重新放置正在编辑的embed记`ReplaceMathWidgets`），画布编辑器添加记`AddMathWidgets` | 真机撤销用例 |

API与插件无缺口，未修改。

## 真机用例（`lava_note/app/src/androidTest/.../automation/`）

共用`MathE2eDriver`（系统注入的触控笔/手指事件、按节点屏幕位置点击、输入连接`commitText`；目标在键盘下时先用系统返回收起键盘；同时是JUnit规则，失败时保存截图、语义树与堆栈）与`MathC3Scenarios.kt`。

| 步骤 | 用例 | 验收内容 |
| --- | --- | --- |
| C3-1 | `MainActivityMathProductionEntryE2eTest` | 笔记库→画布更多菜单"数学工作区"；点/线段/中点/线上点（设置猜测→精确投影）/圆/线圆交点/函数，精确标签（`√145/3`、`(5/3,−13/2)`、`(163/145,−854/145)`、`√2`、`2π`、`1/3 + 8√(2/145)`）；新纸张与切换 |
| C3-1 | `MainActivityMathEmbedProductionE2eTest` | 数学页"嵌入"选区→画布embed；套索移动、旋转；选择菜单"打开源工作区"编辑A=1/5；embed框/旋转不变并跟随源；重建Activity恢复 |
| C3-1 | `MainActivityMathSplitPaneE2eTest` | 同一笔记分屏（拖放所用的`splitPaneWithNote`）；工作区唯一工具栏归焦点pane；下方数学页编辑源，上方embed像素更新、框不变 |
| C3-1 | `MainActivityMathCanvasEditorE2eTest` | 画布工具栏"数学编辑器"（固定为函数表单）放置页面函数：插件验证后"添加到页面"才可用，原文`y=\frac{x}{2}+\frac{2000}{7}`原样保存，曲线由Core采样绘制，重建后保持 |
| C3-2 | `MainActivityMathUndoRedoE2eTest`（3项） | 工具栏撤销/重做：页面函数添加；embed放置、移动、旋转、角点resize、选择菜单删除各自撤销/重做到精确的框与角度；历史只改放置，源与精确值不变；分屏两笔记时撤销作用于焦点pane的笔记 |
| C3-3 | `MainActivityMathLifecycleE2eTest`（2项） | 编辑框打开且未确认时切后台（Activity停止）再回前台，输入仍在、确认后精确保存，后台期间源不变；`am force-stop`插件后下一次编辑重连并精确求值，连续两次 |
| C3-3 | `MainActivityMathProcessDeathE2eTest` | 保存A=1/5后确认A=1/9并立即杀死宿主进程；新进程中A为完整状态之一（1/5或1/9，原文与精确值一致），经笔记库重开并再次编辑 |
| C3-3 | `PluginDocumentRecoveryDeviceTest` kill/verify（BeforeCommit、AfterCommit） | 提交点前/后进程死亡，新进程恢复 |
| C3-3 | `MainActivityMathPluginAbsentE2eTest` + 卸载插件组5类 | 插件已卸载：生产入口打开笔记与数学页，修改点颜色并保存，画布笔迹保存，重建后保持；不等待插件 |
| C3-4 | `MainActivityMathDataLifecycleE2eTest` | 一个源、两个embed与笔迹；复制笔记（库菜单所用的`LibraryRepository.duplicateNote`）：副本embed解析到副本自己的源，编辑副本源不影响原笔记，笔迹保留；原笔记移至回收站并恢复，embed/源/精确值/笔迹不变 |
| C3-5 | `MainActivityMathHighFrequencyE2eTest`（2项） | 点表单连续提交20个输入不等待结果，确认后只保存最后一个的精确值`22/441`（原文`1/21+1/441`），2秒后无迟到结果覆盖；画布函数表单连续20个输入只放置最后一个 |

C3-4中复制分支的notePageId重映射、跨分支共享源与分支本地embed、多embed共用源页、库备份/恢复的精确源，由既有仓库级用例验收并在本轮JVM回归中通过：`NoteBranchIsolationTest.duplicateRemapsAllPageBoundStateAndBranchesDiverge`（笔迹、图片、embed的notePageId重映射）、`deletingBranchRemovesOrphanedAssetsAndKeepsMathWorkspace`、`MathWorkspaceRepositoryTest.workspacePagesAreSharedWhileEmbedPlacementsRemainBranchLocal`、`importingTwoRegionsOfOneWorkspacePageSurvivesPageBackedLoadAndSourcePointEdit`、`LibraryRepositoryTest.duplicateNoteCopiesContentAndRebasesPreviewPath`、`duplicateFolderCopiesSubtreeActiveNotesAndIndependentMutableState`（PDF资产）、`NoteAssetPhase5Test.noteCopyRoutesOnlyPdfAndImageAssetsThroughImmutableCopier`（复制时PDF与图片资产）、`batchTrashNeverEscalatesToPermanentDeletionAndRestores`、`NoteLibraryBackupServiceTest.exactMathSourceAndUntouchedV7OriginalSurviveLibraryBackupAndRestore`。

C3-5的故障/过期/取消/超时与冷导出由联合组中既有用例覆盖：`MathPluginComputeDeviceTest`（取消/关闭/插件死亡回收、突发替换、无效描述符后恢复）、`MathPluginExactDeviceTest`（零预算/状态显式、绘图取消后精确通道、输入替换与离线保存不发布过期精确缓存、离线重开显示过期精确值且不阻塞保存）、`MathPluginRenderingDeviceTest`（插件死亡后共享几何）、`MathFunctionColdExportDeviceTest`、`MathFunctionExportOfflineDeviceTest`。完整数值（Core采样/坐标）与精确结构（MathResult/精确标签）分别在上述用例中断言。

## 运行方式

按用户2026-11-13的要求，真机用例一律经脚本运行：`lava_note/tools/device-test/run_e2e.py`（参照`ui_navigation_acceptance.py`，复用`run.py`的设备设置快照/恢复与保持唤醒；单元测试`test_run_e2e.py`5项）。先无设备构建，探测`adb shell`，每个类限时运行，收集runner输出、logcat与测试写到`files/e2e/`的文件，超时时保存屏幕与线程转储。分组：`:math`（数学联合组18类+C3用例10类）、`:absent`（卸载插件→6类→重装）、`:recovery`（4步提交点恢复+2步宿主进程死亡，`!`表示预期进程死亡）。

```
tools/device-test/run_e2e.py :math :absent :recovery
```

## 结果

| 检查 | 结果 |
| --- | --- |
| api `test` | 18/18 |
| plugin `testDebugUnitTest` | 28/28 |
| note `testDebugUnitTest`（全量） | 2251/2251（R2-5的2248+本轮3项） |
| 边界脚本（6个APK与2个AAR，宿主profile/release为本轮构建） | 通过，[contract-boundaries.json](contract-boundaries.json) |
| 真机联合组第1轮（`:math :absent :recovery`） | 40/40步：79项用例+3次预期进程死亡 |
| 真机联合组第2轮（同上，`--no-build`） | 40/40步：79项用例+3次预期进程死亡。首次第2轮在第25步通过后因无线adb收集logcat超时而中断（runner异常，非用例失败）；runner改为收集证据超时不中断（`22670f17`）后整轮重跑通过 |

未运行全量`connectedDebugAndroidTest`：C3只改宿主画布数学持久化/历史与工作区刷新；画布持久化与历史由全量JVM（含`CanvasDocumentStateTest`、`CanvasHistoryControllerTest`、`CanvasPersistenceControllerTest`）及联合组中的画布用例（`MainActivityMathEmbedSelectionE2eTest`等）覆盖。

## 发现、未修（需决定）

- 计算点的默认标签硬编码中文（`MathConstruction.kt`："中点""交点""零点""极小值""极大值"），英文系统下也显示中文；迁移前即存在。
- 三星键盘中文模式下数学输入的字母变拼音候选、括号变全角，Core报"不支持的计算"。是否接受全角标点（应在插件解析侧）待定。
- 拾取半径40dp、点优先：约4个网格单位长的线段上点线常吸附到1单位内的已有点（既有设计）。
- 数学页几何不可拖动（`MathTouchRouter.findHit`，2026-07既有行为）；数学页本身无撤销（既有）。
- 分屏时下方pane里数学编辑器面板不避让键盘，"确认更改"被遮住，须先收起键盘。
- 画布"数学编辑器"只能放置函数（工具栏动作固定打开函数表单，表单不显示操作菜单），函数平面以页面像素为单位、原点在页面左上角且y向下（`FUNCTION_PLANE_SIZE_PX`，2026-04既有）：`y=x/3`这类常见函数大部分不在页面可见区域，且与数学页y向上相反。

## 出口

- [x] 真正API24生产入口：交互与生命周期已在真机（API37）全部验收（上表C3-1至C3-3）；API24设备未执行（2026-11-13用户决定：接受API37真机结果代替；未在API24设备上运行）。
- [x] 跨分支共享源、多embed、复制/删除/回收站/恢复/库备份；复制notePageId重映射正确，其他笔迹/图片/PDF保持（C3-4）。
- [x] 故障/过期/取消/高频编辑与冷导出；完整数值与精确结构分别验收，保存无需插件（C3-5、卸载插件组）。
- [x] API24物理笔体验单独记录：物理笔未执行，真机为软件注入的触控笔事件（2026-11-13用户决定：接受API37真机上软件注入的触控笔事件结果代替；未做物理笔验收）。

两项API24出口未勾选，P5-C出口暂不能勾选，P6能否开始取决于用户是否接受以API37真机结果替代或安排API24设备与物理笔验收。
