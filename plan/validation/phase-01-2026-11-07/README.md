# P1 验收：宿主最低版本提升到 API 30

日期：2026-11-07。状态：P1 已完成，下一阶段为 P2。

后续决策：P2 改为宿主原生 UI + 独立计算服务，最低版本最终按用户确认恢复 API 24，以 API 24 验证计算 IPC 与宿主输入，不再要求远程 Surface UI。P1 的构建/SDK 验收事实不变，以当前 [P2 计划](../../phase-02-apk-poc.md)为后续执行依据。

## 变更与源码标识

- 宿主分支：`feat/math-plugin-migration`。
- 本轮起点：`78f3e8a936afcfd974d4b0317b3d8c97439b02c8`。
- 独立 SDK 提交：`b05619354cc923e6929f58ea6d14970e02db35c7`，`build(android): require Android 11 (API 30)`。
- `app/build.gradle.kts` 仅将 minSdk 24 改为 30；compileSdk/targetSdk 保持 37。
- 同步主 README、当前架构和迁移架构中的最低系统说明。提交没有修改 app/src、正式模型、序列化或存储格式。
- 插件和 API 仓库未增加工程或应用代码；本目录记录 P1 的实际验收结果。

## 构建与产物检查

Debug APK、Debug AndroidTest APK 构建成功，Release 主清单合并成功。以下版本信息来自生成后的产物，而非只读取 Gradle 源文件。

| 产物 | 核对结果 |
| --- | --- |
| `app/build/outputs/apk/debug/app-debug.apk` | aapt2：minSdk 30、targetSdk 37、compileSdk 37 |
| `app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk` | aapt2：minSdk 30、targetSdk 37、compileSdk 37 |
| `app/build/intermediates/merged_manifest/release/processReleaseMainManifest/AndroidManifest.xml` | uses-sdk：minSdk 30、targetSdk 37 |

APK SHA-256、大小和产物路径见 [artifact-metadata.json](artifact-metadata.json)。本轮核对 Release 合并清单，没有构建或安装 Release APK。

## JVM 和真机回归

- JVM：17 个类、**90 tests，0 failures / errors / skipped**，详见 [jvm-results.json](jvm-results.json)。
- 真机：Samsung SM-S948W，Android 17 / API 37；通过 `install -r -t --user 0` 更新 Debug 与测试 APK。
- `MainActivity` 通过 `am start -W` 冷启动成功，`Status: ok`；本轮记录 TotalTime 为 507 ms，仅为一次启动观测值，不作为性能门槛。
- `MathPaperDeviceIntegrationTest`、`MathPageNavigationDeviceTest`、`MathMigrationBaselineDeviceTest` 合计 **12 tests 通过**，instrumentation 报告耗时 12.48 s。
- 覆盖数学页面创建/切换、点编辑与保存、关闭重开/视口恢复、预览、数值与设置、渲染、v7 合成备份恢复及恢复后 PDF 解码。
- 自动化使用的软件事件和语义文本输入不等于物理 S Pen 或实际 IME 人工验收。本轮没有运行全量测试，也不宣称全套无失败。
- 设备旋转、唤醒和熄屏等临时设置在 finally 中恢复，并读回确认。

真机结果摘要见 [device-results.json](device-results.json)。本轮截图包含系统通知，保留在本地 build 目录，不纳入可共享证据。

## 原数据检查

测试前先停止 Debug 应用并备份 files、databases、shared_prefs、no_backup。备份为 1,389,568 bytes，52 个可读取文件，只保存在宿主忽略目录。

对其中已有的 `math/math_snapshot.bin` 与 `note_math_embeds.bin` 保存 SHA-256；升级安装、启动并完成测试后，再读取并比较同一组文件。**5 个原文件全部存在且 SHA-256 未变**。新测试创建的数据不作为原文件比较对象。

结合提交中没有生产源码/存储代码改动，以及 v7 恢复/导出设备测试通过，本轮未发现因 minSdk 升级改写原数学源或 placement 的行为。完整复制/回收站/应用级备份恢复仍在 P5 验收。

原始备份、文件路径哈希表、完整日志及设备设置记录位于 `lava_note/build/math-plugin-p1/20261107/`；不将设备笔记数据放入本仓库。

## 命令

在 `lava_note` 根目录构建与运行定向 JVM 测试：

```powershell
.\gradlew.bat :app:assembleDebug :app:assembleDebugAndroidTest :app:processReleaseMainManifest :app:testDebugUnitTest --tests 'com.lavacrafter.notes.math.*' --tests 'com.lavacrafter.notes.data.Math*' --tests 'com.lavacrafter.notes.data.AppPreferencesMathTest' --tests 'com.lavacrafter.notes.workspace.MathNavigationPersistenceTest' --tests 'com.lavacrafter.notes.canvas.CanvasDocumentMathSaveTest' --tests 'com.lavacrafter.notes.canvas.selection.CanvasMathSelectionTransformTest' --console=plain
```

使用 SDK build-tools 37.0.0 的 `aapt2 dump badging` 读取上述两个 APK。安装后执行的启动与测试命令：

```powershell
adb shell am start --user 0 -W -n com.lavacrafter.notes.debug/com.lavacrafter.notes.MainActivity
adb shell am instrument --user 0 -w -e class 'com.lavacrafter.notes.math.MathPaperDeviceIntegrationTest,com.lavacrafter.notes.math.MathPageNavigationDeviceTest,com.lavacrafter.notes.math.MathMigrationBaselineDeviceTest' com.lavacrafter.notes.debug.test/androidx.test.runner.AndroidJUnitRunner
```

实际主机脚本采用 subprocess 参数列表传递逗号分隔的类名，调用现有设备设置 snapshot/prepare/restore 辅助函数，不使用 pm clear 清空 Debug 数据。脚本与完整日志保存在上述本地目录。

## API 30 覆盖与阶段交接

当前连接设备为 API 37；已安装 SDK platforms 为 36、36.1、37.0，已有 Pixel_Tablet 镜像为 36.1，没有现成 API 30 设备/镜像。因此本轮仅确认生成产物声明最低支持 API 30，尚未在 API 30 运行。

按已复核的计划，可进入 P2 最小双 APK PoC。API 30 的启动、远程 UI、输入/保存/重连仍是 P2 完整 Go/No-Go，未通过前不能进入 P3。

## 记录完整性

检查计划链接时发现 P0 报告引用的 `restored-math.pdf` 未入库。本轮从本地保留的 P0 原件补齐，SHA-256 为 `4601a5b4a737350264403fbdef83deedef658d561aeb8ba9c5e9cb3c18b75bed`，与原 P0 manifest/checksums 一致；没有重新生成或修改 P0 fixture。
