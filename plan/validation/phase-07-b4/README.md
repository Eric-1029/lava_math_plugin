# P7-B4：宿主曲线对象

日期：2026-11-15。范围见[P7计划](../../phase-07-sampling-solver.md)的P7-B4。**宿主新增曲线对象`GeoObject.Curve`（参数、极坐标、隐式）：在数学工作区的函数输入框输入，插件（math2/7）识别类型；参数/极坐标出现t/θ范围字段。曲线在数学页、画布embed、缩略图和PDF上绘制，可点选、显示标签、在设置里改原文/范围/颜色；随页面保存为源格式v10。插件没有2/7时保留原文、不绘制并提示需要更新插件。API与插件不变。**

## 版本

| 项 | 值 |
| --- | --- |
| lava_plugin_api | 不变（math2/7、0.11.0-poc.1） |
| lava_math_plugin | 不变（engine `…/curve-1`） |
| lava_note | `GeoObject.Curve`、源格式v10（仅含曲线时）、函数输入框识别曲线、范围字段、曲线设置、准备/绘制/命中/标签 |
| 设备 | Samsung SM-S948W，Android17/API37，无线adb |

## 对象与源

- `GeoObject.Curve(rawInput, kind, parameterStart, parameterEnd, strokeWidth, color, alpha, label, metadata)`。原文是唯一的数学来源；`kind`是插件的识别结果（PARAMETRIC/POLAR/IMPLICIT），保存下来只为编辑时直接显示正确的范围字段。范围是`MathScalarInput`（输入的原文`\pi`与插件求得的值），参数/极坐标要求有序且|t|≤10⁶（`CurveResult.validateRequest`）；隐式不用范围。几何每次按视图由插件准备，从不保存。
- 源格式：`PreciseMathGeoObjectData.Curve`（ProtoBuf多态的新子类）。**含曲线的源写为v10**，不含曲线的仍为v9（旧版本照常读取）；旧版本读到v10给出“不支持的版本”而不是误读。v7旧格式列表不含曲线。读取接受7–10。
- 备份/恢复与复制笔记是文件级的，曲线原样保留（JVM测试）。

## 输入与编辑

- 函数输入框先走函数lane（`y=f(x)`、`x=f(y)`）；不是函数（UNSUPPORTED）的原文再交给`evaluateCurve`识别（[-10,10]²的小视图，只为类型）。提示文字按类型显示“参数曲线（t）已验证”等；插件没有2/7时显示“曲线需要更新的数学插件”。
- 参数/极坐标出现“t/θ 起点、终点”两个数字字段（默认`0`、`2\pi`），由插件求值，顺序或范围不对时不能创建。
- 点选曲线打开设置（标题“曲线设置”）：改原文（可在函数与曲线之间转换）、范围、颜色与标签显示；未改动的范围保留原读取，不算改动。
- 绘制：与函数同一个快照准备管线（`MathFunctionPreparer`），请求带视图与两轴各自的屏幕像素尺寸（拉伸的embed也正确）；页面标签为原文。插件没有2/7时曲线记为“不支持”，不绘制、不使导出失败，其他函数照常；其他失败（超时、识别成另一类型）与函数一样是错误。

## 过程中发现并修正（既有问题）

- **选中其他对象时创建的函数会在编辑那个对象后被删除**：编辑器把当前选中对象记为函数依赖的来源（`toDependencySpec`在有选中时用选中作来源）；改动被选中的对象触发依赖重建，函数在重建中没有插件读取结果，构造为空而被删除。曲线在真机测试中暴露（改圆的范围后玫瑰线与双曲线消失）。修正：函数/页面没有来源，默认请求不带选中；重建跳过FUNCTION/NEW_PAGE依赖，旧版本已这样保存的函数也不会再被删除（JVM回归测试含旧数据）。
- **重叠曲线点选取最上层而不是最近的**：触控半径为40dp（真机上约1个单位），按z序第一个命中；点圆时打开了旁边的玫瑰线。修正：命中的是只含函数/曲线的对象时，在半径内取离触点最近的函数/曲线。

## 结果

| 检查 | 结果 |
| --- | --- |
| note `testDebugUnitTest` | 2281/2281（新增11项） |
| note lint | 仍是4个既有错误（WrongConstant 1、RestrictedApi 3），NewApi 0 |
| 新JVM `MathCurveObjectTest`（10项） | 通过：源v10往返、无曲线仍v9；范围校验；需求带视图/两轴像素尺寸/范围；准备后绘制、命中、标签（Robolectric像素）；插件无2/7时保留原文、导出不失败、其他函数照常；输入框先函数后曲线；创建带范围；设置改范围、曲线↔函数；重叠时取最近；选中后创建的函数不被删除 |
| 新JVM备份测试 | `curveSourceSurvivesLibraryBackupRestoreAndNoteCopy`：v10源备份恢复与复制笔记后相同 |
| 真机`MathCurveExportDeviceTest` | 通过：三类曲线写为v10、重开相同，真插件冷预览与流式PDF像素：半圆只在t∈[0,π]、玫瑰线花瓣、双曲线两支且不跨极点（[预览](export-preview.png)、[PDF](export-pdf.png)、[checks](export-checks.json)）。图中上下方向是测试所用旧笔记页对象的y向下内容坐标（与P5函数导出测试相同）；数学页与embed为y向上（见下） |
| 真机`MainActivityMathCurveE2eTest` | 通过：工作区函数输入框输入`(2\cos(t), 2\sin(t))`并把终点设为`\pi`、`r=2\cos(3\theta)`、`xy=1`；三者按识别类型保存并绘制（像素：半圆无下半、玫瑰线花瓣尖、双曲线两支、原点附近无线）；点半圆打开曲线设置，终点改为`2\pi`后下半出现、其他曲线保留；重建Activity后三者重绘；embed到笔记页后画布准备并绘制三条曲线（[输入](ui-1-parametric-field.png)、[三条曲线](ui-4-three-curves.png)、[设置](ui-5-settings.png)、[重建](ui-6-recreated.png)、[embed](ui-7-embed.png)） |
| 真机旧插件`MathCurveOldPluginDeviceTest` | 通过：安装P7-B2时的插件（math2/6，api `2b803b7`、plugin `61c019a`，临时worktree构建）：已保存的曲线不绘制、记为不支持，旁边的函数照常；输入框对曲线原文给出“需要更新插件”，函数照常；之后重装当前插件，`MathCurveDeviceTest`通过 |
| 真机联合组`@install-plugin :math :absent :recovery` | 50/50步：88项用例+3次预期进程死亡（[结果](p7b4-joint-results.json)；新增`MathCurveExportDeviceTest`入`:math`、`MainActivityMathCurveE2eTest`入`:p7`） |

旧插件检查的命令：

```
tools/device-test/run_e2e.py "@install-plugin=<P7-B2插件app-debug.apk>" com.lavacrafter.notes.math.MathCurveOldPluginDeviceTest \
  @install-plugin com.lavacrafter.notes.math.MathCurveDeviceTest
```

## 限制

- 曲线还不参与交点、零点、极值等构造（P7-C）；PDF与预览上没有曲线的方程标签（与函数相同，只在页面上显示）。
- 函数参数需要括号（`\cos(t)`），留给P7-D原生输入框。
