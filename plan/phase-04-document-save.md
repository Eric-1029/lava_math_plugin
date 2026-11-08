# P4：接续 Core/渲染验收与正式文档保存

状态：历史检查点已完成（2026-11-08，API24验收）；职责一致性复审发现偏差，P5-A纠正。前置：接收 [P3 部分实现检查点](validation/phase-03-checkpoint/README.md)。先完成 P4-A 技术门槛，才能进入 P4-B 正式文档工作；下一阶段为 [P5](phase-05-feature-migration.md)。

原检查点目标：验证宿主正式源、事务与恢复。下面插件序列化/参与提交的实现仅为历史记录；它超出用户本轮“插件只计算”边界，不是未来架构规范。宿主事务能力保留，插件保存链在P5-A移除。

## 与代码复核后的实施约束

- P3 预览失败有明确的像素回归；先修复既有 preview painter 的嵌入层，再补 API 24 和 Core 数值/资源验证，不跳过原断言。
- P4 开始时的旧 `PocDocumentStore` 只有单进程 pending 与 AtomicFile；本阶段已用通用 SQLite store 的 Debug 适配器替换，未保留重复的旧发布路径。
- 现有 `RecoverableCompressedSnapshotStore` 处理 gzip/protobuf sidecar 恢复，不是 LMATH 的版本发布协议；复用 AtomicFile 经验，但不套用其“恢复任意 .new”的语义来发布未确认的插件写入。
- P4-B 在生产源目录约定下实现可复用的宿主存储，先以隔离合成笔记验证；插件拥有 LMATH 编解码，宿主只校验有界信封、身份/revision/hash并事务发布。既有 v7 入口与真实笔记在 P5 才切换。
- 采用宿主 SQLite 事务保存有界源字节、revision、幂等回执、lease 和草稿，单次数据库事务是发布边界；FD staging 是可丢弃输入，不维护重复的文件发布指针。数据库使用 PERSIST journal + synchronous FULL 并验证实际设置；初版 EXTRA 在 API24 实测不兼容，已替换为该统一策略，覆盖真实数据库满和进程终止恢复。

## P4-A：承接 P3 未完成项（已完成）

执行结果：[P4-A 记录](validation/phase-04/phase-a/README.md)。135 项 JVM、20 项 API24 设备测试通过，已修复预览并完成 PDF/故障恢复后半段。下面保留原清单；进入 P4-B 后的协议调整仍需重新验证。

按 `api → plugin → note → 双 APK` 顺序核对，继续保持 minSdk 24。后续只维护 API24 运行兼容与验收，不维护 API37 专项/矩阵。compileSdk/targetSdk 37 是编译配置，保留；历史 P0–P3 设备事实不作为后续门槛。数学引擎固定为 Symja Core，不回退 exp4j，不以提高 API 绕过兼容问题。

1. 修复并重跑 `MathPluginRenderingDeviceTest.sharedGeometryReusesCacheRendersAllOutputsAndSurvivesPluginDeath`。本轮在第 121 行 `bluePixels(preview) > 50` 失败；优先核对 `NotePdfPagePainter.drawPdfAndInkPage` 的数学嵌入路径（当前调用 `embedOnly=false`），确认真实原因后修正。不得跳过断言或降低标准来报通过。
2. 重跑该用例后半段：真实 PDF 解码/曲线像素、断开/stale 与当前结果导出拒绝、编辑/重连；拉取并目视检查 Canvas、工作区、PNG 预览和 PDF 样本，核对实际 PDF 输出形式。当前仅生成文件不能算导出验收通过。
3. 验证 Core 3.2.0 的受限初始化能力表，补独立数值参照（分数、Pi/E、三角/对数/根式等）与未知函数拒绝；核对 `N` evaluator 是否为后续数值路径所需，按实际需求测试后注册。当前五模块模式不等于完整 Symja CAS。保留原始表达式与定义域，不增加第二套文本 parser。
4. 对当前 Core APK，在 API 24 环境完整运行 P2 的 4 项输入/保存/重连测试、新增 P3 的 2 项渲染测试及相关既有数学回归。上一轮 exp4j APK 的 P2 通过记录不能替代当前引擎验收。
5. 补采样取消、pending FD 替换/关闭、乱序回调、连续 viewport/输入更新与有界缓存压力验证。JVM 已覆盖的 generation/revision/engine 与 LRU 逻辑仍保留；补实际 Binder 生命周期场景。
6. 在同设备/variant/合成场景下记录 Core 冷初始化与热批次、IPC/解码耗时、draw/hit testing、PSS/GC、APK 大小及导出耗时。本轮失败发生在 metrics 写入之前，不能把尚未产生的结果当作已达标。
7. 再核对 API 制品/P4-A 两端 wire major 2（P4-B 的基础 wire 3 与数学能力 1 单独验收）、插件依赖树与 APK 均无 exp4j、主应用未链接 Core、Release/Profile 不含 Debug IPC 入口；补来源/许可和资源合并清单。保留现有 Jackson 版本，默认全功能 Core 的 API 24 图形/JSON 初始化问题仍属于未使用能力边界，不能因此声称所有 Core 功能兼容。

P4-A 出口：上述技术验收全部有实际结果，并更新 P3 检查点的未完成状态；在此之前不开始正式源发布、LMATH 写入或真实旧笔记迁移。

## P4-B：正式文档与保存协议

### API 可维护性调整

通用 `:api` 只提供基础版本协商、能力查询、调用方身份和可选文档FD契约；数学 `:math` 单独提供自己的 Binder 接口、能力版本及DTO。基础接口不包含采样、Core、LMATH或已知应用包名。数学能力演进不提高基础wire版本，未知能力返回不支持；以一个不依赖数学模块的示例能力测试验证边界。宿主生产存储只依赖通用API，数学消费端仍在Debug验证入口。既有P3“Release完全不含API”门槛调整为不含Debug数学入口/数学扩展/Core，通用API属于明确的生产依赖。

### 仓库执行顺序

1. `lava_plugin_api`：拆分基础 `:api` 与数学 `:math`，制品 0.3.0-poc.1；基础 wire 3/0 拒绝历史 wire1/2，数学能力 1/0 独立协商。定义通用信封和文档 FD bridge；lease、草稿与恢复是宿主本地职责，不增加无实际消费者的管理 RPC。协议、schema、engine 分别版本化。
2. `lava_math_plugin`：定义并实现 LMATH/1 文档契约和序列化往返，当前表示仅覆盖稳定 ID、原始表达式、real 定义域和 approximate 自由点；未知对象/字段/版本明确拒绝。完整页面/任意定义域与 exact AST 在 P5/P6 扩展，不能据此宣称全部数学格式已支持。数学格式与解释器留在插件，不塞进通用 API；本阶段用合成文档验证；通过 Core 适配解释数据，不把 IExpr 或 Core 内部 Java 序列化当成持久化/IPC 格式。
3. `lava_note`：实现权威文档存储、staging FD 与 SQLite 权威源、校验与事务发布、草稿恢复、单写 lease 和 revision 比较；插件不能获得 noteDir 路径或直接访问分支存储。
4. 双 APK：用可控故障验证提交、冲突、重复请求、进程终止和重开；再验证源提交与分支 placement 的先后顺序。

本检查点曾试行最小文档表示；经本轮复审不再冻结为P5正式存储规范。宿主重新掌握格式/codec，P5-B先交付最小精确结果，P6再扩展覆盖。后续增加 AST 类型必须按 schema 能力演进；未支持的内容不得静默丢弃或以 Double 覆盖原始精确输入。

### 验收门槛

- [x] 只有宿主发布的新 revision 才能显示为“保存成功”，草稿与正式保存分离。
- [x] 同文档多 pane 不产生两个未协调的写者，冲突保留草稿并给出明确处理方式。
- [x] 写入中杀插件、发布前后杀宿主、重复 finalize、磁盘满和损坏 staging 均保留最后成功 revision。
- [x] 文件同步、发布和启动恢复符合现有存储交易契约，不仅凭 rename 声称崩溃安全。
- [x] 新增嵌入先提交源再写 placement；placement 失败不留下指向未保存源的引用。
- [x] FD/token 与会话及单次事务绑定，乱序或关闭后的请求不能修改文档。
- [x] 记录序列化兼容、故障注入和真机保存往返的实际结果。

本阶段不转换真实旧笔记。v7 importer 和真实笔记复制/回收站/恢复在 P5 完成后验收；保留旧数学路径。

## 最终结果与后续边界

[P4-B 实施与验收记录](validation/phase-04/phase-b/README.md)：147 项定向 JVM、API24 的24项常规设备测试和2项独立进程恢复断言通过；另有2次预期主动杀宿主，不计为成功测试。capability minor 按最低需求校验，基础 wire3 拒绝旧 wire1/2，非数学能力可仅依赖基础 AAR。

P4 只验收通用存储和最小合成 LMATH 源，source-before-placement 以合成回调验证；实际多 pane 产品流程、完整数学模型、v7/分支 placement、复制/回收站/备份按 P5 扩展和验证，不能据此称真实笔记已经迁移。物理断电和物理笔体验不在本轮自动化结论内。

## 本轮目标一致性复审

原147项JVM/26项API24设备断言仍是当时代码的有效记录，不等于只计算插件、精确输出或真实数学工作区已经完成。[审查](reviews/2026-11-08-goal-alignment.md)要求P5-A先取消插件PluginMathDocument/requestSave/IDocumentHost及私有临时文件，宿主独立保存与v7导入；P5-B精确链路通过后才执行P5-C全量迁移。历史勾选不扩展为新的目标验收。
