# lava_math_plugin

Status: 1.0.0-alpha.1 (P8). The host's math workspace and embeds compute only through this plugin: exact and approximate values, function plotting and analysis, curves, derivatives, solution sets, function solving and exact geometry, all with Symja Core. lava_note owns every UI, source, cache and file; the host carries no exp4j or Core. Progress and validation records are in [the plan](plan/README.md).

An independently installed Android math compute plugin. New application code is GPL-3.0-only; the shared protocol library is Apache-2.0. The input translator adapted from lava_note retains its Apache-2.0 notice; see [its license](LICENSES/Apache-2.0.txt). Symja (matheclipse-core/-parser/-external 3.2.0) is LGPL-3.0; every module shipped in the APK, its license and its notices are listed in [THIRD_PARTY_NOTICES.txt](app/src/main/assets/licenses/THIRD_PARTY_NOTICES.txt), regenerated and checked with `tools/third_party_notices.py [--check]` (see [NOTICE](NOTICE)). The APK carries the license texts and shows them, with the exact source commits it was built from, on its screen. The APK now uses Symja Core 3.2.0 for bounded numerical plotting and exact evaluation. Expressions are parsed once and sampled with a reusable Core numerical evaluator. The scalar-input-2 engine accepts bounded arithmetic/irrational exponent expressions without changing math2/2 or MathResult1, and still rejects oversized exponent towers.

`lava_note` owns the editor, IME, gestures, graph rendering and committed source. This APK provides a trusted AIDL Service that evaluates a formula into a host-provided regular-file FD; it creates no private document/output files and has no save callback. No cross-process Surface is used, and minSdk is restored to 24.

## Local build and installation

Keep `lava_note`, `lava_plugin_api`, and this repository side by side. Use JDK 17 and Android SDK 37. Add `sdk.dir` to local.properties.

```powershell
.\gradlew.bat :app:assembleDebug
```

Build the host Debug/AndroidTest APKs from `lava_note` using the same API checkout, then install the host first and this plugin second. Default debug signing must use the same key.

```powershell
adb install -r -t ../lava_note/app/build/outputs/apk/debug/app-debug.apk
adb install -r -t app/build/outputs/apk/debug/app-debug.apk
adb shell am start -n com.lavacrafter.notes.debug/com.lavacrafter.notes.pluginpoc.MathPluginPocActivity
```

The host also has a **Math Plugin PoC** Debug launcher entry. The plugin launcher opens the matching host application; the PoC entry is available only in host Debug. The test document lives under the host's `files/plugin-poc/`, separate from real notes.

See [plan/README.md](plan/README.md) for migration status and the API repository's `docs/PROTOCOL_POC.md` for wire/ownership rules. The development entry is a compute/render integration PoC, not the completed migration of existing math functionality. P4 is a historical compute/render/storage checkpoint. P5-A removes its plugin persistence responsibilities; host-local transactions are retained. Only API24 runtime acceptance is maintained; compile/target SDK 37 remains a build configuration. Historical P0–P3 device records are archived, not ongoing platform gates.

P3 uses the public `Config.BUILTIN_FUNCTION_INIT` hook to initialize only arithmetic, predicates, attributes, constants, trigonometric, Integer/Boolean evaluator groups plus the upstream Abs/Power/Log/Sin/Cos/Tan and inverse-trigonometric rule tables before `F.initSymja()`. Core graphics/JSON/script/runtime compilation are outside this mode; drawing belongs to the host. This avoids loading the graphics ObjectMapper path on API 24 without downgrading Jackson or adding platform stubs. The P5-B exact subset keeps integer/rational strings separate from optional53-bit approximations, treats decimal input as approximate, and preserves variable expressions as Unevaluated without conditional simplification. Full symbolic capabilities remain P6 work. See [the source review](plan/research/symja-core-review.md).
