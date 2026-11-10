# Android App — PatternGuard

This folder specifies the **application-level architecture** of the PatternGuard Android app. The signal/feature domain is already specified in [`../feature_extractor`](../feature_extractor/README.md) and [`../window_statistics`](../window_statistics/README.md); the Isolation Forest and the numerical feature extractor already exist as pure Kotlin/JVM modules under [`kotlinAlgorithm/`](../../../kotlinAlgorithm/AGENTS.md). These documents define how those pieces are assembled into a running app.

## Scope

**MVP — internal observation mode only.**

Included:

- Continuous accelerometer + gyroscope capture inside a `ForegroundService`.
- Touch capture **inside the app's own screens** only (`dispatchTouchEvent`), which is sufficient to exercise the full capture → extraction → scoring loop.
- Room buffer for raw events and feature vectors.
- Enrollment/calibration flow producing an owner baseline and a calibrated threshold.
- On-device Isolation Forest scoring per completed window.
- Reactor in **observation mode**: persistent logging + notification only. No locking, no blocking.
- Periodic retraining via WorkManager over the sliding vector window.

Explicitly excluded (future work, not covered by these documents):

- System-wide capture via `AccessibilityService`.
- `UsageStatsManager` session/app features.
- Custom IME typing dynamics.
- Automatic device lock or any enforcement action.
- Unverified automatic profile/baseline updates.

## Implementation default (provisional candidate)

The experimental winner from the HMOG validation run (`prototype/output/validation_v2_full_20261103/model_contract.json`) is adopted as the implementation candidate:

| Setting | Value | Status |
|---|---|---|
| Window duration | **30,000 ms**, non-overlapping | Provisional candidate, not frozen |
| Model input | **17 features** — extraction indices 12–28 (`acc_*`, `gyro_*`, `gesture_density`) | Provisional candidate |
| Extraction schema | 29-dimension vector, `schema_version 1.1.0` | Candidate |
| Threshold operating point | `fpr_05` (5% target owner FPR) | Provisional |

The extractor still produces the full 29-dimension vector; the model consumes the 17-element projection defined in [`configuration.md`](configuration.md). Touch statistics remain in the vector for future reselection and diagnostics.

## Layered architecture

```
┌──────────────────────────────────────────────────────────────┐
│ UI (Jetpack Compose, MVVM + StateFlow)                       │
│  EnrollmentScreen · StatusScreen · AlertLogScreen            │
└───────────────────────────┬──────────────────────────────────┘
                            │ state / commands
┌───────────────────────────▼──────────────────────────────────┐
│ Services & workers                                           │
│  MonitoringForegroundService (sensors + extraction loop)     │
│  RetrainWorker (WorkManager, periodic)                       │
│  BootReceiver (optional service restart)                     │
└───────────────────────────┬──────────────────────────────────┘
                            │
┌───────────────────────────▼──────────────────────────────────┐
│ Domain (shared pure-Kotlin code)                             │
│  features.WindowFeatureExtractor  (kotlinAlgorithm)          │
│  isolationforest.IsolationForest  (kotlinAlgorithm)          │
│  EnrollmentManager · Scorer · Reactor (app)                  │
└───────────────────────────┬──────────────────────────────────┘
                            │
┌───────────────────────────▼──────────────────────────────────┐
│ Data                                                         │
│  Room: raw_touch_event, raw_sensor_event, feature_vector,    │
│        alert_log                                             │
│  Model store: serialized forest + metadata (filesDir)        │
│  Settings: DataStore (enrollment state, thresholds, config)  │
└──────────────────────────────────────────────────────────────┘
```

## Documents

| File | Content |
|---|---|
| [`project_setup.md`](project_setup.md) | Gradle structure, package layout, how the app consumes `kotlinAlgorithm/` |
| [`components.md`](components.md) | ForegroundService, extraction loop, RetrainWorker, Reactor, EnrollmentManager |
| [`enrollment.md`](enrollment.md) | Enrollment flow, minimum-data criteria, on-device threshold calibration |
| [`model_lifecycle.md`](model_lifecycle.md) | Model serialization, versioning, threshold semantics, storage |
| [`permissions_manifest.md`](permissions_manifest.md) | Manifest declarations and per-permission justification |
| [`configuration.md`](configuration.md) | Centralized constants and provisional-vs-frozen status |
| [`testing.md`](testing.md) | Verification strategy and acceptance checklist |

## Design rules carried over from existing specs

- Timestamps are `Long` nanoseconds from `SystemClock.elapsedRealtimeNanos()`, scoped by a capture-session identity; events are never mixed across sessions (see `window_statistics/windowing.md` and `kotlinAlgorithm/AGENTS.md`).
- Events must be delivered chronologically; the extraction watermark only advances after all earlier events have arrived; late arrivals are rejected.
- A session uses either raw touch detection or preclassified gestures per gesture, never both.
- The anomaly score is **not** a probability of owner identity (see [`model_lifecycle.md`](model_lifecycle.md)).
- All data stays on-device; nothing leaves the phone.
