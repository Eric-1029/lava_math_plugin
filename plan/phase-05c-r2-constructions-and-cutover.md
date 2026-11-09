# C2-R2：数学构造、约束与生产切换收尾

状态：待执行，依赖[C2-R1](phase-05c-r1-function-geometry.md)。这是C2剩余两项中的第二项，不转移到P6。[C2总计划](phase-05c-production-migration.md)。

## 执行顺序

R1接续代码核查：MathRendering、MathOverlayView、MathModels和MathTouchRouter已消费宿主准备几何；旧MathSampling仍被MathGeometry的构造辅助路径使用，MathConstruction的旧函数重建分支也仍解析表达式。这些遗留调用属于本文件的构造/约束与依赖重算，删除exp4j前必须逐项切换。现有交互吸附为宿主网格/整数及点线锚点；函数投影/约束求解按本文件迁移，不新增假设中的函数吸附功能。

1. 对照MathConstruction、MathGeometry与MathIntersections的实际操作定义有界数学请求：点/线/圆、方向、角度、搜索范围、约束与变换；API不传widget、样式、文档、Undo或源文件DTO。先math契约，再插件Core，再宿主。
2. 插件负责交点/零点/极值、几何构造及约束求解；新精确输入保留数学来源，旧Double只表示近似数据，不能猜测分数。需要精确结构时显式协商格式，不把新节点发给旧消费者。
3. 宿主创建、设置、拖动约束和依赖重建异步等待匹配结果，再把数学输出映射回稳定对象；原文草稿、显式提交、Undo/Redo及共享源由宿主独立管理。新结果不能覆盖较新输入或反向制造编辑。
4. 六个精确例子进入真实工作区/embed源、重开和导出：分数、根式、常量、超出Double整数精度的结果与近似/失败状态分别检查。
5. 全部调用点切换后删除旧解析/求值分支和宿主runtime exp4j依赖；保留纯坐标/排版/UI代码，不能用同步Binder代理或自动旧引擎回退替换旧Expression。
6. 执行API → 插件 → 宿主联合回归，核查职责、版本与实际APK/AAR；更新总架构和验收记录。

## 出口

- [ ] 数学构造/约束与依赖重算迁移，快改/取消/失败不会提交错误对象。
- [ ] 真实源及冷输出保留精确结构、近似来源、稳定身份和显式状态。
- [ ] main/runtime不含exp4j，生产draw/hit无CAS/IPC；API无Core/文档，插件无UI/存储。
- [ ] 定向JVM、API24双APK联合验收通过，说明未覆盖项。

R1和R2都通过才结束C2；随后仍需C3的完整交互/生命周期及API24物理笔验收，不能直接开始P6。
