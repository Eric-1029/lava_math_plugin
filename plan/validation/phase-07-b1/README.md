# P7-B1：主笔记页不出现数学编辑器

日期：2026-11-15。范围见[P7计划](../../phase-07-sampling-solver.md)的P7-B1。用户2026-11-15决定：主笔记页不能出现数学编辑器，所有数学功能只在数学工作区。**去掉画布工具栏的“数学编辑器”动作和画布上的`MathEditorDialog`及其专用状态；保留“数学页”入口与embed（显示、选择、变换、“打开源”）。已在笔记页上的旧数学对象照常显示。API、插件与源格式不变。**

## 改动（lava_note）

- `ToolbarAction.MATH_EDITOR`保留在枚举中但退役：工具栏配置以ProtoBuf保存枚举序号，删除中间项会把已保存的SHAPES/UNDO/REDO读成别的动作。`ToolbarLayoutConfig.sanitized()`（读写时都调用）去掉退役动作，schema 2；设置页“可添加按钮”不再列出；工具栏不渲染、不处理。
- 画布：删除`MathEditorDialog`调用、`CanvasMathActions`中的打开/关闭/请求/创建/重命名回调、`CanvasMathController`的编辑器函数，以及`CanvasMathState`/`CanvasUiState`中只为编辑器存在的状态（数学模式、编辑请求/操作、选择预览、钉住的笔点预览、数学菜单）。画布数学覆盖层只在有数学对象时显示，不再显示锚点或编辑预览；embed放置后的选择保持不变。
- 去掉不再使用的字符串`canvas_tool_math_editor`和自动化标签`canvasActionMathEditor`。
- 数学工作区（`MathPageScreen`/`WorkspaceRetainedCanvasState`）的编辑器、预览与设置不变。

## 用例

| 用例 | 变化 |
| --- | --- |
| `ToolbarConfigSerializationTest.retiredMathEditorIsDroppedAndLaterActionsKeepTheirMeaning`（新增JVM） | 枚举顺序锁定；含MATH_EDITOR的旧布局解码后去掉该项、其后的动作不变；只有退役动作时回到必需动作 |
| `MainActivityNotePageMathE2eTest`（替换`MainActivityMathCanvasEditorE2eTest`） | 预置一个笔记页函数（旧画布编辑器产物）：照常绘制、原文保留；笔记页没有数学编辑器控件或表单；“数学页”按钮打开工作区（[笔记页](note-page.png)、[工作区](workspace.png)） |
| `MainActivityMathHighFrequencyE2eTest`的函数连发 | 从画布编辑器移到工作区函数表单（同一组件），仍只保存最后一个输入 |
| `MainActivityMathUndoRedoE2eTest` | 删除“画布添加页面函数的撤销/重做”（该操作已不存在）；embed放置/变换/删除的撤销重做保留 |
| `CanvasToolbarLayerComposeUiTest` | 去掉编辑器回调；22项中8项“Failed to inject touch input”（快捷颜色），在改动前的提交上同样失败（基线，与数学无关），其余14项通过 |
| 运行器`:c3`组 | 去掉CanvasEditor，`:p7`组加入`MainActivityNotePageMathE2eTest` |

## 结果

| 检查 | 结果 |
| --- | --- |
| note `testDebugUnitTest`（全量） | 2263/2263 |
| note `lintDebug` | 仍为4个既有错误（RestrictedApi 3、WrongConstant 1），NewApi 0 |
| note Profile/Release构建与隔离 | 通过 |
| 真机受影响用例 | NotePage、HighFrequency、UndoRedo通过 |
| 真机联合组`@install-plugin :math :absent :recovery` | 46/46步：84项用例+3次预期进程死亡（[结果](p7b1-joint-results.json)；比P7-A少1项：删去的页面函数撤销用例） |

## 未做

- 旧笔记页数学对象（y向下的页面像素平面）没有迁移到工作区；它们只显示、可删除/移动，不能再编辑。
