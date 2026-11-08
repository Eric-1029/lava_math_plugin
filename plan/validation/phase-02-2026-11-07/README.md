# P2 验收：API 24 计算插件与宿主原生编辑

日期：2026-11-07。结论：**P2 技术 Go，进入 P3 的技术门槛已满足**。范围是独立双 APK 技术 PoC，尚未迁移正式数学工作区。

## 交付版本

- `lava_plugin_api`：`main` / `a12f6ae7f091dd550eaf722f78751fd958631db2`。
- `lava_math_plugin`：`main` / `d84ca02a4a0e5751ae74bd3fcf921aeba8ecddcf`。
- `lava_note`：`feat/math-plugin-migration` / `bfb9160913a69152ad5c7a1c5105c0eb747d82e3`。

API 版本为 `0.1.0-poc.1`，参见 [build-refs.json](build-refs.json)。上述 SHA 指向本轮构建源码；后续独立计划提交记录验收。均为本地提交，尚未推送。

## 本轮设计变更

用户明确插件只需能在 lava_note 中工作，不必负责渲染，随后确认三个模块 minSdk 恢复到 **24**，并补测 API 24。compileSdk/targetSdk 继续为 37。

- `lava_note` 持有公式输入、IME、工具、自由点拖动、Canvas 绘制和正式测试文档。
- `lava_math_plugin` 在独立进程中解析表达式、批量采样；通过 FD 返回数值，不返回远程 View。
- `lava_plugin_api` 提供 AIDL、版本协商、UID/证书校验和有尺寸限制的 PoC 数据契约，版本 `0.1.0-poc.1`。
- 公式/viewport 变化合并 150 ms 后请求；拖动自由点和 onDraw 只使用宿主本地数据。generation 在读取前和 UI 发布前检查，插件也检查过期任务。
- 使用宿主 `files/plugin-poc/` 的合成文档，单独 AtomicFile 提交；v7、正式 note 数据和分支 placement 不参与 PoC。

原先远程 Surface 试验在 API 30 的 IME 用例未通过，已被上述方案完全替换。没有通过继续提高 minSdk 或引入隐藏 API 解决该问题。

## 构建与隔离

- API AAR、插件 Debug、宿主 Debug/AndroidTest/Profile/Release 均构建成功；产物最低版本均为 24。
- API lint 无问题；插件 lint 为 0 errors、6 warnings，涉及安装辅助页图标、国际化及备份规则，未作为生产发布完成。
- 宿主 `verifyReleaseIsolation` / `verifyProfileIsolation` 通过；额外检查 Profile/Release 的 DEX，均无 PoC/API 类。
- 宿主 Debug DEX 不含插件 `MathPluginService` 实现；宿主与插件 Debug 签名 SHA-256 相同。
- [产物元数据](artifact-metadata.json)、[构建摘要](build-summary.json)、[JVM 摘要](jvm-summary.json)。APK/私有备份不提交到计划仓库。

JVM：18 个类，**94 tests，0 failures / errors / skipped**，包含原有数学定向 90 项及新增协议/提交 4 项。验证 schema、Double 往返、FD 读取预算、提交重开、过期 base revision 与损坏 hash 拒绝。

## 设备矩阵

| 环境 | 插件 PoC | 既有数学回归 | 最终结果 |
| --- | --- | --- | --- |
| API 24 AOSP 模拟器 | 4 / 4，35.896 s | 12 / 12，9.751 s | 通过 |
| API 30 AOSP 模拟器 | 4 / 4，27.116 s | 本轮未重复 | 通过 |
| API 37 Samsung 真机 | 4 / 4，23.564 s | 12 / 12，11.802 s | 通过 |

合计 **36 项定向设备测试通过**。最终设备结果见 [device-results.json](device-results.json)，原始 instrumentation 输出随本目录保留。API 24/30 为官方 AOSP x86_64 模拟器，API 37 为 Samsung SM-S948W 真机。安装均使用 `-r -t`，没有清除真机应用数据。

PoC 的 4 项测试覆盖：

1. 宿主/插件不同 PID；实际点击输入框显示 IME，注入按键完成 `x*x-2`；插件返回 401 点，独立参照点验证 `y(0)=-2`；无效表达式失败、连续编辑合并、触控与软件 stylus 拖点不增加计算调用。包含宽度变化、隐藏/显示、重建、旋转、前后台、保存与关闭重开，强停插件后新 PID 重连。
2. 不兼容协议在授予源 FD 前拒绝，计数为 0。
3. 身份检查拒绝平台包的不同签名及不匹配的真实调用 UID。没有另行构建恶意 APK，不能视为完整安全审计。
4. 在测试线程持有宿主 store 监视器，阻塞提交；点击关闭后继续输入。放行后磁盘保存旧快照、UI 保留新输入且维持 dirty，编辑器不关闭。

既有数学回归使用 `MathPaperDeviceIntegrationTest`、`MathPageNavigationDeviceTest`、`MathMigrationBaselineDeviceTest`，覆盖编辑/导航、精度与设置、保存恢复、合成 v7 备份恢复及 PDF 输出解码。

API 24 的 MainActivity 启动返回 `Status: ok`，见 [启动输出](api24-main-start.txt)。[API 24 原生输入与 IME 截图](api24-host-compute.png)和[收起 IME 后的宿主曲线](api24-host-graph.png)均已目视检查；图中的曲线由插件计算、宿主绘制。

## API 24 适配与失败记录

- 新增 PoC 原先直接使用 API 30 `WindowInsets.Type`，已改用项目已有的 AndroidX WindowInsetsCompat / WindowInsetsControllerCompat。
- 延迟保存测试原先用 UiAutomation 执行 `run-as` 暂停插件，API 24 拒绝执行导致 instrumentation 中断。改为上述宿主提交屏障，直接验证旧保存与新输入交错，不再依赖 OS 暂停命令。
- API 24 首轮既有回归 9/12 通过；3 个失败均在测试辅助代码：导航测试直接调用 API 27 的窗口方法，P0 合成归档测试使用 API 26 `File.toPath`。已分别添加窗口版本分支、改为带目录边界的 canonical path 检查；未改变生产数学逻辑或归档规则。
- 快速连续编辑覆盖了请求合并和最终曲线；过期回调的两次 generation 检查经过代码核对，没有额外强制乱序回调的故障注入。

设备旋转、常亮/熄屏和硬件键盘 IME 临时设置均在 finally 中恢复，并读回核对。

## 数据与范围

测试前的 Debug 私有备份保留在本地忽略目录。既有 **9 份**数学源/嵌入文件在测试前后全部存在且 SHA-256 相同，见 [不含私有路径的摘要](existing-math-data-summary.json)。测试自己的新数据不计入原文件比较。

当前入口是单独的 **Math Plugin PoC** Debug launcher Activity，不是已接入完整 WorkspacePane 的生产数学页。真正的多 pane/OS 分屏、物理 S Pen 人工体验、全量主题/字体矩阵、正式事务故障恢复、数学功能与真实数据迁移仍由 P3–P5/P8 验收。软件 stylus 注入不等于物理笔验收；定向通过不等于全套测试通过。

本轮仅验证固定预算的 exp4j 数值采样，没有接入 Symja、精确 AST、自适应采样或正式 LMATH。P3 下一步是让既有宿主 Canvas/缓存/PDF 消费插件的批量结果。

## 复现命令

三个仓库并排，使用 JDK 17、SDK 37 和同一个 debug 签名。先在 API 仓库执行 `:api:assembleDebug :api:lintDebug`，再在插件仓库执行 `:app:assembleDebug :app:lintDebug`。

在宿主仓库：

```powershell
.\gradlew.bat :app:assembleDebug :app:assembleDebugAndroidTest :app:testDebugUnitTest --tests 'com.lavacrafter.notes.pluginpoc.PocDocumentProtocolTest' --tests 'com.lavacrafter.notes.math.*' --tests 'com.lavacrafter.notes.data.Math*' --tests 'com.lavacrafter.notes.data.AppPreferencesMathTest' --tests 'com.lavacrafter.notes.workspace.MathNavigationPersistenceTest' --tests 'com.lavacrafter.notes.canvas.CanvasDocumentMathSaveTest' --tests 'com.lavacrafter.notes.canvas.selection.CanvasMathSelectionTransformTest' :app:verifyReleaseIsolation --console=plain
adb -s <serial> install -r -t app/build/outputs/apk/debug/app-debug.apk
adb -s <serial> install -r -t ../lava_math_plugin/app/build/outputs/apk/debug/app-debug.apk
adb -s <serial> install -r -t app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb -s <serial> shell am instrument -w -e class com.lavacrafter.notes.pluginpoc.MathPluginPocDeviceTest com.lavacrafter.notes.debug.test/androidx.test.runner.AndroidJUnitRunner
adb -s <serial> shell am instrument -w -e class com.lavacrafter.notes.math.MathPaperDeviceIntegrationTest,com.lavacrafter.notes.math.MathPageNavigationDeviceTest,com.lavacrafter.notes.math.MathMigrationBaselineDeviceTest com.lavacrafter.notes.debug.test/androidx.test.runner.AndroidJUnitRunner
```

本轮使用宿主 `tools/device-test/run.py` 的 snapshot/prepare/restore helper 管理设备设置。完整私有日志位于宿主忽略目录 `build/math-plugin-p2/`。镜像来源为 Google 官方仓库，API 24 `x86_64-24_r08.zip` SHA-1 `f6559e1949a5879f31a9662f4f0e50ad60181684`，API 30 `x86_64-30_r11.zip` SHA-1 `5e4de3946d46f88856c35efcc4d797b381456347`；下载尺寸及摘要均经核对。
