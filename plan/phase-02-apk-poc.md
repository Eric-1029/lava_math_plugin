# P2：最小双 APK PoC（Go/No-Go）

状态：待执行。前置：[P1](phase-01-host-sdk.md) 通过。下一阶段：[P3](phase-03-rendering.md)。

目标：用最小公式编辑页验证独立 APK 在宿主 pane 内的实际交互效果。使用宿主持有的独立测试文档，不读取或改写正式笔记。

## 仓库执行顺序

1. `lava_plugin_api`：建立可编译 Android AIDL library。只实现最小握手、会话、attach/resize/detach/close、保存往返和错误/断连回调；明确线程、FD 与 Surface 的释放责任。PoC 契约标记为试验版本，不宣称完整 v1 已稳定。
2. `lava_math_plugin`：建立 minSdk 30 的独立 Android APK、受信 Service 和独立调试 Activity。接入同一 API 版本，先在自身 Activity 验证小型公式输入、简单曲线与拖动。
3. `lava_math_plugin`：通过 `SurfaceControlViewHost` 提供同一编辑页，完成 Compose owners、焦点、尺寸/密度、同层浮层和资源释放。
4. `lava_note`：在开发入口接入 API、显式绑定与 `SurfaceView` 容器。宿主管理测试文档，通过 FD 完成读取和保存，提交确认后才显示保存成功。
5. 两个 APK：核对调试签名、权限声明、可信包/证书/UID 验证；按下列项目联调，记录实际 API 制品版本和各仓库 SHA。

两个应用只编译依赖 API。独立调试 Activity 用于先检查插件自身 UI，原位嵌入是否成立必须回到宿主 pane 验证。

## 验收门槛

- [ ] 确认两个 APK、两个应用进程，通过 Binder 交互。
- [ ] 宿主 pane 内可输入和修改公式、显示简单曲线、拖动对象，触控与触控笔可用。
- [ ] IME 弹出/收起、焦点切换、同层浮层、返回和关闭无异常。
- [ ] 旋转、分屏、pane resize、前后台和重新 attach 不泄漏或留下失效 Surface。
- [ ] 测试文档编辑 → 宿主确认保存 → 关闭/重开后内容一致。
- [ ] 杀死插件后宿主仍可操作；断连有明确状态，重新连接可恢复最后已保存测试文档。
- [ ] 错误签名/协议不兼容不会获得测试文档 FD。
- [ ] 先完成可用真机的效果验证，再在 API 30 完成宿主启动、远程 UI、输入/保存/重连；这是进入 P3 前的完整门槛。API 30 环境缺失时标记 P2 部分通过，不能用 API 37 结果代替最低版本兼容结论。

## 阶段边界

不搬完整数学工作区，不接 Symja，不做 v7 导入、LMATH 正式写入、真实笔记迁移或每个 widget 的远程 Surface。测试文档保存只证明链路可用，正式事务耐久性在 P4 验收。

显示出远程画面只是中间结果。输入、交互、保存或故障恢复未通过时，留在 P2 修正方案并更新架构；不进入 P3/P4。

自动注入 stylus 事件、Compose 语义输入和物理 S Pen/实际 IME 分别记录。自动化通过只证明相应软件路径，物理笔 hover/pressure 和实际输入法交互保留人工验收项。
