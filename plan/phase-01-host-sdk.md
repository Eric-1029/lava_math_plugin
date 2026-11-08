# P1：宿主 SDK 升级

状态：已完成（2026-11-07）。前置：[P0](phase-00-preparation.md) 完成。下一阶段：[P2](phase-02-apk-poc.md)。执行证据：[P1 验收记录](validation/phase-01-2026-11-07/README.md)。

后续变更：P2 改为宿主 UI/渲染与独立计算服务后，用户确认将三个模块 minSdk 恢复为 24，并补测 API 24。本文保留 P1 当时的操作与验收，不代表当前最低版本。

## 仓库执行顺序

本阶段的应用配置和说明变更只在 `lava_note` 的 `feat/math-plugin-migration` 分支执行；阶段状态及验收记录维护在本仓库的 `plan/`。

1. 确认仍在迁移分支，工作区没有混入其他任务；如需同步 main，单独完成同步及冲突处理。
2. 在 `app/build.gradle.kts` 将 `minSdk = 24` 改为 `30`，compileSdk/targetSdk 维持 `37`。
3. 同步与最低版本直接相关的说明和确实受影响的配置，不顺带重构数学或 Canvas。
4. 构建 APK，核对产物的最低 SDK，并执行启动和现有数学功能基础回归。
5. 将 SDK 升级作为独立提交，与本轮规划文档及后续 PoC 分开。

## 验收门槛

- [x] Debug/AndroidTest APK 构建成功，aapt2 验证 minSdk 30、compileSdk/targetSdk 37；Release 合并清单同样为 minSdk 30、targetSdk 37。
- [x] API 37 真机 MainActivity 冷启动成功；90 项定向 JVM、12 项真机测试通过，覆盖数学页面打开/编辑/保存、v7 恢复和 PDF 导出。
- [x] 已核对：无现成 API 30 设备或镜像。最低版本运行验收仍纳入 P2 完整 Go/No-Go，本轮不宣称 API 30 已验证。
- [x] 现有 5 个数学源/嵌入位置文件在安装、启动和测试前后 SHA-256 均未变化；生产数据模型、序列化及存储代码未修改。
- [x] 已记录实际结果；宿主 SDK 与相关说明独立提交为 `b05619354cc923e6929f58ea6d14970e02db35c7`。

本阶段不初始化 AIDL、不接远程 Surface、不迁移数据，也不提前删除仅低版本使用的兼容代码。编译通过不能替代运行验证。
