# C2-R1：实时函数消费者与联合验收

日期：2026-11-09。**R1已完成：198项宿主JVM、17项插件JVM、54项唯一API24设备用例通过。** 此前[冷输出检查点](../phase-05c-r1-cold/README.md)保留为历史记录；当前范围见[R1计划](../../phase-05c-r1-function-geometry.md)。R2未开始，C2/P5-C仍进行中，宿主exp4j尚未删除。

## 实现与职责

- MathPageScreen、CanvasSurfaceLayer及真实Pages缩略图按可见视口/缩放在后台准备Core几何；120ms合并需求并取消过期任务。没有全局读穿缓存，没有draw/hit IPC或宿主求值回退。
- 宿主快照冻结frame、contentViewport及Matrix；键匹配源/对象身份、原文、方向、domain、frame/transform和采样密度。重复embed分别保持布局，匹配的数学请求可以复用计算。失败/过期有明确状态，不反向改源、编辑序列或Undo历史。
- Canvas内容、overlay、函数命中、标签及选区预览共享准备几何。框外函数按实际准备范围命中。现有吸附是宿主网格/整数及点线锚点；函数投影/约束和旧MathGeometry/MathConstruction重建仍归R2，不引入假设中的函数吸附功能。
- 默认冷预览/流式PDF按实际页范围准备。PDF跨所有页核对engine，中间无函数页不能重置engine；准备失败不打开目标文件。冷输出重新解码并核对源字节不变。
- API24硬件Canvas会把小数学坐标Path先栅格化再放大，实测曲线模糊、零高度常量曲线不可见。最终使用后台预生成的线段批次；connected/NaN保留断点，半透明结果整层应用alpha，避免相邻线段叠加变深。绘制不新增采样、数学解析或IPC。
- 插件Core从原始AST提取最多16个含变量分母因子，端点非有限/为零或跨符号时断开连接，补未采样有理空洞及因式重复分母。仍不是完整符号定义域求解；同区间多个根、未因式化偶重根等留在既定P6/P7语义/采样扩展范围。

计算只在插件Symja Core中；UI、全部存储和发布仍归lava_note，API只提供有界计算传输。engine为`scalar-input-2/graph-input-2`；math能力2/3、math制品0.7.0-poc.1、基础wire3/0及宿主源v9不变。只维护minSdk24运行验收，compileSdk/targetSdk37保留。

## 验证

| 检查 | 最终结果 |
| --- | --- |
| 宿主定向JVM | 198通过，0fail/error/skip |
| 插件JVM | 17通过，0fail/error/skip |
| 宿主Debug/Profile/Release及AndroidTest | 通过，Profile/Release隔离通过 |
| 插件Debug/Profile/Release及lintDebug | 通过 |
| AAR/DEX职责、三个变体peer/权限 | 通过，宿主无Core，插件无UI/存储，API无宿主文档 |
| API24普通联合组 | 50通过，0失败/忽略，设置恢复 |
| API24实际卸载插件 | 4通过，finally重装插件 |
| API JVM | 本轮未重跑，API仅修改协议说明；实际AAR/DEX继续检查 |

定向JVM与设备组不代表宿主全量JVM、全量lint或全量connectedAndroidTest通过。没有API37设备运行，也没有API24物理笔验收；完整IME/toolbox/生命周期及物理笔验收仍属C3。

设备组运行Debug配对；Profile/Release仅检查构建、宿主隔离、职责与peer/权限。插件Release制品为unsigned，发布配对签名仍按P8验收。

新增5项实时设备用例覆盖：负数实数奇次根及真实屏幕像素、框外函数、无效原文/快速替换与缩放、重复embed独立移动、未采样空洞、旋转X_OF_Y。原Pages导航用例补上保存重开后的蓝色常量函数，等待真实缩略图像素，不只检查View软件绘制。冷输出3项继续检查y(x)、x(y)、domain、实际流式页、重新解码PNG/PDF和源字节不变。

## 诊断与修复证据

首轮50项中49通过，新增缩略图曲线检查失败；单项复现两次。确认源中的原文/颜色保留、计算返回有限连接样本、绘制匹配当前几何；仅增加Path边界读取仍失败，改drawLine则通过。进一步真实屏幕检查揭示非平直Path放大后模糊，虽然View软件Bitmap检查通过。最终统一线段批次后，真实屏幕和缩略图的6项定向组通过。没有放宽像素阈值或两秒计算预算。临时DEBUG日志已从源移除。

- [模糊Path截图](diagnostics/real-root-screen-red.png)与[最终真实屏幕](outputs/live/real-root-screen.png)。
- [缩略图原失败截图](diagnostics/navigation-red/screen.png)与[最终页面缩略图](outputs/math-pages-preview.png)。
- [最终y(x)冷PDF重绘](outputs/cold/y-of-x/pdf.png)、[x(y)](outputs/cold/x-of-y/pdf.png)、[domain](outputs/cold/domain/preview.png)。

一次开发调试的APK重装命令卡住，重启仅由本轮启动的API24专用模拟器后恢复；没有修改应用的安装/计算协议。普通最终组使用脚本恢复设备设置，卸载组finally重装插件。诊断重跑不重复计入唯一用例数。

## 重跑与接续

Gradle按插件→宿主串行运行，单worker；宿主沿用冷输出检查点的数学/源/场景/备份/预览/PDF JVM过滤组，执行assembleDebug、assembleDebugAndroidTest、verifyProfileIsolation及verifyReleaseIsolation。执行源、构建制品SHA和各组原始结果见本目录JSON/TXT；APK的VCS元数据可能仍为构建前HEAD，后续计划/证据提交不改变执行源。

```powershell
$r1Classes = (Get-Content ../lava_math_plugin/plan/validation/phase-05c-r1-cold/api24-summary.json -Raw | ConvertFrom-Json).classes + ',com.lavacrafter.notes.math.MathLiveFunctionDeviceTest'
python tools/math-plugin/run_compute_acceptance.py --adb "$env:LOCALAPPDATA/Android/Sdk/platform-tools/adb.exe" --serial emulator-5558 --output build/math-plugin-p5c-r1-live/api24-verified --classes $r1Classes --expected-tests 50
python tools/math-plugin/run_absent_plugin_acceptance.py --adb "$env:LOCALAPPDATA/Android/Sdk/platform-tools/adb.exe" --serial emulator-5558 --output build/math-plugin-p5c-r1-live/api24-absent --classes 'com.lavacrafter.notes.pluginpoc.MathPluginAbsentDeviceTest,com.lavacrafter.notes.math.MathNumericEditorOfflineDeviceTest,com.lavacrafter.notes.math.MathFunctionOfflineDeviceTest,com.lavacrafter.notes.math.MathFunctionExportOfflineDeviceTest' --expected-tests 4
```

接续[R2](../../phase-05c-r2-constructions-and-cutover.md)：数学构造/约束、依赖重算、真实正式源/重开/导出的六类精确结果和显式近似/失败状态，最后删除旧解析与runtime exp4j并完成C2联合验收。R1近似曲线不能代替正式源精确结果，也不能直接开始P6。
