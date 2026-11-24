# P7收尾回归

日期：2026-11-23。用户2026-11-23决定在P8开始前做（见[P8计划](../../phase-08-release.md)的核对）。P7验收第1–4项由各步记录覆盖；第5项（P7末尾的性能与内存）最后一次测量在P7-A，之后有C2、C3、编译求值重写（[性能记录](../phase-07-perf/README.md)）与D1–D3，所以按P6-4的方法再做一次：**三仓库clean构建、JVM、lint、边界脚本、真机联合组，以及与P6末插件的同机A/B。发现并修正1个缺陷（P7-C2在API24–32上导函数全部为空）。正确性与性能分别验收：均通过。**

## 版本

| 项 | 值 |
| --- | --- |
| lava_plugin_api | `db85228`（math2/9，`0.13.0-poc.1`），无改动 |
| lava_math_plugin | `529487b`＋本步修正（`MathDerivativeEvaluator`不用`BigInteger.TWO`）；engine `symja-core-3.2.0/scalar-6/graph-5/analysis-2/curve-2/derivative-1/solve-1` |
| lava_note | `feat/math-plugin-migration` `a012e31b`，无改动 |
| 设备 | Samsung SM-S948W，Android17/API37，无线adb |

## 正确性回归（clean构建）

| 检查 | 结果 |
| --- | --- |
| api `clean test assembleRelease lint` | 30/30，lint 0错误 |
| plugin `clean testDebugUnitTest assembleDebug/Profile/Release lintDebug` | 72/72；lint起初3个NewApi错误（缺陷1），修正后0错误 |
| note `clean testDebugUnitTest assembleDebug/Profile/Release assembleDebugAndroidTest verifyProfileIsolation verifyReleaseIsolation` | 2323/2323，隔离通过 |
| note `lintDebug` | 仍是4个既有错误（WrongConstant 1、RestrictedApi 3），NewApi 0 |
| 边界脚本 | 通过（AAR导出与base/math/application边界），[contract-boundaries.json](contract-boundaries.json) |
| 真机联合组`@install-plugin :math`＋`MainActivityMathKeypadE2eTest` `:absent :recovery` | 59/59步：99项用例＋3次预期进程死亡（[结果](joint-results.json)） |

## 性能（A/B，3轮中位数）

- **基线**：P6末（P6-4完成），api `686b78a`、plugin `d9aece6`，在临时worktree构建Debug插件。**P7**：当前插件（含缺陷1修正）。
- 两边用同一个当前宿主Debug APK，只换插件；基线、P7交替3轮，每轮一次`MathKernelPerformanceDeviceTest`（宿主Activity保持前台）。各指标取每轮中位数，再取3轮中位数。原始数据与汇总：[perf/](perf/)（[summary.tsv](perf/summary.tsv)；`aggregate.py`读取运行器的artifacts目录）。

| 指标 | 基线（P6） | P7 | 变化 | 结论 |
| --- | --- | --- | --- | --- |
| 冷启动首个标量请求（30个样本中位数） | 488.2ms | 506.3ms | +4%（IQR 463–506 对 488–514） | 噪声边缘，接受 |
| 冷启动首个函数请求（30个样本） | 584.9ms | 523.3ms | −11% | 编译求值，改善 |
| 精确lane：语料32项逐项之和 | 194.0ms | 211.3ms | +9%（约+0.5ms/项） | 最多是`\sqrt{-4}` 2.5→5.8ms、`e^2` 3.9→6.6ms（P7解析的输入更多）；接受 |
| 精确lane：32项分两批 | 67.5ms | 74.5ms | +10% | 同上，接受 |
| 函数采样801点×8个函数 | 398.0ms（16.1点/ms） | 216.2ms（29.6点/ms） | −46% | P7-A自适应采样多做的工作被编译求值抵消且更快 |
| 函数采样16384点×8个函数 | 4736ms（27.7点/ms） | 2179ms（60.1点/ms） | −54% | 同上；全部READY |
| 8个函数页面准备：无分析 / 冷分析缓存 / 热缓存 | 272.8 / 314.5 / 247.7ms | 127.1 / 172.0 / 127.0ms | −53% / −45% / −49% | 改善 |
| `analyzeGraph`单次（8个函数） | — | 3.1–21.9ms | — | 与P6-4同量级（`(x+2)/(x²-4)`最慢） |
| 插件初始化后PSS / Java堆 | 83624 / 16956KB | 84138 / 17256KB | +0.6% / +1.8% | 接受 |
| 插件工作后PSS / Java堆 | 110329 / 31536KB | 119800 / 32444KB | +9% / +3% | 单轮波动102–124MB，噪声 |
| 插件工作后原生堆 | 13132KB | 22344KB | +70%（约+9MB，3轮一致） | 见下方归因；接受 |
| 宿主PSS（工作后） / GC次数 / GC时间 | 349809KB / 12 / 122ms | 352381KB / 12 / 121ms | +0.7% / 0 / −1% | 无变化 |
| 插件APK（release未签名 / profile，对P6-4） | 15651888 / 15659896B | 15719564 / 15727496B | +67.7KB（+0.43%） | 接受 |
| 宿主APK（release，对P6-4） | 41549915B | 41762747B | +212.8KB（+0.51%） | P7宿主功能（曲线、未定义、导函数、解集、原生输入与键盘），接受 |

基线与P7的标量状态没有任何变化。

**原生堆归因**：再以P7-C2（编译求值之前，api `ed6f416`、plugin `65be406`）与当前插件交替测量（[bisect/](bisect/)，4次中3次完成，1次被三星Freecess冻结，见下）：C2工作后原生堆12972KB，当前19308–21824KB，16384点采样5547→2212–2408ms。增长来自编译求值那一步（`30ea829`：函数树编译与16MB工作线程栈——深递归碰过的栈页常驻），测量的工作负载不调用C3的精确求解。换来采样约2.3倍的速度；插件是绑定时才运行的独立进程，接受并在P8的性能与内存门槛中继续观察。

## 发现并修正的缺陷

1. **P7-C2导函数在API24–32上全部为空**。`MathDerivativeEvaluator`在把导数打印回方言时用了`BigInteger.TWO`（API33）。在Android 7–12上抛`NoSuchFieldError`；它是`Error`而不是`Exception`，求值的`catch (Exception)`接不住，但打印在`runCatching`里，所以导函数原文静默为空，“创建导函数”在这些系统上不可用。真机是API37、JVM有这个字段，只有插件lint能发现——C2、C3的记录只跑了宿主lint。改为本地常量`BigInteger.valueOf(2)`；插件lint恢复0错误。此后每步都跑插件lint。

## 测量本身的问题（记录）

- 与P6-4相同：插件在宿主不在前台时会被三星Freecess冻结（`FZ … reason: LEV`），客户端15秒超时。A/B 6/6轮通过；之后的归因测量第一次4轮全部超时、重跑时1轮超时，都是Freecess冻结（logcat可见），与插件版本无关。

## P7验收

据此及各步记录勾选P7的5项验收（见[P7计划](../../phase-07-sampling-solver.md)），P7完成。
