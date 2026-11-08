# lava_math_plugin

An independently installed Android math compute plugin. New application code is GPL-3.0-only; the shared protocol library is Apache-2.0. The APK currently uses exp4j 0.4.8 for a bounded numerical PoC; Symja and the existing complete math workspace have not been migrated.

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

See [plan/README.md](plan/README.md) for migration status and the API repository's `docs/PROTOCOL_POC.md` for wire/ownership rules. P2 is a compute-service integration PoC, not the completed migration of existing math functionality.
