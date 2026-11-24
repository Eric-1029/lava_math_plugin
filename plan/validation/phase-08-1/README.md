# P8-1：固定API版本、协议与签名

日期：2026-11-23。范围见[P8计划](../../phase-08-release.md)的仓库执行顺序第1步，以及第2、3步中的版本与签名。**API制品、插件与宿主依赖固定为`1.0.0-alpha.1`；发布协议写成一页（[lava_plugin_api docs/PROTOCOL.md](../../../../lava_plugin_api/docs/PROTOCOL.md)），并用冻结测试锁定线协议；插件release用宿主的release密钥签名。线协议（base 3/0、math 2/9）、格式与engine不变。**

## 版本

| 项 | 值 |
| --- | --- |
| lava_plugin_api | `365fa12`：`com.lavacrafter.plugins:api` 0.5.0-poc.1 → **1.0.0-alpha.1**；`com.lavacrafter.plugins:math` 0.13.0-poc.1 → **1.0.0-alpha.1**；新增`docs/PROTOCOL.md`与`MathContractFreezeTest` |
| lava_math_plugin | versionName **1.0.0-alpha.1**（versionCode 1），依赖math 1.0.0-alpha.1；release签名配置 |
| lava_note | `feat/math-plugin-migration` `c6c42771`：依赖math 1.0.0-alpha.1（versionName 1.0不变）；边界脚本接受已签名的release APK |

## 内容

- **exp4j**：插件与宿主代码中没有exp4j（只剩注释与边界脚本的断言），边界脚本对6个APK断言不含`net/objecthunter/exp4j`。
- **协议一页**：制品与线协议版本、所有权、信任（signature级绑定权限、同构建类型配对、release插件须用宿主release密钥）、14个方法按能力次版本与通道列出、可选能力规则（宿主只调用协商到的次版本以内的方法，缺能力时降级为“不支持”或数值答案而不丢数据，旧插件是受支持的配置）、输入方言与上限、错误语义（READY/UNSUPPORTED/TIMEOUT，MathResult1六种状态，传输错误经回调，宿主校验会话/代/哈希/修订/engine/参数，15秒期限，engine键不同即过期）。逐格式细节与历史仍在`PROTOCOL_POC.md`。
- **冻结测试**`MathContractFreezeTest`（4项）：base 3/0、math 2/9；`IMathPlugin`14个方法的事务号按顺序、`IMathEvents`4个回调的事务号；三个AIDL接口全部方法签名；10种blob格式号、MathResult状态枚举、各结果状态码与方向/曲线类型码。任何一项改变即失败（需要新主版本）。
- **签名**：宿主的`BIND_LAVA_PLUGIN`是signature级，插件release读取与宿主相同的本地文件（`~/.android/release-signing.properties`与`my-release-key.jks`，不提交）；文件不存在时与宿主一样输出未签名APK。本机文件存在：插件与宿主release的签名证书SHA-256相同（`9c8e8590…`）。

## 结果

| 检查 | 结果 |
| --- | --- |
| api `test assembleRelease lint` | 34/34（新增4），lint 0错误，两个AAR |
| plugin `testDebugUnitTest lintDebug assembleDebug/Profile/Release` | 72/72，lint 0错误；release已签名 |
| note `testDebugUnitTest assembleDebug/Profile/Release` | 2323/2323 |
| 边界脚本 | 通过（插件release为已签名APK） |
| 真机（Debug配对） | `MathPluginComputeDeviceTest`、`MathDerivativeDeviceTest`、`MainActivityMathKeypadE2eTest` 通过 |

## 未做（P8后续步骤）

- 插件依赖/NOTICE/源码对应关系与许可核对（第2步）。
- 宿主复查与发布验收：release双APK的安装/升级/卸载/重连、旧笔记迁移、备份恢复（第3、4步）。在真机上安装release宿主会升级手机上已安装的正式版应用及其真实笔记，执行前需用户确认。
