# P0：准备与基线

状态：已完成（2026-11-07）。前置：三个仓库可访问。下一阶段：[P1](phase-01-host-sdk.md)。执行证据：[P0 基线报告](baselines/2026-11-07/README.md)。

## 仓库执行顺序

1. `lava_note`：检查工作区，获取 `origin/main`，创建 `feat/math-plugin-migration`，保存架构文档。
2. `lava_math_plugin`：建立 `plan/` 索引及 P0–P8 计划，明确每阶段仓库顺序和门槛。
3. `lava_plugin_api`：核对当前文件、许可证与依赖边界；暂不初始化协议工程。
4. `lava_note`：记录现有数学功能、存储语义、可复现的功能/性能基线和测试笔记备份。测试前先备份现有 Debug 数据；使用定向测试和独立合成 fixture，避免调用会清空整个笔记库的 fixture reset。

## 已核对起点

| 仓库 | 起点提交 | 状态 |
| --- | --- | --- |
| lava_note | `3858d44bc697e2b13b4a6c5fd9fd89f373260d93` | 已从核对后的 origin/main 建立迁移分支；当前 SDK 为 24/37/37（min/compile/target） |
| lava_plugin_api | `f825c09a352bd28962081c90089970cbf3e3f770` | 起点仅 LICENSE，无工程 |
| lava_math_plugin | `46d0cbd65be30f98450111dfd0471c7e798c657d` | 起点仅 LICENSE，本轮增加 plan 文档 |

提交用于标识起点。现有代码、存储文档与实际行为用于核对事实，Git 历史不作为设计依据。

## 完成清单

- [x] 三个仓库本地并排。
- [x] 宿主创建迁移分支，并写入更新后的架构文档。
- [x] 已确认 minSdk 30、最小双 APK 先行、正式源由宿主持有。
- [x] 阶段计划写入插件仓库 plan 目录。
- [x] 记录功能清单、定向自动化证据与未测范围；物理 S Pen/实际 IME、多 pane 的完整人工验收留在 P2/P5。
- [x] 备份现有 Debug 数据；生成包含 note 级源、branch placement、stable IDs 的独立合成 ZIP，并校验恢复及 PDF 输出。
- [x] Debug/AndroidTest/Profile 构建通过，90 项定向 JVM、12 项真机测试通过；记录有效采样微场景和采集失败轮次。
- [x] 核对设备/API、许可证与依赖现状；记录 API 30 环境缺失、GPL-3.0-only SPDX 待明确和 P6 实际依赖待选等后续事项。

## 验收门槛

准备可复现的现有行为和测试数据；明确对照环境。文档状态、源码状态、测试结果分别记录，不把“仓库已建立”当作“插件已实现”。本阶段不改数学逻辑或正式文件格式。

功能清单逐项标注源码依据、自动化证据和未测范围；不能把自动注入触控笔事件、语义文本替换等同于物理 S Pen 或实际 IME 验收。P0 记录这些覆盖缺口，P2/P5 再执行对应人工交互验收。

性能数据使用当前代码实际存在的 Profile workload；记录 variant、场景、设备/API、采样计数和原始耗时，不把空窗口帧间隔当作数学编辑器帧时间。旧分支的 math-baseline/Compute Engine 测试及结果仅作历史线索，不复用为本分支通过证据。

备份分两类：现有 Debug 应用数据只保存在宿主忽略的 build 目录；可共享的迁移 fixture 只包含本次合成的 v7 源、branch placement、稳定 ID、SHA-256 和恢复验证。原始备份不等于应用级备份/恢复链路已验收，后者仍属 P5。

## 本轮结果

完整命令、源码标识、设备、功能覆盖、许可证现状和文件校验见 [P0 基线报告](baselines/2026-11-07/README.md)。5 个有效采样轮次均使用当前 Profile workload，每轮 4 个 zoom、15,085 个采样点；统计只描述采样微场景。P0 完成不表示 P1 SDK 升级或完整数学插件验收完成。
