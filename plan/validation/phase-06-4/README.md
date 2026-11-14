# P6-4：回归与性能

日期：2026-11-13。范围见[P6计划](../../phase-06-math-kernel.md)。**api → plugin → note从clean构建，三仓库JVM、lint、边界脚本、真机联合组回归通过；性能以同一真机上P6前插件与当前插件的A/B对照验收。过程中发现并修正3个缺陷（插件服务停止时崩溃、P6-2使用API33专有方法、P6-3分析串行拖慢首帧准备），均有用例。正确性与性能分别验收：均通过。**

## 版本

| 项 | 值 |
| --- | --- |
| lava_plugin_api | 本步无改动（math2/6，制品0.10.0-poc.1） |
| lava_math_plugin | engine不变`symja-core-3.2.0/scalar-input-5/graph-input-3/analysis-1`；修正`MathPluginService.onDestroy`、`ExactNormalForm`的API24兼容 |
| lava_note | 源格式v9不变；`MathFunctionPreparer`分析与采样并行；新增`MathKernelPerformanceDeviceTest`；`run_e2e.py`支持`@install-plugin=<apk>` |
| 设备 | Samsung SM-S948W，Android17/API37，无线adb |

## 比较基线

R2-5与C4记录没有性能数字（只记了正确性）；最早的数字是P4在API24模拟器上的PoC metrics，设备、路径与构建都不同，不可比。因此本步改为同机A/B：

- **基线**：P6之前的状态，api `4ab24bd`、plugin `c00bb11`（P5-C关闭）、note `03b39f36`，在临时worktree构建。基线插件只加了下面缺陷1的一行修正（否则测量本身会使插件崩溃），其余不变。
- **P6**：当前代码。
- 两边都用**当前宿主**，宿主同一个Debug APK；只换插件（Debug变体，宿主信任的包），所以宿主侧差异只来自插件能力（2/5对2/6）。
- 基线、P6、基线、P6、基线、P6交替3轮，每轮一次`MathKernelPerformanceDeviceTest`（两个用例）。各指标取每轮中位数，再取3轮的中位数。时间是宿主看到的往返（绑定、计算、解码），预热1次后重复7次。
- 测量期间宿主Activity保持前台（见下方“测量本身的问题”）。

```sh
# 基线插件：scratch worktree中 ./gradlew :app:assembleDebug
tools/device-test/run_e2e.py "@install-plugin=<基线app-debug.apk>" com.lavacrafter.notes.math.MathKernelPerformanceDeviceTest \
  @install-plugin com.lavacrafter.notes.math.MathKernelPerformanceDeviceTest  # ×3轮交替
python3 ../lava_math_plugin/plan/validation/phase-06-4/perf/aggregate.py build/device-test/p6-4-perf
```

原始数据：[perf/](perf/)（每轮两个JSON；[summary.tsv](perf/summary.tsv)为汇总）。

## 性能（A/B，3轮中位数）

| 指标 | 基线 | P6 | 变化 | 结论 |
| --- | --- | --- | --- | --- |
| 冷启动首个标量请求（进程启动+Core初始化+计算；30个样本） | 453.1ms | 472.6ms | +4%（IQR 439–552 对 446–542） | Core多初始化Algebra/PolynomialFunctions/RootsFunctions；与JVM上+13ms一致，在噪声范围边缘，接受 |
| 冷启动首个函数请求（30个样本） | 562.5ms | 578.8ms | +3%（IQR 520–618 对 522–631） | 同上，接受 |
| 精确lane：语料32项逐项往返之和 | 237.2ms | 272.1ms | +15%（约+1.1ms/项） | P6-1实数检查与P6-2规范形式的代价；最大是`(-8)^(1/3)`12.8→22.8ms（虚部检查后判Undefined）。绝对值每项约1ms，接受 |
| 精确lane：32项分两批 | 66.7ms | 81.9ms | +23%（约+0.5ms/项） | 同上，接受 |
| 函数采样801点×8个函数 | 462.3ms | 466.2ms | +1% | 采样代码未变（graph-input-3），噪声 |
| 函数采样16384点×8个函数 | 4292ms（30.5点/ms） | 4478ms（29.3点/ms） | +4% | 噪声（单轮间差到±20%）；全部64次READY |
| `analyzeGraph`单次（8个函数） | —（2/5：1.8–2.4ms失败） | 4.7–24.0ms | — | `(x+2)/(x²-4)`最慢（两个根+一个空洞） |
| 8个函数的页面准备：无分析 | 309.9ms | 331.2ms | +7% | 噪声（与采样相同路径） |
| 页面准备：冷分析缓存（首帧） | 293.8ms | 346.2ms | 与本构建无分析相比+15ms | 修正前为+98ms（365→463ms，见缺陷3） |
| 页面准备：热缓存 | 311.7ms | 320.7ms | +3% | 噪声 |
| 插件初始化后PSS / Java堆 | 78143 / 16828KB | 78295 / 16976KB | +152 / +148KB | 多初始化的三个模块，接受 |
| 插件工作后PSS / Java堆 | 92509 / 17972KB | 93372 / 18576KB | +1% / +3% | 堆随GC时机波动（单轮14.8–18.9MB），噪声 |
| 宿主PSS（工作后，含前台MainActivity） | 353133KB | 359994KB | +2% | 噪声 |
| 宿主GC次数 / 时间（整段工作） | 12 / 136ms | 12 / 131ms | 0 / −4% | 无变化 |
| 插件APK（release未签名 / profile） | 15637868 / 15646260B | 15651888 / 15659896B | +14.0KB（+0.09%） | 接受 |
| 宿主APK（release） | 41531611B | 41549915B | +18.3KB（+0.04%） | 接受 |

基线与P6的标量状态只有P6-1的两处预期变化：`log(-1)` Unsupported→Undefined、`(-8)^(1/3)` Exact→Undefined。

宿主+P6前插件（2/5）的A/B运行本身也是兼容性验证：分析请求按能力失败（约2ms），缓存后不再请求，页面准备、采样与精确计算照常，没有空洞也没有错误。

## 正确性回归（clean构建）

| 检查 | 结果 |
| --- | --- |
| api `clean test assembleRelease lint` | 20/20，lint 0错误（api 1个既有警告），两个AAR |
| plugin `clean testDebugUnitTest assembleDebug/Profile/Release lintDebug` | 45/45（新增`ExactNormalFormTest.integerSquareRootMatchesTheJdkOnLargeValues`、`MathGraphAnalyzerTest.budgetAndCancellationAreHonoured`）；lint起初7个错误（缺陷2），修正后0错误 |
| note `clean testDebugUnitTest assembleDebug/Profile/Release assembleDebugAndroidTest verifyProfileIsolation verifyReleaseIsolation` | 2261/2261（新增`MathFunctionAnalysisTest.analysesDoNotHoldBackTheNextFunctionsGeometry`），隔离通过 |
| note `lintDebug` | 仍是R2-5记录的4个既有错误（WrongConstant 1、RestrictedApi 3），无新增；NewApi 0 |
| 边界脚本（6个APK、2个AAR） | 通过，[contract-boundaries.json](contract-boundaries.json) |
| 真机联合组`@install-plugin :math :absent :recovery` | 44/44步：83项用例+3次预期进程死亡（[结果](p6-4-joint-results.json)） |
| 真机A/B | 6/6轮通过（[结果](p6-4-perf-results.json)） |

## 发现并修正的缺陷

1. **插件服务停止时崩溃（迁移前已有）**。`MathPluginService.onDestroy`在锁内用Kotlin `toList()`复制`ConcurrentHashMap`的键；`closeSession`与binder死亡在其他线程不持锁地移除会话。`toList()`先读size再迭代，中间被移除就抛`NoSuchElementException`，插件进程在系统停止服务时崩溃，已发出的宿主请求等到15秒超时。宿主每次请求都绑定/解绑，所以正常使用也会碰到；首次A/B中4轮有2轮出现（基线与P6都有）。改为`ArrayList(sessions.keys)`（经`toArray`，容忍并发修改）。修正后6轮共约2400次绑定/解绑无崩溃。服务没有JVM用例框架，以真机A/B为回归证据。
2. **P6-2规范形式在API24–32上无效**。`ExactNormalForm`用了`BigInteger.TWO`与`BigInteger.sqrt()`（API33）。外层`runCatching`接住`NoSuchFieldError`/`NoSuchMethodError`，所以不崩溃，但在Android 7–12上所有改写都静默失效（显示`2^(-1/2)`而不是`√2/2`）。真机是API37、JVM有这两个成员，只有lint能发现。改为本地常量与牛顿法整数平方根`isqrt`，用例与JDK在0–300、300个随机至660位的数及10¹⁹⁹、10²⁰⁰−1上比对。
3. **P6-3分析拖慢首帧**。`MathFunctionPreparer`对每个函数在采样后串行等待分析，冷缓存时一页8个函数的准备从365ms变为463ms（+27%）。分析走exact lane、采样走graph lane，客户端两条lane各自加锁，可以并行：改为在采样循环中`async`启动分析，最后再等待。用例让分析等到所有采样都开始后才返回（串行实现会超时）。修正后冷缓存只比无分析多15ms。

## 测量本身的问题（记录）

- 只有instrumentation进程作为客户端时，插件被视为后台，三星Freecess（`handleLcdOnFreeze`）在请求中途冻结插件uid 15秒，客户端超时。生产中宿主计算时在前台，不受影响；测量改为全程保持宿主`MainActivity`前台。
- 16384点在Debug插件上每个函数300–870ms，接近2000ms预算；用例记录状态计数而不是断言READY（实际全部READY）。
- `./gradlew clean`会删除`lava_note/build/device-test`下的运行记录；本目录保存的是复制出的证据。

## 未做

- 插件进程的GC次数（不在宿主可读范围；只记录PSS与堆）。
- Release/R8插件的计时：宿主Debug只信任`.debug`插件包，A/B用Debug变体，数字用于相对比较，不代表发布版绝对值。
- API24设备：按用户2026-11-11/11-13的决定只用API37真机；缺陷2由lint兜底。
