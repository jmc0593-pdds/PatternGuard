# Android development

- Open `android/` as the Android Studio project. The composite build consumes `../kotlinAlgorithm/featureExtractor` from source; no publishing step is needed.
- Use JDK 21 and configure Android SDK 36 through Android Studio or `ANDROID_HOME`. Do not commit `local.properties`.
- The Android and reusable JVM libraries emit Java/Kotlin JVM 17 bytecode. The standalone JVM toolchain remains 21.
- The pinned Compose BOM targets the installed API 36 SDK. Newer BOMs can require API 37; verify AAR metadata before upgrading. AGP 9 uses built-in Kotlin; do not apply `org.jetbrains.kotlin.android`.
- Build and JVM checks from this directory: `.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest :app:lintDebug`.
- APK output: `app/build/outputs/apk/debug/app-debug.apk`.

## Target-specific instrumented tests

List targets with `adb devices -l` and select explicitly when both emulator and phone are connected. In PowerShell:

```powershell
$env:ANDROID_SERIAL = "emulator-5554"
adb -s $env:ANDROID_SERIAL get-state
.\gradlew.bat :app:connectedDebugAndroidTest
.\gradlew.bat :app:archiveConnectedResults
```

Repeat with the actual phone serial. Archive results before running on the next target: Gradle's connected-test output is otherwise replaced. Archives are ignored under `verification-results/<serial>/`. Record which API/model each target uses; passing one does not imply the other passed.

- `PipelineInstrumentedTest` uses deterministic injected sensor samples/clocks, verifies Room and UI, and removes its own temporary app rows. Run it while monitoring is stopped. It does not prove hardware capture.
- `ServiceCaptureInstrumentedTest` starts the production service through consent/UI, waits for two actual complete windows, stops it, and recreates the Activity to check persistence. It can take multiple window intervals and requires at least one motion sensor. Keep the target unlocked and interactive. On failure, stop capture before rerunning.
- Connected tests can uninstall the debug app during cleanup, removing its local data. Use a dedicated test installation; obtain confirmation before running against an installation containing data that must be preserved. For interactive inspection, install the debug APK explicitly with `adb -s <serial> install -r app/build/outputs/apk/debug/app-debug.apk` after tests.
- If a device rejects installation with `INSTALL_FAILED_VERIFICATION_FAILURE`, verify the APK with the SDK's `apksigner verify --verbose` and ask for the authorized signing/install workflow or a development device. Do not disable verification or managed-device controls.
- Run a single class with `"-Pandroid.testInstrumentationRunnerArguments.class=com.patternguard.PipelineInstrumentedTest"` or `com.patternguard.ServiceCaptureInstrumentedTest`. Quote the full `-P...` argument in PowerShell to avoid argument splitting.
- Model/enrollment verification without hardware capture: run `:app:connectedDebugAndroidTest "-Pandroid.testInstrumentationRunnerArguments.class=com.patternguard.ModelLifecycleTest,com.patternguard.EnrollmentLifecycleTest,com.patternguard.EnrollmentUiTest,com.patternguard.PipelineInstrumentedTest"` on the explicitly selected, fully booted `PatternGuard` AVD. Check its identity with `adb -s <serial> emu avd name` and boot completion with `adb -s <serial> shell getprop sys.boot_completed` before testing. Do not target a phone with an ongoing collection.
- Model/enrollment fixtures use temporary files, test-specific preferences, and in-memory Room; UI confirmation tests invoke callbacks only. Archives can contain historical XML: identify results by AVD name and timestamp, not just archive directory.
- Recovery acceptance is opt-in: `ModelLifecycleTest#recoveredDatasetAcceptanceUsesOnlyTheExplicitEmulatorCopy` requires instrumentation arguments `recoveredDataset=true`, `expectedStart=<original-start-ms>`, and `expectedVectors=<count>`, and rejects physical hardware. It writes a synthetic score and a local summary but preserves vectors. Run it through `adb -s <PatternGuard-serial> shell am instrument -w` after explicitly installing both APKs; do not rerun Gradle connected tests over a restored acceptance installation because cleanup can uninstall it.
- A restored ACTIVE enrollment is CHECKING until `EnrollmentManager.initialize()` validates the artifact. Recovery preserves the original start, requires confirmation, and pauses periodic retraining. Never use Start enrollment or Reset to recover historical enrollment data.

## Emulator and physical acceptance

- The only emulator allowed is the AVD named `PatternGuard` (Pixel image, API 36, x86_64, Google APIs). Do not create, launch, or run tests on any other virtual device; if it does not exist, create it with that exact name before testing.
- Use Emulator Extended Controls > Virtual Sensors > Device Pose to change supported motion inputs. `adb -s <emulator-serial> emu sensor status` lists simulated sensor availability; `emu sensor set acceleration <x>:<y>:<z>` changes supported acceleration inputs. Do not expect every AVD to expose a gyroscope.
- On a phone, compare stationary and moved-device windows. Check sample counts, registered sources, finite values, start/stop, notification stop action, Activity rotation, backgrounding, permission denial, and persistence after reopen.
- Missing sensor/touch dimensions remain numeric zero in the canonical 29-value vector but must be labeled not observed. No identity or authentication claims are supported.
- First output takes approximately 30–60 seconds plus a two-second finalization grace because only complete monotonic-grid windows are emitted. A source-free window advances the checkpoint without producing a vector.
- Screen-off scheduling and batching are device-specific. No wake lock is held; do not claim exact delivery, battery efficiency, or recognition accuracy from these tests.

## Data and lifecycle contracts

- Preserve `SensorEvent.timestamp` nanoseconds. Copy callback values and serialize writes/finalization. Reject/count samples older than committed windows; do not silently modify previous vectors.
- Raw samples are bounded by a ten-minute retention buffer while capture/cleanup runs; vectors by thirty days. Cleanup also runs at process startup. When the app is not running, no background worker enforces an exact deletion deadline.
- Per-window extraction is stateless, ordered, and session-scoped. Keep vector insertion and checkpoint advancement transactional. Failed commits can be replayed without duplicate aggregation.
- The service restarts with a new session when Android permits sticky recovery; force-stop and reboot are not auto-start guarantees.
- Keep the database out of backup/transfer, do not add network permission, and never log biometric payloads.
- Run JVM regressions from `../kotlinAlgorithm/`: `.\gradlew.bat :lib:test :featureExtractor:test build :benchmarks:benchmarkSmoke`.
