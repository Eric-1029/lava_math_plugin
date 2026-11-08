# P5-C：生产迁移实施计划

日期：2026-11-08。状态：进行中；C1已完成（168项定向JVM、34项API24设备/恢复用例通过）。P5-C整体出口尚未通过。[总阶段](phase-05-feature-migration.md)、[宿主架构](../../lava_note/docs/ARCHITECTURE_AND_MIGRATION_PLAN.md)。

## 根据代码修正的设计

现有SharedNoteContentStore已经拥有note级多工作区/多页源；BranchMathEmbedStore及BranchPageStore拥有branch级placement，复制分支已重映射notePageId并保留workspacePageId。它们不能被P5-B的单表达式MathDocument替换，也不需要强制搬到PoC SQLite文档库。保留原子gzip/protobuf快照与既有恢复机制，按真实模型扩展宿主v8；没有新增竞争placement格式。插件/API不接触这些文件格式。

迁移分成结构与数学语义两步：宿主结构转换失败时不发布；原始输入可在无插件时保存。数学语义由插件异步校验并返回明确状态，不把引擎可用性变成保存许可。

## C1：真实宿主数据基础

- [x] note级源通过MathSourceSnapshotStore升级为v8；读取v7时只在内存中转换，首次正式保存前将原gzip/protobuf逐字节保存在同目录`.v7-original`，包含未识别字段。旧原件永不被业务写入覆盖，随note一起备份/恢复/删除。
- [x] sourceId由v7原件SHA256确定；保留有效widget ID，异常/重复widget ID确定性分配；对象UUID跟随对象自身，不按当前列表位置绑定缓存。重排保留ID，独立widget复制重映射ID，分支embed仍引用共享源。
- [x] 旧Double坐标标记approximate；保留已有精度，不猜测为整数/分数。新增公式保留rawInput；历史输入优先使用实际FUNCTION依赖原文，否则保留原表达式。
- [x] 宿主MathObjectMetadata保存原始输入与自有MathCalculation JSON缓存；按hash校验，输入变化/损坏缓存不污染源。缓存关联宿主sourceRevision，不使用API传输codec持久化。
- [x] 跨页面/存储实例的完整读改写共享同一文件锁；用户内容比较排除派生缓存，初始化ID不构成几何编辑。备份在源锁下复制note文件，数学快照复制受写锁保护，不归档半写入的.new/.tmp/.bak。
- [x] API24真实P0归档v7首次升级、分支/多embed/精度和既有计算/导出回归；这里只验收数据基础，不能声称已切换生产计算。

C1不增加基础API依赖，不修改math能力2/1或制品0.5.0-poc.1。宿主源v8与API/PoC的LMATH payload3分别版本化。

[C1验收记录](validation/phase-05c-c1/README.md)。C1仅完成数据基础；C2/C3未实施，P5-C总体保持进行中。

## C2：生产计算切换

先按实际缺口扩展独立math契约，再实现插件、最后接宿主；三个仓库composite构建串行。

| 当前消费者 | 迁移要求 |
| --- | --- |
| MathExpressions与坐标输入 | 原始字符串/输入来源保留；Core在插件解释LaTeX、常量、变量、函数和有限和。宿主只做字段/显示转换，不保留第二套求值器 |
| MathEditorDialog、点/线/圆设置 | 验证与预览异步；计算结果不能覆盖较新输入，未连接可保存原始草稿；保留原键盘/toolbox、实时预览和显式提交 |
| MathConstruction与MathGeometry | 交点/零点/极值、构造/约束批量求解由插件执行；请求只包含数学语义，结果由宿主映射至稳定对象。禁止按采样点逐次Binder请求 |
| MathSampling、MathModels、MathOverlayView | 统一后台几何缓存供绘图、命中、标签与吸附消费；draw/hit路径无IPC/CAS，无自动exp4j回退 |
| MathPageScreen/Canvas与Undo/Redo | 主动计算按当前源/对象/输入hash/viewport/engine/generation核验；旧结果只作明确过期显示，不反向修改源/历史 |
| Preview/PDF | 后台准备当前几何与精确结果，多个embed复用；离线缓存明确状态，输出检查不能仅凭文件存在 |
| 生产Service绑定 | app级peer/签名/生命周期配置；通用API只负责传输/能力协商，不塞入数学或特定插件业务 |

- [ ] 数学能力扩展只追加方法，保留已有事务序号；新节点/格式显式协商，不静默返回给2/1消费者。基础wire3/0保持，除非基础契约本身改变。
- [ ] 保留已有x/y方向、domain、函数/LaTeX/有限和、输入/布局/选择与编辑语义，所有已用计算消费者切换Core。
- [ ] 六个精确例子进入真实工作区与embed的正式源、重开及导出，结果来源/近似/状态不丢失。
- [ ] main与runtime移除exp4j；API仍无Core/文档格式，插件仍无存储/UI。

## C3：整体验收与生命周期

- [ ] 真正API24生产入口：实际键盘/toolbox、选择/拖动/约束、resize/旋转、多pane/页面、Undo/Redo、后台/重连/进程终止。
- [ ] 跨分支共享源、多embed、复制/删除/回收站/恢复/库备份；复制notePageId重映射正确，其他笔迹/图片/PDF保持。
- [ ] 故障/过期/取消/高频编辑与冷导出；完整数值与精确结构分别验收，保存无需插件。
- [ ] API24物理笔体验单独记录；模拟器软件注入不能代替。无API37专项维护。

只有C1–C3都通过，才能勾选P5-C出口并开始P6。当前生产计算仍是exp4j；本阶段状态必须保持进行中。
