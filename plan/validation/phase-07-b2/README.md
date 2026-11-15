# P7-B2：数学页坐标设置

日期：2026-11-15。范围见[P7计划](../../phase-07-sampling-solver.md)的P7-B2。用户2026-11-15决定：数学工作区顶部增加按钮，打开当前页的x/y步进与直角/极坐标设置。**工作区顶部“坐标”按钮（取代原“坐标轴”缩放菜单）打开坐标系设置：直角坐标的x、y步进，极坐标的半径与角度步进，空为自动；步进是数学输入，由插件求值，标签按精确值书写（`π/2, π, 3π/2`、`1/3, 2/3`）。设置随页面保存，数学页、工作区缩略图与embed（画布、预览、PDF）都按源页设置绘制网格、坐标轴与数字标签。API、插件不变。**

## 设计

- `MathCoordinateSettings`（宿主所有，`math/MathCoordinates.kt`）：`polar`、`xStep`（极坐标时为半径步进）、`yStep`、`angleStep`；null为自动。`MathStep`保存原文、近似值及插件精确结果的读法：有理数n/d、π的有理倍数、其他（含无理数、近似）按小数。宿主不解释原文。
- 存储：`MathWorkspacePageData.coordinates`（ProtoBuf末尾新增可选字段，旧快照读为默认；默认值不写入）。源格式版本不变：旧版本应用读到该字段会忽略（用户决定无需兼容新曲线，此处顺带兼容）。`saveMathPageCoordinates`经数学源事务写入，并发出`sourceChanges`，其他窗格的画布与同页窗格重新加载。
- 绘制：`MathCoordinateGrid`在“数学坐标→设备像素”的画布矩阵下画网格与坐标轴，返回标签位置，由各表面在自己的像素空间按固定字号绘制（数学页屏幕像素11dp，画布/导出约9文档px）。
  - 直角：主线为步进的倍数；间距小于40px时按1、2、5、10…取跨距；跨距>1时每个步进画细线，否则宽度够时画四分之一步进细线。标签过宽时再稀疏。自动步进为1、2、5×10ⁿ（主线≥72px）。轴不在视口内时标签贴边。
  - 极坐标：半径步进的同心圆（半径标签在正x轴下方）、角度步进的径向线（默认π/12），原点在视口内时在离边缘0.86处标角度。
- embed：加载器把源页设置和“源页存在”写到embed的非持久字段（`embedCoordinates`、`embedSourcePageExists`）；刚放置的embed由画布读取源页补上。

## 过程中发现并修正

- 空页面的embed被画成“源已缺失”（交叉线和倒置文字）：缺失判断只看源页有没有对象。只有坐标设置的空页现在是正常embed；被删除的页仍是缺失。缺失占位文字原来在y向上的内容坐标里绘制而上下颠倒，改为正向居中。
- 自动网格在0.5单位有主线（原来是2的幂），P7-A的piecewise用例“无竖线”把浅灰网格线当成竖线；改为只检查曲线的黑色笔画。
- 设置对话框在独立窗口，测试驱动的输入改为在该情形下用语义文本替换。

## 结果

| 检查 | 结果 |
| --- | --- |
| note `testDebugUnitTest`（全量） | 2270/2270（新增`MathCoordinatesTest`5项：步进读法与标签、自动步进、直角与极坐标的线和标签、旧页面解码；`MathWorkspaceRepositoryTest`2项：保存后embed得到设置、空页embed不缺失） |
| note `lintDebug` | 仍为4个既有错误；去掉不再使用的`math_toolbar_axes` |
| note Profile/Release隔离、边界脚本 | 通过，[contract-boundaries.json](contract-boundaries.json) |
| 真机`MainActivityMathCoordinatesE2eTest` | 通过：输入`\pi/2`显示“= π/2”，保存为π的1/2倍，x=π/2处有网格线（[设置](settings.png)、[直角](rectangular.png)）；切换极坐标、角度`\pi/6`，(√2,√2)处有半径2的圆（[极坐标](polar.png)）；重建Activity后仍为极坐标（[重建](recreated.png)）；embed到笔记得到极坐标设置且不是缺失源（[embed](embed.png)） |
| 真机联合组`@install-plugin :math :absent :recovery` | 47/47步（46步+修正后单独重跑的piecewise）：85项用例+3次预期进程死亡（[结果](p7b2-joint-results.json)） |

## 未做

- 角度标签落在坐标轴上时与轴线重叠（π/2、π等）；视口边缘的标签可能被裁掉一半。
- 嵌入时可选择是否沿用源页坐标系（当前总是沿用）。
- 各向异性显示（若以后两轴分别缩放）：网格按两轴各自的像素比例计算，但极坐标圆会成椭圆。
