# P8-4 发布验收

日期：2026-11-24 开始。步骤与门槛见[P8计划](../../phase-08-release.md)的“P8-4：发布验收”。自动化部分在 Debug/Profile 上跑，与 release 同源；release 包只由 `install_release.py --confirm-release` 安装，测试不驱动它。

## 版本

| 项 | 值 |
| --- | --- |
| lava_plugin_api | `main` `50bca01`（1.0.0-alpha.1），与远端一致，无未提交改动 |
| lava_math_plugin | `main` `9118a41`（1.0.0-alpha.1）；本记录与计划改动未提交 |
| lava_note | `feat/math-plugin-migration` `588171f9`（PR #151 指向 main）；4个测试文件的语言修正未提交（见A3） |
| 设备 | Samsung SM-S948W，Android17/API37，系统语言简体中文 |

## A1 构建、JVM、lint、边界（通过）

| 检查 | 结果 |
| --- | --- |
| api `clean test assembleRelease lint` | 36/36，lint 0错误 |
| plugin `clean testDebugUnitTest assembleDebug/Profile/Release lintDebug` | 76/76，lint 0错误 |
| note `clean testDebugUnitTest assembleDebug/Profile/Release assembleDebugAndroidTest verifyProfileIsolation verifyReleaseIsolation` | 2630/2630，profile与release隔离通过 |
| note `lintDebug` | 6个错误，同合并后：既有4个（WrongConstant 1、RestrictedApi 3）＋AGP 9.5.1 lint在main代码中新报的WrongCall 2个；NewApi 0 |
| 边界脚本 | 通过（[contract-boundaries.json](contract-boundaries.json)） |

## A2 真机数学联合组（通过）

`@install-plugin :math MainActivityMathKeypadE2eTest MainActivityMathEdgeE2eTest :absent :recovery`：全部通过（[输出](device-a2-a3.txt)、[results.json](device-a2-a3-results.json)）。覆盖原生工作区/嵌入、插件计算链路、输入与键盘、保存与返回、分屏、生命周期、数据生命周期（复制、分支、删除、备份恢复中的数学）、缺插件（离线编辑与正式保存、导出）、进程死亡恢复、精确结构（分数、根式、常量、大整数）贯通保存重开与导出。

## A3 非数学回归

同一次运行中：存储烟测（导入PDF与图片后强制停止再验证）、PDF导出、缩略图生成、页存储、存储损坏、PDF导入、过期页索引预览、文件夹回收站：通过。

两项失败，原因相同：main的测试写死英文无障碍标签`"More options"`，手机为简体中文（“更多选项”）。

| 测试 | 处理 | 结果 |
| --- | --- | --- |
| `MainActivityPdfDuplicateE2eTest`、`MainActivityUnreadablePageE2eTest` | 改为读字符串资源（新增`moreOptionsLabel()`，同时改了用到该标签的`MainActivityReadingE2eTest`与`MainActivityCanvasRouteCallbacksE2eTest`） | 通过；阅读模式测试也通过 |
| `MainActivityCanvasRouteCallbacksE2eTest#mathEmbedFromTheCanvasLandsOnTheCurrentPageAndIsVisible` | 改标签后仍失败：点“确认”时`Failed to inject touch input`（连续3次） | **在origin/main构建上同样失败**（临时worktree，同一标签修正，同一运行器）：是main测试在这台手机上的既有问题，不是分支回归 |

回收站工作区与工作区恢复两个E2E需要运行器不支持的instrumentation参数，未运行。

## A4 性能与内存

**插件A/B**（同一宿主Debug APK，只换插件；基线为P8-1插件`a77850b`＋API `365fa12`，与当前同为1.0.0-alpha.1；基线、当前交替3轮，[原始数据与汇总](perf/)，`aggregate.py`中“P7”一列即当前插件）：

| 指标 | 基线 | 当前 | 变化 | 结论 |
| --- | --- | --- | --- | --- |
| 冷启动首个标量请求（3轮中位） | 712.1ms | 723.7ms | +2% | 噪声内 |
| 冷启动首个函数请求（3轮中位 / 30个样本中位） | 550.6 / 697.9ms | 671.5 / 673.3ms | +22% / −4% | 3轮中位受单轮影响；样本中位无回归 |
| 精确lane：32项逐项之和 / 分两批 | 207.4 / 73.6ms | 221.3 / 88.1ms | +7% / +20% | 每项增加约2–7ms（如`atan(1)` 3.6→10.7ms）；批量第3轮75.7ms与基线相当。接受，继续观察 |
| 函数采样801点×8 | 220.5ms | 124.2ms | −44% | 改善 |
| 函数采样16384点×8 | 2864ms | 793ms | −72% | 改善，全部READY |
| 8个函数页面准备：无分析 / 冷 / 热 | 144.8 / 214.8 / 128.4ms | 67.9 / 110.7 / 66.7ms | −53% / −48% / −48% | 改善 |
| 插件PSS（初始化后 / 工作后） | 83862 / 121370KB | 83915 / 115538KB | +0.1% / −5% | 无变化 |
| 插件原生堆（工作后） | 21252KB | 20124KB | −5% | 无变化 |
| 宿主PSS / GC次数 / GC时间 | 361575KB / 13 / 159ms | 362938KB / 12 / 164ms | 无变化 | — |

标量状态无任何变化。

**视口性能**（`MainActivityMathViewportPerformanceE2eTest`）：A2长序列中第45步通过，默认平移p90 30ms（上一轮记录21ms），其余手势18–24ms。单独重测3次时手机先是息屏锁定（`Dozing`、锁屏显示），测试找不到界面而失败；用户解锁后重测3次全部通过（[1](viewport-perf-01.json)、[2](viewport-perf-02.json)、[3](viewport-perf-03.json)）：默认平移p90 22/22/23ms，缩放与低倍平移18–21ms，与上一轮（21ms、18–19ms）相当。长序列中的30ms是连续运行后的设备状态，不是回归。**通过**。

## A5 release双APK（通过）

| 检查 | 结果 |
| --- | --- |
| 签名 | 宿主与插件同一证书，SHA-256 `9c8e8590737acbd4faaeaab9404c29e67ca58b25335ce1eb092ea0a99027e360`（CN=Lava Note） |
| 绑定权限 | 宿主定义`com.lavacrafter.notes.permission.BIND_LAVA_PLUGIN`，protectionLevel `signature`；插件声明使用并以它保护服务 |
| 版本 | 宿主`com.lavacrafter.notes` 1.0，插件`com.lavacrafter.math.plugin` 1.0.0-alpha.1；`install_release.py`安装回读一致（2026-11-24 20:50） |

## A6 用户在release上手动验收（通过）

自动化不能覆盖的部分（release包、物理笔、真实笔记）。用户2026-11-24按下列清单在release双APK上完成，**全部通过**（第1步卸载插件后由`install_release.py --confirm-release --no-build`重装）。

1. 缺插件：系统设置中卸载“Lava 数学插件”→打开含函数的笔记与数学页：不崩溃，已有图形保留，可编辑并保存其他内容；新建函数时提示插件不可用。
2. 重装插件（由`install_release.py --confirm-release`重装）→回到应用：函数重新计算并显示，不需要重启应用。
3. 真实旧笔记：打开P5迁移过的含数学的笔记，内容与之前一致；编辑后保存、返回、再打开。
4. 复制笔记、建分支、删除到回收站再恢复（用测试副本）：数学内容随之保留。
5. 备份与恢复：导出备份，再恢复，恢复出的笔记数学内容正常。
6. PDF导出含函数与嵌入的笔记：PDF中图形与公式正确。
7. 主页缩略图显示数学内容。
8. 旋转屏幕、分屏下编辑函数与键盘输入，保存后返回。
9. S Pen：数学页上用笔选择与操作、笔记上与嵌入交互；Air command悬浮按钮遮挡时的表现另记。

不做：卸载宿主（会删除全部笔记）。安装顺序中“先插件后宿主”因此不在本机release上验证。Debug上有对应证据：A4之后卸载Debug宿主与测试包、保留Debug插件，再由运行器安装宿主，随后视口测试（依赖插件计算函数）3次通过。

## 回滚说明（门槛第5项）

- 本分支写v8–12数学（note级`math/math_snapshot.bin`，以及内容需要时的分支嵌入与页`math.bin`）；main只读v7（`setOf(7)`）。回滚只能指向本分支的构建。
- 首次正式保存前，原v7/v8数学源逐字节保留为同目录`math_snapshot.bin.v7-original`/`.v8-original`（含未识别字段），随笔记复制、备份、恢复、删除（[P5-C记录](../../phase-05c-production-migration.md)、`lava_note/docs/ARCHITECTURE_AND_MIGRATION_PLAN.md`）。
- 若必须回到只读v7的宿主：先用本分支构建导出备份；再把各笔记的`.v7-original`改回`math_snapshot.bin`。迁移后的数学编辑会丢失；需要v10+的分支嵌入/页数学（曲线、分段等）不能被旧宿主读取。

## 用户决定（2026-11-24）

- lava_note不需要功能开关。
- 宿主许可/第三方声明界面暂不改动。
- 暂不处理发布：alpha/beta分批、私有源码仓库的源码提供方式（GPL分发前）与对外分发都留待以后。
- 手动验收第1步后，release插件由`install_release.py --confirm-release --no-build`重装（A1构建的APK，与手机上原有版本同一提交；2026-11-24 21:37）。
