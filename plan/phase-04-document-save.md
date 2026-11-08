# P4：正式文档与保存协议

状态：待执行。前置：[P3](phase-03-rendering.md) 通过。下一阶段：[P5](phase-05-feature-migration.md)。

目标：宿主持有原生编辑 UI 与唯一正式源；插件解释/序列化数学数据，通过受控会话和 FD 提交，成功确认与 revision 发布保持一致。保存期间的旧完成回调不得覆盖新的宿主输入。

## 仓库执行顺序

1. `lava_plugin_api`：完善协议/能力/schema 协商，定义单写者 lease、baseRevision、begin/finalize、冲突、幂等键、草稿、失效通知及错误语义。协议、schema、engine 分别版本化。
2. `lava_math_plugin`：定义并实现 LMATH/1 文档契约和序列化往返，覆盖稳定 ID、原始表达式、定义域、精确/近似来源。数学格式与解释器留在插件，不塞进通用 API；本阶段用合成文档验证；通过 Core 适配解释数据，不把 IExpr 或 Core 内部 Java 序列化当成持久化/IPC 格式。
3. `lava_note`：实现权威文档存储、staging/revisions/manifest、校验与发布、草稿恢复、单写 lease 和 revision 比较；插件不能获得 noteDir 路径或直接访问分支存储。
4. 双 APK：用可控故障验证提交、冲突、重复请求、进程终止和重开；再验证源提交与分支 placement 的先后顺序。

P4 冻结 P5 所需的最小文档表示与兼容规则，P6 完善精确 AST/计算实现。后续增加 AST 类型必须按 schema 能力演进；未支持的内容不得静默丢弃或以 Double 覆盖原始精确输入。

## 验收门槛

- [ ] 只有宿主发布的新 revision 才能显示为“保存成功”，草稿与正式保存分离。
- [ ] 同文档多 pane 不产生两个未协调的写者，冲突保留草稿并给出明确处理方式。
- [ ] 写入中杀插件、发布前后杀宿主、重复 finalize、磁盘满和损坏 staging 均保留最后成功 revision。
- [ ] 文件同步、发布和启动恢复符合现有存储交易契约，不仅凭 rename 声称崩溃安全。
- [ ] 新增嵌入先提交源再写 placement；placement 失败不留下指向未保存源的引用。
- [ ] FD/token 与会话及单次事务绑定，乱序或关闭后的请求不能修改文档。
- [ ] 记录序列化兼容、故障注入和真机保存往返的实际结果。

本阶段不转换真实旧笔记。v7 importer 和真实笔记复制/回收站/恢复在 P5 完成后验收；保留旧数学路径。
