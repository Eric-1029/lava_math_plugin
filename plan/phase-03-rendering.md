# P3：批量计算与宿主渲染接入

状态：待执行。前置：[P2](phase-02-apk-poc.md) 通过。下一阶段：[P4](phase-04-document-save.md)。

目标：把计算插件返回的有界表示接入现有数学工作区、笔记 Canvas、缓存、缩略图和 PDF。UI 与 renderer 均留在宿主。

## 仓库执行顺序

1. `lava_plugin_api`：按实际样本定义曲线/几何/标签结果、源 revision、viewport、精度预算、generation 和错误；大结果使用 FD，不暴露引擎内部类。
2. `lava_math_plugin`：实现对应后台批量计算与取消；输出稳定数学坐标、断点/未定义态，限制复杂度、结果尺寸与在途任务。
3. `lava_note`：在后台校验和解码结果，建立有容量上限的缓存；UI 发布前再核对修订和 generation。
4. `lava_note`：使用同一 renderer/计算表示验证主 Canvas、位置/缩放/旋转、缩略图与 PDF 最小样本。测试内容保持隔离，正式迁移留在 P5。

## 验收门槛

- [ ] viewport、坐标变换、精度和曲线断点正确，不让宿主重新解释表达式。
- [ ] 多嵌入及缩放桶的计算复用正确；Canvas draw/hit testing 热路径无 IPC、文件 IO 或 CAS。
- [ ] 缓存有限、任务可取消、过期结果拒绝发布。
- [ ] 插件失效仍显示最后完成结果并明确 stale，无结果时占位不遮挡其他笔迹。
- [ ] 缩略图和 PDF 包含数学内容，超时/失败策略明确，实际输出格式经过验证。
- [ ] 在同设备/variant/场景下记录 UI 响应、计算延迟、内存和导出耗时。

插件不负责最终绘制；本阶段不建设 SurfaceControlViewHost 或图块 renderer 服务。正式保存和 v7 迁移仍分别由 P4/P5 验收。
