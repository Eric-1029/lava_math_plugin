# P5-C：生产迁移实施计划

日期：2026-11-08。状态：进行中；C1已完成，C2-1已验收，C2-2数值表单已验收；函数/几何部分待接续。C2整体与P5-C整体出口尚未通过。[总阶段](phase-05-feature-migration.md)、[宿主架构](../../lava_note/docs/ARCHITECTURE_AND_MIGRATION_PLAN.md)。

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

[C1验收记录](validation/phase-05c-c1/README.md)。C1仅完成数据基础；C2已启动、C3未实施，P5-C总体保持进行中。

## C2：生产计算切换

先按实际缺口扩展独立math契约，再实现插件、最后接宿主；三个仓库composite构建串行。

按消费者依赖分成可独立验收的步骤，避免将传输基础落地误记为已替换生产求值器：

1. **C2-1 原始常量批量输入与正式宿主连接（已完成，见下方验收）**：为现有坐标/数值表单提供最多16个原文输入的有界批量计算；插件解释LaTeX/常量/有限和并返回逐字段精确/近似/失败状态。正式main客户端支持取消、后台绑定/解码、身份核验与临时输出回收；Debug/Profile/Release按应用配置匹配peer。此步不修改旧编辑器/采样消费者。
2. **C2-2 编辑与数学构造**：接入原始字段异步批量验证、实时预览与显式提交；迁移x/y函数输入、数学几何/约束及依赖重算。必须先定义实际需要的计算参数/结果，不能发送宿主widget/文档DTO或用同步Binder代理旧Expression。
3. **C2-3 统一完成结果与生产出口**：绘图、命中、标签、吸附、预览和冷PDF消费同一后台完成几何；稳定对象/hash/revision/viewport/engine/generation核验；六个精确例子进入真实源/重开/导出。全部消费者切换后移除宿主exp4j，并执行C2联合回归。

[C2-1验收记录](validation/phase-05c-c2-1/README.md)：API/插件/宿主共188项定向JVM、API24共20项唯一设备用例；C2-2/C2-3仍待执行，C2整体未完成。

C2-1新增math能力**2/2**、math制品**0.6.0-poc.1**；基础api制品0.5.0-poc.1/wire3/0、MathResult1/CurveBatch2与源v8不变。仅追加evaluateInputs，沿用exact lane/onExactEvaluated/cancelExact；旧2/0、2/1请求仍只使用原格式/方法。新ScalarBatch1是计算结果传输，不能存入权威源或成为插件保存协议。

C2-2现有math2/2契约已覆盖标量表单，先复用其接入创建表单及点/圆设置，不为宿主字段/存储模型升级API。函数/几何接入前补实际兼容缺口：现有宿主采样上限16384，而CurveBatch2仅2048；x/y方向、domain和旧函数输入语义也未被新标量请求覆盖。根据消费者需要扩展独立math格式/方法并协商，再接对应函数/几何编辑消费者。嵌套指数、有限和的完整输入兼容及精确/数值一致性仍须建立用例，不能把C2-1的有界常量子集当成整套输入语义已迁移。新建/确认命令等待对应当前输入的异步结果；保存原文/草稿仍由宿主独立完成。


### C2-2数值输入进展（2026-11-09）

- [x] 创建表单的坐标、半径、角度、尺寸、整数参数改用异步批量常量结果；支持状态、范围/整数约束，隐含字段不阻断当前操作。原文草稿保留，过期输入不提交；构造预览在后台，numericInputsReady阻止未就绪请求生成默认几何。
- [x] 点/圆设置接main客户端，显示精确/近似/未定义/未支持/超时状态；仅显式确认发布。颜色/显示修改保留原Double、包围框及约束参数，插件缺失也可保存这些修改。
- [x] 复用画布/源已有的数值投影，保持拾取/移动预览；复用只匹配已有格式化文本，不求值新字符串、不伪造Core结果。
- [x] 宿主源v9保存原始数值参数和宿主精确缓存；旧7/8只读不改，首次保存保留对应字节原件；对象身份、共享源、placement不变，失效投影清除旧缓存，备份排除半写入原件。
- [x] [数值输入联合验收记录](validation/phase-05c-c2-numeric/README.md)：191项JVM、API24的41项唯一设备用例通过。函数/几何与C2整体仍未完成。
- [ ] 函数x/y输入、完整语义缺口、数学几何/约束和依赖重算迁移；当前函数设置仍用宿主旧验证，数值构造算法也尚未移入插件。

宿主源v9独立于math2/2、api wire3/0、MathResult1和LMATH payload3。API此步不改契约/制品；插件修正标量指数子式的预算检查，先校验子树、再由Core求值并检查上限，允许2^(1+1)和有界无理指数，仍拒绝指数塔。engine标识变为scalar-input-2，结果仍为MathResult1；不是SDK升级，minSdk仍24。数值输入完成不代表C2-2或C2整体完成。

| 当前消费者 | 迁移要求 |
| --- | --- |
| MathExpressions与坐标输入 | 原始字符串/输入来源保留；Core在插件解释LaTeX、常量、变量、函数和有限和。宿主只做字段/显示转换，不保留第二套求值器 |
| MathEditorDialog、点/线/圆设置 | 验证与预览异步；计算结果不能覆盖较新输入，未连接可保存原始草稿；保留原键盘/toolbox、实时预览和显式提交 |
| MathConstruction与MathGeometry | 交点/零点/极值、构造/约束批量求解由插件执行；请求只包含数学语义，结果由宿主映射至稳定对象。禁止按采样点逐次Binder请求 |
| MathSampling、MathModels、MathOverlayView | 统一后台几何缓存供绘图、命中、标签与吸附消费；draw/hit路径无IPC/CAS，无自动exp4j回退 |
| MathPageScreen/Canvas与Undo/Redo | 主动计算按当前源/对象/输入hash/viewport/engine/generation核验；旧结果只作明确过期显示，不反向修改源/历史 |
| Preview/PDF | 后台准备当前几何与精确结果，多个embed复用；离线缓存明确状态，输出检查不能仅凭文件存在 |
| 生产Service绑定 | app级peer/签名/生命周期配置；通用API只负责传输/能力协商，不塞入数学或特定插件业务 |

- [x] C2-1批量常量输入只追加evaluateInputs，保留已有事务序号/MathResult1节点集，基础wire3/0不变；API24与正式main客户端验收。
- [ ] C2-2/C2-3实际所需的函数/几何契约扩展先到api；新节点/格式显式协商，不静默返回给2/1消费者。
- [ ] 保留已有x/y方向、domain、函数/LaTeX/有限和、输入/布局/选择与编辑语义，所有已用计算消费者切换Core。
- [ ] 六个精确例子进入真实工作区与embed的正式源、重开及导出，结果来源/近似/状态不丢失。
- [ ] main与runtime移除exp4j；API仍无Core/文档格式，插件仍无存储/UI。

## C3：整体验收与生命周期

- [ ] 真正API24生产入口：实际键盘/toolbox、选择/拖动/约束、resize/旋转、多pane/页面、Undo/Redo、后台/重连/进程终止。
- [ ] 跨分支共享源、多embed、复制/删除/回收站/恢复/库备份；复制notePageId重映射正确，其他笔迹/图片/PDF保持。
- [ ] 故障/过期/取消/高频编辑与冷导出；完整数值与精确结构分别验收，保存无需插件。
- [ ] API24物理笔体验单独记录；模拟器软件注入不能代替。无API37专项维护。

只有C1–C3都通过，才能勾选P5-C出口并开始P6。数值输入已用Core，函数/几何等尚未完成切换；宿主仍有exp4j。本阶段状态必须保持进行中。
