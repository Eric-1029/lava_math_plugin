# lava_math_plugin

Target: computation only through Symja Core; lava_note owns all workspace/embed UI and all storage. [The current-code review](plan/reviews/2026-11-08-goal-alignment.md) identifies P4 document/save responsibilities to remove in P5-A and exact output still to implement in P5-B. The existing numeric/save PoC is not the completed target.

An independently installed Android math compute plugin. New application code is GPL-3.0-only; the shared protocol library is Apache-2.0. The APK now uses Symja Core 3.2.0 for bounded numerical plotting. Expressions are parsed once and sampled with a reusable Core numerical evaluator. The existing complete math workspace has not yet been migrated.

`lava_note` owns the editor, IME, gestures, graph rendering and committed source. This APK provides a trusted AIDL Service that evaluates a formula and returns numerical samples via FD. No cross-process Surface is used, and minSdk is restored to 24.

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

The host also has a **Math Plugin PoC** Debug launcher entry. The plugin launcher opens that host entry. The test document lives under the host's `files/plugin-poc/`, separate from real notes.

See [plan/README.md](plan/README.md) for migration status and the API repository's `docs/PROTOCOL_POC.md` for wire/ownership rules. The development entry is a compute/render integration PoC, not the completed migration of existing math functionality. P4 completes the carried rendering gate, splits the base/math contracts and adds durable document transactions. Only API24 runtime acceptance is maintained; compile/target SDK 37 remains a build configuration. Historical P0–P3 device records are archived, not ongoing platform gates.

P3 uses the public `Config.BUILTIN_FUNCTION_INIT` hook to initialize only arithmetic, predicates, attributes, constants and trigonometric functions before `F.initSymja()`. Core graphics/JSON/script/runtime compilation are outside this mode; drawing belongs to the host. This avoids loading the graphics ObjectMapper path on API 24 without downgrading Jackson or adding platform stubs. Full symbolic capabilities remain P6 work. See [the source review](plan/research/symja-core-review.md).
