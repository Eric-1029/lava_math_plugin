# P8-4前：全分支与两仓库评审修正

日期：2026-11-24。范围与逐项决定见[P8计划](../../phase-08-release.md)的“P8-4前：全分支与两仓库评审修正”。评审覆盖lava_note `main...feat/math-plugin-migration`（56个提交）和本仓库、lava_plugin_api全部代码，得到18项；逐项按代码核对后全部修正。另含复测反馈：数学输入框当前槽与空槽改为半透明阴影。

H1按设计修正：评审建议缩略图对一切失败都“缺函数照画”，但离线测试记录的既定设计是“插件缺失时不把缩略图/PDF换成缺曲线的版本”（插件回来后自动恢复）。真正永久停住的只有插件明确不支持的函数，所以只对它放行。

版本：lava_note `feat/math-plugin-migration` `bd12a3d8`；lava_plugin_api `71644d9`；本仓库为包含本记录的提交。

## 修正与测试

| # | 修正 | 测试 |
| --- | --- | --- |
| A1 | `CurveBatch.read`把内容非法的批次报为`IOException` | `CurveBatchTest`（新） |
| A2 | `CurveResult`/`GraphAnalysis`/`GraphResult`先缓冲、检查预算再写出；超预算不写任何字节 | `GraphAnalysisTest.anOverBudgetAnalysisWritesNothing`（曲线与图像受点数上限约束，到不了字节预算） |
| P1 | 求解点超过±1e8时去掉，不再让宿主丢弃整批 | `MathGraphSolverTest.largePointsAreLeftOutAndExtremaStayInTheirRange`（修正前：`Solve point out of bounds`） |
| P2 | 极值采样与细化限制在所求区间内 | 同上 |
| P3 | 取消包括正在运行的那一代（另记`canceledThrough`） | 只在服务内：现有宿主总以`Long.MAX_VALUE`取消，不受影响；按代码核对 |
| P4 | 精确根代入分母不为字面0时，再按数值判断 | `MathSolutionSetEvaluatorTest.exactRootsWhereTheDenominatorVanishesAreExcluded`：评审给出的例子在修正前也通过（Symja已化简为0），保留为回归测试，数值判断作为防护 |
| P5 | 值不是实数而丢掉的根使解集不完整 | 按代码核对 |
| P6 | 虚部不能证明为零但可忽略的根使分析不完整 | `MathGraphAnalyzerTest.realRootsInCardanoFormAreNotSilentlyDropped`（修正前：完整且0个条件） |
| P7 | 截断条件时保留已保留洞的x≠r条件 | `MathGraphAnalyzerTest.truncatedConditionsKeepTheConditionsOfKeptHoles`（修正前失败） |
| H1 | 插件回答“不支持”（UNSUPPORTED，等待不会改变）的函数不再是错误：缩略图与PDF照常生成，该函数画“不支持”占位（与不支持的曲线一致），缩略图不再永久停住。插件缺失、超时等可恢复的失败仍保留旧缩略图、PDF仍不导出（离线测试记录的既定设计），PDF的错误信息改为列出插件无法计算的函数 | `MathLiveFunctionTest`；真机`MathFunctionExportOfflineDeviceTest`（错误信息含函数） |
| H2 | 数学页“未定义”列表一并列出插件无法计算的函数（原因：数学插件无法计算），可删除 | 同上 |
| H3 | 插件绑定的代改变（插件更新会结束绑定）后，重新询问旧插件不支持的功能 | `MathFunctionTangentTest.anUpdatedPluginIsAskedAgainForWhatTheOldOneLacked` |
| H4 | 画布刷新前等待本画布的保存队列；有未保存数学改动的页不重读 | `CanvasDocumentMathSaveTest.aRefreshFromStorageKeepsPagesWithUnsavedMathEdits` |
| H5 | 分支嵌入快照与页`math.bin`按内容写出所需版本（需要v10+时），否则仍为v7 | `MathSourceMigrationTest.branchEmbedSnapshotsAreLabelledWithTheVersionTheirContentNeeds` |
| H6 | 导数/切线算完后，原函数须仍在且未改、设置仍打开、不在返回途中 | 按代码核对 |
| H7 | 打包前在存储锁内按恢复规则恢复只剩恢复副本的数学快照 | `NoteLibraryBackupServiceTest.aMathSourceLeftOnlyAsItsRecoveryCopyIsBackedUp`（修正前失败） |
| H8 | 页面读取一次数学源得到部件与坐标设置（`resolveMathEmbeds`）；坐标设置不再规范化全部部件 | 现有页面/嵌入测试 |
| H9 | `@OptIn`回到`CanvasScreen` | 编译 |

## 结果

| 检查 | 结果 |
| --- | --- |
| API JVM | 全部通过 |
| 插件JVM | 全部通过 |
| 宿主JVM | 2336/2336（新增与改动的测试见上表） |
| 宿主lint | 仍是4个既有错误（WrongConstant 1、RestrictedApi 3） |
| 边界脚本 | 通过（[结果](contract-boundaries.json)） |
| 真机 | `:absent`与导出、`MathLiveFunctionDeviceTest`、`MathFunctionInputDeviceTest`、键盘、未定义对象、复杂函数、分段函数：通过；随后`:math`组加稳定性与嵌入标签测试48/48通过。键盘截图：[当前槽与空槽为半透明阴影](keypad-shading.png) |
