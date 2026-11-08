# P3 收尾检查点：Symja Core 与宿主渲染（部分完成）

日期：2026-11-08。按用户要求结束本轮实现，剩余工作统一交给 [P4-A](../../phase-04-document-save.md)。**当前不是完整技术 Go，不宣称 P3 全项通过，也不开始真实笔记迁移。**

## 已形成的实现

- 三个模块 minSdk 24；compileSdk/targetSdk 37。试验 API 为 `0.2.0-poc.1`，wire major 2，两端须一起更新。
- API 返回有界曲线批次：输入 hash、revision、engine、viewport、Float64、连接标志和计算耗时；64 KiB/2048 点上限。
- 插件改用 `org.matheclipse:matheclipse-core:3.2.0`，插件直接/传递依赖及 Debug APK 均无 exp4j。宿主旧数学工作区仍使用原路径，留待 P5/P8 迁移/删除，不能称为宿主已完全替换。
- Core 每个批次解析一次，使用 `UnaryNumerical` 复用数值求值；工作线程绑定/清理 EvalEngine。当前仅开放有界的算术、常量和三角/指数/对数等纯函数，不执行任意脚本，不主动调用动态编译。
- 插件最多四个会话，每个会话保留一个待采样请求，替换旧 FD；宿主有 8 条/估算 1 MiB LRU、viewport/精度桶与 publication 检查，绘制与命中只消费完成几何。
- 已为 `MathWidgetRenderer`、`MathOverlayView`、`CanvasDocumentContentView`、PDF painter/exporter 增加完成结果入口；预览通过既有 painter 验证。缺少或过期的显式结果不允许 PDF 静默回退，断连时可显示 stale。

以上是实现范围，不代表对应设备门槛已经全部通过。原生 Debug 验证入口保持与正式笔记隔离。

## 实际验证

| 项目 | 当前结果 |
| --- | --- |
| 定向 JVM | 24 个 suite，134 tests，0 failures/errors/skipped |
| 宿主 Debug 与 AndroidTest | 构建通过 |
| 插件 Core Debug APK | 构建通过，20,749,547 bytes，最低 API 24；DEX 含 Core、不含 exp4j |
| 宿主 Profile/Release | 构建及已有隔离任务通过；额外 DEX 检查无 PoC API/Core |
| API 24 新增渲染测试 | 2 tests，1 passed / 1 failed，9.247 s |
| API 37 当前 Core 链路 | 未执行 |
| 当前 Core 下 P2 四项输入/保存回归 | 未重跑 |
| 完整性能/PSS/GC | 未完成，设备用例在 metrics 写入前失败 |

[JVM 摘要](jvm-summary.json)、[设备摘要](api24-core-numeric-summary.json)、[原始测试输出](api24-core-numeric-tests.txt)、[APK 元数据](artifact-metadata.json)、[构建源码 SHA](build-refs.json)。源码已存在于三个仓库的 Stage commit，本次收尾不改写这些提交；后续文档提交单独记录交接。本轮没有执行 push。

通过的 API 24 用例是 `undefinedPointsAndBasicPolesHaveExplicitSegmentBreaks`，覆盖 `1/x`、`sqrt(x)`、`tan(x)` 的未定义点和基本断点。该结果不证明完整自适应采样或全部 Core 函数可用。

失败用例 `sharedGeometryReusesCacheRendersAllOutputsAndSurvivesPluginDeath` 到达第 121 行：`bluePixels(preview) > 50` 未满足。其前面的缓存复用、多嵌入、工作区/Canvas 曲线像素和几何命中断言已执行；整个用例仍计失败。生成 PDF/预览文件后，预览断言失败，所以其后的 PDF 解码、强停/重连、性能 JSON 均没有完成，不能报通过。

优先排查线索：`NotePdfPagePainter.drawPdfAndInkPage` 的数学调用为 `embedOnly=false`，而该合成 fixture 使用 EMBED。这里只记录代码线索，不把未经重跑验证的推断当成已确认修复。

API 24 模拟器收尾时已停止，当前没有拉取到可共享的 PNG/PDF 证据；P4-A 必须重跑并拉取样本。原始失败 logcat、构建日志与私有备份保留在宿主忽略目录 `build/math-plugin-p3/`，不提交设备私有数据。

## Core 兼容边界

首次使用默认 Core 全量初始化时，API 24 在图形模块 ObjectMapper 初始化路径因 Jackson 引用 `java.lang.BootstrapMethodError` 而崩溃。没有提高 minSdk、降级 Jackson、添加平台假类或回退 exp4j。

当前使用公开 `Config.BUILTIN_FUNCTION_INIT`，在首次 F/S 初始化前只注册 Arithmetic、PredicateQ、AttributeFunctions、ConstantDefinitions、ExpTrigsFunctions；禁用 JMX，然后初始化 Core。这个受限模式已到达上述 API 24 测试断言。它没有初始化 Core 图形/JSON/完整符号 CAS，也不证明这些未使用路径可在 API 24 运行。研究建议的 N evaluator 是否需要注册，留待 P4-A 按实际数值路径验证；当前未额外注册。

参见 [固定发布源码/POM 核对](../../research/symja-core-review.md)。Core 3.2.0 自身有 Janino/JavaPoet 等传递依赖，不把“只声明 Core”误称为没有这些依赖。使用 NIO desugaring 2.1.5；打包时合并 LICENSE/NOTICE 与服务声明，四份 XSD 在确认内容哈希相同后 pickFirst，移除 JAR 签名元数据。没有盲目排除 Core 依赖。

## 数据、剩余与下一步

真机 Debug 数据在测试前已本地备份；本轮仅在 API 24 模拟器安装当前 APK。收尾时再读取真机已有数学源/嵌入文件，13 份全部存在且 SHA-256 未变，见 [不含私有路径的摘要](existing-math-data-summary.json)。

P4-A 是唯一的剩余工作清单：修正缩略图失败并完成 PDF/故障恢复后半段；补 Core 独立数值参照、受限初始化边界、实际取消/FD 压力；按后续平台决策只在 API24 重跑 P2/P3 及既有数学回归；补真实输出样本和冷/热性能。全部完成后才能进入 P4-B 正式文档事务。

P6 已改为在 Core 上深化精确/符号能力，P5/P8 分别迁出和清除宿主 exp4j；不再把是否采用 Symja 留到后续选择。物理笔人工体验、完整多 pane/分屏、全量主题/字体矩阵仍按后续计划验收。

后续决策：API37 专项已退出维护；表中的当时未执行状态是历史事实，不再构成 P4 门槛。P4 使用 API24 验收，见当前计划。
