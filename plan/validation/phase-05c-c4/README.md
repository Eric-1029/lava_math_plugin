# C4：P5-C收尾

日期：2026-11-13。范围见[C4计划](../../phase-05c-c4-closure.md)。修复C3发现中迁移引入或会写入正式源的问题，并按证据核对P5-C出口。**C4-1至C4-4完成：迁移引入的界面文字、构造默认名、数学输入与分屏键盘已修复；三仓库JVM、边界脚本与真机联合组41步（80项用例+3次预期进程死亡）两轮通过。P5-C出口第1–4项可勾选；第5项（仅API24）与C3的两项API24出口由用户2026-11-13决定接受API37真机结果代替，P5-C完成。**

## 版本

| 项 | 值 |
| --- | --- |
| lava_plugin_api | `1275246`之上仅文档（PROTOCOL_POC的engine标识说明）；契约、能力2/5、制品未变 |
| lava_math_plugin | `e5358b7`之上：全角归一与engine标识；本记录随同一提交 |
| lava_note | `feat/math-plugin-migration` `22670f17`之上的C4提交（本地，未推送） |
| 设备 | Samsung SM-S948W，Android17/API37，无线adb |

## 修改

| 步骤 | 问题 | 修改 | 回归 |
| --- | --- | --- | --- |
| C4-1 | 画布、工作区、选择预览与PNG/PDF上画的"精确/近似/…"、"旧结果 · "、"近似 ≈"、"计算待就绪/结果已过期/数学源缺失"硬编码中文（P5-B、R1引入；英文系统也显示中文） | `MathRenderText`：渲染器的文字由拥有绘制的Context取（`MathOverlayView`、`CanvasDocumentContentView`、选择覆盖层的View、工作区、`NotePdfPagePainter`），按Configuration缓存；状态名复用已有`math_result_*`资源。删除`MathCalculation.label()` | JVM `MathLocalizedTextTest`（英文/简中） |
| C4-1 | 构造默认名"中点""交点""切线"等硬编码中文并写入正式源 | `MathConstructionLabels`：创建时按界面语言取默认名（数学页与编辑器预览两处）；`rebuildDependentMathWidgets`保留已存名称，语言切换或改名后，源移动引起的重建不再改名（此前画布改名后重建会被默认名覆盖） | JVM `MathLocalizedTextTest.aRebuildKeepsTheStoredNameOfTheConstruction`；`MathExactGeometryTest`改用英文默认名 |
| C4-1 | `selectionHint`中48条中文提示 | 无调用（对话框用已本地化的`selectionHintFor`），删除；"LaTeX 预览"改用资源 | 编译 |
| C4-2 | 中文输入法下数学字段的字母变拼音、括号变全角，Core报不支持（旧解析器同样不接受全角，非迁移回退） | 宿主：数学表达式/数值/颜色字段`KeyboardType.Ascii`（`IME_FLAG_FORCE_ASCII`）、关闭自动更正并给出英文`hintLocales`，名称字段不变。这些只是对输入法的请求：本机键盘仍保持拼音布局（真机截图），所以字母仍可能经拼音候选；括号、数字等全角字符由插件归一兜底。插件：标量、几何、函数原文解析前把U+FF01–U+FF5E与全角空格读作ASCII；输入hash仍按原文；engine改为`symja-core-3.2.0/scalar-input-3/graph-input-3`，旧派生结果失效后重算 | 插件JVM `fullWidthPunctuationAndDigitsReadAsAsciiAndKeepTheRawHash`、`fullWidthEquationsAreTheSameFunctionAsTheirAsciiForm`；真机`MainActivityMathInputE2eTest` |
| C4-3 | 分屏下方pane中编辑器面板被键盘遮住，须先收起键盘 | 数学页按本pane底部与键盘顶部的重叠量限制编辑器与设置面板的高度，面板内滚动可达"确认更改" | 真机`MainActivityMathSplitPaneE2eTest`改为键盘保持显示时点"确认更改"（`clickTextWithKeyboardShown`，键盘仍遮住按钮则失败）。`MathE2eDriver`的键盘位置改用输入法窗口的屏幕边界（无障碍窗口列表）：此前按activity的ime inset推算，在分屏中给出y=1475而实际键盘顶边约2037，用例会误判 |

runner：`run_e2e.py`新增组`:c4`（`MainActivityMathInputE2eTest`），并入`:math`；logcat按字节读取，非UTF-8字节替换。

## 结果

| 检查 | 结果 |
| --- | --- |
| api `test` | 18/18 |
| plugin `testDebugUnitTest` | 30/30（C3的28+2） |
| note `testDebugUnitTest`（全量） | 2254/2254（C3的2251+3） |
| 边界脚本（6个APK与2个AAR，本轮构建） | 通过，[contract-boundaries.json](contract-boundaries.json) |
| 真机定向（`@install-plugin MainActivityMathInputE2eTest MainActivityMathSplitPaneE2eTest`） | 通过（首次分屏失败是用例键盘位置推算错误，见C4-3） |
| 真机联合组第1轮（`:math :absent :recovery`） | 41/41步：80项用例+3次预期进程死亡。第28步通过后runner读取logcat遇非UTF-8字节而退出（runner缺陷，非用例失败）；修正为按字节读取并替换后，以`--no-build`续跑余下13步通过 |
| 真机联合组第2轮（同上，`--no-build`） | 41/41步：80项用例+3次预期进程死亡 |

## 仍不在P5-C范围（记录）

- 画布"数学编辑器"只放置函数，函数平面为页面像素、y向下（2026-04既有）。
- 拾取半径/点优先吸附、数学页几何不可拖动、数学页无撤销（既有）。
- 工作区默认标题"笔记 N"硬编码（既有，非数学）；调试用`MathPluginPocActivity`的状态文字仍为中文（仅debug）。
- 旧笔记中已保存的中文默认名保持原样（用户数据，不改写）。

## P5-C出口核对

见[P5总阶段](../../phase-05-feature-migration.md#p5-c完整既有功能与v7迁移)，逐项证据在该处：第1–4项已勾选；第5项"仅API24运行验收"按用户2026-11-13决定以API37真机结果代替并勾选（API24设备与物理笔未运行）。
