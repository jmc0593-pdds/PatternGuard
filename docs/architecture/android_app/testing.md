# Testing and Verification

## Latest executed model-reliability verification

Synthetic checks completed on the `PatternGuard` AVD (API 36 / Android 16, `emulator-5554`; results timestamp `2026-11-18T00:55:21`). No physical device was installed, reset, exported, or tested during this work.

| Check | Result |
|---|---|
| Kotlin `:lib:test :featureExtractor:test build` | Successful; existing test tasks were up-to-date |
| Kotlin `:benchmarks:benchmarkSmoke` | Successful synthetic discovery/execution check; not a device performance claim |
| Android `:app:assembleDebug :app:testDebugUnitTest :app:lintDebug :app:assembleDebugAndroidTest` | Successful; 12 app JVM tests, lint warnings remain |
| `ModelLifecycleTest` | 6 passed |
| `EnrollmentLifecycleTest` | 8 passed |
| `EnrollmentUiTest` | 2 passed |
| `PipelineInstrumentedTest` | 2 passed |
| Focused instrumented total | 18 passed, zero failures/errors/skips |
| `:app:archiveConnectedResults` | Successful; latest PatternGuard XML archived under `android/verification-results/emulator-5554/results/debug/` |

The initial five model tests failed against the unmodified production implementation, reproducing empty saved JSON, missing lazy initialization, and accepted invalid metadata. Those regressions passed after fixes. An earlier emulator attempt ran zero tests while the AVD was offline during boot; it is not counted as successful verification.

Archives/build outputs are ignored and local. Identify the latest result by AVD name and timestamp: an archive directory can also contain historical XML from earlier runs and is not a single immutable run. Do not attribute unrelated historical AVD/device results to this verification.

## Automated coverage

- Core JVM tests: numerical extraction/reference cases, forest behavior, artifact object export/restore equality.
- App JVM tests: eight capture-engine tests and four calibration-math tests.
- `ModelLifecycleTest`: actual Android JSON/disk round-trip scores, repeated replacement, first-call anomaly evaluation, strict threshold equality, invalidation, corrupt-file preservation, incompatible/malformed metadata/trees, rejected non-finite thresholds, interrupted `.new` recovery, and legacy `.bak` recovery.
- `EnrollmentLifecycleTest`: isolated in-memory Room, test preferences, temporary model files, and deterministic clocks. Chronological 80/20 fit/calibration, observation score logging/recreation, zero/one/degenerate input, minimum/early completion, cancel/interrupted state recovery, failed write/retry with previous-model preservation, test-only reset (including legacy temporary-file cleanup), capture continuity after scoring errors and corrupt-baseline recovery, cancellation before model publication, and post-commit cancellation propagation.
- `EnrollmentUiTest`: reset requires explicit confirmation, dismissal keeps data, and busy enrollment disables duplicate finish/cancel actions. Its callbacks do not delete application data.
- `PipelineInstrumentedTest`: deterministic extraction/Room idempotence/metadata and synthetic vector display in Compose. The UI case uses the test installation's application database and removes only its test-created rows.
- `RetrainLifecycleTest`: in-memory Room vectors/scores covering normal, unscored, unreviewed-alert, OWNER, INTRUDER, and out-of-window buckets. STRICT quarantine vs. ADAPTIVE inclusion (INTRUDER excluded in both), label updates flipping eligibility, all skip reasons (disabled, no baseline, enrolling, insufficient vectors), artifact swap counts, and persisted status. WorkManager timing is device-specific and not asserted.

## Commands

Use JDK 21 and Android SDK 36. Run from `kotlinAlgorithm/`:

```powershell
.\gradlew.bat :lib:test :featureExtractor:test build :benchmarks:benchmarkSmoke
```

Run from `android/`:

```powershell
.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest :app:lintDebug :app:assembleDebugAndroidTest
adb devices -l
adb -s emulator-5554 emu avd name
adb -s emulator-5554 shell getprop sys.boot_completed
$env:ANDROID_SERIAL = "emulator-5554"
.\gradlew.bat :app:connectedDebugAndroidTest "-Pandroid.testInstrumentationRunnerArguments.class=com.patternguard.ModelLifecycleTest,com.patternguard.EnrollmentLifecycleTest,com.patternguard.EnrollmentUiTest,com.patternguard.PipelineInstrumentedTest,com.patternguard.RetrainLifecycleTest"
.\gradlew.bat :app:archiveConnectedResults
```

The serial is an example from the executed run: verify the actual target is the AVD named `PatternGuard` and that boot has completed (`1`) before setting it. Quote the complete `-P...` argument in PowerShell. If SDK lookup is unavailable, set `ANDROID_HOME` to the installed SDK directory for the command/session; do not commit local machine paths.

Connected tests may uninstall the target app during cleanup. Never run them on the phone collecting data. Missing emulator/tooling is a blocker, not permission to fall back to a personal device. Run the real-sensor `ServiceCaptureInstrumentedTest` separately only when specifically validating hardware capture on an approved dedicated installation; it was not run for this work.

## Pending acceptance and limitations

- [ ] Independent owner sessions across days/contexts and explicit train/calibration/evaluation separation.
- [ ] Consented controlled handovers, false alerts per session, detection delay, and missing-source quality policy.
- [ ] Physical-device CPU/memory/battery measurements, including screen-off delivery behavior.
- [ ] Physical-device acceptance of the updated model lifecycle; do not interrupt an ongoing collection to perform it.
- [ ] Targeted UI coverage for displayed enrollment-error recovery and actual process-kill/power-loss tests; current recreation tests reconstruct managers/scorers and simulate interrupted state/files.
- [ ] Durable restoration of the in-memory result summary/low-confidence flags after process recreation, if required for the next pilot.

Touch adapters, Reactor notifications/hysteresis, and boot-start are deferred, not tested features. Periodic retraining is implemented and covered by `RetrainLifecycleTest`, but its 24-hour WorkManager timing, battery-constraint behavior, and physical-device costs are not validated. A window anomaly score is not identity probability. Synthetic/emulator tests and desktop benchmarks do not validate recognition accuracy, Android resource costs, power-loss durability, or autonomous security enforcement.
