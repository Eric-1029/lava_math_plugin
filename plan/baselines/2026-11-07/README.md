# P0 执行记录：计划复核与迁移前基线

日期：2026-11-07。本轮范围为复核计划并执行 P0；宿主 SDK 仍为 min/compile/target = 24/37/37，尚未进入 P1。

后续决策：P2 已按用户要求改为“插件计算、宿主 UI/renderer”，三个模块 minSdk 恢复为 24。本文保留 P0 当时的基线与复核记录；其中远程 UI 和 API 30 相关的后续门槛已由当前 [P2 计划](../../phase-02-apk-poc.md)替代。

## 计划复核结论

1. **API 30 门槛的位置**：P1 完成 SDK 配置、产物核对和现有真机基础回归后即可开始 P2。API 30 的启动、远程 UI、输入/保存/重连是 P2 完整 Go/No-Go，缺失时不能进入 P3。这保留最低版本要求，同时允许先看现有真机上的最小双 APK 效果。
2. **复制分支的页面身份**：`NoteBranchService.copyBranchState` 为复制后的页面分配新 notePageId，重映射 placement；workspacePageId 继续引用 note 级共享数学源。计划已补充这条规则，不能把稳定 ID 理解成复制分支前后页面 ID 相同。
3. **P0 证据范围**：现有 Debug 数据先在本地备份；新增 fixture 使用隔离目录。自动注入事件、语义文本输入、物理 S Pen 和实际 IME 分开记录；Profile 采样微场景与真实编辑器帧率分开记录。

P2 最小协议与测试文档、P4 正式保存、P5 真实数据迁移、P6/P7 数学内核扩展的顺序保持不变。API 只承载当前阶段所需契约。

## 仓库与环境

| 项目 | 本轮核对 |
| --- | --- |
| lava_note | `feat/math-plugin-migration`，起点 `129a046ddf9a56eb742bd0b8dbaf46e7f522268f`；与计划建立时的 `3858d44b` 相比，生产源码和 app 构建配置未变 |
| lava_math_plugin | `main`，起点 `343ea2e5ba4b4463f7c8ee812e7dec3dce02ebd4` |
| lava_plugin_api | `main`，`f825c09a352bd28962081c90089970cbf3e3f770`；仍只有 LICENSE |
| 构建 | Gradle 9.6.1、AGP 9.3.0、Kotlin 2.3.21、JDK 17.0.12 |
| 真机 | Samsung SM-S948W，Android 17 / API 37 |
| SDK / 模拟器 | 已安装 platforms 36、36.1、37.0；已有 Pixel_Tablet 的镜像为 36.1；没有现成 API 30 环境 |
| 本轮代码范围 | 新增 `app/src/androidTest/.../math/MathMigrationBaselineDeviceTest.kt`；没有修改生产数学逻辑、正式格式或 minSdk |

上述 SHA 是基线标识。新测试及本轮文档在验证时尚未提交，不能把结果表述成这些 SHA 原本已包含新增测试。

## 功能与数据基线

| 功能 | 当前实现切点 | 本轮证据与边界 |
| --- | --- | --- |
| 数学页导航、创建、恢复视口、预览与嵌入跳转 | `MathWorkspaceScreen.kt`、`MathPageScreen.kt`、`MathPageStateStore` | 现有设备导航测试 2 项通过；[预览截图](math-pages-preview.png)已目视检查 |
| 公式归一化、常量与 Double、几何求解 | `MathExpressions.kt`、`MathGeometry.kt`、`MathConstruction.kt` | 数学定向 JVM 与设备数值用例通过；当前求值仍使用 exp4j，未接入精确 AST/CAS |
| 函数采样和嵌入渲染 | `MathSampling.kt`、`MathRendering.kt`、`MathEmbedSupport.kt` | JVM 渲染/嵌入测试、设备旋转与标签用例通过；性能场景另见采样结果 |
| 手势、设置、颜色与选择变换 | `MathTouchRouter.kt`、`AppPreferences.kt`、Canvas selection | 软件事件、设置持久化和颜色输入用例通过；不代表物理 S Pen/IME 已验收 |
| 保存与旧格式 | `MathContentModels.kt`、`MathPageStateStore`、`MathWorkspaceService.kt` | v7 双写兼容、保存顺序与页面状态定向测试通过 |
| 多分支共享源 | `NoteBranchService.kt`、`BranchMathEmbedStore.kt`、`NoteContentFileStore.kt` | 新 fixture 验证共享源和分支不同 notePageId/位置，备份后由新 repository 重新加载 |
| PDF 导出 | `NotePdfExporter.kt` | 新 fixture 从恢复后的文件导出单页 PDF，再由 Android PdfRenderer 渲染；722 个红色曲线像素，PNG 已目视检查 |
| 多 pane / 真实 IME / 物理 S Pen | Workspace pane、编辑器、输入路由 | 本轮没有完整人工交互验收，留到 P2/P5；不能从现有测试推断全部通过 |
| 整库复制、回收站、应用级备份恢复 | note 生命周期与 backup service | 本轮只验证原始合成文件备份恢复，完整业务链仍属 P5 |

主要调用边界是：输入/构造 → `MathExpressions` → exp4j；绘图通过 `MathSampling`/`MathRendering`，几何和命中也会解释数学输入。迁移不能只移动输入 UI 或替换一个求值入口。

## 构建和定向测试

- Debug APK、AndroidTest APK 和 Profile APK 构建通过。
- JVM：**17 个类、90 tests、0 failures、0 errors、0 skipped**，详见 [jvm-results.json](jvm-results.json)。
- 真机：原有两个类 **11 tests 通过**；新增备份/恢复/导出测试 **1 test 通过**，合计 12 项。详见 [device-results.json](device-results.json)。
- 现有设备测试运行后，旋转、保持唤醒与熄屏等被修改设置已恢复并读回确认。
- 新 fixture 首轮失败是测试使用了原分支 page ID；修正为复制分支的 page ID 后通过。没有修复或改动生产代码来使测试通过。
- 未运行全量 JVM/connectedAndroidTest，不宣称全套无失败。历史分支的 `math-baseline`/Compute Engine 套件在当前 checkout 不存在，未复用其历史结果。

在 `lava_note` 根目录运行的构建与 JVM 命令：

```powershell
.\gradlew.bat :app:assembleDebug :app:assembleDebugAndroidTest :app:testDebugUnitTest --tests 'com.lavacrafter.notes.math.*' --tests 'com.lavacrafter.notes.data.Math*' --tests 'com.lavacrafter.notes.data.AppPreferencesMathTest' --tests 'com.lavacrafter.notes.workspace.MathNavigationPersistenceTest' --tests 'com.lavacrafter.notes.canvas.CanvasDocumentMathSaveTest' --tests 'com.lavacrafter.notes.canvas.selection.CanvasMathSelectionTransformTest' --console=plain
.\gradlew.bat :app:assembleProfile --console=plain
```

安装 Debug 与 AndroidTest APK 后，直接运行以下定向类。执行前备份 Debug 数据，测试环境设置使用 `tools/device-test/run.py` 中的 snapshot/prepare/restore 辅助函数；本次未调用 `pm clear` 清空 Debug 数据。

```powershell
adb shell am instrument --user 0 -w -e class 'com.lavacrafter.notes.math.MathPaperDeviceIntegrationTest,com.lavacrafter.notes.math.MathPageNavigationDeviceTest' com.lavacrafter.notes.debug.test/androidx.test.runner.AndroidJUnitRunner
adb shell am instrument --user 0 -w -e class com.lavacrafter.notes.math.MathMigrationBaselineDeviceTest com.lavacrafter.notes.debug.test/androidx.test.runner.AndroidJUnitRunner
```

PowerShell 中包含逗号的类列表应作为一个参数传入；本次主机通过 Python subprocess 参数列表传递该值。运行记录、构建日志与实际参数保存在宿主 `build/math-plugin-p0/20261107/`。

## 性能基线与采集限制

使用现有 `ProfilePerformanceActivity.runMathSampling`，函数为 `sin(x) * x`，viewport 为 `(-2000, -1200, 2000, 1200)`，zoom 为 0.5、1、2、4。每轮共 15,085 个采样点，单个 zoom 最大 7,961 点；saveCount/previewCount 都为 0。这是采样微场景，不是完整数学编辑器交互或绘制帧时间。

| 指标 | 本轮结果 |
| --- | --- |
| 有效轮次 | 5；每轮完整 Profile workload 的 13 个场景均通过 |
| 数学采样耗时 | 9.538、15.964、9.328、10.361、9.128 ms |
| min / median / max | 9.128 / 9.538 / 15.964 ms |
| 环境 | 相同源码、设备和 profile variant；竖屏，请求 60 Hz，实测约 60 Hz |
| 温控记录 | Thermal Status 均为 0；各轮电池温度为 34.1–36.4°C |
| 崩溃 / ANR / 设置恢复 | 5 个有效轮次均为 0 / 0 / 已恢复 |

精确值、每轮环境、整个 workload 结束时的进程内存及来源目录见 [profile-samples.json](profile-samples.json)。进程内存属于完整 Profile workload，不是数学模块独占内存；这里不建立数学 UI 的 p95 或回归百分比门槛。

复现每轮时，从 `lava_note` 根目录执行，使用不同输出目录：

```powershell
adb shell am force-stop --user 0 com.lavacrafter.notes.profile
python -X utf8 tools/device-test/run.py --suite profile-performance --adb '<adb绝对路径>' --orientation portrait --refresh-rate 60 --artifacts '<本轮独立输出目录>'
```

有两次采集未计入统计：初次主机默认 GBK 解码在收集 activity artifact 时失败，后续改用 `-X utf8`；另一次没有产生新的 workload 事件并超时，观察时 Profile 不在前台且其 Activity 使用 singleTask。逐轮显式 force-stop 后，后续 4 轮均成功。未改动原采集器或生产代码；这两次原始失败记录保留在宿主 build 目录，不能表述为有效轮次。

后续对照需匹配设备、系统、variant、场景、刷新率和温控条件，并重新记录当时环境；5 个描述性样本不能替代 P2/P5 的真实编辑器性能验收。

## 合成迁移 fixture 与本地备份

[legacy-v7-fixture.zip](legacy-v7-fixture.zip) 由新增设备测试通过生产 repository 写入，再逐文件归档；[manifest.json](manifest.json) 保存每个文件的 SHA-256、稳定 ID、分支映射和恢复结果。

- noteId 7001；一个数学工作区、两张数学页；函数 `x * x - 2` 和含 `16_777_217.125` / `1.0 / 3.0` Double 坐标的点。
- 两个分支各自有一个嵌入：原分支 notePageId 1，复制分支 notePageId 2；workspacePageId 相同，bounds.left 分别为 40 和 80。
- ZIP 含 15 个文件，包括 note 级 `math/math_snapshot.bin`、两个分支的 `note_math_embeds.bin`、页面元数据和分支元数据。
- 解压到另一隔离根目录后，逐文件校验 SHA，再创建新的 repository 读取源与 placement；精度、页面 ID 和分支位置断言通过。
- [restored-math.pdf](restored-math.pdf) 是恢复后通过正式导出器生成的 PDF；[restored-math.png](restored-math.png) 是独立 PdfRenderer 解码结果。
- 归档 SHA-256：`48bf07a996e101c6bc2184f42d8abce5d953831732268085f7262de30f786276`。

本目录可共享证据文件的校验值见 [checksums.json](checksums.json)。

这些文件只包含本次合成内容，供后续 importer 回归使用。它们不是完整应用导入包，也不包含 Room 笔记目录；P5 仍需完整应用级备份恢复验收。

运行前的 Debug 数据另存于宿主忽略目录 `build/math-plugin-p0/20261107/debug-data-before-tests.tar`：1,368,576 bytes、34 个文件，其中 16 个位于 notes 目录；已验证 archive 可读取。该备份包含本机数据，不纳入插件仓库。Release 应用数据没有被测试清理或替换。

## 许可证与引入边界

| 内容 | 当前证据 | 后续处理 |
| --- | --- | --- |
| 宿主及待迁出数学代码 | lava_note/LICENSE 为 Apache-2.0；相关生产源保留原版权声明 | 迁出时保留原归属和许可 |
| API 仓库 | lava_plugin_api/LICENSE 为 Apache-2.0，尚无代码/依赖 | 只定义协议，不引入数学引擎 |
| 插件仓库 | LICENSE 为 GPLv3 正文 | GPL-3.0-only 仍为架构拟定标记；正式 SPDX/说明在引入实现时明确 |
| 当前 exp4j 0.4.8 | 本机已解析 JAR 内 `META-INF/maven/net.objecthunter/exp4j/pom.xml` 声明 Apache License 2.0 | P5 暂留作一致性基线，P6 达标后退出 |
| Symja / 新内核依赖 | 当前未引入、具体模块和版本尚未选定 | P6 对实际选定模块核对，不提前宣称许可证审查完成 |

## 仍需后续阶段验证

API 30 运行环境、远程 UI、本机实际 IME/物理笔、完整数学 UI 的多 pane 行为、全量回归与应用级备份恢复均未由本轮覆盖。P0 建立的是可复现的现状与迁移 fixture；P1–P8 的功能完成状态仍为待执行。
