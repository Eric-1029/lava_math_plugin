# P5-A：计算专用契约与宿主独立存储

日期：2026-11-08。状态：已完成。只维护API24运行验收。此处的P5-A源码已由用户的Stage commit保存，未改写这些提交；[引用](build-refs.json)记录参与验证的源代码检查点，验收文档为其后独立提交。

P5-B精确结果与P5-C真实工作区/v7转换尚未开始。当前Core只输出数值采样，不能将本阶段通过声称为精确计算或生产exp4j替换已完成。

## 职责纠偏结果

| 位置 | 当前行为 |
| --- | --- |
| 基础API | wire3/0保持，仅协商/身份/能力；删除文档写桥与持久化信封 |
| 数学API | capability2/0、制品0.4.0-poc.1；open/evaluate/cancel/close与计算事件，没有requestSave、onSaveResult、编辑投影或文档ID |
| 插件 | Core计算表达式与视口批次，接收宿主输出FD；不建文档/对象ID、不解释持久化源、不保存、不创建私有业务文件 |
| 宿主 | MathDocument/DocumentEnvelope及codec、ID、草稿、布局和SQLite本地提交；保存不依赖计算就绪或插件回执 |

计算输入当前限定x/基础实数函数，表达式≤128字符、2..2048采样点，输出≤64KiB。revision/generation只是宿主关联标识，插件原样回显而非发布源修订。数学能力变化不提高基础wire；旧保存型major1明确拒绝，两实验APK同步更新，不保留旧保存兼容层。

输出FD是宿主创建的可写普通文件。插件拒绝管道等非普通文件，避免输出阻塞占住计算worker；插件只写受控批次并关闭FD。每个会话最多一项执行/一项可替换等待请求，host保持单个当前输出和15秒deadline，过期/取消/关闭时回收。存储写者lease与计算会话分离，重连/插件死亡不终止本地保存。

## 宿主持久化与历史数据

- DocumentEnvelope从API迁至宿主data/plugins；PluginDocumentStore改为直接`commit(bytes)`，源/修订/幂等回执仍为单个SQLite事务（PERSIST/FULL）。跨插件写入FD、begin/finish和pending发布路径已移除。
- 宿主最小MathDocument保存表达式、稳定对象ID、approximate自由点、窄宽/显示状态。它仍是合成验证模型，不是完整多页工作区格式；精确值数据/完整v7模型后续扩展。
- 宿主读取P4 LMATH payload1与math-editor/1草稿，保留既有ID与未保存输入，升级到宿主payload2；SQLite schema2丢弃旧未提交pending/staging而不发布其内容。Envelope1、payload2、SQLite2与math capability2分别版本化。
- 原有真实v7读取器、分支源与placement依然在宿主。本阶段没有转换真实旧笔记；新模型/v7完整转换、复制/回收站/备份接入在P5-C。host生产仍暂留exp4j，不冒充完成迁移。

## 实际验证

| 检查 | 结果 |
| --- | --- |
| 宿主定向JVM | 149项/28suite，0失败、错误、跳过；包括host codec、旧源/草稿/ID升级、单写/回执/SQLiteFull和既有Math/渲染回归 |
| API JVM | 2项，base-only Echo与移除存储类的边界验证 |
| API24常规设备 | 25项：5编辑/输入/保存、4Core/FD/取消、2渲染、2宿主quota/lease、12既有数学/v7回归 |
| 插件实际缺失 | 真正卸载插件后1项通过：宿主编辑、正式保存、重开、点/布局/ID保持；finally重新安装成功 |
| 进程恢复 | 提交前/后主动杀宿主，2个独立新进程断言通过；另有2次预期进程终止，不计为通过测试 |
| 定向补强重跑 | 5项通过：保存进行中杀插件+继续输入，及4项Core/FD；不重复计入唯一用例数 |
| 构建/静态边界 | Debug/AndroidTest/Profile/Release、API/math/插件lint、Profile/Release隔离、AAR导出与API/插件/宿主依赖边界通过 |

合计151项定向JVM、28项唯一设备/恢复用例，不代表全仓测试或完整数学迁移已通过。设备为AOSP x86_64 API24模拟器；软件stylus注入不等于物理笔体验。UI测试设置已恢复，只使用API24，未执行API37维护矩阵。

关键行为：

- 不兼容计算协议时仍可编辑并正式保存；插件被杀后关闭也发布宿主正式源，而不是只能留草稿。
- 在本地保存被阻塞时杀插件、继续输入，保存仍完成旧快照；新输入/dirty保留，编辑器不被旧完成回调关闭。
- 原生键盘/IME、手势、软件stylus、宽度/隐藏、recreate、旋转、前后台、断开/重连及工作区/Canvas/预览/PDF既有共享几何出口通过。
- 500请求最终generation500正确，当前观察callback1、FD50→50；不将此观察值承诺为所有并发情形必然只回调一次。取消、关闭、错误FD后的下一次计算均通过。
- 外部ADB检查插件files/cache业务文件数为0，且发生在Core压力测试之后。源码/制品均无插件文档/保存路径。Profile/Release不再因存储而依赖基础API；数学计算消费者当前仍Debug-only。
- 实际SQLite配额满、损坏输入、撤销lease、重复本地commit与重启回执均保留最后成功源。提交前杀宿主恢复revision1，提交后/ACK前恢复revision2，重复commit仍返回2。这里没有做物理断电试验。

原始输出见`api24-tests.txt`、`api24-focus-tests.txt`、`absent-plugin/`和`recovery/`；指标/截图/PDF在`api24/`。PDF1.4、0图像XObject、46次路径描边；实际PdfRenderer像素断言与目视复核通过。Debug合成绘制50次约28.9ms，对照旧缓存17.0ms；导出约156ms，不宣称绘制加速或完整产品性能达标。

## 修正过的验证夹具

首轮尝试从API24 shell禁用组件被系统拒绝；从UiAutomation执行run-as还导致其连接进程退出，连带影响后续UI用例。它们不是产品保存修复项。已将不可用服务用例合并为实际卸载测试（保留输入/保存/布局/重开断言），私有目录检查改为外部ADB。修正后常规25项全组通过，补强5项也通过；没有降低原断言或增加权限绕过。

## 重跑方式与后续

共享composite生成目录，按API → plugin → host串行构建。正常设备过滤器选择5个现有测试类/方法组合；不要把进程终止类整类放入常规UI批次。单独的夹具从宿主仓库运行：

```powershell
python tools/math-plugin/run_absent_plugin_acceptance.py --serial emulator-5558 --output build/math-plugin-p5a/absent-plugin
python tools/math-plugin/run_document_recovery.py --serial emulator-5558 --output build/math-plugin-p5a/recovery
python tools/math-plugin/verify_contract_boundaries.py --output build/math-plugin-p5a/contract-boundaries.json
```

卸载夹具只允许一次性API24模拟器并在finally恢复匹配插件APK；恢复夹具只允许API24。先安装匹配宿主/AndroidTest APK并准备UI设置；原始运行通过既有设备设置helper保存/恢复配置。

下一步[P5-B](../../phase-05-feature-migration.md)：独立精确结果DTO、Core精确求值、工作区/embed排版和宿主持久化/重开/导出。通过最小精确全链路后才扩展P5-C；不能用CurveBatch的Double或保存原始字符串代替精确计算答案。
