# C2-R2：数学构造、约束与生产切换收尾

状态：进行中（R2-1函数求解与exp4j删除已实现，见下方进展），依赖[C2-R1](phase-05c-r1-function-geometry.md)。这是C2剩余两项中的第二项，不转移到P6。[C2总计划](phase-05c-production-migration.md)。

## 执行顺序

R1接续代码核查：MathRendering、MathOverlayView、MathModels和MathTouchRouter已消费宿主准备几何；旧MathSampling仍被MathGeometry的构造辅助路径使用，MathConstruction的旧函数重建分支也仍解析表达式。这些遗留调用属于本文件的构造/约束与依赖重算，删除exp4j前必须逐项切换。现有交互吸附为宿主网格/整数及点线锚点；函数投影/约束求解按本文件迁移，不新增假设中的函数吸附功能。

1. 对照MathConstruction、MathGeometry与MathIntersections的实际操作定义有界数学请求：点/线/圆、方向、角度、搜索范围、约束与变换；API不传widget、样式、文档、Undo或源文件DTO。先math契约，再插件Core，再宿主。
2. 插件负责交点/零点/极值、几何构造及约束求解；新精确输入保留数学来源，旧Double只表示近似数据，不能猜测分数。需要精确结构时显式协商格式，不把新节点发给旧消费者。
3. 宿主创建、设置、拖动约束和依赖重建异步等待匹配结果，再把数学输出映射回稳定对象；原文草稿、显式提交、Undo/Redo及共享源由宿主独立管理。新结果不能覆盖较新输入或反向制造编辑。
4. 六个精确例子进入真实工作区/embed源、重开和导出：分数、根式、常量、超出Double整数精度的结果与近似/失败状态分别检查。
5. 全部调用点切换后删除旧解析/求值分支和宿主runtime exp4j依赖；保留纯坐标/排版/UI代码，不能用同步Binder代理或自动旧引擎回退替换旧Expression。
6. 执行API → 插件 → 宿主联合回归，核查职责、版本与实际APK/AAR；更新总架构和验收记录。

## 出口

- [ ] 数学构造/约束与依赖重算迁移，快改/取消/失败不会提交错误对象。（函数零点/极值/交点部分已迁移；纯坐标构造的精确结果未做）
- [ ] 真实源及冷输出保留精确结构、近似来源、稳定身份和显式状态。
- [x] main/runtime不含exp4j，生产draw/hit无CAS/IPC；API无Core/文档，插件无UI/存储。（2026-11-11，边界脚本对6个APK验证）
- [ ] 定向JVM、API24双APK联合验收通过，说明未覆盖项。（用户于2026-11-11改为只做真机、不做API24专项；见验收记录）

## R2-1进展：函数求解与exp4j删除（2026-11-11）

[验收记录](validation/phase-05c-r2-1/README.md)。

- API：math能力2/4、制品0.8.0-poc.1追加`solveGraphs`（事务9），复用plot lane/onEvaluated/cancel；GraphSolve1请求/结果格式与界限见[协议](../../lava_plugin_api/docs/PROTOCOL_POC.md)。原8个事务、GraphResult1/ScalarBatch1/MathResult1/CurveBatch2及基础wire3/0不变。
- 插件：MathGraphSolver沿用宿主原有采样/二分/残差最小化/极值细化与圆容差规则，改由Core求值；与evaluateGraph共用原文解析。每题≤1024、每批≤4096个候选，超出为Unsupported而非截断；批次共享0..2000ms预算。
- 宿主：MathGeometry/MathConstruction改为向`MathGraphSolver`同步查表，只发送数学问题（函数原文、轴范围、线/圆参数），保留范围计算、线表示过滤、最近候选与全部存储。MathConstructionSolver按内容缓存Ready/Unsupported，超时和传输失败不缓存。编辑器与工作区预览等待匹配当前请求的答案后才可创建；依赖重算缺答案时保持原对象，页面120ms合并后后台求解再重建；超时/插件缺失时保留原依赖对象，只有确定结果才按原规则删除。
- 删除：宿主exp4j依赖、MathExpressions的旧解析/求值、MathSampling旧采样器、函数根查找器及无用的createFunctionPageWidget；函数构造只接受插件解释过的输入。Profile的math-graph-zoom场景改测插件graph路径。
- 未做：纯坐标构造（中点、平行、切线等）的精确结果与六个精确例子进入正式源/重开/导出；约束仍为宿主坐标投影。

R1和R2都通过才结束C2；随后仍需C3的完整交互/生命周期及API24物理笔验收，不能直接开始P6。
