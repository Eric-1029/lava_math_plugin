# P8-2：插件许可、声明、源码对应与最低系统

日期：2026-11-23。范围见[P8计划](../../phase-08-release.md)仓库执行顺序第2步（升级到固定API、release构建与签名已在[P8-1](../phase-08-1/README.md)完成）。**按APK实际打包的59个运行时模块核对许可并生成第三方声明；APK此前不含GPL-3.0与LGPL-3.0全文、插件界面也没有任何许可或源码说明，现在随APK附带许可全文、第三方声明与源码说明，并在插件界面显示许可、源码仓库与构建所用的确切提交。发现一个分发前必须由用户处理的问题：两个源码仓库都是私有的。**

## 版本

| 项 | 值 |
| --- | --- |
| lava_plugin_api | `70b2dfa`：全部32个源文件加`SPDX-License-Identifier: Apache-2.0` |
| lava_math_plugin | `tools/third_party_notices.py`；`app/src/main/assets/licenses/`（声明、源码说明、4份许可全文）；`LICENSES/`（GPL-3.0-only、LGPL-3.0-only、LGPL-2.1-only、Apache-2.0与`third-party/`10个上游许可）；`NOTICE`；`MainActivity`许可与源码页；BuildConfig源码提交；测试与清单的SPDX |
| lava_note | `feat/math-plugin-migration` `59883622`：`MathPluginLicenseScreenDeviceTest` |

## 许可核对

- **插件自身**：GPL-3.0-only（所有源文件、测试、清单与脚本都有SPDX标记）；从lava_note改写的输入翻译器保留Apache-2.0声明（Copyright 2026 Muchen Jiang）。
- **Symja**：`matheclipse-core/-parser/-external` 3.2.0的POM与此前的[源码审查](../../research/symja-core-review.md)一致，为**LGPL-3.0**（不是GPL）；GPL-3.0的插件可以与之组合，须随附LGPL-3.0与GPL-3.0全文并提供重新构建的方式（见源码说明）。`matheclipse-external`内嵌的Cream、Tablesaw（Apache-2.0）、Baeldung片段（MIT）与SnuggleTeX的许可文件随jar进入APK。
- **运行时依赖**（release运行时类路径，未混淆，全部打包）：59个模块——Apache-2.0 39、BSD 9、MIT 4、LGPL-2.1 3、LGPL-3.0 3、GPL-2.0加Classpath Exception 1。双许可模块选用与GPL-3.0兼容的一方：jgrapht（LGPL-2.1，而非EPL-2.0）、Paguro（Apache-2.0，而非EPL-1.0）、jakarta.annotation（GPL-2.0加Classpath Exception，而非EPL-2.0）。**没有与GPL-3.0不兼容的组件。**
- **版权声明**：24个模块的jar自带许可/声明文件，逐字收入；11个MIT/BSD模块的jar与源码jar都不带许可文件——取项目在对应发布标签上的LICENSE（kryo、minlog、reflectasm、ascii-table、pebble、antlr4-runtime、choco-solver、janino/commons-compiler，记录来源URL），apfloat标签上没有LICENSE、automaton不在GitHub，取其源文件头中的完整许可，存入`LICENSES/third-party/`。其余Apache/LGPL模块按许可名引用随附全文。

## 随APK分发的内容

- `assets/licenses/THIRD_PARTY_NOTICES.txt`（约424KB）：每个模块的坐标与版本、POM声明的许可（双许可注明选用）、项目URL、模块自带的许可/声明文件与上游许可原文。由`tools/third_party_notices.py`从release运行时类路径生成（跟随父POM取许可）；`--check`在依赖或许可文件变化而未重新生成时失败。
- `GPL-3.0-only.txt`、`LGPL-3.0-only.txt`、`LGPL-2.1-only.txt`、`Apache-2.0.txt`，以及`SOURCE.txt`：完整对应源码的位置（插件仓库与构建提交、协议库仓库、各模块的Maven坐标与Symja源码）与如何带修改重新构建（含替换Symja）。
- 插件界面（原先只有标题与“打开 lava_note”）：版本、许可说明（GPL-3.0-only、无担保、Symja为LGPL-3.0）、两个源码仓库与**构建时的确切提交**（Gradle注入`SOURCE_COMMIT`/`API_SOURCE_COMMIT`，工作区有未提交改动时带`-dirty`），以及打开源码说明、第三方声明与四份许可的按钮。长文本按段分块用ListView显示（单个TextView排版424KB要数秒）。同时修正了界面在targetSdk 37下延伸到状态栏下方的问题。

## 最低系统

- release APK清单`minSdkVersion 24`、`targetSdkVersion 37`；core library desugaring开启；插件lint 0错误（NewApi 0，P7收尾已修正最后一处API33用法）。
- 按用户2026-11-11决定只在真机（API37）验收，**未在API24设备上运行**；低版本兼容以lint与JVM为门槛。

## 结果

| 检查 | 结果 |
| --- | --- |
| `tools/third_party_notices.py --check` | 通过（声明、源码说明与4份许可与生成结果逐字节一致） |
| plugin `testDebugUnitTest lintDebug assembleDebug/Release` | 72/72，lint 0错误 |
| api `test assembleRelease lint` | 34/34，lint 0错误 |
| 真机`MathPluginLicenseScreenDeviceTest` | 通过：插件界面含GPL-3.0-only、LGPL-3.0、两个仓库URL与两个12位提交（不含“unknown”），第三方声明与GPL全文可打开（[界面](1-plugin-screen.png)、[声明](2-notices.png)） |

## 需要用户处理

- **源码仓库是私有的**（`Eric-1029/lava_math_plugin`、`Eric-1029/lava_plugin_api`）。APK中的源码说明指向它们；只在本人设备上做内部alpha时不受影响，但向任何其他人分发APK之前，必须公开这两个仓库，或以其他方式向接收者提供完整对应源码（GPL-3.0第6条）。
