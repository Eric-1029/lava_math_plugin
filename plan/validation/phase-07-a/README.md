# P7-A：自适应采样与piecewise

日期：2026-11-13。范围见[P7计划](../../phase-07-sampling-solver.md)。**插件在宿主请求的点数内自适应放点：不在跳跃/极点处连线（`floor(x)`不再有竖线）、渐近线附近与定义域端点准确（`sqrt(x)`从原点开始、`log(x)`延伸到视口边缘）、采样跟不上的振荡画成带状包络；函数输入支持`\begin{cases}`。API契约、能力与制品版本不变；宿主只改LaTeX预览。**

## 版本

| 项 | 值 |
| --- | --- |
| lava_plugin_api | 仅文档（PROTOCOL_POC：采样位置由插件决定、点数等于请求数；P7-A段） |
| lava_math_plugin | engine `symja-core-3.2.0/scalar-input-6/graph-input-4/analysis-2`；`AdaptiveSampler.kt`；Core另初始化PiecewiseFunctions |
| lava_note | `MathLatexPreview`：cases排版、`\le`/`\ge`/`\text{}`，预览框按dp留边；源格式v9不变 |
| 设备 | Samsung SM-S948W，Android17/API37，无线adb |

## 设计

- **点数不变**：GraphResult1只要求轴值严格递增、含两端点；宿主要求点数等于请求数且按段绘制/命中、不假设等距。所以旧宿主、新宿主都接受新插件的结果，无需新能力。
- **放点**：一半点为均匀网格（含视口内的定义域端点），其余按优先级细分：定义域边界/孤立有限段（二分到均匀间距的1/1024）> 视口内弦偏差>半像素（偏差×宽度，使均匀的坏区均匀细分）> 最宽区间。像素取均匀间距的一半（宿主约每2屏幕px一点），值轴与自变量轴同比例（宿主只有一个内容比例）。
- **连线**：两端有限，且中点偏差≤半像素，或“只求值不放点”的二分（沿变化大的一半，最多48步）显示变化趋于0；跳跃/极点保留有限变化，断开。分母变号守卫保留。
- **振荡带**：与欠分辨区间相邻的点，若其列内探针有转折，移到列内极值（上下交替）；多次转折（混叠）时边沿取相邻两列内的极值，这些点表示函数覆盖的带的边沿，不是该位置的函数值（协议文档已写明）。
- **piecewise**：整段`\begin{cases} 值 & 条件 \\ … \end{cases}`转为Core `Piecewise({{值,条件},…}, 默认)`；条件为比较、链式比较、`and`/`\land`/顶层逗号；末行`otherwise`/`else`为默认，否则不满足任何条件处无定义（不是0）。本Core不判定机器实数的比较（`-2.0<1`不求值），piecewise函数改用引擎的double求值器；分母守卫与`analyzeGraph`不进入piece内部（后者标记未找全）。标量字段共享扩展方言，无变量的piecewise精确求值。

## 黄金用例（`MathGraphGoldenTest`）

800×800px各向同性视口，宿主密度401点（每2px一点）与每像素一点801点，与真函数逐列（按采样分辨率）比较。旧均匀采样器同视口的数值见[probe-before.tsv](probe-before.tsv)，新采样器见[probe-after.tsv](probe-after.tsv)。

| 曲线 | 旧（401 / 801） | 新（401 / 801） |
| --- | --- | --- |
| `floor(x)` | 20处竖线 | 0 |
| `tan(x)` | 极点附近整列未画（800px）；弦误差22 / 6px | 未覆盖0.4 / 0.2px；弦误差1.9 / 0.25px |
| `1/x`、`1/x²` | 弦误差至13px | <0.5px |
| `sqrt(x)`（0不在网格上） | 起点缺口7.0 / 2.8px | 0.18 / 0.11px |
| `log(x)` | 在y≈-5处停止（缺口260 / 188px） | 到达视口边缘 |
| `sin(1/x)` | 误断线8 / 6处，近0整列未画 | 误断线0；未覆盖171 / 141px |
| `x·sin(1/x)` | 未覆盖18 / 13px | 3.1 / 0.6px |
| `sin(x²)`于[-50,50] | 16px带中未覆盖15–16px | 15 / 13px，叠出至7.5px（带边沿） |
| piecewise（跳跃、连续衔接、闭区间、未选中piece中的极点） | 不支持 | 无错误连线/误断线，端点≤0.5px |

断言：所有曲线错误连线0、可见区域误断线0、端点缺口≤0.5px；可分辨曲线未覆盖≤1px（801）/≤4px（401）、叠出≤4px（极点/边界列）；两条不可分辨曲线为低于旧采样器的回归锁。`sin(x²)`于[-50,50]的改进有限：每列约4个周期，8个探针找不全极值。

## 结果

| 检查 | 结果 |
| --- | --- |
| plugin `testDebugUnitTest` | 51/51（新增`MathGraphGoldenTest`2项、`MathPiecewiseTest`4项）；lint 0错误 |
| note `testDebugUnitTest`（全量） | 2262/2262（新增`MathLatexPreviewTest.casesPreviewAsRowsOfValueAndCondition`）；lint仍4个既有错误，NewApi 0 |
| note Profile/Release隔离、边界脚本 | 通过，[contract-boundaries.json](contract-boundaries.json) |
| 真机`MathAdaptiveSamplingDeviceTest` | 通过：经Binder，`floor(x)`无竖线且台阶画到跳跃前、piecewise在1.5断开且条件外无定义、`sqrt(x)`首个有限点x<1e-4；点数等于请求数 |
| 真机`MainActivityMathPiecewiseE2eTest` | 通过：生产数学页输入cases，预览为两行（[预览](preview.png)），两段都画出、跳跃处没有竖线（[页面](page.png)） |
| 真机联合组`@install-plugin :math :absent :recovery` | 46/46步：85项用例+3次预期进程死亡（[结果](p7a-joint-results.json)） |
| 真机A/B（P6插件`d9aece6`对P7-A，宿主相同，交替3轮） | 6/6，[perf/](perf/)（[summary.tsv](perf/summary.tsv)） |

### 性能（A/B，3轮中位数）

| 指标 | P6 | P7-A | 变化 |
| --- | --- | --- | --- |
| 函数采样801点×8 | 447.9ms | 483.2ms | +8% |
| 函数采样16384点×8 | 4327ms | 4851ms | +12%（单个函数最慢约700ms，预算2000ms；64次全部READY） |
| 8个函数的页面准备（无分析/冷/热） | 316 / 370 / 319ms | 348 / 397 / 350ms | +7–10%（即采样代价） |
| 冷启动首个标量 / 函数请求 | 448 / 566ms | 453 / 547ms | 噪声 |
| 精确lane（32项逐项 / 分批） | 284 / 81ms | 291 / 79ms | 噪声 |
| 插件初始化后PSS / Java堆 | 78275 / 16988KB | 79024 / 17628KB | +0.75MB / +640KB（PiecewiseFunctions） |
| 宿主PSS / GC | 351162KB / 12次133ms | 348811KB / 13次149ms | 噪声 |

门槛：采样代价≤+15%且最大点数下不超预算——通过。JVM上同一组测得+18%（533→628ms）。

## 过程中发现

- 首版连续性检查与包络共用求值预算，前者耗尽后包络从不执行；改为分开预算且检查在变化足够小时提前结束。
- 弦偏差的两种算法各漏一种情况（中点裁剪漏掉提前离开视口的弦，端点平均漏掉晚进入的弦），取两者较大值。
- 探针视口起初各向异性（100×4单位放在800×800px上），使半像素容差实际为12px；宿主只有一个内容比例，探针改为各向同性。
- 本Core不判定机器实数比较，`Piecewise`经`UnaryNumerical`全部为NaN；改用double求值器（同样快，约2.5µs/点）。
- 宿主LaTeX预览框把12dp边距按像素加，宽公式被裁；改为dp。

## 未做

- 数学页上函数标签显示原文（所有LaTeX函数既有行为，cases更长）。
- `\min`等未在通用归一中处理的宏（既有）。
- 极端混叠（每列多个周期）只部分覆盖带状区域。
- 各向异性视口（若以后宿主分轴缩放，需把屏幕比例传给插件）。
