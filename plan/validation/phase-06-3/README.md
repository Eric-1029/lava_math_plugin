# P6-3：函数定义域、空洞与条件

日期：2026-11-13。范围见[P6计划](../../phase-06-math-kernel.md)。按用户决定：空洞在图上画空心圆，笔悬停在空洞上时预览其坐标；条件在函数设置之外也显示在画布与导出中。**新增可选能力math2/6（`analyzeGraph`/`GraphAnalysis1`，制品0.10.0-poc.1）：插件用Core求函数的实数域条件与可去间断点的精确坐标；宿主在数学页、画布embed、缩略图与PDF上画空心圆和条件文字，数学页悬停预览空洞坐标，函数设置列出定义域与空洞。结果只在内存，源格式不变；没有2/6的插件时宿主不显示也不失败。**

## 版本

| 项 | 值 |
| --- | --- |
| lava_plugin_api | math能力**2/6**、制品**0.10.0-poc.1**：第9个方法`analyzeGraph`（exact lane、`onExactEvaluated`），格式`GraphAnalysis1`；原8个方法与顺序、其他格式、基础wire3/0不变 |
| lava_math_plugin | engine `symja-core-3.2.0/scalar-input-5/graph-input-3/analysis-1`；Core另初始化Algebra、PolynomialFunctions、RootsFunctions（JVM初始化约+13ms） |
| lava_note | 源格式v9不变 |
| 设备 | Samsung SM-S948W，Android17/API37，无线adb |

## 契约（`GraphAnalysis1`）

状态READY/UNSUPPORTED/TIMEOUT；输入hash（`GraphResult.hashInput`）、engine、变量与方向；≤16个条件（`≠ > ≥ < ≤`，精确MathResult1边界+double）；≤16个可去空洞（自变量与函数值的精确树+double）；`complete`为假表示有限制未能表达（三角分母、非线性根式等），列出的仍正确。只依赖原文，不依赖视口。

## 插件（`MathGraphAnalyzer`）

在未求值的Core树上：负整数次幂的底→`Together`后分子为≤4次多项式时用`Roots`求实根，得`变量 ≠ r`；非整数次幂、`Sqrt`、偶次`Surd`的底与`Log`的参数为一次式时得单侧界（与P6-1一致：非整数次幂的负底无实数值）；奇次`Surd`无限制；其他会限制定义域的函数（tan、sec、arcsin…）令`complete`为假。每个被排除的根r：`Cancel(Together(f))`在r处为有限实数则是可去空洞，值为该精确数（经P6-2规范形式）；否则是极点，只列条件。落在单侧界之外的根不重复列出。

## 宿主

- `MathInputClient.analyzeGraph`（要求2/6，核对hash/revision/engine）；`MathFunctionAnalysisCache`按（原文，默认变量）进程内缓存，失败记住60秒，取消不缓存。
- `MathFunctionPreparer`在准备几何时附上分析（同一原文只问一次）；`MathPreparedFunctions.analysisFor`供所有渲染使用，冷预览/PDF也经此路径。
- `MathWidgetRenderer`：空洞画为背景色填充的圆环（数学页5dp，画布/导出5文档px），只在函数domain内；条件文字在函数标签锚点（视口内离中心最近的曲线点）右下方，数学页按屏幕像素绘制（放大的画布矩阵下小字号会被压扁），画布/导出按12文档px。
- 数学页：笔悬停在空洞24dp内时显示精确坐标标签（`MathOverlayView.hoveredHole`），离开即清除。画布没有数学悬停处理（既有），只静态显示。
- 函数设置：“定义域：x ≠ 1”、未找全时“定义域（未找全限制）”、“空洞：(1, 2)”。

## 结果

| 检查 | 结果 |
| --- | --- |
| api `test` | 20/20（新增`GraphAnalysisTest`2项） |
| plugin `testDebugUnitTest` | 43/43（新增`MathGraphAnalyzerTest`6项） |
| note `testDebugUnitTest`（全量） | 2260/2260（新增`MathFunctionAnalysisTest`5项） |
| 边界脚本（6个APK与2个AAR） | 通过；能力2/6、`analyzeGraph`追加在最后、AAR导出`GraphAnalysis`，[contract-boundaries.json](contract-boundaries.json) |
| 真机`MathFunctionAnalysisDeviceTest` | 通过：正式客户端经Binder得到`x ≠ 1`、`(1, -4)`与`y ≥ 2` |
| 真机`MainActivityMathFunctionHoleE2eTest` | 通过：生产数学页输入`y=\frac{x^2-1}{x-1}-6`，空洞中心为背景色、旁边曲线已画，悬停显示`(1, -4)`后离开清除，函数设置列出定义域与空洞，embed到画布后空洞与`x ≠ 1`可见（[数学页](math-page.png)、[画布](canvas.png)） |
| 真机`MathFunctionHoleExportDeviceTest` | 通过：冷预览与流式PDF中空洞中心空、圆环与曲线、条件文字像素（[PDF](pdf.png)） |
| 真机联合组（`@install-plugin`、上两项、`:math :absent :recovery`） | 44/44步：83项用例+3次预期进程死亡；卸载插件组中函数没有分析、不显示空洞且其他用例照常 |

## 过程中发现并修正

- 首次数学页截图：空洞半径约5px、条件文字看不见。条件锚点改用与函数标签相同的可见区域；数学页上文字在放大的画布矩阵下被压扁成一团（与P5-B文字压缩同因），改为按视图像素绘制。
- `\sqrt[3]{x}`被归一为`Surd`，起初被当作未知限制（`complete`为假），改为奇次无限制、偶次要求非负。
- 用例：从存储读出的widget与页面上的副本框/变换不同，分析键不同；用例改用页面上同id的副本查询。

## 未做

- 画布上的悬停预览（画布没有数学悬停处理）。
- 非线性根式/对数参数（如`sqrt(x^2-1)`的并集定义域）、三角分母的无穷多点，只标记“未找全”。
- 条件文字与空洞靠得很近时可能部分重叠（导出截图中`x ≠ 1`紧挨空洞）。
