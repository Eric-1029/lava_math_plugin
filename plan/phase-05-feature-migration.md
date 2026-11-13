# P5：职责纠偏、精确结果最小链路与既有功能迁移

状态：P5-A已完成（API24验收）；P5-B已完成（API24验收）；P5-C已完成（2026-11-13；C3/C4在API37真机，用户接受代替API24出口）。前置为[P4历史检查点](phase-04-document-save.md)，其保存架构存在已识别的职责偏差，必须先完成P5-A。依据：[目标一致性审查](reviews/2026-11-08-goal-alignment.md)、[宿主架构](../../lava_note/docs/ARCHITECTURE_AND_MIGRATION_PLAN.md)。下一阶段[P6](phase-06-math-kernel.md)。

目标：lava_note负责数学工作区/embed全部UI与全部存储；插件只用Symja Core计算；API只传输计算输入/结果；精确结果是本阶段先行门槛，不等到全量迁移后再补。

## P5-A：先纠正职责

顺序：api定义计算契约 → plugin实现 → note接入与本地存储；共享composite输出必须串行构建。

1. `lava_plugin_api`：基础协商/身份/能力保留；数学契约只保留计算会话、输入/变量/条件/预算、数值采样/错误/取消；精确DTO在P5-B落地。移除数学保存RPC、保存回调、编辑器投影和文档写桥依赖。持久化DocumentEnvelope已迁至宿主data/plugins，文档格式归宿主，不再作为API存储契约。计算DTO的传输编解码与边界校验仍属于API。
2. `lava_math_plugin`：取消PluginMathDocument、对象ID创建、source文件解码与requestSave/IDocumentHost调用；会话只包含计算状态，revision等只是回显的关联标识。Core解析输入并输出结果，不决定保存或页面/编辑器状态。不在cacheDir保存临时草稿/采样文件，当前使用宿主创建的有界普通文件输出FD，拒绝管道等可能无限阻塞的输出。
3. `lava_note`：定义/实现自有数学文档模型、稳定ID和codec；本地调用现有SQLite事务/草稿/lease能力。保存无需插件就绪，不把插件回调当作正式保存前提。工作区/embed创建、编辑命令、Undo/Redo、布局和选择始终由宿主处理。
4. `lava_note`：所有格式读取/版本升级/ID映射/备份/发布归宿主。P5-A实现旧P4源/草稿与SQLite元数据升级，继续使用既有宿主v7读取器；真实v7到新模型的转换仍在P5-C。插件不提供v7文件importer，只接收数学输入；Core语义解析仍在插件，宿主codec不执行CAS。
5. 接口取消属于数学能力破坏性变更，升级math capability major；基础协商未改变则不提高基础wire major。同步更新两个实验APK，不新增旧保存兼容层。更新原P4测试与制品边界脚本中的旧桥/存储格式假设；保留历史结果。

P5-A出口：

- [x] 插件与API无文档保存业务/持久化codec；插件无笔记/缓存/临时结果文件，API不管理数据库。
- [x] 插件缺失、被杀或版本不兼容时，宿主仍可编辑并正式保存源/草稿/布局，重开无丢失；计算结果明确失效。
- [x] 宿主控制文档/对象ID、revision、格式、迁移和发布；撤销/重做不会由过期计算结果反向修改源。
- [x] API中数学输入只包含计算语义；自由点/约束可以作为计算参数，编辑器布局/IME/无关编辑状态不参与。
- [x] API24双APK、事务恢复、FD/取消/迟到结果检查在新计算契约上通过。

## P5-B：精确结果最小端到端门槛

顺序：api最小精确DTO → plugin Core适配 → note工作区与embed呈现/保存/导出。此门槛通过前不进行大范围真实笔记迁移。

1. API定义有界、引擎无关的精确值表达：大整数/有理数用整数十进制字符串，支持实际所需的符号/根式/运算节点、精确性、条件与状态，可选近似结果独立。LaTeX可以辅助排版，不能作为唯一语义载体；禁止IExpr或Java序列化。
2. 插件使用Core精确求值路径与已验证的必要evaluator；不得先转Double再声称精确。输入原文/条件与数值绘图共享Core语义，超出初始化能力、类型或预算时明确失败/未求值。Core注册与功能必须实际在API24验证。
3. 宿主工作区和embed均能显示精确结果与明确的近似值；宿主渲染器只排版/渲染，不实现代数求值。精确输入与结果结构存于宿主，结果带输入hash/engine/条件/revision时效信息，不能覆盖原始输入。
4. 先验收以下数学内容，必要节点按例子实现，不建设完整CAS对象图：

| 输入 | 精确验收 |
| --- | --- |
| `1/3 + 1/6` | `1/2`，分子/分母精确保存、传输、重开 |
| `sqrt(8)` | `2*sqrt(2)`，根式结构不被Double取代 |
| `sin(Pi/6)` | `1/2` |
| `Pi`、`sqrt(2)` | 保留常量/根式，近似值另列 |
| `9007199254740993 + 1` | `9007199254740994`，不经Double中转 |

实现边界（P5-B）：制品0.5.0-poc.1，基础wire3/0不变，math2/1追加evaluateExact/cancelExact/onExactEvaluated，原AIDL顺序保持。MathResult1传输有界整数/有理数/符号树，CurveBatch2仍为独立近似几何。两个计算lane分别合并请求、取消和检查generation，视口变化不重算或取消标量结果。

小数输入按近似值处理；含x表达式返回原解析树与Unevaluated，不做条件化简。当前domain=real，条件列表为空；更广假设/域/CAS仍在P6。Core使用原生精确路径和上游必要规则表，限制预算、AST/整数大小及根式/幂的开销；超出子集明确Unsupported，不承诺完整CAS。

宿主自有MathCalculation模型与LMATH payload3保存原始输入和派生缓存（读取旧payload1/2），不持久化API传输字节或Core对象。计算完成不改编辑序号/dirty；草稿只保存用户状态，正式提交独立保存当前缓存并关联新revision。输入hash变化则旧缓存不能进入正式源；离线缓存明确旧结果。统一renderer排版分数/根式/大整数，供真实MathOverlayView/CanvasDocumentContentView及PNG/PDF复用；Debug入口仍是合成验证，生产入口切换属于P5-C。

- [x] 每个例子验证Core结果、实际Binder传输、工作区与embed显示、宿主保存重开与导出；数值误差测试不能替代精确结构断言。
- [x] Exact/Approximate/Undefined/Unsupported/Unevaluated/Timeout可区分；未知或未求解式不被包装成已完成精确解。
- [x] 小数输入策略明确，原始输入保留；已有浮点数据不被猜测为精确分数。
- [x] 计算失败不阻断源保存，旧结果不作为当前精确结果；原定义域不因显示化简消失，未支持的有条件化简明确拒绝或保持原式。

## P5-C：完整既有功能与v7迁移

分步执行与代码审查见[P5-C实施计划](phase-05c-production-migration.md)，收尾见[C4](phase-05c-c4-closure.md)。本阶段尚未完成，不以C1存储迁移代替生产计算切换。

先审查宿主实际计算消费者、真实v7模型和现有placement存储，再按api → plugin → note串行实现。P5-B的MathDocument仍是单表达式/自由点合成门槛，不能直接充当完整多页生产模型；P5-C必须保留原工作区/嵌入交互和既有数据语义，按实际需要扩展数学输入/结果，不建立插件文档格式或通用API保存框架。MathResult格式/节点集与宿主缓存格式独立演进；新数学类型不能静默返回给只协商2/1的消费者。生产入口接入还需多表达式/对象的结果归属、变量依赖、Undo/Redo与异步时效验证。

1. 插件实现既有表达式、数值/几何/构造/求解消费者需要的计算；所有公式解释/求值走Core，不复制exp4j解析器或建立长期回退。API按实际缺口扩展独立数学能力。
2. 宿主保留数学工作区和embed全部UI、公式键盘/toolbox、选择/拖动、resize/旋转、页面导航、多pane、设置、Undo/Redo、命中、渲染、预览与PDF；仅将数学计算请求改为插件。自由点即时交互由宿主处理，需要的数学约束结果异步更新。
3. 宿主导入v7并保存确定性ID映射，保留原件与所有未知内容；仅有Double的旧坐标保留approximate，不编造分数/根式。宿主结构迁移失败不发布；数学语义由插件异步校验，未支持/无插件不阻断原始输入保存，也不发布虚假的有效计算结果。
4. 接入note级源与既有branch级placement，先由宿主提交源再写placement；复制分支重映射notePageId，workspacePageId仍引用共享源。不要增加竞争placement格式。
5. 复用既有宿主原子压缩快照及note级源/branch级placement；不把完整工作区强制迁入PoC的PluginDocumentStore。源采用宿主v8扩展并保留v7原件；跨实例/页面的读改写及备份使用一致锁。验证复制、删除、回收站、恢复、备份；离线打开/编辑/保存与缓存状态均由宿主负责。
6. P5出口完成全部生产计算消费者切换，并从宿主runtime移除exp4j。历史数值对照数据可留在测试工具；不再拖到P8才首次清理生产依赖。

P5-C出口：

- [x] 既有工作区/embed功能和交互通过，新链路没有独立插件编辑器/renderer。（[C3](validation/phase-05c-c3/README.md)真机生产路径；[C4](validation/phase-05c-c4/README.md)修复迁移引入的界面文字、数学输入与分屏键盘并真机复验，API37）
- [x] 数学源跨分支共享、placement属于branch，复制页面ID正确重映射；多嵌入更新、其他笔迹/图片/PDF不受损。（[C1](validation/phase-05c-c1/README.md)、[C3-4](validation/phase-05c-c3/README.md)；分屏多embed更新C3-1）
- [x] 多页/分支、复制/删除/回收站/恢复/备份与PNG/PDF均有实际结果；精确数据重开保持，v7只读原件可恢复。（[C1](validation/phase-05c-c1/README.md)、[R2-3](validation/phase-05c-r2-3/README.md)、[C3-4](validation/phase-05c-c3/README.md)）
- [x] 宿主生产代码与运行依赖无exp4j，插件使用Core；渲染/命中无本地公式求值，绘制线程无IPC/CAS。（[R2-1](validation/phase-05c-r2-1/README.md)、[R2-5](validation/phase-05c-r2-5/README.md)；C4边界脚本复核6个APK）
- [x] 仅API24运行验收；准确记录模拟器/物理笔覆盖，局部通过不称为全仓/完整产品验收。（C1–C2-R1在API24；R1真机复验起按用户2026-11-11决定只用API37真机，物理笔未验收。2026-11-13用户决定：接受API37真机结果代替；未在API24设备上运行）

平台：minSdk24；现有compileSdk/targetSdk37构建与目标设置保留，不维护API37专项。P6只在上述最小精确链路和生产迁移已通过后扩展能力。

## P5-A交付记录

[实施与验收](validation/phase-05a/README.md)：宿主149项定向JVM、API2项；API24常规25项、实际卸载插件1项、独立进程恢复2项，共28项唯一设备/恢复用例通过。另对保存中断/取消/FD/Core重跑5项通过，不重复计入唯一用例数。精确结果P5-B与真实数学工作区/v7转换P5-C仍待执行。

## P5-B交付记录

[实施与验收](validation/phase-05b/README.md)：宿主153项定向JVM、基础API2项、数学API2项、插件Core2项，共159项通过；API24常规30项、实际卸载插件1项、独立进程恢复2项，共33项唯一用例通过，另有冷启动精确请求1项复测通过。六个例子均检查精确结构、实际Binder、宿主正式源重开、共享workspace/embed渲染、PNG/PDF。目视发现并修正数学坐标导致文字翻转/字距压缩，新增大整数字距断言后最终全组通过。

P5-B收尾时P5-C未开始；现P5-C进行中，当前子步骤及未完成出口见[P5-C实施计划](phase-05c-production-migration.md)。P5-B最小链路仍是Debug集成门槛，不是完整产品迁移。


P5-C C2-1已完成原始常量批量输入与正式main连接基础（[记录](validation/phase-05c-c2-1/README.md)）：math2/2 / math0.6.0-poc.1，base0.5.0-poc.1/wire3/0、MathResult1/CurveBatch2不变。C2-2/C2-3消费者切换和exp4j删除仍未完成；这不勾选P5-C出口。

2026-11-09：C2-2数值表单/点圆设置已接Core并验收，宿主源v9保存原始参数及精确缓存，API保持math2/2。下一步为函数与几何消费者迁移，P5-C出口尚未通过。[记录](validation/phase-05c-c2-numeric/README.md)。

2026-11-09 / C2-2函数输入：math2/3追加evaluateGraph/GraphResult1，Core负责x/y方向与原式批量采样；宿主创建/函数设置改用异步验证。统一生产函数几何和数学构造/约束仍待接入，exp4j尚未删除；C2/P5-C出口尚未通过。

函数输入阶段已通过212项JVM及45项API24定向验收，范围与剩余出口见[记录](validation/phase-05c-c2-functions/README.md)。

2026-11-09：按用户要求，剩余C2分为[C2-R1统一函数几何](phase-05c-r1-function-geometry.md)与[C2-R2构造/约束及切换收尾](phase-05c-r2-constructions-and-cutover.md)。R1已完成、R2待执行；两项通过后才结束C2，C3仍独立验收。

C2-R1已通过[实时消费者与联合验收](validation/phase-05c-r1-live/README.md)：198项宿主JVM、17项插件JVM、54项唯一API24用例通过。函数工作区/embed/缩略图、绘图/命中/标签和冷预览/PDF已切Core几何，API2/3及源v9不变。R2负责正式源精确结果、构造/约束、依赖重算及exp4j删除，尚未开始；C2/P5-C保持进行中。
