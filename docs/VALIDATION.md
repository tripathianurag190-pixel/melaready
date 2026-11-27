# Validation — MelaReady 0.2.0 source handoff

The v0.1 Android baseline was previously built and checked. For v0.2, the bundled Python server integration tests pass in the creation environment. The Android Gradle tasks could not be rerun there because the Gradle 8.13 distribution was absent and network policy blocked the official download. Open the project in Android Studio with JDK 17 and run the commands below before treating v0.2 as a verified APK. This ZIP intentionally contains source rather than a falsely labelled tested APK.

V0.2 device checks must cover Help Now intents, five-tab navigation, all 18 learning questions, two-account event joining, tasks/reports, and explicit five-minute location sharing on two phones.

Recorded 27 October 2026. This is a compiled local Android prototype, not an operational event system.

## Completed checks

| Check | Result |
|---|---|
| `:app:assembleDebug` | PASS; signed debug APK generated |
| `:app:testDebugUnitTest` | PASS; 5 tests, 0 failures, 0 errors, 0 skipped |
| `:app:lintDebug` | PASS; 0 errors, 4 warnings |
| `apksigner verify --verbose` | PASS; APK Signature Scheme v2 verified |
| APK manifest inspection | Package, version, SDK levels and permission set verified |
| Source/design review | Local/simulated features and unavailable live services are explicitly labelled |
| Design board | Rendered in Chromium and visually inspected; Hindi font loaded |

The five domain tests cover invalid attendance, mandatory event fields, ordered incident transitions, exact training completion, and an explicitly fictional sample with no claimed approvals. They do not exercise Android UI, permissions, the Keystore or device lifecycle.

Lint warnings: one newer lifecycle dependency suggestion and three optional Kotlin extension-style suggestions. The tested dependency version is pinned. Compiler warnings concern legacy Android location callback compatibility and a Material icon migration; no compile errors occurred.

## Artifact metadata

- Package: `com.tripathitechnologies.melaready`
- Version: `0.2.0` / code `2`
- Minimum SDK: `26`; target and compile SDK: `36`
- Build Tools: `36.0.0`; Gradle: `8.13`; AGP: `8.13.2`; Kotlin: `2.2.21`; JDK: `17`
- Permissions: coarse and fine location, plus AndroidX's generated app-scoped non-exported receiver permission.
- No Internet, microphone or background-location permission.
- APK is debuggable and signed with a development certificate. It is intended for a local trial, not publication.

## Not executed or established

- No emulator or physical Android phone was attached. Installation, first launch, native screen rendering and navigation remain unverified on-device.
- GPS runtime behaviour, permission-denial cases, rotation, font scaling, screen-reader usability and encrypted persistence round-trip require device tests.
- The PNG/HTML board is a design reference; it is not proof of native UI rendering.
- No two-device connection, backend, live voice, alerts or load test exists in this milestone.
- The draft communication exercise has not been reviewed by a qualified trainer.
- No real venue, government authority, identity provider or mass gathering is integrated or endorsed.

Use `MANUAL_DEVICE_CHECKS.md` to record the next validation run. Claims should remain limited to the checks above.
