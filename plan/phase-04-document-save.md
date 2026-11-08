# P4：接续 Core/渲染验收与正式文档保存

状态：待执行。前置：接收 [P3 部分实现检查点](validation/phase-03-checkpoint/README.md)。先完成 P4-A 技术门槛，才能进入 P4-B 正式文档工作；下一阶段为 [P5](phase-05-feature-migration.md)。

目标：宿主持有原生编辑 UI 与唯一正式源；插件解释/序列化数学数据，通过受控会话和 FD 提交，成功确认与 revision 发布保持一致。保存期间的旧完成回调不得覆盖新的宿主输入。

## P4-A：承接 P3 未完成项（必须先完成）

按 `api → plugin → note → 双 APK` 顺序核对，继续保持 minSdk 24。数学引擎固定为 Symja Core，不回退 exp4j，不以提高 API 绕过兼容问题。

1. 修复并重跑 `MathPluginRenderingDeviceTest.sharedGeometryReusesCacheRendersAllOutputsAndSurvivesPluginDeath`。本轮在第 121 行 `bluePixels(preview) > 50` 失败；优先核对 `NotePdfPagePainter.drawPdfAndInkPage` 的数学嵌入路径（当前调用 `embedOnly=false`），确认真实原因后修正。不得跳过断言或降低标准来报通过。
2. 重跑该用例后半段：真实 PDF 解码/曲线像素、断开/stale 与当前结果导出拒绝、编辑/重连；拉取并目视检查 Canvas、工作区、PNG 预览和 PDF 样本，核对实际 PDF 输出形式。当前仅生成文件不能算导出验收通过。
3. 验证 Core 3.2.0 的受限初始化能力表，补独立数值参照（分数、Pi/E、三角/对数/根式等）与未知函数拒绝；核对 `N` evaluator 是否为后续数值路径所需，按实际需求测试后注册。当前五模块模式不等于完整 Symja CAS。保留原始表达式与定义域，不增加第二套文本 parser。
4. 对当前 Core APK，在 API 24 与 API 37 真机完整运行 P2 的 4 项输入/保存/重连测试、新增 P3 的 2 项渲染测试及相关既有数学回归。上一轮 exp4j APK 的 P2 通过记录不能替代当前引擎验收。
5. 补采样取消、pending FD 替换/关闭、乱序回调、连续 viewport/输入更新与有界缓存压力验证。JVM 已覆盖的 generation/revision/engine 与 LRU 逻辑仍保留；补实际 Binder 生命周期场景。
6. 在同设备/variant/合成场景下记录 Core 冷初始化与热批次、IPC/解码耗时、draw/hit testing、PSS/GC、APK 大小及导出耗时。本轮失败发生在 metrics 写入之前，不能把尚未产生的结果当作已达标。
7. 再核对 API 制品/两端 wire major 2、插件依赖树与 APK 均无 exp4j、主应用未链接 Core、Release/Profile 不含 Debug IPC 入口；补来源/许可和资源合并清单。保留现有 Jackson 版本，默认全功能 Core 的 API 24 图形/JSON 初始化问题仍属于未使用能力边界，不能因此声称所有 Core 功能兼容。

P4-A 出口：上述技术验收全部有实际结果，并更新 P3 检查点的未完成状态；在此之前不开始正式源发布、LMATH 写入或真实旧笔记迁移。

## P4-B：正式文档与保存协议

### 仓库执行顺序

1. `lava_plugin_api`：完善协议/能力/schema 协商，定义单写者 lease、baseRevision、begin/finalize、冲突、幂等键、草稿、失效通知及错误语义。协议、schema、engine 分别版本化。
2. `lava_math_plugin`：定义并实现 LMATH/1 文档契约和序列化往返，覆盖稳定 ID、原始表达式、定义域、精确/近似来源。数学格式与解释器留在插件，不塞进通用 API；本阶段用合成文档验证；通过 Core 适配解释数据，不把 IExpr 或 Core 内部 Java 序列化当成持久化/IPC 格式。
3. `lava_note`：实现权威文档存储、staging/revisions/manifest、校验与发布、草稿恢复、单写 lease 和 revision 比较；插件不能获得 noteDir 路径或直接访问分支存储。
4. 双 APK：用可控故障验证提交、冲突、重复请求、进程终止和重开；再验证源提交与分支 placement 的先后顺序。

P4 冻结 P5 所需的最小文档表示与兼容规则，P6 完善精确 AST/计算实现。后续增加 AST 类型必须按 schema 能力演进；未支持的内容不得静默丢弃或以 Double 覆盖原始精确输入。

### 验收门槛

- [ ] 只有宿主发布的新 revision 才能显示为“保存成功”，草稿与正式保存分离。
- [ ] 同文档多 pane 不产生两个未协调的写者，冲突保留草稿并给出明确处理方式。
- [ ] 写入中杀插件、发布前后杀宿主、重复 finalize、磁盘满和损坏 staging 均保留最后成功 revision。
- [ ] 文件同步、发布和启动恢复符合现有存储交易契约，不仅凭 rename 声称崩溃安全。
- [ ] 新增嵌入先提交源再写 placement；placement 失败不留下指向未保存源的引用。
- [ ] FD/token 与会话及单次事务绑定，乱序或关闭后的请求不能修改文档。
- [ ] 记录序列化兼容、故障注入和真机保存往返的实际结果。

本阶段不转换真实旧笔记。v7 importer 和真实笔记复制/回收站/恢复在 P5 完成后验收；保留旧数学路径。
