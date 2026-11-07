# 数学插件迁移执行计划

日期：2026-11-07。本文管理三个仓库的执行顺序；各 phase 文件管理任务和验收。架构与数据所有权以 `lava_note/docs/ARCHITECTURE_AND_MIGRATION_PLAN.md` 为准。

## 仓库和文档位置

```text
StudioProjects/
├─ lava_note/                    # 宿主、正式源、分支 placement、缓存和导出
│  └─ docs/ARCHITECTURE_AND_MIGRATION_PLAN.md
├─ lava_plugin_api/              # Apache-2.0，通用协议与数学可选能力契约
└─ lava_math_plugin/             # 独立 APK、数学 UI/引擎、本目录的执行计划
   └─ plan/
```

- 宿主：[lava-crafter/lava_note](https://github.com/lava-crafter/lava_note)。本轮创建分支 `feat/math-plugin-migration`。
- 协议：[Eric-1029/lava_plugin_api](https://github.com/Eric-1029/lava_plugin_api)。
- 插件：[Eric-1029/lava_math_plugin](https://github.com/Eric-1029/lava_math_plugin)。
- 本地三个仓库并排时可打开[架构文档](../../lava_note/docs/ARCHITECTURE_AND_MIGRATION_PLAN.md)；跨仓库相对链接用于本地布局，GitHub 上按前述仓库路径查看。

架构约束在宿主文档维护，执行进度只在本目录维护，API 方法和字段规范随实现写入 API 仓库。修改其中一处时核对其他两处是否需要同步，不维护第二套阶段状态。

## 已确认边界与当前状态

- 已确认 `lava_note` 的 minSdk 从 24 提升到 30，compileSdk/targetSdk 维持 37；本次升级后的版本不支持 API 24–29，不建设 Activity 编辑回退。
- 已确认先做最小公式编辑页，验证独立 APK 的原位远程 UI，再迁移现有完整数学工作区。
- 三个仓库已在本地并排；两个新仓库尚无 Gradle/AIDL/APK 实现，插件仓库已有阶段计划和 P0 合成基线。
- 当前宿主 minSdk 已为 30，compileSdk/targetSdk 为 37；P1 升级后再次通过 90 项定向 JVM、12 项 API 37 真机回归，APK 最低版本和原数学文件不变均已核对。
- P0、P1 已完成，P2–P8 待执行。基线范围见 [P0 执行记录](baselines/2026-11-07/README.md)，升级验收见 [P1 执行记录](validation/phase-01-2026-11-07/README.md)；API 30 运行验收仍待 P2。

## 仓库执行顺序

第一轮：**note 建分支和准备基线 → note 升级 minSdk → api 最小契约 → plugin 独立 APK/编辑页 → note 远程 pane → 双 APK 验收**。

| Phase | 仓库内执行顺序 | 完成后才可进入 |
| --- | --- | --- |
| [P0 准备与基线（已完成）](phase-00-preparation.md) | note → plugin（计划）→ api（现状核对） | P1 |
| [P1 宿主 SDK 升级（已完成）](phase-01-host-sdk.md) | note | P2 |
| [P2 最小双 APK PoC](phase-02-apk-poc.md) | api → plugin → note → 双 APK 验收 | P3；本阶段是 Go/No-Go |
| [P3 嵌入渲染验证](phase-03-rendering.md) | api → plugin → note → 联调 | P4 |
| [P4 正式文档与保存](phase-04-document-save.md) | api → plugin → note → 联调 | P5 |
| [P5 现有数学功能迁移](phase-05-feature-migration.md) | plugin → note → 联调；契约变更先到 api | P6 |
| [P6 精确数学内核](phase-06-math-kernel.md) | plugin → note 回归；契约变更先到 api | P7 |
| [P7 采样与求解扩展](phase-07-sampling-solver.md) | plugin → note 回归；契约变更先到 api | P8 |
| [P8 清理与发布](phase-08-release.md) | api → plugin → note → 联合发布验收 | 发布 |

这里的顺序是实现依赖顺序，不代表每一步都要立即合并或发布。每次只在 API 仓库增加当前 phase 所需的契约，然后实现提供方和消费方；不先做完整插件框架。跨仓库交付记录各仓库 SHA 和所用 API 版本，保持两个应用消费同一份契约。

编译依赖只有 `note → api` 和 `plugin → api`；运行时 `note ↔ plugin` 通过 Binder/FD 交互。宿主不编译链接插件代码，API 不依赖任何应用或数学引擎。

## 阶段验收与记录

先按 P0 → P1 → P2 → P3 → P4 → P5 → P6 → P7 → P8 串行推进。P2 未通过时留在 P2 修正技术方案；不迁移真实笔记，也不提前接 Symja。阶段验收通过后才更新本文状态。

每个 phase 在对应文件补充：三个仓库的实际分支/SHA/API 版本、测试命令和结果、设备/API、人工交互或截图证据、性能对照（涉及性能时）、未通过项与下一步。未运行、被阻塞和失败分别记录；局部通过不等于全套通过。

2026-11-07 已完成 P0 和 P1，宿主 SDK 升级独立提交为 `b05619354cc923e6929f58ea6d14970e02db35c7`。插件工程、PoC 和正式迁移后续分别实施与提交；提交和推送状态以各仓库 Git 状态为准，与本任务无关的既有问题单独记录。
