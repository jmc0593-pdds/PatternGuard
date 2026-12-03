# PatternGuard Android app

Android research prototype that captures motion signals, builds an owner baseline, and scores each 30-second window with an on-device Isolation Forest. It is observation-only: it never blocks, locks, or reacts to an anomaly.

Architecture details: [`../docs/architecture/android_app`](../docs/architecture/android_app/README.md). Development, emulator, and instrumented-test rules: [`AGENTS.md`](AGENTS.md).

## What is implemented

- User-started accelerometer (linear acceleration) and gyroscope capture in `MonitoringForegroundService`, with a persistent notification and Stop action.
- Session-scoped, complete 30-second windows; Room raw-sample buffering and transactional vector/checkpoint commits.
- Owner enrollment with chronological 80/20 training/calibration split and an owner-calibrated threshold.
- Validated JSON baseline persistence and per-window `score_log` records.
- Periodic WorkManager retraining (24 h, `BatteryNotLow`) over a sliding 30-day window, with owner review of anomalous windows and a STRICT/ADAPTIVE policy.
- Compose UI: Status, Review, Settings, Enrollment, and Diagnostics screens.

Not implemented: touch capture, AccessibilityService collection, usage statistics, anomaly notifications, boot-start, and any autonomous reaction.

## Source layout

| Package (`app/src/main/java/com/patternguard`) | Responsibility |
| --- | --- |
| `capture/` | `MonitoringForegroundService`, `MotionSensorSource` |
| `extraction/` | `CaptureEngine` (windowing on top of the `featureExtractor` library) |
| `data/` | Room database and `CaptureRepository` |
| `enrollment/` | `EnrollmentManager`, `BaselineTrainer`, `CalibrationMath` |
| `model/` | `ModelArtifact`, `ModelStore`, `Scorer` |
| `retrain/` | `RetrainManager`, `RetrainScheduler`, `RetrainWorker` |
| `ui/` | Compose screens, `StatusViewModel`, theme and components |

Tests: `app/src/test` (JVM unit tests) and `app/src/androidTest` (instrumented tests).

## Requirements

- JDK 21 and Android SDK 36 (via Android Studio or `ANDROID_HOME`). Do not commit `local.properties`.
- The sibling [`../kotlinAlgorithm`](../kotlinAlgorithm/README.md) directory is consumed as a Gradle composite build (`includeBuild`); no publishing step is needed.

## Build and test

Run from this directory:

```powershell
.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
```

The debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

Instrumented tests must target an explicitly selected device and can uninstall the debug app (removing its local data). Only the AVD named `PatternGuard` may be used as an emulator, and do not run them on a phone with an ongoing collection. See [`AGENTS.md`](AGENTS.md) for the exact commands.

## Privacy

- No network permission; the Room database is excluded from backup and device transfer.
- Raw samples are kept in a 10-minute buffer and feature vectors for 30 days.
- Biometric payloads are never logged.

## Limitations

Android recognition quality, controlled handovers, cross-day generalization, and battery cost have not been validated. Missing dimensions (for example `gesture_density`) are not observed and remain zero in the 29-value vector; they are not evidence of normal behavior.
