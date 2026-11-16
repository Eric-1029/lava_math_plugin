# P7-C2：求导与函数切线

日期：2026-11-15。范围见[P7计划](../../phase-07-sampling-solver.md)的P7-C2。**插件用Core `D`给出精确导函数原文与在点处的精确值、斜率（新可选能力math2/8 `differentiate`）；宿主在函数设置里创建导函数（新函数，随原函数更新）和在x值处的切线（可精确时斜率精确，如y=x²在x=1/3处斜率2/3；没有2/8插件或Core不能求导时用插件取值做数值斜率，拐角不给切线）。**

## 版本

| 项 | 值 |
| --- | --- |
| lava_plugin_api | math **2/8**，artifact `0.12.0-poc.1`：`DerivativeEval`（请求：原文、默认变量、≤16个位置操作数；结果：导函数原文、每个位置的位置/值/斜率MathResult1）与第11个方法`differentiate`（精确通道） |
| lava_math_plugin | `0.12.0-poc.1`，engine `symja-core-3.2.0/scalar-input-6/graph-input-4/analysis-2/curve-1/derivative-1`：`MathDerivativeEvaluator`；Core初始化加入`D`/`Derivative`及其规则、`StructureFunctions`（规则返回纯函数）与sec/csc/cot特殊值规则 |
| lava_note | `MathSolveKind.DERIVATIVE`；`MathEditorOperation.DERIVATIVE`（追加在枚举末尾，按序号存储）；函数切线；函数设置里的“导函数”和“切线 x = … / 作切线”；导函数或函数切线的源写为v11 |
| 设备 | Samsung SM-S948W，Android17/API37，无线adb |

## 行为

- 插件（`differentiate`）：按函数方言读原文（`y=`/`x=`/`f(x)=`决定变量与方向），`D`求导；|u|先写成√(u²)再求导，结果中的(u²)^(k/2)写回|u|^k（|x|的导函数为`\frac{x}{\left|x\right|}`）。导函数打印成方言（`\frac`、`\sqrt`、`^{}`、`\sin\left(…\right)`、`\left|…\right|`、`\begin{cases}`），**打印后再按方言解析并在7个点与Core的导函数比较**，不一致或超出方言时原文为空（值和斜率照常）。Core不能求导（如`\max`）时状态为不支持。
- 每个位置：位置、值、斜率各为MathResult1。值无实数值（极点、定义域外、可去空洞）时值与斜率都是未定义；值有定义但导数没有（|x|在0的拐角、√x在0的竖直切线）时斜率未定义；分段函数在分段边界上斜率为“不支持”（交宿主数值判断）；近似位置在分段/取整函数上为“不支持”（该Core不判定机器实数比较）。结果格式1之外的精确值（如sec(1/3)²）给近似值；sec(π/4)²=2等特殊值精确。
- 宿主导函数：函数设置的“导函数”按钮由插件导函数原文新建函数`y=<原文>`（`x=`对x=f(y)），名称f→f'、f'→f''，沿用原函数定义域，颜色取与原函数明显不同的预设色；依赖原函数，原函数改动后同一对象更新；插件写不出时为未定义（C1）。导函数的设置里原文只读，显示“f 的导函数 · 随原函数更新”。没有2/8插件时提示“导函数需要更新的数学插件”。
- 宿主函数切线：函数设置的“切线 x =”输入（与其他数值输入一样由插件读取，1/3保持精确）后“作切线”：直线从切点(a, f(a))起、沿轴一个单位（x=f(y)为(f(a), a)，方向(f'(a), 1)），无限延伸；切点坐标与斜率（dy/dx，x=f(y)时为1/m）带插件精确值，标签显示“(切线, k=2/3)”而不是无意义的长度。依赖原函数并保存输入的x原文，原函数改动后按同一x重建。插件给出“不支持”或旧插件时，用2/4取值在a±h的中心差分，两侧单边斜率不一致（拐角）时不给切线；斜率未定义时没有切线（重建中为未定义）。
- 求解批次：导函数问题单独发送（2/8），其余仍按2/4批量；插件不提供2/8时记为不支持（确定性，缓存）而不是不可达。
- 保存：含导函数或函数切线（带slope值的直线）的源写为v11，读取接受7–11；旧版本拒读而不是把它们重建成空。

## 过程中发现并修正

- **Core不认识`D`**：插件只初始化了部分内置函数，`D(x^2,x)`原样返回；注册`D`/`Derivative`与规则后，三角等函数的导数是纯函数`Cos(#1)&[x]`，还需`StructureFunctions`。sec/csc/cot的特殊值没有规则（`Sec(π/4)`不求值），一并加载。
- **工作区重建把名称换成英文默认名**（既有问题）：工作区的重建只保留id、颜色和显示方式，构造的名称被构造器的回退名（英文）替换——中文手机上“切线”在原函数改动后变成“Tangent”。现在保留原对象与其中各图形的名称。
- **导函数颜色**：预设“黑色”不是`0xFF000000`，“下一个预设色”取到了近黑色；改为取与原函数颜色差异明显的第一个预设色。
- 真机测试中按钮在可滚动对话框底部被裁切，点击落在对话框外：测试先滚动到按钮（应用行为正确）。

## 结果

| 检查 | 结果 |
| --- | --- |
| api `:math:testDebugUnitTest` | 25/25（新增`DerivativeEvalTest` 3项：请求编码与哈希、精确斜率往返与绑定请求、不一致结果被拒） |
| plugin `testDebugUnitTest` | 60/60（新增`MathDerivativeEvaluatorTest` 7项：多项式、初等函数闭式、拐角/极点/空洞、分段与取整、x=f(y)与近似位置与不支持、预算与取消、26个导函数都能按方言读回并绘制） |
| note `testDebugUnitTest` | 2295/2295（新增`MathFunctionTangentTest` 8项：精确切线与标签、数值斜率与拐角、斜率未定义时切线未定义并恢复且名称保留、x=f(y)的倒数斜率、导函数随原函数更新/不可求导时未定义、v11保存读回、导函数单独发送与旧插件为不支持、请求与结果转换） |
| note lint | 仍是4个既有错误，NewApi 0 |
| 真机`MathDerivativeDeviceTest` | 通过（Binder）：y=x²在1/3、−3/2处斜率2/3、−3（值1/9、9/4）；sin在π/6斜率精确√3/2；|x|在0、√x在0斜率未定义；近似位置近似斜率；max不支持；生产构造求解器建出斜率2/3的切线与导函数y=2x（[耗时](device-timings.json)：首次含绑定与初始化466ms，其后13–24ms） |
| 真机`MainActivityMathDerivativeE2eTest` | 通过：在数学页点f(x)=x²打开函数设置→“导函数”：f'为y=2x、红色、绘制；输入x=1/3作切线：切点(1/3, 1/9)与斜率2/3精确，标签“(切线, k=2/3)”；把f改成x³：同一f'变为y=3x^{2}、切线斜率1/3、切点纵坐标1/27，名称仍为“切线”；f'的设置显示“f 的导函数 · 随原函数更新”；重建Activity后仍在；删除f后f'与切线为“来源已删除”，顶部“2 个未定义”（[导函数](ui-2-derivative.png)、[切线](ui-4-tangent.png)、[改为x³](ui-5-cubic.png)、[导函数设置](ui-6-derivative-settings.png)、[重建](ui-7-recreated.png)、[删除来源](ui-8-source-deleted.png)） |
| 真机旧插件`MathDerivativeOldPluginDeviceTest` | 通过：安装P7-B3时的插件（math2/7，api `7d77b8d`、plugin `d84f207`，临时worktree构建）：导函数为空并记为需要更新插件；x=1/3处切线斜率为数值0.6667（误差<1e-6），不标精确；之后重装当前插件，`MathDerivativeDeviceTest`通过 |
| 真机联合组`@install-plugin :math :absent :recovery` | 53/53步：91项用例+3次预期进程死亡（[结果](p7c2-joint-results.json)；新增`MathDerivativeDeviceTest`入`:math`、`MainActivityMathDerivativeE2eTest`入`:p7`） |

```
tools/device-test/run_e2e.py "@install-plugin=<P7-B3插件app-debug.apk>" com.lavacrafter.notes.math.MathDerivativeOldPluginDeviceTest \
  @install-plugin com.lavacrafter.notes.math.MathDerivativeDeviceTest
```

## 限制

- 切线的x在创建后不能在直线设置里修改（删除后重新作）；编辑器的工具菜单仍没有切线（P7-D的toolbox再处理）。
- 竖直切线（√x在0）不画；分段函数在边界处、以及Core不能求导的函数用数值斜率，不标精确。
- 导函数原文是Core化简后的形式，定义域可能比原函数宽（如√x²）；宿主沿用原函数的定义域区间，但不另加原函数的定义域条件。
- 函数标签与切线标签在原点附近可能重叠（既有标签布局）。
