# C2-2：数值输入消费者验收

日期：2026-11-09。**本轮完成数值表单接入；C2-2、C2、P5-C整体仍进行中。** 函数验证、数学几何/约束、统一采样/命中/标签/导出及宿主exp4j删除尚未完成。没有进入P6。

## 实现

- 创建表单的坐标、半径、角度、尺寸和整数参数使用main异步批量客户端；宿主只检查范围、整数和显示投影，不解释新数学表达式。只计算当前操作需要的字段；按16字段/8192字符切批，超长字段不丢掉有效邻居。未就绪请求不能生成默认几何或被旧按钮回调提交。
- 原文变化立即进入现有宿主编辑状态；新数学输入等待匹配当前原文的结果。预览构造放在后台，结果变化不自动提交对象。已由画布或源提供的数值仅在文本与其已有格式一致时复用为近似预览，不伪造Core结果；连续拾取/移动无需逐事件RPC。
- 点坐标和圆半径设置使用同一计算链路，显示本地化的精确/近似/未定义/未支持/超时状态。颜色或显示修改保留原Double位、包围框及约束参数；插件缺失时仍能确认这些修改并保存原有原文。
- 宿主MathScalarInput保存原文、显示Double和可选宿主MathCalculation JSON；定义参数及直接坐标分开归属。原文不被Double文本替换，变化的投影清除旧缓存。缓存hash/revision检查、对象UUID、共享源及placement关系保留；缓存更新不构成用户编辑。
- 源格式升级为**v9**；读取7/8只在内存转换，首次正式保存分别保留原字节`.v7-original`/`.v8-original`，包括未知字段。原件冲突不覆盖，备份跳过快照和原件的半写入文件。placement仍为格式7，PoC LMATH仍为payload3。
- 兼容性回归复现旧标量检查错误拒绝`2^(1+1)`。插件改为先递归检查指数子式，再由Core求值并核对预算；有界`2^sqrt(2)`输出精确Power/Sqrt树，过大的指数塔仍Unsupported。范围估计只用于预算检查，不代替精确树。engine为`scalar-input-2`，旧缓存可据此识别。

**数学协议仍2/2，MathResult1/CurveBatch2、math制品0.6.0-poc.1、基础api制品0.5.0-poc.1/wire3/0不变。** 没有增加API方法、节点或保存协议；新持久化类型全部在宿主，插件仍只计算。minSdk24及compile/target37配置均未改变。

## 结果

| 验证 | 结果 |
| --- | --- |
| 宿主定向JVM | 180通过；含8个输入/样式回归、2个新增源迁移/缓存用例及既有数学/保存/场景/备份回归 |
| 插件JVM | 11通过；新增复合/无理指数及指数塔预算回归 |
| API JVM | 本轮未重跑；API代码/制品契约未变，原C2-1记录保留 |
| 两应用Debug/Profile/Release、宿主AndroidTest构建 | 通过；插件Release仍为未签名构建 |
| 插件lint、宿主Profile/Release隔离 | 通过；未运行宿主全量lint |
| AAR/DEX职责与三个变体peer/权限 | 通过；宿主持久化模型不依赖传输类型 |
| API24普通定向设备用例 | 39通过 |
| 实际卸载插件 | 2通过；finally重装插件 |

合计**191项JVM、41项唯一API24设备用例**，没有fail/error/skip。普通39项使用最终scalar-input-2插件；此前UI3项和旧engine联调复测不重复计数。设备为LavaMathApi24 / emulator-5558，设备设置已恢复。其他连接设备未用于验收。

新增组件用例实际操作宿主创建/设置表单，经过真实Binder：

1. 创建表单先验证`2^(1+1) → 4`，再输入`1/3+1/6`与`16777217.125`，显式添加；v9重开仍保留原文、精确1/2、53位显示投影及当前sourceRevision。
2. 点设置显示`1/0`为未定义并禁止确认；连续替换为1/3、1/2后只预览/提交最新1/2，异步结果不能自行提交。
3. 圆半径sqrt(8)返回精确2*sqrt(2)，只在确认后发布。
4. 插件实际卸载时，修改现有点的颜色并保存v9源，原1/3与原Double位不变。

[创建表单截图](screenshots/creation-exact.png)、[圆半径截图](screenshots/radius-exact.png)为竖屏、默认字号和IME状态下的可滚动组件取景，已检查精确/近似标记与文本。不是横屏/深色/字体1.8/物理笔验收。数值组件的输入用语义文本操作，不能替代C3要求的真实键盘/toolbox构造验收。

源迁移检查覆盖v7原件、v8原件未知字段和源ID保留、读时不写、v9保存、精确缓存revision/重开、改变投影后失效、缓存不产生编辑、库备份包含原件且不带半写入文件。没有宣称v9的物理断电恢复已经验收。

## 重复执行

构建依赖顺序为api → plugin → host；本轮API无代码修改，无需另起并行构建。插件执行：

```powershell
.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug :app:assembleProfile :app:assembleRelease :app:lintDebug
```

宿主使用与C2-1相同的定向JVM过滤器（`math.*`自动包含新增用例），并执行assembleDebug、assembleDebugAndroidTest、verifyProfileIsolation、verifyReleaseIsolation。设备命令从宿主目录运行，39项名单保存在本目录的api24-summary.json：

```powershell
$numericClasses = (Get-Content ../lava_math_plugin/plan/validation/phase-05c-c2-numeric/api24-summary.json -Raw | ConvertFrom-Json).classes
python tools/math-plugin/run_compute_acceptance.py --adb "$env:LOCALAPPDATA/Android/Sdk/platform-tools/adb.exe" --serial emulator-5558 --output build/math-plugin-p5c2-fields/api24-final --classes $numericClasses --expected-tests 39
python tools/math-plugin/run_absent_plugin_acceptance.py --adb "$env:LOCALAPPDATA/Android/Sdk/platform-tools/adb.exe" --serial emulator-5558 --output build/math-plugin-p5c2-fields/api24-absent --classes 'com.lavacrafter.notes.pluginpoc.MathPluginAbsentDeviceTest,com.lavacrafter.notes.math.MathNumericEditorOfflineDeviceTest' --expected-tests 2
python tools/math-plugin/verify_contract_boundaries.py --output build/math-plugin-p5c2-fields/boundaries.json
python tools/math-plugin/verify_peer_variants.py --aapt "$env:LOCALAPPDATA/Android/Sdk/build-tools/37.0.0/aapt.exe" --output build/math-plugin-p5c2-fields/peer-variants.json
```

卸载fixture只允许一次性API24模拟器。SHA与构建来源见build-refs.json、artifacts.json；构建在提交前执行，代码提交记录被验证的工作树，APK内VCS元数据可能仍为提交前HEAD。

## 未完成出口

继续C2-2函数x/y输入、完整输入兼容、数学几何/约束及依赖重算，先补实际需要的独立math契约；随后C2-3统一后台几何、绘制/命中/吸附/标签、预览/冷PDF和exp4j删除。现有未确认草稿沿用宿主编辑状态，本步没有新增跨进程草稿恢复；需要新计算的对象须等待计算结果，正式源、已有原文和样式保存不依赖插件许可。完整重连/engine变化/进程终止、真实工作区六个精确例子以及C3整体验收仍待完成。
