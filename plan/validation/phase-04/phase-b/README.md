# P4-B：通用能力与正式文档保存完成记录

后续目标审查：本文件保留当时实现与测试事实，不是最终职责规范。插件文档codec/ID/保存参与和私有临时文件已被判定需在P5-A移除，精确结果在P5-B先行验收；详见[审查](../../../reviews/2026-11-08-goal-alignment.md)。原测试结论不扩展为这些新目标已完成。

日期：2026-11-08。前置 [P4-A](../phase-a/README.md) 已先完成；P4-B 随后实施。当前仅维护 API24 运行与验收，compileSdk/targetSdk37 作为独立编译配置保留。[实际源码引用](build-refs.json)、[构建边界](contract-boundaries.json)、[SDK元数据](sdk-metadata.json)。插件 SHA 为实现提交；本记录/平台清理为后续文档提交。

## 实现与 API 维护边界

- `:api` 是通用基础模块：基础 wire3/0、无副作用版本查询、可选 capability Binder、身份和通用文档桥；没有数学类型、应用包名或 Core。`:math` 独立拥有数学接口、版本1/0、编辑投影/曲线DTO。制品均为0.3.0-poc.1，尚未远程发布。
- 基础 wire 拒绝旧1/2；未知 capability、错误major、超出服务端的最低minor需求均返回不支持。失败握手不使其他 pane 失效。base-only Echo 测试证明新插件无需依赖数学模块，两只 AAR 实际导出公开 AIDL。
- LMATH/1 由插件解释：稳定 document/object UUID、原始表达式、real 定义域、approximate 自由点。未知字段/对象/定义域/版本及隐式 JSON 类型转换明确拒绝；不序列化 Core IExpr。只保存最小表示，不宣称已支持完整 v7/多页/几何。
- 宿主 main 源 `PluginDocumentStore` 使用 SQLite：源BLOB、revision、回执在同一事务提交。PERSIST journal + synchronous FULL 实际读回2；API24不支持的EXTRA配置已替换，不提高系统版本。FD staging可丢弃，不另建多文件指针。生产路径约定在 `NoteContentFileStore.pluginDocumentsDir`，本阶段只接入隔离 Debug 合成根目录。
- 单写 lease 跨同进程多个 store 实例互斥；FD事务绑定lease/session。UUID幂等回执、baseRevision冲突检查、持久草稿及单调编辑序号避免重复发布和旧结果覆盖新输入。成功UI核对宿主回执；离线关闭只确认草稿持久化。第二写者明确占用，重新连接后重试。
- Release/Profile有意包含通用API/存储，但不包含数学扩展、PoC Activity或Core；插件APK含Core、不含exp4j，宿主无Core。生产数学入口仍使用旧路径，P5/P8才切换。

## 已执行验证

| 范围 | 结果 |
| --- | --- |
| 宿主定向 JVM | 141 tests / 26 suites，0失败/错误/跳过 |
| 基础 API JVM | 4 tests / 2 suites，base-only capability与通用信封 |
| 插件 codec JVM | 2 tests，稳定ID往返与未知/畸形内容拒绝 |
| API24 常规 instrumentation | 24通过：5编辑/保存/离线草稿、3Core/FD/杀插件、2渲染、2真实SQLite配额/lease、12既有数学回归 |
| API24 杀宿主恢复 | 2独立新进程断言通过；另有2次预期主动进程终止，不计为成功测试 |
| 构建/静态检查 | Debug、AndroidTest、Profile、Release；API/math与插件lint；Profile/Release隔离和AAR/APK边界检查通过 |

147项JVM为定向检查，不等于全仓测试通过。设备为 AOSP x86_64 API24模拟器，相关设置已恢复；软件stylus注入不等于物理笔体验。结果见各JSON、[常规原始输出](api24-final-tests.txt)和[恢复输出](api24-recovery/summary.json)。

提交前杀宿主：新事务不发布，重开为revision1；提交后、ACK前杀宿主：重开为revision2，再次finalize仍返回2。两者草稿均恢复、旧lease/staging清理。真实 `max_page_count` 配额造成 SQLITE_FULL 后源/回执仍为上次成功值；这不是填满设备分区的试验，也没有做物理断电。损坏/错误hash/schema/identity、旧base、重复请求不匹配、撤销后仍打开的FD以及竞争写者均覆盖。SQLite持久性仍依赖平台fsync/存储语义，见API协议参考。

API24 重复执行暴露的清理竞态已修复：测试不再在旧 ViewModel 的后台关闭完成前删除测试数据库目录；通过明确的 `storageClosed` 完成结果等待关闭，不用延迟或吞掉失败来跳过断言。

500个采样请求只收到最终回调1次，FD 50→50。当前Debug合成场景绘制50次28.7ms，对照旧缓存renderer11.7ms；导出约152ms。此处初次编辑器RTT不是冷引擎保证，不宣称绘制加速。PDF1.4、0个图像XObject、46个路径描边操作，实际PdfRenderer曲线断言通过并目视复核。工作区/Canvas/预览/PDF和指标保存在 `api24/`。

## 重复验证入口

三个仓库共享同一 composite build 输出目录，按 **API → plugin → note** 串行构建，避免多个Gradle进程竞争API生成目录。先构建API的`:api:testDebugUnitTest :api:assembleRelease :math:assembleRelease`，插件的`:app:testDebugUnitTest :app:assembleDebug :app:lintDebug`，然后宿主Debug/AndroidTest和相关定向JVM。

常规设备过滤器仅包含：MathPluginPocDeviceTest、MathPluginComputeDeviceTest、MathPluginRenderingDeviceTest、PluginDocumentRecoveryDeviceTest的`realQuotaAndCorruptStagingPreserveSource`/`competingWriterAndRevokedFdCannotPublish`两方法，以及math包下三个既有设备类。使用既有设备设置helper安装同签名APK并恢复设置；常规类不要包含恢复类的kill方法。

宿主可重复工具（已安装匹配Debug与测试APK后）：

```powershell
python tools/math-plugin/run_document_recovery.py --serial emulator-5558 --output build/math-plugin-p4/api24-recovery
python tools/math-plugin/verify_contract_boundaries.py --output build/math-plugin-p4/contract-boundaries.json
```

恢复脚本在运行前强制核对API24；四个子调用顺序为kill-before、verify-before、kill-after、verify-after。两个kill的instrumentation进程退出是预期行为，随后的独立断言才建立通过结论。

## 平台清理与 P5 接续

按用户要求，P4 的12个 API37专用样本/结果已从版本库移除，保留API24；本地忽略目录保留退役备份。未删除共享测试、基础API、宿主其他功能兼容分支或编译SDK配置；P0–P3历史记录不改写。逐文件清单见[清理审计](platform-scope-audit.json)。

[既有源保全](original-source-preservation.json)：测试前已有13个数学源/placement文件均未改变；私有备份不入库。本阶段没有转换真实笔记。

下一步[P5](../../../phase-05-feature-migration.md)：扩展完整数学schema/模型与v7导入；接入真实多pane/branch placement；复制、回收站、恢复、备份必须关闭或一致快照SQLite。source-before-placement当前以合成回调验证，placement失败可留下未引用源，不留下指向未提交源的引用。完整产品流程与物理笔验收不能用本阶段合成测试替代。
