# P3：批量计算与宿主渲染接入

状态：执行中。前置：[P2](phase-02-apk-poc.md) 通过。下一阶段：[P4](phase-04-document-save.md)。

目标：在 minSdk 24 下，让独立插件返回有界数值几何，宿主既有工作区 renderer、主 Canvas、预览与 PDF 只消费完成结果。本阶段使用隔离合成内容；正式工作区的默认切换和真实笔记迁移在 P4/P5，不提前实施。

## 仓库执行顺序

1. `lava_plugin_api`：将试验协议升级为 `0.2.0-poc.1`，定义曲线批次的输入 hash、源 revision、engine version、viewport、预算、generation、显式断点及计算耗时；FD 严格限制长度和点数。当前只扩展实际使用的单曲线能力，不预建完整 AST/几何框架。
2. `lava_math_plugin`：先接入正式 `org.matheclipse:matheclipse-core:3.2.0` 并移除插件 exp4j，核对实际传递依赖及 API 24 兼容性；输入只解析一次，经受限纯函数验证后复用数值求值器，不在循环反复运行字符串 CAS，不主动使用动态编译。然后后台定额采样，输出数学坐标、未定义态与连接标志；有界合并等待请求，取消旧 generation，关闭被替换 FD。P3 验证基本奇点，完整自适应/参数/隐式曲线在 P7。
3. `lava_note`：使用表达式 hash/revision、engine、viewport/精度桶作为几何缓存键；限制条目/字节/在途任务。读取、解码及 Path 构建在后台，发布时再次核对会话和 generation，给过期结果关闭 FD。
4. `lava_note`：为既有 `MathWidgetRenderer` 增加已完成几何输入，贯通 `MathOverlayView`、`CanvasDocumentContentView`、`NotePdfPagePainter` 与 `NotePreviewGenerator`；样本命中只使用结果，不再解释表达式。以合成嵌入验证位置、缩放、旋转与多嵌入复用。
5. 双 APK：验证编辑、缓存命中、断开/stale、重连、导出及内存/延迟；在 API 24 与目标真机运行。导出只接受当前完成结果，缺失/过期时明确失败并要求重算，不等待无限期 IPC，也不偷偷导出旧图。

## 验收门槛

- [ ] 插件实际使用 Symja Core，直接/传递依赖均无 exp4j，不因兼容失败抬高 minSdk 或悄悄回退旧引擎；记录 API 24 初始化、语义、冷启动、体积和 PSS。

- [ ] viewport、坐标变换、Float64、未定义点与基本断点正确，宿主不重新解释表达式。
- [ ] 多嵌入与精度桶复用正确；新增结果的 draw/hit testing 热路径无 IPC、文件 IO 或 CAS。
- [ ] 缓存有限、等待队列有界、任务可取消；确定性覆盖乱序结果拒绝发布。
- [ ] 插件失效仍显示最后完成结果并明确 stale，无结果时占位不遮挡其他内容。
- [ ] 真实工作区渲染组件、主 Canvas、PNG 预览与实际 PDF 解码均包含数学内容；导出缺失/过期策略经过验证。
- [ ] 在同设备/variant/合成场景下记录 UI/命中响应、IPC/计算延迟、内存和导出耗时，不以微场景代替完整产品性能。
- [ ] API 24 与目标真机定向测试通过，并保留 P2 输入/保存/重连回归；记录物理笔等未测项。

插件不负责最终绘制，不使用远程 Surface。API 仍为试验协议；同时升级两个应用，不为未发布的 PoC 维护多套兼容实现。正式保存和 v7 迁移仍分别由 P4/P5 验收。
