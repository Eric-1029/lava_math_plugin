# 2026-11-08：已实现部分与用户目标的一致性审查

本文件保留下述源码基线的历史审查。最新状态：R1/R4/R5已由P5-A纠正，R2最小精确链路已由P5-B验收；C1真实数据基础及C2-1原始常量/正式main连接基础已完成；C2-2数值表单/点圆设置也已接Core并验收，源格式为v9。R3的旧生产计算消费者切换与exp4j删除仍未完成；不能将历史的“仅Debug依赖API”当成当前事实。[当前计划](../phase-05c-production-migration.md)、[C2-1验收](../validation/phase-05c-c2-1/README.md)。

结论：**方向部分正确，但已有实现和阶段顺序确实存在偏差，需要先纠正，再继续全量迁移。** 本次为源码/契约/计划审查及文档修订，不修改运行时代码，不把旧测试通过解释为新目标完成。

## 审查基准

用户明确：lava_note负责数学工作区和embed的UI交互；math plugin只负责计算；API负责传输；Symja Core取代exp4j且必须输出精确数学结果；存储全部位于lava_note。仅维护API24运行验收，现有compileSdk/targetSdk构建与目标配置另行管理。

核对的源码基线：lava_note `3352f84e`、lava_plugin_api `6f259d9`、lava_math_plugin实现 `f7ab5f4` / 计划检查点 `40c2ae5`。这些SHA只标识审查时的状态，不把Git历史当作设计依据。以下结论来自当前源文件内容。

## 发现（按影响排序）

### R1 / 高：插件参与持久化模型和保存业务，超出“只计算”

`PluginMathDocument.kt`（审查基线f7ab5f4，P5-A已删除）定义LMATH格式、编解码并创建表达式/点UUID。[MathPluginService.kt](../../app/src/main/java/com/lavacrafter/math/plugin/MathPluginService.kt#L95)的requestSave将编辑草稿序列化为正式源，通过beginWrite/finishWrite提交，openSession又从源生成编辑器投影。源码实际行为超出了公式解析/计算。

宿主[save()](../../../lava_note/app/src/debug/java/com/lavacrafter/notes/pluginpoc/MathPluginPocViewModel.kt#L337)在插件未ready时只能走关闭时的草稿路径，正式保存依赖插件requestSave。文件位于宿主并不消除这种保存业务依赖。原P5把v7 importer分配给插件也不符合本轮目标。

修正：P5-A由宿主拥有文档/对象ID、持久化schema/codec、v7读取与映射、编辑命令、保存/草稿/revision/发布；插件只接受数学输入并计算。插件关闭/缺失时宿主也必须能正式保存。取消PluginMathDocument、requestSave/onSaveResult和向插件暴露的源写桥；现有SQLite事务能力保留为宿主本地实现。宿主不链接插件源/模块，持久化实现与计算服务解耦。

### R2 / 高：没有精确结果输出；Core替换只完成插件数值绘图

[MathCurveSampler.kt](../../app/src/main/java/com/lavacrafter/math/plugin/MathCurveSampler.kt#L60)将Core表达式交给UnaryNumerical，再返回Double；[CurveBatch.Point](../../../lava_plugin_api/math/src/main/java/com/lavacrafter/plugin/math/CurveBatch.java#L21)也只有Double x/y。数学AIDL没有精确求值请求/结果类型。[数值参照测试](../../../lava_note/app/src/androidTest/java/com/lavacrafter/notes/pluginpoc/MathPluginComputeDeviceTest.kt#L32)将1/3与1.0/3按误差比较，证明的是数值近似，不是有理数输出。保留原始字符串不等于计算并输出精确答案。

修正：P5-B先实现独立精确求值路径、最小中性精确结果DTO及宿主排版/持久化，验收分数、根式、Pi和超过2^53的大整数。精确结果、可选近似值和曲线采样分开。类型和Core evaluator必须在API24实际验证；不能凭受限初始化或Symja依赖存在就宣称CAS已完成。P6改为扩展覆盖/条件/定义域，不再承担当阶段首次输出精确结果。

### R3 / 高：真实工作区/embed尚未切换，宿主仍运行exp4j

宿主[app/build.gradle.kts](../../../lava_note/app/build.gradle.kts#L158)只在Debug消费数学扩展，生产仍有[exp4j运行依赖](../../../lava_note/app/build.gradle.kts#L202)；[MathExpressions.kt](../../../lava_note/app/src/main/java/com/lavacrafter/notes/math/MathExpressions.kt#L173)仍以ExpressionBuilder/buildExpression进行求值。已验证的是Debug最小编辑器和计算几何渲染入口，不是完整既有数学工作区/embed的生产迁移。

修正：P5-C逐条迁移函数/几何/构造/命中/标签/导出等计算消费者，保留宿主UI/renderer与本地坐标变换。无表达式级静默exp4j回退，P5出口移除宿主runtime exp4j；P8只做最终复查。不能以现有PoC通过声称整个应用已经替换引擎。

### R4 / 中：API混入编辑投影与持久化契约

[IMathPlugin.aidl](../../../lava_plugin_api/math/src/main/aidl/com/lavacrafter/plugin/math/IMathPlugin.aidl)依赖IDocumentHost、source和requestSave；MathEditorDraft带当前编辑器的自由点状态，DocumentEnvelope定义持久化信封。它们使插件依赖文档保存协议，而不是纯计算接口。基础/数学模块分离和独立能力版本本身正确，应保留。

修正：API只定义计算相关的中性输入/结果、状态、关联标识、传输codec和边界限制。保存桥及持久化信封移出API职责；几何点/约束只有参与数学计算时才作为参数传输，不传无关编辑器投影。取消接口时升级数学能力major，基础接口未变不提高基础wire。未发布PoC不增加长期兼容框架。当前AIDL仍是旧实现，未来契约尚未落地。

### R5 / 中：插件仍创建私有临时文件，不符合全部文件存储在宿主的严格边界

[MathPluginService.kt](../../app/src/main/java/com/lavacrafter/math/plugin/MathPluginService.kt#L134)在cacheDir写editor-draft，采样结果也在[cacheDir临时文件](../../app/src/main/java/com/lavacrafter/math/plugin/MathPluginService.kt#L168)输出。它们不是持久笔记，也通常会清理；但仍属于插件私有文件，不能笼统称所有文件都已在宿主。

修正：P5-A取消编辑投影；计算输出改用宿主创建的有界传输FD或无文件IPC，插件仅保留可重建计算内存，不增加插件数据库/笔记/缓存文件，也不为此提高minSdk。

### R6 / 中：旧计划先大规模迁移、后补精确语义，存在返工风险

原P5迁移完整文档与功能，P6才首次提供精确输出；同时还要求扩大插件LMATH和v7 importer。这样会先扩展Double/插件持久化模型，随后再重做，偏离用户重点。

修正顺序：**P5-A职责与计算契约 → P5-B精确结果最小全链路 → P5-C完整UI计算接入/v7/笔记生命周期 → P6精确语义扩展 → P7采样/求解扩展 → P8发布复查**。

## 可保留的成果

| 成果 | 保留方式 |
| --- | --- |
| 宿主原生输入/IME/手势/Canvas/PDF/预览与计算几何入口 | 继续在宿主完善真实工作区与embed，不另建插件编辑器；插件MainActivity只是安装验证入口，不是数学工作区 |
| PluginDocumentStore的SQLite事务、单写协调、草稿/回执/恢复测试 | 作为宿主本地存储复用，取消跨插件保存依赖；宿主控制模型/codec和ID |
| 基础API/独立数学模块、能力版本、调用方校验、FD预算/生命周期 | 保留传输边界，去掉编辑/持久化业务，不建设完整插件管理框架 |
| Symja Core依赖、受限数值采样、generation/缓存/stale/故障恢复 | 保留为计算基础；另补精确结果路径，不把Double曲线当精确答案 |
| API24既有147项JVM/26项设备记录 | 保留历史证据；新契约、精确输出和真实UI接入需重新验收，不重标旧结果 |

当前没有发现权威笔记数据库迁到插件：宿主[PluginDocumentStore](../../../lava_note/app/src/main/java/com/lavacrafter/notes/data/plugins/PluginDocumentStore.kt#L32)在宿主root建立数据库、控制revision；插件没有自己的权威文档数据库。差异主要在文档/保存业务的归属以及插件临时文件，而不是宣称已有真实笔记被搬到插件。真实v7笔记尚未迁移。

## 更新后的目标验收

1. 关闭/卸载插件后，宿主仍能打开、编辑并正式保存数学源、草稿、页面与embed布局；重开不丢失。未完成计算有明确状态。
2. 工作区和embed的输入、键盘/toolbox、选择/拖动/resize/旋转、多pane、Undo/Redo和显示/导出全在宿主；插件只处理数学语义/结果。
3. `1/3+1/6=1/2`、`sqrt(8)=2*sqrt(2)`、`sin(Pi/6)=1/2`、Pi/根式保留、`9007199254740993+1=9007199254740994`贯通Core→Binder→宿主显示→保存重开→导出，不经Double丢失精确性。
4. 原始输入、条件与精确/近似来源保留；数值采样只影响绘图投影，不能回写源；定义域/空洞不能被显示化简删除。
5. 宿主控制所有源、迁移、ID、结果缓存、备份与文件；插件无存储/保存接口；API不求值、不存储。P5退出时生产无exp4j。

本轮修改范围仅为架构、计划和协议说明；运行时代码中的上述偏差**仍然存在，等待P5-A/B/C实施**。未运行新的构建/数学/设备测试，原检查点结果不作为本轮新增验证。

## P5-A实施跟进

本文件以上内容为审查基线事实。后续P5-A已删除插件保存/文档/ID分配与临时文件路径，API移除持久化信封和编辑投影，宿主直接提交SQLite并管理独立存储租约。旧源/草稿由宿主升级，既有v7读取仍在宿主；真实转换在P5-C。精确输出R2与生产exp4j替换R3仍未完成，分别属于P5-B/C；[P5-A验收已通过](../validation/phase-05a/README.md)，原历史发现及未完成的P5-B/C边界仍保留。
