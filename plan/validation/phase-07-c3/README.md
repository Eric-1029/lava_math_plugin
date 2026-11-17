# P7-C3：精确解集

日期：2026-11-16。范围见[P7计划](../../phase-07-sampling-solver.md)的P7-C3。**零点、极值以及函数与函数/直线/圆的交点，凡方程能化为有理式的，由插件用Core精确求解（新可选能力math2/9 `solveExact`），给出搜索区间上的全部实解：状态（完整精确解集/精确但可能不完整/数值候选）、每个解的精确x、y（MathResult1，不降为Double）与残差、定义域排除值。宿主仍先按数值候选选点，再在解集中找到同一个解并换成精确值；超出范围（超越函数、近似操作数、旧插件）时保留数值候选并标为“数值候选”。**

开始前先修正了用户同时报告的数学页性能与崩溃问题，见[性能记录](../phase-07-perf/README.md)（C3验收中又发现并修正了中等缩放捏合掉帧，记在该记录的“后续”一节）。

## 版本

| 项 | 值 |
| --- | --- |
| lava_plugin_api | math **2/9**，artifact `0.13.0-poc.1`：`SolveEval`（格式1。请求：类型——零点/极小/极大/直线/圆/函数、原文与变量、第二个函数、搜索区间、操作数：直线两点4个、圆心与半径3个，各为MathResult1；结果：状态、方向、是否完整、每个解的x、y MathResult1与残差、排除的轴值）与第12个方法`solveExact`（精确通道，oneway＋管道） |
| lava_math_plugin | `0.13.0-poc.1`，engine `symja-core-3.2.0/scalar-6/graph-5/analysis-2/curve-2/derivative-1/solve-1`（engine键上限80字符，各段名缩短，数值语义不变）：`MathSolutionSetEvaluator` |
| lava_note | `MathSolveProblem.exact/operands`、`MathSolutionSet`；`MathSolutionInfo`存在点的`MathObjectMetadata.solution`；点设置的解集摘要；含解集的源写为v12 |
| 设备 | Samsung SM-S948W，Android17/API37，无线adb |

## 行为

- 插件只接受**结构上有理**的方程：加、乘、整数次幂、精确常数（√2、π作为常数可以，sin(x)、x^π不行）。方程两边相减后`Together`取分子，`Factor`分成不可约因式；每个因式的实根用Aberth–Ehrlich（`CoefficientList`的双精度系数）求出后以Newton步精修；次数≤4的因式另用`Roots`的闭式，**写成不含i的形式并用编译求值确认**后，与数值根配对的根取精确值（√11、(1−√13)/2），否则为近似值。原分母的根作为排除值（如(x²−1)/(x−1)=2的x=1）。极值为f′的变号临界点。零点的y精确为0；竖直直线只有一个交点，残差0。次数>24、超越函数、近似操作数、方向不同、恒等式（无穷多解）为不支持。
- 结果中每个解：x、y为MathResult1（精确时为精确值），残差为|f(x)−g(x)|（双精度在解处求值）；`complete`表示区间上所有实根都已给出（求根收敛且每个因式的根数与实根数一致）。
- 宿主：零点、极值、交点（编辑器的工具与点工具“交点”模式）先按原来的数值候选选点；构造同时发出同一方程、同一区间的精确问题，`refineExact`在解集中找与候选对应的解（轴向容差：根与交点相对1e-5，极值为区间/240）：点坐标取精确解的机器值，x、y的精确值进入`derivedValues`，解集状态、个数、残差、排除值进`metadata.solution`。找不到对应解或插件不支持时状态为“数值候选”。
- 精确解集是**可选答案**：构造和依赖重建不等待它（拖动、编辑仍按数值立即更新），`MathDependencyRebuild.optional`列出未取到的问题，页面在数值重建后取回再重建一次。插件不提供2/9时记为不支持（确定性，缓存），所有点保持数值候选。
- 点设置在标题下显示“完整精确解集：区间内 N 个解”“精确值（区间内可能还有其他解）”或“数值候选：没有精确解集”，并列出该点的精确坐标、残差与条件（如“x ≠ 1”）；坐标输入框仍是机器值。
- 保存：点带解集时源写为v12，读取接受7–12；`userContent`去掉解集缓存（它随构造重算）。

## 过程中发现并修正

- **`N`未注册**：插件只初始化部分内置函数，取实数值不能用`N`；复数单位是数值而不是符号`I`，判断“含i”改为检查数值的虚部。
- **四次式的闭式含i**：实根的Cardano/Ferrari形式经过复数中间量，`Roots`给出的四个根逐个判定能否写成不含i的形式，不能时用数值根。
- **`NRoots`只有约6位**：改为Aberth–Ehrlich＋Newton精修，残差<1e-12。
- **真机上嵌套根式求值慢**：`evalComplex`/双精度求值在圆的交点（嵌套根式）上要1.5s；改用插件的编译求值（`FastRealFunction.constant`）后60ms。
- **预热阻塞唯一的工作线程**：服务启动时的预热使第一次调用多等约5s，去掉（初始化仍在`onCreate`）。
- **依赖重建等待精确答案**：第一版把精确问题当作必需答案，拖动时依赖等插件；改为可选答案。
- engine键超过80字符（契约上限），各段缩短。

## 结果

| 检查 | 结果 |
| --- | --- |
| api `:math:testDebugUnitTest` | 28/28（新增`SolveEvalTest` 3项：请求编码与哈希、解与排除值往返、不一致结果被拒） |
| plugin `testDebugUnitTest` | 68/68（新增`MathSolutionSetEvaluatorTest` 6项：多项式零点精确且完整、无实闭式的根为近似但解集完整、定义域外的点为排除值而不是解、极值为导数变号的临界点、与直线/圆/函数的交点精确、不能化简的为不支持且预算有效） |
| note `testDebugUnitTest` | 2305/2305（另有性能后续的`MathComputedGeometryTest`像素列化简1项；新增`MathExactSolutionTest` 6项：零点是其方程的精确解并带解集、没有精确解集时为标记的数值候选、极值对应精确临界点而近似根保持近似、与直线/圆的交点带精确操作数并列出排除值、插件结果转换为宿主解集并绑定请求、依赖零点随函数立即更新之后再变为精确） |
| note lint | 仍是4个既有错误，NewApi 0 |
| 契约边界脚本 | 通过（`SolveEval`、2/9、`solveExact`事务） |
| 真机`MathExactSolutionDeviceTest` | 通过（Binder）：x²−2的零点±√2（完整、残差<1e-12）；x²−2与x+1交于(1±√13)/2；y=x²与单位圆、与过(0,1)(1,2)的直线；x³−3x极小值在1；(x²−1)/(x−1)=2无解且排除1；x³−3x+1三个近似实根（完整）；sin(x)不支持；生产构造求解器建出的零点为√2、完整（[耗时](device-timings.json)：首次含绑定47ms，交点19–51ms，圆76ms，三次式162ms，不支持4ms） |
| 真机`MainActivityMathExactSolutionE2eTest` | 通过：f=x²−6、g=x−7/2、h=sin x；点工具“交点”模式点选f与g的交点：x=(1−√11)/2精确、完整（区间内2个解）；点设置显示“完整精确解集”；sin的零点为“数值候选”；把f改成x²−7：零点随之变为√7、交点含√15；重建Activity后仍在（[页面](ui-1-page.png)、[交点](ui-2-crossing.png)、[交点设置](ui-3-crossing-settings.png)、[数值候选](ui-4-numeric.png)、[改为x²−7](ui-5-followed.png)、[重建](ui-6-recreated.png)） |
| 真机旧插件`MathExactSolutionOldPluginDeviceTest` | 通过：安装P7-C2插件（math2/8，api `e222a83`、plugin `30ea829`，临时worktree构建）：零点照常建出、标为数值候选，精确求解记为不可用（缓存）；之后重装当前插件，`MathExactSolutionDeviceTest`通过 |
| 真机联合组`@install-plugin :math :absent :recovery` | 58/58步：96项用例+3次预期进程死亡（[结果](p7c3-joint-results.json)；新增`MathExactSolutionDeviceTest`入`:math`、`MainActivityMathExactSolutionE2eTest`入`:p7`，性能修正的3项也在组内）。第一次运行57/58：`MainActivityMathViewportPerformanceE2eTest`失败（捏合手指落在系统边缘手势区，并发现中等缩放捏合掉帧），修正后重跑通过，见[性能记录](../phase-07-perf/README.md)“后续”。之后把点设置的解集摘要移到标题下（原在可滚动对话框底部，打开时看不到），E2E重跑通过 |

```
tools/device-test/run_e2e.py "@install-plugin=<P7-C2插件app-debug.apk>" com.lavacrafter.notes.math.MathExactSolutionOldPluginDeviceTest \
  @install-plugin com.lavacrafter.notes.math.MathExactSolutionDeviceTest
```

## 限制

- 只有有理方程给出精确解集；含sin、e^x、|x|、分段等的方程仍是数值候选（明确标记）。次数>24的多项式不支持。
- 次数>4、或闭式必须经过复数的实根（如x³−3x+1）给出近似值，但仍属于完整解集（状态“完整”、值标为近似）。
- 交点之外的约束（点在线上、平行等）不在本步；方程组只到“两条曲线相交”（一元化后的单个方程）。
- 解集按构造的搜索区间（当前视口附近）给出，“完整”指该区间内完整。
