# Symja Core 取代 exp4j：来源核对与阶段调整

日期：2026-11-07。范围：独立数学 APK，minSdk 24、compileSdk/targetSdk 37、JDK 17。本文件记录源码事实与实施建议，不把文档查证当作 Android 运行验收。

## 已确定的引擎方向

使用 `org.matheclipse:matheclipse-core:3.2.0` 作为目标数学语义与数值后端，exp4j 仅留作迁移前参照，不能成为自动回退或另一套长期文本解析器。Maven Central 元数据将 3.2.0 标为 latest/release，正式发布页也给出上述坐标；当前查证以 **v3.2.0 发布源码和发布 POM** 为准，不混用 master 后续模块拆分说明。[发布页](https://github.com/axkr/symja_android_library/releases/tag/v3.2.0)、[Central 元数据](https://repo.maven.apache.org/maven2/org/matheclipse/matheclipse-core/maven-metadata.xml)。

## 制品、依赖与许可事实

- `matheclipse-core` 3.2.0 的 POM 标明 LGPL-3.0；`matheclipse-parser` 和 `matheclipse-external` 的发布 POM 同样标明 LGPL-3.0。不能将 Core 误称为 GPL-only，也不能把整个插件的新代码许可自动当作所有依赖的许可。[Core POM](https://repo.maven.apache.org/maven2/org/matheclipse/matheclipse-core/3.2.0/matheclipse-core-3.2.0.pom)、[Parser POM](https://raw.githubusercontent.com/axkr/symja_android_library/v3.2.0/symja_android_library/matheclipse-parser/pom.xml)、[External POM](https://raw.githubusercontent.com/axkr/symja_android_library/v3.2.0/symja_android_library/matheclipse-external/pom.xml)。
- Core 的直接依赖包括 parser/external、Apfloat、Hipparchus、Guava、JGraphT IO、Commons、LogicNG、Choco、Kryo、MFL 等，**3.2.0 Core 自身还直接依赖 Janino 和 JavaPoet**。只声明 Core 不是“没有编译器/IO 相关传递依赖”。External 又传递 Jackson、Pebble 等。完整 APK 依赖与资源清单须以 Gradle 实际解析结果为准，不能仅列顶层 Maven 坐标。[Core 发布 POM](https://repo.maven.apache.org/maven2/org/matheclipse/matheclipse-core/3.2.0/matheclipse-core-3.2.0.pom)、[External POM](https://raw.githubusercontent.com/axkr/symja_android_library/v3.2.0/symja_android_library/matheclipse-external/pom.xml)。
- 发布 parent POM 管理 Guava `33.6.0-jre`、Commons IO `2.22.0`、Commons Lang `3.20.0`、Apfloat `1.16.0`、Janino `3.1.12`、Hipparchus `4.0.3`、Choco `5.0.1`、Log4j API `2.25.4`。其中 JRE 变体和较新的 Java API 是 Android 打包/启动的核对项，不能在未验证前任意排除依赖。[Parent 发布 POM](https://repo.maven.apache.org/maven2/org/matheclipse/matheclipse/3.2.0/matheclipse-3.2.0.pom)。
- 直接依赖仅选择 Core；当前数值绘图不主动引入 `matheclipse-io`、`matheclipse-script`、`matheclipse-gpl` 或独立运行时编译模块，也不调用 Janino/Compile。Core 已有的传递项不能为了名字“轻量”就盲目剔除。发布前另核对实际打包的 LICENSE/NOTICE 和归属。

## 可使用的数值绘图路径

v3.2.0 的 `EvalEngine.parse(String)` 明确只解析、不求值。`EvalEngine(true)` 使用 relaxed syntax，允许 `sin(x)` 一类括号输入；单字符变量仍区分大小写。`F.symbol("x", engine)` 从同一 engine 的 context 获取变量。[EvalEngine 源码](https://raw.githubusercontent.com/axkr/symja_android_library/v3.2.0/symja_android_library/matheclipse-core/src/main/java/org/matheclipse/core/eval/EvalEngine.java)、[ExprParser 源码](https://raw.githubusercontent.com/axkr/symja_android_library/v3.2.0/symja_android_library/matheclipse-core/src/main/java/org/matheclipse/core/parser/ExprParser.java)、[F 源码](https://raw.githubusercontent.com/axkr/symja_android_library/v3.2.0/symja_android_library/matheclipse-core/src/main/java/org/matheclipse/core/expression/F.java)。

`UnaryNumerical` 本来就是供 Plot 等一元数值函数使用：构造时保留已解析表达式并替换局部 dummy 变量，`value(double)` 执行数值 `evalf()`，返回 Double 或 NaN。以下是对应 v3.2.0 的 API 路径，尚不代表已完成性能验收：[UnaryNumerical 源码](https://raw.githubusercontent.com/axkr/symja_android_library/v3.2.0/symja_android_library/matheclipse-core/src/main/java/org/matheclipse/core/generic/UnaryNumerical.java)。

```java
// 整段在插件工作线程执行。
F.initSymja();
EvalEngine engine = new EvalEngine(true);
EvalEngine.set(engine);
try {
    engine.setIterationLimit(iterationBudget);
    engine.setRecursionLimit(recursionBudget);
    IExpr parsed = engine.parse(expression);
    // 在此检查变量和支持的纯数学 AST；不接受任意脚本。
    UnaryNumerical function = new UnaryNumerical(
        parsed, F.symbol("x", engine), false, false, engine);
    // 一个批次只解析一次；循环 function.value(x)，不循环 eval(String)。
} finally {
    EvalEngine.remove();
}
```

五参数构造的两个 false 分别避免构造时求导和请求 Abs→AbsReal 重写。不要跨工作线程共享 engine 或 UnaryNumerical：它们持有可变变量/上下文，且 `evalf()` 路径会读取线程上的 EvalEngine。原始文本仍要保存；不能只保存化简后的表达式并据此推断定义域或精确来源。[UnaryNumerical](https://raw.githubusercontent.com/axkr/symja_android_library/v3.2.0/symja_android_library/matheclipse-core/src/main/java/org/matheclipse/core/generic/UnaryNumerical.java)、[EvalEngine](https://raw.githubusercontent.com/axkr/symja_android_library/v3.2.0/symja_android_library/matheclipse-core/src/main/java/org/matheclipse/core/eval/EvalEngine.java)。

`value()` 对普通求值异常可返回 NaN；未知函数、无效输入和定义域未定义点因此不能只靠一个 NaN 区分。P3 应先验证当前支持的变量/纯函数 AST，再把合法公式在某点未定义输出为断点。保留 Core 默认的 `Config.FILESYSTEM_ENABLED=false`、`JAVA_UNSAFE=false`，不将 Symja 当任意脚本执行入口。[UnaryNumerical](https://raw.githubusercontent.com/axkr/symja_android_library/v3.2.0/symja_android_library/matheclipse-core/src/main/java/org/matheclipse/core/generic/UnaryNumerical.java)、[Config](https://raw.githubusercontent.com/axkr/symja_android_library/v3.2.0/symja_android_library/matheclipse-core/src/main/java/org/matheclipse/core/basic/Config.java)。

## 取消与资源限制

- v3.2.0 提供 `setIterationLimit`、`setRecursionLimit` 和 `setTimeConstrainedMillis`；`evalLoop` 检查线程中断。**setStopRequested/stopRequest 在该版本源码里已注释，不能按旧文档调用。**数值专用路径是否处处及时检查 deadline 仍需测量，因此批次外层也必须检查 generation、点数和总耗时预算。[EvalEngine](https://raw.githubusercontent.com/axkr/symja_android_library/v3.2.0/symja_android_library/matheclipse-core/src/main/java/org/matheclipse/core/eval/EvalEngine.java)。
- `UnaryNumerical.value` 通过 `Errors.rethrowsInterruptException` 重抛 Symja Timeout、ApfloatInterrupted、Preempting 等取消异常。调用方不能用笼统 `runCatching(...).getOrDefault(NaN)` 把取消吞成普通断点。[Errors](https://raw.githubusercontent.com/axkr/symja_android_library/v3.2.0/symja_android_library/matheclipse-core/src/main/java/org/matheclipse/core/eval/Errors.java)、[UnaryNumerical](https://raw.githubusercontent.com/axkr/symja_android_library/v3.2.0/symja_android_library/matheclipse-core/src/main/java/org/matheclipse/core/generic/UnaryNumerical.java)。
- 解释执行的数值路径先测真实批量吞吐；只有有证据表明它不足时，才考虑从同一 Core AST 生成专用数值执行器，避免预建第二套解析语义。禁止把单点 Symja 调用跨 Binder 放进 Canvas draw/hit testing。

## Android API 24 兼容性

v3.2.0 parent POM 的 Java release 为 11。JDK 17 能编译宿主不等于 Android 7 具备该库及传递依赖需要的全部 Java API。[v3.2.0 parent 源码 POM](https://raw.githubusercontent.com/axkr/symja_android_library/v3.2.0/symja_android_library/pom.xml)。

官方 `symja-example` 当前 app 设置 minSdk 31，并启用 `desugar_jdk_libs:2.1.5`；其中 evaluator library 模块虽然写 minSdk 24，却使用 `3.1.0-SNAPSHOT`，还选择 Guava Android 变体。这些是配置参考，**不是 Core 3.2.0 在 API 24 已通过的证明**。[app Gradle](https://raw.githubusercontent.com/axkr/symja-example/master/app/build.gradle)、[evaluator Gradle](https://raw.githubusercontent.com/axkr/symja-example/master/modules/symja-evaluator/build.gradle)。

Android 官方区分 default 与 nio desugaring：默认包含 Java time/stream 等，nio flavor 额外包含 `java.nio`，表中包括 `File.toPath()`。Google Maven 已发布 `com.android.tools:desugar_jdk_libs_nio:2.1.5`。如 API 24 的 Core/传递依赖需要 NIO，优先评估对应 flavor 并设备验证，不能用普通 desugar 配置就声称 NIO 已回填，也不因此直接抬 minSdk。[官方 NIO 支持表](https://developer.android.com/studio/write/java11-nio-support-table)、[API desugaring 说明](https://developer.android.com/studio/write/java8-support)、[nio 2.1.5 发布 POM](https://dl.google.com/dl/android/maven2/com/android/tools/desugar_jdk_libs_nio/2.1.5/desugar_jdk_libs_nio-2.1.5.pom)。

## 建议落到执行计划的门槛

1. **P3 即做 Core 的最小真实接入**：固定版本/解析后的依赖树、冷初始化、parse-once 数值批次、错误/取消、API24 启动与运行验收；插件移除 exp4j 计算依赖。宿主尚未迁移的生产数学路径可暂留 exp4j，不能将其伪称已替换。
2. P3 重跑已确认表达式及独立数值参照、奇点/NaN、输入/保存/重连与 Canvas/PNG/PDF；记录 APK 体积、冷/热耗时、批量吞吐、PSS/GC。只有打包成功不能判为兼容完成。
3. **P4/P5** 将正式源/修订和既有数学调用统一接到 Core；保留原始表达式、旧 Double 的 approximate 来源、定义域与 v7 备份；不让两种引擎按表达式静默切换。
4. **P6** 扩展 Core 的精确/符号能力与 AST 语义，不再把“是否接 Symja”留到该阶段决策；数值优化从相同语义出发。**P8** 核对宿主/插件剩余 exp4j 依赖为零，并完成实际第三方源码/NOTICE 清单。

本次研究未运行 Gradle、未安装 APK，也未证明 API 24 可用性或性能达标；这些由相应阶段的执行记录给出。

## 2026-11-08 补充：API 24 初始化与 Jackson

执行方发现默认 Core 初始化在 API 24 经 GraphicsOptions 静态 ObjectMapper 触发 Jackson 的 `BootstrapMethodError` 缺类。本节是对应的来源核对，不把问题归因于 Core 数学求值本身。

### Jackson 的版本边界

`ExceptionUtil` 在 Jackson 2.15.0 就包含直接 `instanceof BootstrapMethodError`，2.16、2.17、2.18、2.19、2.20、2.21 的已查标签均保留该引用；并非 2.21.3 的新回归。Android 的该异常类从 API 26 才存在。上游 #4653 的相同 ObjectMapper 构造崩溃，维护者明确回答最低 SDK 为 26，2.13 是可用旧分支。[2.15.0 源码](https://github.com/FasterXML/jackson-databind/blob/jackson-databind-2.15.0/src/main/java/com/fasterxml/jackson/databind/util/ExceptionUtil.java)、[2.21.3 源码](https://github.com/FasterXML/jackson-databind/blob/jackson-databind-2.21.3/src/main/java/com/fasterxml/jackson/databind/util/ExceptionUtil.java)、[上游 issue #4653](https://github.com/FasterXML/jackson-databind/issues/4653)、[Android API 文档](https://developer.android.com/reference/java/lang/BootstrapMethodError)。

官方兼容说明为 databind 2.13 支持 SDK 24+，2.14 起 SDK 26+；Central 元数据中的最后 2.13 版本为 **2.13.5**，BOM/core/databind/annotations 均有同版本，没有 `2.13.5.2`。退到 2.18/2.19 无法解决该边界。2.13 已停止维护，因此本轮优先考察 Core 支持的限定初始化，而不主动退回旧 Jackson。[官方兼容与发布列表](https://github.com/FasterXML/jackson/wiki/Jackson-Releases)、[databind 发布 POM 的 Android 注释](https://repo.maven.apache.org/maven2/com/fasterxml/jackson/core/jackson-databind/2.15.3/jackson-databind-2.15.3.pom)、[databind 元数据](https://repo.maven.apache.org/maven2/com/fasterxml/jackson/core/jackson-databind/maven-metadata.xml)、[BOM 元数据](https://repo.maven.apache.org/maven2/com/fasterxml/jackson/jackson-bom/maven-metadata.xml)。

### Core 的公开初始化 hook

v3.2.0 发布源码中，hook 的准确名称是 **`Config.BUILTIN_FUNCTION_INIT`**，类型为可赋值的 `BooleanSupplier`，默认才调用 `FunctionDefinitions.builtinFunctionInitializer()`。F 的静态初始化完成基础表达式/符号表后调用此 supplier，并要求返回 true。这允许在首次任何 F/S 初始化前设置受限函数注册器，而不是修改 `java.lang` 或第三方字节码。[Config](https://github.com/axkr/symja_android_library/blob/v3.2.0/symja_android_library/matheclipse-core/src/main/java/org/matheclipse/core/basic/Config.java)、[F 静态初始化](https://github.com/axkr/symja_android_library/blob/v3.2.0/symja_android_library/matheclipse-core/src/main/java/org/matheclipse/core/expression/F.java)。

源码检查发现 Config 没有 static 初始化块，唯一直接 `F.` 调用位于后面的命令行辅助方法中；其 Primality 字段构造器为空。因而先加载 Config 并替换 supplier，在源码顺序上不会被该字段提前触发 F。实现仍需确保应用其他静态字段或线程没有抢先访问 F/S。[Config](https://github.com/axkr/symja_android_library/blob/v3.2.0/symja_android_library/matheclipse-core/src/main/java/org/matheclipse/core/basic/Config.java)、[Primality](https://github.com/axkr/symja_android_library/blob/v3.2.0/symja_android_library/matheclipse-core/src/main/java/org/matheclipse/core/numbertheory/Primality.java)。

供 P3 验证的注册子集可以保持默认相对顺序，调用这些公开方法：

```java
Config.BUILTIN_FUNCTION_INIT = () -> {
    Arithmetic.initialize();
    PredicateQ.initialize();
    AttributeFunctions.initialize();
    ConstantDefinitions.initialize();
    ExpTrigsFunctions.initialize();
    S.N.setEvaluator(new org.matheclipse.core.reflection.system.N());
    return true;
};
// 必须在设置 supplier 之后，才首次调用 F.initSymja()。
```

Arithmetic 注册加乘幂、Sqrt、Abs；ConstantDefinitions 注册 Pi/E；ExpTrigsFunctions 注册三角、指数与对数。这些类的已查源码没有 GraphicsOptions/ObjectMapper 直接引用。若新增能力实际进入 evalN 路径，需评估并单独注册 N，因为 `EvalEngine.evalDouble` 在普通数值路径未得到实数时会退到 `evalN()`，默认 N 的注册位于那个同时包含图形评估器的 FunctionDefinitions.Initializer 内。[默认注册顺序](https://github.com/axkr/symja_android_library/blob/v3.2.0/symja_android_library/matheclipse-core/src/main/java/org/matheclipse/core/builtin/FunctionDefinitions.java)、[Arithmetic](https://github.com/axkr/symja_android_library/blob/v3.2.0/symja_android_library/matheclipse-core/src/main/java/org/matheclipse/core/builtin/Arithmetic.java)、[ConstantDefinitions](https://github.com/axkr/symja_android_library/blob/v3.2.0/symja_android_library/matheclipse-core/src/main/java/org/matheclipse/core/builtin/ConstantDefinitions.java)、[ExpTrigsFunctions](https://github.com/axkr/symja_android_library/blob/v3.2.0/symja_android_library/matheclipse-core/src/main/java/org/matheclipse/core/builtin/ExpTrigsFunctions.java)、[EvalEngine](https://github.com/axkr/symja_android_library/blob/v3.2.0/symja_android_library/matheclipse-core/src/main/java/org/matheclipse/core/eval/EvalEngine.java)。

这是基于公开 hook 的项目能力配置建议，没有查到上游承诺该特定子集完整支持 Android 24 的示例。必须分别在 JVM 与 API 24 检查启动、解析、三角/对数/根式、分数、未定义点与取消。它不等于完整 Core 功能初始化；Integrate/Solve 等未注册能力不能悄悄宣称可用。后续 P6 逐项扩展所需评估器，并继续验证每个新增功能的 Android 依赖。保留当前 Jackson 传递依赖并不表示它的 ObjectMapper 在 API 24 上可调用；它只能在本轮未使用的能力路径中保持未初始化。

P4 实施校正：当前 UnaryNumerical 路径在 API24 通过独立数值参照，实际未注册 N；上述注册 N 是扩展 evalDouble/evalN 路径时的建议，不是当前实现。后续只维护 API24 验收，不维护 API37 专项。
