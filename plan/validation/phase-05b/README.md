# P5-B：精确结果最小端到端验收

日期：2026-11-08。状态：已完成。[执行计划](../../phase-05-feature-migration.md)、[源代码引用/契约版本](build-refs.json)。本次仅维护API24；没有运行API37专项矩阵。代码已本地提交，未push；用户原有Stage commit保留。

这是Debug合成入口的精确计算门槛：复用宿主实际MathOverlayView、CanvasDocumentContentView、统一MathWidgetRenderer与预览/PDF出口；现有生产入口、完整v7/多页模型与宿主exp4j替换仍是P5-C。

## 已实现的边界

| 仓库 | 交付 |
| --- | --- |
| API | 制品0.5.0-poc.1；base wire3/0保持，math2/1追加evaluateExact/cancelExact/onExactEvaluated，原AIDL事务顺序保持。MathResult1传输有界整数/有理数/符号运算树、状态/域/条件及独立近似值，不传Core对象或文档格式 |
| plugin | 同一Core3.2.0初始化/语义支持数值采样与闭合式精确求值；按需加载上游Abs/Power/Log/Sin/Cos/Tan规则表。大整数/有理数直接取Core整数，不经Double；无源/ID/保存业务或私有结果文件 |
| note | 自有MathCalculation/MathValueNode与LMATH payload3缓存，读取旧payload1/2。统一renderer排版分数/根式/常量/大整数，近似值另列；可选择复制完整文本。全部存储/草稿/正式提交和导出在宿主 |

两类请求各自generation、替换等待项、输出文件和取消。共享worker按一次请求轮转，视口变化不取消标量精确请求。每会话每lane最多一项执行/一项可替换等待，最多4会话。宿主普通文件FD有界输出，关闭后回调；管道拒绝，迟到输出按session/generation/hash/engine/request revision拒收，文件在宿主回收。基础API与其他可选插件能力无数学/存储耦合；宿主持久化不依赖传输codec。

输入策略：整数/分数和闭合受支持常量使用精确路径；小数明确近似，旧Double不猜测为分数。含x式保留原解析树，返回Unevaluated，不做条件化简。当前实数域、无附加假设；`(x^2-1)/(x-1)`原输入保持，数值测试确认x=1仍为NaN/断段。更广假设/条件/CAS在P6。

精确值最多64KiB、深度32/256节点，整数最多4096位十进制。Core限制输入叶512、AST4096、整数bit16384、递归128、迭代10000；精确预算0..2000ms（0直接返回Timeout），并限制幂指数与根式整数参数开销。非零预算依赖Core协作式时限；不把它描述为任意CAS都可硬抢占。合法但超出当前子集的数学可返回Unsupported。

计算完成只更新派生结果，不改原始输入、对象ID、用户编辑序号或dirty。用户草稿不混入异步缓存，保存通过编辑序号判断是否有更新输入；本地receipt恢复正式源中的缓存。正式保存关联新revision，输入hash不同的旧缓存不进入源；离线/重开缓存明确标为旧结果，失败/未连接仍可保存输入和布局。传输、payload3、Envelope1、SQLite2各自演进。

## 精确例子

| 输入 | 结构断言 | 实际出口 |
| --- | --- | --- |
| 1/3+1/6 | Rational("1","2") | Binder、正式源解码、重开、workspace、两个embed、PNG、PDF |
| sqrt(8) | Times(Integer("2"),Sqrt(Integer("2"))) | 同上 |
| sin(Pi/6) | Rational("1","2") | 同上 |
| Pi | Symbol("Pi")，近似值另列 | 同上 |
| sqrt(2) | Sqrt(Integer("2"))，近似值另列 | 同上 |
| 9007199254740993+1 | Integer("9007199254740994") | 同上，额外断言绘制字距，目视核对完整整数 |

[结构结果](api24/exact-cases.json)、`api24/case-0..5/`包含workspace/embed截图、PNG预览、实际PDF及PdfRenderer解码图。六份PDF1.4均为0图像XObject，包含8..14个文字对象和44..48次路径描边；不是仅检查文件存在。分数、根式、π、大整数及旋转embed已目视复核。PDF包含宿主字体子集，当前每份约650KiB，不声称已优化导出大小。

## 实际验证

| 验证 | 结果 |
| --- | --- |
| 宿主定向JVM | 153项/29suite，0失败/错误/跳过；含缓存/原始输入、旧codec、草稿与正式源、SQLite/lease及既有Math/渲染回归 |
| 基础API / 数学API / 插件Core JVM | 各2项，共6项，均通过；含精确类型/传输边界、六个例子、近似/未定义/未支持/未求值/预算状态、超预算复杂幂拒绝 |
| API24常规设备 | 30项：新增精确5、原生输入保存5、Core/FD/取消4、共享渲染2、quota/lease2、既有数学/v7回归12，全部通过 |
| 插件实际缺失 | 真实卸载插件后的1项保存/重开通过，finally重新安装成功 |
| 事务恢复 | 提交前和提交后/ACK前主动终止宿主，2个独立新进程恢复断言通过；另有2次预期进程终止，不计通过测试 |
| 冷启动复测 | 独立停止插件后，仅执行精确请求/取消/坏FD测试1项通过；不重复计唯一用例数 |
| 构建/边界 | API/math AAR及lint、插件Debug/lint、宿主Debug/AndroidTest/Profile/Release及隔离通过；制品边界脚本验证类型/所有权和既有AIDL顺序 |

合计159项定向JVM、33项唯一设备/恢复用例，另有1项定向复测。只在AOSP x86_64 API24模拟器运行；不代表全仓或完整产品迁移通过，也不替代API24物理笔体验。原有软件stylus/IME/resize/旋转/重连与晚到保存等回归通过。测试设置已恢复。插件精确/采样压力后外部ADB检查files/cache业务文件为0；files目录未创建，cache为空。

新增设备断言涵盖所有六种状态（Timeout使用0预算）、精确/近似分离、独立lane取消、FD回收、快速输入替换、离线旧缓存、正式保存重开与失败输入仍可保存。数值计算还确认原商式x=1的空洞，不用化简结果替换原始绘图输入。

## 验收中修正的事项

首轮结构/像素量断言通过后，目视发现文字被数学坐标翻转，亚像素字号使字距挤压。已改为宿主控件坐标与像素字号排版，跟随embed旋转；增加大整数水平字距断言。修正后重新构建三个宿主变体，并完成最终30项全组验收。

初次回归过滤器漏选2个quota/lease方法，实际23项通过但计数检查拒绝归档为25；最终使用正确方法名并纳入30项全组。单项冷启动测试首次被临时runner的tests单复数匹配误报，修正计数解析后重跑通过；未降低产品断言。

## 重跑与下一步

按API → plugin → host串行构建，避免共享composite产物竞争。宿主设备测试精确类为`com.lavacrafter.notes.pluginpoc.MathPluginExactDeviceTest`（5项）；原有quota/lease必须精确选`PluginDocumentRecoveryDeviceTest#realQuotaAndCorruptInputPreserveSource`与`#competingWriterAndRevokedLeaseCannotPublish`，不能整类执行预期进程终止用例。

已安装匹配APK后，可从宿主仓库独立运行（`adb`需要在PATH，且只指定API24模拟器）：

```powershell
adb -s emulator-5558 shell am instrument -w -e class com.lavacrafter.notes.pluginpoc.MathPluginExactDeviceTest com.lavacrafter.notes.debug.test/androidx.test.runner.AndroidJUnitRunner
python tools/math-plugin/run_absent_plugin_acceptance.py --serial emulator-5558 --output build/math-plugin-p5b/absent-plugin
python tools/math-plugin/run_document_recovery.py --serial emulator-5558 --output build/math-plugin-p5b/recovery
python tools/math-plugin/verify_contract_boundaries.py --output build/math-plugin-p5b/contract-boundaries.json
```

本次常规和冷启动测试通过既有device-test helper保存/准备/恢复UI设置；直接adb重跑时也应保持设备清醒并恢复测试前设置。卸载夹具仅允许一次性API24模拟器，finally恢复插件；私有目录检查用外部ADB，不从API24 UiAutomation执行run-as。

下一步[P5-C](../../phase-05-feature-migration.md)：先审查真实消费者/模型，再按实际缺口扩展数学契约、Core适配和宿主生产入口；完成v7/分支placement、复制/回收站/备份与Undo/Redo的精确数据接入，移除宿主runtime exp4j。不得把单表达式合成模型当成完整工作区，或把文档/存储业务交回插件/API。更广符号化简、条件和定义域扩展留在P6。
