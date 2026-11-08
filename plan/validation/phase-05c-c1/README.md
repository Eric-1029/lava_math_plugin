# P5-C / C1：真实宿主数据基础

日期：2026-11-08。C1已完成；**P5-C整体仍进行中，C2生产计算切换与C3整体验收未实施**。[执行计划](../../phase-05c-production-migration.md)、[代码引用与版本](build-refs.json)。当前生产仍依赖exp4j；未把P5-B的Debug计算入口称为生产迁移。

## 对照代码后的设计修正

复用既有note级`math/math_snapshot.bin`与branch级`note_math_embeds.bin`，保留压缩protobuf/AtomicFile及恢复机制。完整多页模型不迁入PoC的PluginDocumentStore，也不套用单表达式MathDocument。存储仍全部在lava_note；API/插件没有新增文档模型或文件职责。制品0.5.0-poc.1、base3/0、math2/1不变，生产源格式8与PoC payload3独立演进。

生产源读取v7时只在内存中转换；首次正式保存先将原始gzip/protobuf逐字节写到同目录`.v7-original`，之后业务不覆盖原件。原件包含未识别字段，跟随note备份/恢复/删除。格式不支持、输入损坏或原件冲突时不发布新源。归档与v8源均用AtomicFile；这里没有做物理断电试验。

sourceId从v7原件SHA256确定，已有有效widget ID保留；异常/重复widget ID确定性修复。UUID与原文/缓存附在GeoObject本身，重排/删除不会按列表位置错配。所属source/widget用于独立复制时重映射对象ID；branch embed仍引用共享源。既有Double精度保留并标记approximate，不从浮点数猜测分数或整数。

新公式保存rawInput，函数编辑器优先保留原文，修改设置时同步更新rawInput。宿主自有MathCalculation JSON缓存按当前原始输入hash校验，输入变化或缓存损坏会丢弃派生缓存，不删除用户源；sourceRevision在宿主保存时关联。初始化ID与派生缓存不被当作新的用户几何编辑。本步仅建立真实源的缓存能力，尚未把生产公式请求接入插件。

跨页面/实例的完整读改写共享canonical文件锁；source与placement保存采用同一数学源锁。备份在数学源锁下复制该note文件树，数学快照文件复制还与写锁互斥，跳过对应.new/.tmp/.bak。备份期间数学保存可在后台排队；不宣称笔迹/图片等所有资产形成全note数据库事务。

## 验证

| 检查 | 实际结果 |
| --- | --- |
| 宿主定向JVM | 168项/31suite，0失败/错误/跳过；包含既有Math/数据/渲染、11项源迁移测试及4项库备份测试 |
| 迁移定向复测 | 11项再次通过；补强1/3 Double与大坐标迁移后零容差断言，不重复计唯一测试数 |
| API24常规设备 | 最终31项全部通过；P5-B精确/输入/FD/渲染/存储回归，以及真实数学页面、分支、v7迁移/导出 |
| 实际插件缺失 | 真正卸载插件后1项宿主独立保存/重开通过，finally恢复匹配插件 |
| 独立进程恢复 | 2项验证通过，另有2次预期进程终止；这是原有PoC SQLite事务回归，不冒充v8源物理断电测试 |
| 构建/边界 | Debug/AndroidTest/Profile/Release及隔离检查通过；AAR/DEX边界确认宿主拥有MathObjectMetadata、插件/API无宿主持久化模型，宿主无Core |

168项JVM、34项唯一API24设备/恢复用例通过；另有11项JVM定向复测。第一轮31项也通过，最终代码重新全组运行，不重复计数。没有运行全仓测试或API37专项，API24物理笔体验仍待C3；设备是AOSP x86_64 API24模拟器，测试设置已恢复。

新增JVM覆盖：

- 原始v7字节及未知protobuf字段在第一次保存后仍完整保留；读取不修改文件。
- 精确1/2结构、rawInput、对象ID与revision重开保持；输入变化、坏缓存不污染源。
- 对象重排/删除携带原ID；独立widget复制即使插在原件之前也不抢占旧ID。
- 1/3的Double精度与大坐标保留，旧坐标仍是approximate；没有用近似结果冒充精确输入。
- 跨两个SharedNoteContentStore并发保存不同数学页面，两个页面都保持；无内容变更不因ID初始化产生几何编辑。
- 库备份/恢复保留精确源与v7原件，包括源标识和对象标识。

## 真实归档与证据

旧基线测试原先是在运行时用当前代码生成“v7 fixture”；格式升级后这不能证明历史兼容。已修正名称/版本断言，并额外将P0真实归档固定到宿主AndroidTest assets。API24实际读取这个历史v7文件，验证读取不写入、首次保存为v8、原始字节保留、对象ID重开稳定。

[fixture-integrity.json](fixture-integrity.json)核对归档SHA256及其中数学源SHA256。设备保留原件的SHA256与P0归档内源逐字节匹配；数学源原件305字节。[实际设备结果](api24/v7-migration.json)记录版本7→8及对象ID，未用当前写入器伪造旧格式。

原始输出为`api24-c1-final-tests.txt`、`absent-plugin/`、`recovery/`；构建/边界/JVM汇总分别保存。六个Core精确例子的显示/PDF仍属P5-B共享PoC回归，真实生产端到端计算还须在C2验收。

## 后续

按[P5-C消费者表](../../phase-05c-production-migration.md)进入C2：完善数学输入/批量查询/约束求解契约，插件Core实现，再将真实编辑器、构造、采样、命中、标签、预览/PDF全部接到异步结果。禁止逐采样点Binder调用、UI/绘制线程CAS或exp4j自动回退。完成后移除宿主runtime exp4j，再执行C3交互/复制删除回收恢复/故障等整体验收。

C1的离线源保存与结构迁移不要求插件就绪；数学语义由计算结果状态表达，不能将插件当作保存审批方。没有开始P6。
