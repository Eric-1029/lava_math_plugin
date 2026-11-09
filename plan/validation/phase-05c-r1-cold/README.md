# C2-R1：后台函数快照与冷输出检查点

这是此前检查点的历史记录。实时消费者与整项R1已在后续[联合验收](../phase-05c-r1-live/README.md)完成；以下进行中/接续描述反映当时状态。

日期：2026-11-09。**本轮完成两项拆分，并推进R1的后台准备和冷预览/PDF。R1仍进行中，R2未开始，C2未完成。** 实时工作区/embed/缩略图的绘图、命中、标签与吸附尚未切换，宿主仍有exp4j。

## 实现

- MathFunctionPreparer复用现有math2/3 evaluateGraph，在后台准备当前渲染快照；无需API/插件代码或版本变化。math制品仍0.7.0-poc.1、基础wire3/0、宿主源v9、minSdk24均不变。
- MathPreparedFunctions是宿主自有瞬态模型，不是源格式，也不保存GraphResult字节。键关联source/object身份、原文、变量/方向、domain、内容视口与采样密度；源或视口不匹配不能读取旧几何。请求使用本次渲染的相关revision，不能发布源revision或编辑历史。
- 同一页快照内按数学请求复用计算，独立对象仍保留自己的身份；跨请求engine不同、数量/方向错误、非Ready或取消时不发布这份快照。新客户端按首次实际计算延迟取得，避免NoteContentRepository/预览生成器在AppContainer构造期间递归取得容器。
- 冷预览和PDF冻结数学widget列表及bounds/contentViewport，计算与绘制使用同一份数据；数学结果不反向改源。PDF准备实际流式加载的页面，聚合列表中的其他函数不会误入当前页计算。
- 默认冷预览/PDF在Canvas绘制前准备Core几何。已传入的完成快照没有旧求值器回退：缺少对应几何即失败，不把缺曲线的文件当成功。预览保留旧原子文件；PDF只在所有页绘制成功后打开目标。取消仍传播。
- MathComputedGeometry支持X_OF_Y映射后的NaN断点；颜色、线宽、坐标变换与绘制仍属宿主。既有显式PoC计算内容继续使用原来的完成结果。

实时入口仍使用旧路径。本轮没有建立全局读穿缓存、没有在draw/hit里新增Binder调用，也没有通过预热编辑器来保证冷输出。当前快照准备针对内容视口；可见视口扩展、实时请求合并/替换、实时命中/标签/吸附及整份多页输出的engine一致性仍在R1后续，不能标记R1完成。

## 验证结果

| 检查 | 结果 |
| --- | --- |
| 宿主定向JVM | 192通过，0fail/error/skip；含5项新准备快照回归、1项准备失败保留旧预览回归 |
| 宿主Debug/Profile/Release及AndroidTest | 最终串行构建通过；Profile/Release隔离通过 |
| AAR/DEX职责及三个变体peer/权限 | 通过；宿主源不依赖传输codec，宿主无Core |
| API24普通联合用例 | 最终45通过，0失败/忽略，设置恢复 |
| API24实际卸载插件 | 4通过，finally重装插件 |
| API/插件JVM、插件lint | 本轮未重跑，执行代码未改；沿用[函数输入阶段](../phase-05c-c2-functions/README.md)记录 |

合计**本轮192项宿主JVM、49项唯一API24设备用例**。定向检查不代表宿主全量JVM、全量lint或全量connectedAndroidTest通过。没有使用API37设备，没有进行API24物理笔验收。

新增3项普通设备用例从宿主源v9保存/重开开始，不打开编辑器、不提供宿主几何缓存：

1. `y=\sqrt[3]{x}`冷预览及PDF保留负数实根；检查数学参考点`(-3.375,-1.5)`与正数对应点，并拒绝转置位置。
2. `x=\sqrt[3]{y}`保留X_OF_Y方向，检查`(-1.5,-3.375)`与正数对应点；旧宿主负数分数幂路径不能满足这些负半轴参考点。
3. 显式domain起点0在冷预览/PDF中保留：负半轴不出现，正半轴仍可见。

每项都重新解码PNG、用Android PdfRenderer重绘PDF并检查像素，确认源文件字节没有变化；流式页正确性用故意无效的聚合函数列表与有效实际页区分。输出见[y(x)](outputs/y-of-x/pdf.png)、[x(y)](outputs/x-of-y/pdf.png)、[domain](outputs/domain/preview.png)，PNG/PDF及检查JSON均已归档，图像已复核。

新增卸载用例检查：插件不存在时冷预览返回Failed、PDF抛出计算不可用错误，已有目标字节和函数原文不被替换。旧有标量、函数编辑、源恢复、PoC精确结果及样式离线保存用例也包含在49项内。没有把这些用例当作真实键盘/toolbox或整套实时迁移验收。

## 诊断与最终命令

首个合并构建的JVM worker停滞，保留本地线程记录后只终止该测试worker。后续一次构建的192项JVM通过，但Android lint的AsyncExecutionService内部异常使Profile/Release构建失败。最终使用原检查、单worker串行重跑成功；没有关闭lint或放宽测试。

构建尚在执行时的首次45项设备运行有1项失败：16384点用例得到typed Timeout。2秒预算未改；构建结束后的单项复测及完整45项复测均通过。原失败与单项复测在diagnostics中保留，不重复计入49项，也不据此声称已证明并行负载下的性能保证。

从宿主目录，使用同组数学/源/场景/备份/预览/PDF JVM过滤器，执行assembleDebug、assembleDebugAndroidTest、verifyProfileIsolation、verifyReleaseIsolation，并附加`--no-parallel --max-workers=1`。API/插件没有源代码修改，没有同时启动其他仓库Gradle构建。设备命令：

```powershell
$r1Classes = (Get-Content ../lava_math_plugin/plan/validation/phase-05c-r1-cold/api24-summary.json -Raw | ConvertFrom-Json).classes
python tools/math-plugin/run_compute_acceptance.py --adb "$env:LOCALAPPDATA/Android/Sdk/platform-tools/adb.exe" --serial emulator-5558 --output build/math-plugin-p5c-r1/api24-final --classes $r1Classes --expected-tests 45
python tools/math-plugin/run_absent_plugin_acceptance.py --adb "$env:LOCALAPPDATA/Android/Sdk/platform-tools/adb.exe" --serial emulator-5558 --output build/math-plugin-p5c-r1/api24-absent --classes 'com.lavacrafter.notes.pluginpoc.MathPluginAbsentDeviceTest,com.lavacrafter.notes.math.MathNumericEditorOfflineDeviceTest,com.lavacrafter.notes.math.MathFunctionOfflineDeviceTest,com.lavacrafter.notes.math.MathFunctionExportOfflineDeviceTest' --expected-tests 4
```

APK SHA、源提交、JVM清单、设备原始结果、边界及权限报告见本目录。源码已由现有Stage提交保存，没有重写该历史；APK的VCS元数据可能仍为检查点前HEAD。后续归档提交只改文档/证据。未推送。

## 接续

继续[C2-R1](../../phase-05c-r1-function-geometry.md)：按实际可见视口/缩放准备，接工作区、embed和页面缩略图；让绘图/命中/标签/吸附消费同一结果，补实时旧结果/取消、多个embed、旋转与冷输出联合验证。R1完成后再开始[C2-R2](../../phase-05c-r2-constructions-and-cutover.md)的数学构造/约束、依赖重算、真实源精确结果和exp4j删除。
