# P5-C / C2-1 原始常量批量输入与正式连接基础验收

日期：2026-11-08。**C2-1完成；C2整体、P5-C整体未完成。** 本记录验收原文批量计算与main客户端，不声称旧生产编辑、几何、绘制/命中或导出已经改用Core。

## 实现和边界

- 数学能力2/2、math制品0.6.0-poc.1；基础api制品0.5.0-poc.1/wire3/0不变。IMathPlugin仅在原6个方法之后追加evaluateInputs；沿用exact lane/onExactEvaluated/cancelExact。MathResult1和CurveBatch2的节点/格式不变，旧minor调用继续使用已有方法。
- 最多16个原始标量输入，每字段2048/总8192字符；逐字段返回有界ScalarBatch1。按原始字符串hash、位置、revision、engine关联，错误字段不丢掉有效邻居。预算0..2000ms由整个批次共享；Core初始化位于后台worker、纳入宿主15s传输期限。0预算逐字段Timeout。
- 插件通过Core解释常量、支持的LaTeX/函数/有限和；整数、分数和Pi/E不经Double中转。有限和上下界也由Core计算。小数、科学计数及在上下界/根指数中消费的小数明确保留近似来源。格式1不能表示的已支持有限常量返回明确的Core近似值。
- 纠正分数乘方、有限和外乘的分组优先级；显式实数奇次根。输入嵌套/token/展开、Core AST/整数位数/幂次及结果大小均有界。这是首批常量支持范围，完整旧输入/函数/构造语义仍在C2-2。
- 宿主main客户端应用级串行调度；调用可取消，绑定/协商/文件IO/解码在后台，每次请求拥有并释放独立会话、绑定和宿主临时输出。接纳前核对关联信息，再转换为宿主自有MathCalculation。客户端不写源、dirty或历史，不依赖PoC Activity/SQLite。
- Debug/Profile/Release使用对应后缀的peer包名、可见性和宿主签名权限；配置位于应用，不进入通用API。三个变体均包含主客户端/API，不包含Core；Core只在插件。Release插件目前为未签名构建，发布与配对签名仍在P8；本轮未运行Profile/Release设备入口。
- 新增可重复执行的宿主脚本`tools/math-plugin/run_compute_acceptance.py`，复用既有设备设置快照/恢复。未改变minSdk24；compileSdk/targetSdk37仍为构建配置。

## 验证结果

| 检查 | 结果 |
| --- | --- |
| 基础API JVM | 2通过 |
| math API JVM | 6通过，含4个批量输入/codec/身份一致性用例 |
| 插件 JVM | 10通过，含8个原文、有限和、精度、语法与预算用例 |
| 宿主定向 JVM | 170通过/32 suites，含2个批量结果归属用例与C1数据/既有数学回归 |
| API lint / 插件lint | 通过；插件0 errors、8 warnings；未运行宿主全量lint |
| 两个应用Debug/Profile/Release、宿主AndroidTest构建 | 通过；宿主Profile/Release隔离检查通过 |
| AAR/DEX职责边界、三个变体peer/权限/常量 | 通过 |
| API24普通双APK | 19通过：main客户端5、既有精确5、采样4、PoC交互/保存5 |
| 实际卸载插件 | 1通过：main客户端明确失败，既有宿主离线保存/重开/布局仍可用；finally重装插件 |
| 新验收脚本自身运行 | 复测main客户端5项、单用例输出解析1项通过，设置恢复；重复用例不加入唯一计数 |

**合计188项JVM、20项唯一API24设备用例**，没有fail/error/skip。普通/脚本复测的设备设置已恢复。保留原P5-B显示/保存/PDF回归，本轮六个LaTeX常量另经正式main客户端返回精确结构；[原始结果](raw-scalar-results.json)明确记录productionConsumersSwitched=false。

API24首轮18项中1项有限和失败，诊断结果保留于[diagnostics](diagnostics)。上下界转换使用的BigInteger.intValueExact仅API31+提供（[Android文档](https://developer.android.com/reference/java/math/BigInteger#intValueExact())）；改为十进制字符串的范围检查转换后，有限和、根指数及新深度边界在API24通过。没有提升最低版本，也没有平台stub。失败及复测不重复累计通过数。

未运行全量JVM/全量connectedAndroidTest、API37专项矩阵、物理API24笔体验或真实生产入口验收；没有修改既有无关失败。Profile/Release只验证构建、隔离与peer配置，不宣称已完成发布或运行验收。

## 可重复的命令

先在API仓库、插件仓库、宿主仓库依次执行；composite构建串行。

```powershell
# lava_plugin_api
.\gradlew.bat :api:testDebugUnitTest :math:testDebugUnitTest :api:assembleRelease :math:assembleRelease :api:lintDebug :math:lintDebug

# lava_math_plugin
.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug :app:assembleProfile :app:assembleRelease :app:lintDebug

# lava_note
.\gradlew.bat :app:testDebugUnitTest --tests 'com.lavacrafter.notes.pluginpoc.*' --tests 'com.lavacrafter.notes.data.plugins.*' --tests 'com.lavacrafter.notes.math.*' --tests 'com.lavacrafter.notes.data.Math*' --tests 'com.lavacrafter.notes.data.AppPreferencesMathTest' --tests 'com.lavacrafter.notes.workspace.MathNavigationPersistenceTest' --tests 'com.lavacrafter.notes.canvas.CanvasDocumentMathSaveTest' --tests 'com.lavacrafter.notes.canvas.selection.CanvasMathSelectionTransformTest' --tests 'com.lavacrafter.notes.canvas.scene.*' --tests 'com.lavacrafter.notes.NotePdfPagePainterTest' --tests 'com.lavacrafter.notes.ComputedMathPreviewTest' --tests 'com.lavacrafter.notes.data.NotePreviewGeneratorTest' --tests 'com.lavacrafter.notes.data.backup.NoteLibraryBackupServiceTest' :app:assembleDebug :app:assembleDebugAndroidTest :app:verifyProfileIsolation :app:verifyReleaseIsolation
python tools/math-plugin/verify_contract_boundaries.py --output build/math-plugin-p5c2/boundaries.json
python tools/math-plugin/verify_peer_variants.py --aapt "$env:LOCALAPPDATA/Android/Sdk/build-tools/37.0.0/aapt.exe" --output build/math-plugin-p5c2/peer-variants.json
python tools/math-plugin/run_compute_acceptance.py --adb "$env:LOCALAPPDATA/Android/Sdk/platform-tools/adb.exe" --serial emulator-5558 --output build/math-plugin-p5c2/regular
python tools/math-plugin/run_absent_plugin_acceptance.py --adb "$env:LOCALAPPDATA/Android/Sdk/platform-tools/adb.exe" --serial emulator-5558 --output build/math-plugin-p5c2/absent
```

普通19项的最终记录来自同等参数的临时runner，已将其安装/类过滤/设置恢复逻辑收进上述版本控制脚本，并实际执行5项客户端用例验证脚本。卸载fixture仅允许一次性API24模拟器。设备：LavaMathApi24 / emulator-5558；其他连接设备未用于本轮验收。

源代码提交、版本与构建来源说明见[build-refs.json](build-refs.json)；真实APK/AAR的摘要见[artifacts.json](artifacts.json)。构建在源代码提交前执行，代码提交记录经过验证的工作树内容；APK内VCS元数据可能仍为提交前HEAD，不将其误写为提交后重建。

## 下一个交付

继续[C2-2/C2-3](../../phase-05c-production-migration.md)：先补实际函数/几何契约及完整输入兼容，再接原始字段的异步验证/预览/显式提交、稳定对象归属与依赖重算；统一绘图/命中/标签/吸附/预览/冷PDF的后台完成结果，六个精确例子进入真实源和重开/导出，最后删除宿主exp4j。C3整体验收保持待执行，P6入口未开放。
