# C2-R1：Linux迁移后真机复验

日期：2026-11-11。开发环境从Windows迁到CachyOS后，在真机上复验[R1](../phase-05c-r1-live/README.md)。**R1联合组50/50在真机连续两次通过；卸载插件4/4、宿主进程死亡恢复2组通过。** 本轮不是API24验收：受维护目标仍为API24，本轮按用户要求只用真机（API37），没有运行模拟器。R2未开始，C2/P5-C仍进行中。

## 环境

| 项 | 值 |
| --- | --- |
| lava_note | `feat/math-plugin-migration`：基线`93e20bc9ecbef124e53fe04f6b245192ed4c71c8`，本轮修改提交为`cdd1bae0` |
| lava_math_plugin | `main` @ `4a48abb6d8b328fc5c88c927f98b405931178d34`，Debug 0.7.0-poc.1 |
| lava_plugin_api | `main` @ `514781e4da8a41e7b058fe53c411ebecb6ef2b21` |
| 主机 | CachyOS，OpenJDK 21.0.12，Gradle 9.6.1 wrapper，AGP 9.3.0，仅命令行（无Android Studio） |
| 设备 | Samsung SM-S948W，Android 17 / API37，无线adb，系统语言英文（en-CA） |

签名沿用迁移交接的原debug证书；三个仓库的构建和JVM测试在Linux上通过：api 2、math 9、plugin 17、宿主2236，0 fail/error/skip。

## 本轮修改

- `ink/CanvasApiCompat.kt`：`Canvas.quickReject(RectF)`是API30、`clipOutRect(RectF)`是API26，minSdk24设备上直接调用会抛`NoSuchMethodError`。`BaseHighInkHistoryRenderer`和`PageBackgroundRenderer`改用按SDK分支的兼容函数；API≥30调用的方法不变。**API24设备上尚未实测。**
- `MathPageNavigationDeviceTest`：切换页面要先保存，期间标签为`busy`禁用。原断言在点击后立即检查选中，联合组中偶发失败（标签仍为Disabled）。改为最多等待20秒选中后再断言，断言本身不放宽。
- `TaskChromeThemeComposeUiTest.editorActionsRemainReachableWithLargeFontAndReducedHeight`：自`29dfda2e`（2026-10-19）起资料区仅在`materialsEnabled`时显示，fixture未开启，所以找不到`task-editor-create-material`。fixture改为开启资料区。
- `tools/device-test`：去掉硬编码的`/tmp/opencode`临时目录、`/home/lava`的asm路径和NDK路径；冻结的历史实验脚本未改。

## 真机结果

| 检查 | 结果 |
| --- | --- |
| R1联合组（`phase-05c-r1-cold/api24-summary.json`的类 + `MathLiveFunctionDeviceTest`） | 50/50，连续两次 |
| 卸载插件（Absent、NumericEditorOffline、FunctionOffline、FunctionExportOffline） | 4/4，之后重装插件 |
| `PluginDocumentRecoveryDeviceTest` kill→verify（BeforeCommit、AfterCommit） | 2组均按预期死亡后恢复通过 |
| `MathPluginPocDeviceTest`单独 | 5/5 |
| `RecentNotesProcessRecovery` prepare→force-stop→recover + Persistence | 通过（首轮有一次10秒超时，单独及整组重跑通过） |
| `TaskPhase3Upgrade` 升级→force-stop→新进程校验 | 3/3 |
| deviceAcceptance smoke / recovery / tasks-navigation-phase8 | 通过 |
| recovery-trash | 套件内一次超时；`MainActivityTrashWorkspaceE2eTest`单独通过 |
| 全量connectedDebugAndroidTest（排除需卸载插件/需顺序执行的类） | 424项中402通过；失败项分类见下 |

## 已有失败（HEAD基线同样失败）

用未修改的`93e20bc9`另建worktree构建并装到同一台手机，以下失败在基线上完全一致，与本轮修改和数学功能无关：

- `HistoryCachedHighPanDeviceTest`（每次1–2项，见`docs/performance/phase4.1c-presentation-replacement.md`）
- `PdfFastScrollTapStopConvergenceDeviceTest` natural-stop/thumb-release（PDF回归记录针对Tab S11）
- `ImageStationaryConvergenceDeviceTest`（naturalFling见2026-11-03记录；checkerboard像素断言在本机也失败）
- `PageThumbnailNavigationDeviceTest.reopenCentersLatestPageAndReorderUsesStableId`（2026-10-29已记录）
- landscape套件65/72：Home网格、侧栏和Settings宽度用例；本机横屏高度仅384dp
- `CanvasToolbarLayerComposeUiTest`横屏21/22：`penBrushColorNavigationOpensOneEditor`

全量connected中其余失败为环境或执行方式问题，按文档方式重跑后通过：`TaskNavigationDeviceTest`需要phase8参数；`TaskShortcutCold`、`TaskPhase3Upgrade`、`RecentNotesProcessRecovery`需要跨进程顺序执行，Orchestrator每项清数据。`MathPluginPocDeviceTest`的3项失败是Google Messages悬浮气泡遮住“保存到宿主”按钮；临时关闭气泡后通过，之后已恢复。

## 未覆盖

- API24设备（受维护的验收目标）：本轮未运行；`CanvasApiCompat`的API24分支只经过编译和审查。
- `ui_navigation_acceptance.py --phase 8`（`TaskShortcutDeviceTest`需要人工确认系统“添加”对话框）。
- 物理笔、完整IME/toolbox/生命周期（C3）。
- `run_compute_acceptance.py`/`run_absent_plugin_acceptance.py`限定API24/模拟器，本轮用`am instrument`执行相同类列表，未改脚本守卫。

## 真机注意事项

- 多个UI测试断言英文文案，真机需切到英文系统语言（Orchestrator清数据也会清掉应用内语言）。
- 悬浮聊天气泡和S Pen浮动按钮会挡住注入的点击。
- 启动器锁竖屏时，`run.py`先按BACK再旋转，因此需要前台留一个可旋转的Activity，例如两次`am start -f 0x18000000`插件MainActivity。
