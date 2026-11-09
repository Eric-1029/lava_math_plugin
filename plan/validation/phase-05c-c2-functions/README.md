# C2-2：函数输入与批量采样基础验收

日期：2026-11-09。**本步完成函数创建/设置的Core验证及函数采样契约；C2、P5-C仍进行中，没有进入P6。** 生产绘图、命中、标签、吸附、数学构造/约束、依赖重算、冷预览/PDF尚未统一接入新函数结果，宿主exp4j仍在。

## 实现边界

- math能力**2/3**、math制品**0.7.0-poc.1**追加evaluateGraph作为第8个事务，复用plot lane/onEvaluated/cancel。旧7个事务、MathResult1/ScalarBatch1/CurveBatch2不变；base制品0.5.0-poc.1与wire3/0不变。GraphResult1独立协商，旧方法不会收到新格式；不扩充MathResult1的符号集。
- 插件Core解释x/y方向、支持的等式包装、原始LaTeX、有限和、复合指数及实数奇次根。函数请求最多2048字符、2..16384点、0..2000ms；显式独立轴/值范围与可选定义域。保留未化简的原式，在空洞/NaN/中点或跳变处断开轮廓。采样是**近似几何**，不替代标量精确结果。
- main客户端复用身份核验、后台绑定/协商/解码、独立计算lane、取消及输出清理。适配前核对原文及默认变量hash、revision、announced engine、所有范围/domain端点和数量；结果转为宿主瞬态模型，API类型不进入源。
- 创建与函数设置异步验证，只在当前原文匹配后显式提交；未支持/超时/缺失能力不生成新函数。原文草稿即时保留。原文、变量和方向通过既有源**v9**保存；没有另开存储格式或插件保存协议。
- 已有函数的颜色/显示修改沿用源，无插件也可确认和保存，保留定义域Double位、对象身份及布局；界面标为“沿用已保存函数”，不冒充本次Core验证。
- 截图发现既有LaTeX预览把`y^2-1`错误排成`y^(2-1)`。修正未分组脚标的显示边界，并覆盖有符号数、科学计数、括号、显式分组与函数/命令脚标；只做宿主排版，没有添加求值器。修正后[截图](screenshots/creation.png)已复核。

函数编辑用的81点验证结果不会被当作任意视口的完成几何。旧工厂/依赖路径、MathSampling和几何函数消费者暂未删除；不能把输入接入或本次旧绘图/PDF回归通过解释为生产绘图已改用Core。

## 验证

| 检查 | 结果 |
| --- | --- |
| 宿主定向JVM | 186通过：数学/输入/源迁移/保存/场景/备份/预览/PDF；含4项函数结果/样式与2项脚标回归 |
| 插件JVM | 15通过，含4项函数解释/定义域/断点/完整采样预算/取消回归 |
| API JVM | base2、math9通过，含3项GraphResult边界/EOF/域/断点/16384点回归；本轮已重跑 |
| 两应用Debug/Profile/Release与宿主AndroidTest | 构建通过；插件Release仍为未签名构建 |
| 插件lint、宿主Profile/Release隔离 | 通过；未运行宿主全量lint |
| AAR/DEX职责、事务顺序、三个变体peer/权限 | 通过，基础API未引入数学依赖，宿主源未依赖传输codec |
| API24普通定向用例 | 42通过，0失败/忽略，设置已恢复 |
| API24实际卸载插件 | 3通过，finally重装插件 |

共**212项JVM、45项唯一API24设备用例**，无fail/error/skip。使用LavaMathApi24 / emulator-5558；没有使用连接的API37设备。修正脚标前的42项初测不重复计数，归档的是最终产物的42项及卸载3项结果。

新增函数组件用例通过真实Binder：

1. 创建`x=\frac{y^2-1}{y-1}`，等待当前结果后显式添加；源v9重开保留原文及X_OF_Y方向。
2. 设置拒绝`x+y+z`；快速改`x=y^3`再`x=y^4`，只显式提交最后一次输入。
3. main客户端在API24返回16384点、定义域外NaN、原式空洞和断开连接；预算0返回Timeout，取消后可继续返回标量精确`1/2`，无pending输出。
4. 实际卸载插件后，已有函数仍能改颜色、保存/重开原文和定义域精度。

组件使用语义文本输入；截图是竖屏默认字号/IME状态的可滚动表单，未替代C3真实键盘/toolbox、横屏/深色/字体1.8、物理笔或跨进程草稿恢复验收。既有六精确例子仍经过PoC源/呈现/导出回归；它们进入真实数学源和完整生产工作区的验收仍是C2-3。

## 复现与证据

三个仓库按api → plugin → host顺序构建。API执行`:api:testDebugUnitTest :math:testDebugUnitTest :math:assembleDebug --rerun-tasks`；插件执行`:app:testDebugUnitTest :app:assembleDebug :app:assembleProfile :app:assembleRelease :app:lintDebug`。宿主沿用数值输入阶段的定向过滤器及assembleDebug、assembleDebugAndroidTest、verifyProfileIsolation、verifyReleaseIsolation。最终脚标用例加入后又执行同组JVM，保留原有delimiter用例。

从宿主目录运行：

```powershell
$functionClasses = (Get-Content ../lava_math_plugin/plan/validation/phase-05c-c2-functions/api24-summary.json -Raw | ConvertFrom-Json).classes
python tools/math-plugin/run_compute_acceptance.py --adb "$env:LOCALAPPDATA/Android/Sdk/platform-tools/adb.exe" --serial emulator-5558 --output build/math-plugin-p5c2-graph/api24-final --classes $functionClasses --expected-tests 42
python tools/math-plugin/run_absent_plugin_acceptance.py --adb "$env:LOCALAPPDATA/Android/Sdk/platform-tools/adb.exe" --serial emulator-5558 --output build/math-plugin-p5c2-graph/api24-absent --classes 'com.lavacrafter.notes.pluginpoc.MathPluginAbsentDeviceTest,com.lavacrafter.notes.math.MathNumericEditorOfflineDeviceTest,com.lavacrafter.notes.math.MathFunctionOfflineDeviceTest' --expected-tests 3
python tools/math-plugin/verify_contract_boundaries.py --output build/math-plugin-p5c2-graph/contract-boundaries.json
python tools/math-plugin/verify_peer_variants.py --aapt "$env:LOCALAPPDATA/Android/Sdk/build-tools/37.0.0/aapt.exe" --output build/math-plugin-p5c2-graph/peer-variants.json
```

卸载fixture只允许一次性API24模拟器。完整名单/输出、JVM suite清单、制品SHA、来源提交见同目录JSON和tests.txt。构建先于本地提交，APK内VCS元数据可能仍指向提交前HEAD；build-refs.json记录与已验证工作树一致的源提交。未推送。

## 接续

先将函数采样、标签/命中/吸附和冷预览/PDF接入统一后台完成几何，再迁数学构造/约束与依赖重算；按稳定对象、原文/hash、方向/domain、viewport、engine及generation检查后发布。六个精确例子进入真实源/重开/导出，全部消费者切换后删除旧解析及exp4j，再做C2联合验收和C3。保存原始源/已有对象/样式不依赖插件许可。
