# P7-D1：公式模型、序列化与排版

日期：2026-11-23。范围见[P7计划](../../phase-07-sampling-solver.md)的P7-D1。**宿主新增原生数学输入框的公式模型（`com.lavacrafter.notes.math.input`）：结构化的不可变模型与光标/编辑操作、写成插件方言原文的序列化器、从原文读回模型的解析器（表示不了时返回原文模式）、可编辑排版（光标位置与点击命中）；函数框上方的预览改用新排版。API与插件不变；方言一致性用两仓库共用的黄金清单在插件JVM中验证。**

## 版本

| 项 | 值 |
| --- | --- |
| lava_plugin_api | 不变（math 2/9，`0.13.0-poc.1`） |
| lava_math_plugin | 代码不变；新增测试`MathEditorDialectTest`与`app/src/test/resources/editor-dialect.tsv` |
| lava_note | `feat/math-plugin-migration` `36f382f0`：`math/input/`（`MathFormula`、`MathFormulaParser`、`MathFormulaEditor`、`MathFormulaLayout`、`MathFormulaAndroid`）；`LatexFormulaPreview`改用新排版；字符串`math_cases_otherwise` |

## 行为

- **模型**：一行（`MathRow`）是一个可编辑槽；结构有函数调用、括号、分数、幂（附在前一个节点上）、根式/n次根、绝对值、带底对数、求和（下限`n=1`形式）、piecewise（每行值与条件）；其余是单个记号（字母、数字、运算符、π、θ、`otherwise`、读入的科学计数字面量）。光标是从根到某行的槽路径加行内位置。
- **编辑**：键入字符；`/`把光标前的操作数（到上一个运算符为止）作为分子；`^`进入指数；`(`前的字母拼成函数名时变成该函数（最长匹配，`asin(`、`sinh(`不会误读），`pi`、`theta`即时变成π、θ；`)`、`|`离开最近的括号/绝对值；模板插入（分数、幂、根式、n次根、绝对值、括号、带底对数、求和、piecewise）；退格对非空结构先进入、空结构删除，在结构第一个槽开头时拆开结构保留内容，piecewise空行删除该行；左右按槽顺序走遍每个位置，上下在分数上下、求和上下限与piecewise行间移动；粘贴原文按解析插入。
- **序列化（方言规则，均经插件验证）**：方言把相邻字母/数字读成一个名字（`x\sin(x)`→`xsin`、`\pi x`→`pix`、`x2`），所以字母或常数后接字母、数字、常数或函数时写`\cdot`；数字后接字母e时也写`\cdot`（`2e-3`会读成科学计数）。`\sin \cos \tan \sec \csc \cot \sinh \cosh \tanh \ln \log \exp`带反斜杠，`asin acos atan floor ceil round min max`不带（方言不读`\arcsin`、`\lfloor`、`\min`）；绝对值写`\abs{…}`（`\left|…\right|`嵌套时配错）；函数的幂写在括号后（`\sin(x)^{2}`，方言不读`\cos^{2}(x)`）；`\log_{b}(…)`、`\sum_{n=1}^{N}{…}`的参数/求和体用`(…)`/`{…}`；piecewise写`\begin{cases} v & c \\ … \end{cases}`。命令名后接字母时加空格（`\le x`）。
- **解析**：接受现有原文的各种写法（`x^2`、`x^-12`、`e^-x`、`x^1e-3`、`sin(x)`、`\operatorname{floor}`、`\asin`、`\left(…\right)`、`\left|…\right|`、`abs(…)`、`log_2(x)`、`*`、全角字符、`$…$`），读回的模型写出的原文对插件含义相同但字符可能不同（`x^2`→`x^{2}`），所以宿主打开已有对象时保留原文、编辑后才改写。表示不了的（`|x|`、`x!`、`\lfloor`、未知命令、不配对括号、`\sin x`、嵌套`\left|`、`Sin(x)`、`\frac12`、`x_1`）返回null→原文模式。序列化器会补回的`\cdot`读成隐式乘法（`x\cdot y`显示为xy）。
- **排版**：变量斜体，数字、函数名、运算符正体，二元运算符两侧留空（一元负号不留）；分数、根号、绝对值竖线、括号（内容超过一行高时画伸缩笔画）、piecewise大括号随内容伸缩；求和Σ上下限居中；空槽画占位框（空的整个输入不画）。每个槽记录光标位置、基线与上下范围，点击取最内层包含点的槽中最近的位置，不在任何槽上时取最近的槽。度量（`MathTextMetrics`）与绘制指令与平台无关，Android用Paint度量与绘制。
- **预览**：`LatexFormulaPreview`对模型能表示的原文用新排版绘制（`otherwise`为“其他情况”），其余仍用旧预览解析器。

## 结果

| 检查 | 结果 |
| --- | --- |
| plugin `MathEditorDialectTest` | 4/4：黄金清单56行（函数46、曲线5、数值5；其中键入产生37行、读回已有原文19行）全部被插件接受，且与独立写法的参考在[-2.3, 2.7]的11个点上值相同（函数，含方向）、曲线类型与点相同、数值精确值相同 |
| plugin `testDebugUnitTest` | 72/72（原68＋新4） |
| note `MathFormulaDialectGoldenTest` | 4/4：键入序列产生的原文逐字等于清单；已有原文读回后写出逐字等于清单；每行读回再写出不变（幂等）；与插件副本逐字相同 |
| note `MathFormulaEditorTest` | 14/14：退格（先清空再删除、进入非空结构、拆开结构、删除piecewise空行）、上下移动、左右走遍每个位置各一次且往返对称、`)`/`|`、字母拼函数、粘贴、原文模式清单、隐式`\cdot`、排版（每个光标位置都有位置且根行从左到右、点击落到分子/分母与两端、占位框） |
| note math单元测试 | 178/178（含`MathLatexPreviewTest`、`ComputedMathPreviewTest`） |
| note lint | 仍是4个既有错误，NewApi 0；`math/input`无问题 |
| 排版目测 | Robolectric原生绘制的样张（分数、根式、绝对值嵌套、对数底、求和、指数嵌套、piecewise、参数/极坐标/隐式、伸缩括号、模板占位）；据此调整了求和上下限与绝对值竖线间距（样张未入库） |

## 过程中发现并修正

- 探测（插件JVM）发现方言把`2\pi x`、`x\sin(x)`、`x\sqrt{x}`、`\pi\sqrt{2}`、`x2`都读成未知名字（不支持），`\arcsin`、`\min`、`\max`、`\lfloor`、`\cos^{2}(x)`、`|x|`也不读；序列化规则据此确定（见上）。
- 黄金参考`x^(1/3)`对负数无定义而`\sqrt[3]{x}`是实立方根，参考改为`x/abs(x)*abs(x)^(1/3)`。

## 留给D2/D3

- 输入框本身（光标闪烁、点击定位、选择、单行/多行）、应用内键盘与toolbox、替换全部数学框、原文模式切换、SetText/InsertText语义与真机用例（D2）。
- 上下移动目前按行内位置截取；D2按排版的横坐标选目标位置。
- 画布、embed、缩略图与PDF的方程标签（D3）。
