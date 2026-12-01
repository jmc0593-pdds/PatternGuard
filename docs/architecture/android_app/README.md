# Android App — PatternGuard

Application-level architecture for the implemented Android research prototype. Numerical contracts live in [`../feature_extractor`](../feature_extractor/README.md), [`../window_statistics`](../window_statistics/README.md), and the pure Kotlin/JVM modules under `kotlinAlgorithm/`. This documentation distinguishes implemented behavior from deferred design proposals.

## Current implementation

- User-started accelerometer and gyroscope capture in `MonitoringForegroundService`, with a persistent notification and Stop action.
- Session-scoped, complete 30-second windows; Room raw-sample buffering, vector persistence, and transactional checkpoint advancement.
- A Compose status page with sensor/sample diagnostics, consent, enrollment, and observation-mode score display.
- Owner enrollment, chronological 80/20 training/calibration, deterministic Kotlin Isolation Forest, and owner-calibrated threshold.
- Validated JSON baseline persistence using `AtomicFile`, lazy loading, and consistent score/threshold snapshots.
- Per-window `score_log` records while ACTIVE. Scoring errors are shown separately and do not fail an already committed capture window.
- Retryable enrollment errors and a confirmation dialog before destructive baseline/data reset.
- Periodic WorkManager retraining over the sliding 30-day vector window (24 h, `BatteryNotLow`), with an owner review for anomalous windows and a user-selectable STRICT/ADAPTIVE eligibility policy. Retraining remains observation-only: it updates the baseline but takes no autonomous action.

## Not implemented or validated

Touch capture, system-wide accessibility collection, usage statistics, an alert-log screen, anomaly notifications/hysteresis, and boot-start settings are not implemented. There is no blocking, locking, or autonomous reaction. The service notification describes capture, not an anomaly decision.

The motion-only Android adapter does not reproduce HMOG's complete signal availability: `gesture_density` is not observed and remains zero. Since schema 1.2.0 the accelerometer channel captures `TYPE_LINEAR_ACCELERATION` (gravity removed), matching the HMOG signal contract; vectors and models recorded under 1.1.0 included gravity and are invalidated by schema-version checks. Missing dimensions are labeled not observed, not evidence of normal behavior. Recognition quality, controlled handovers, cross-day generalization, and battery/resource cost remain pending independent real-device evaluation.

## Provisional implementation settings

| Setting | Current value | Status |
|---|---|---|
| Window | 30,000 ms, non-overlapping | Experimental candidate |
| Model projection | 17 inputs, extraction indices 12–28 | Experimental candidate |
| Extraction schema | 29 values, version 1.2.0 (linear acceleration) | Candidate contract |
| Operating point | `fpr_05`, strict `score > threshold` | Calibration target, not a deployment guarantee |

The Python HMOG selection motivated these settings; it does not validate Android recognition performance. No schema, projection, duration, or retention changes are part of the model-reliability work.

## Runtime wiring

```text
MainActivity / StatusViewModel
    AppContainer
        MonitoringForegroundService -> MotionSensorSource -> CaptureEngine
        CaptureRepository -> Room motion.db
        EnrollmentManager -> BaselineTrainer -> IsolationForest -> ModelStore
        RetrainWorker -> RetrainManager -> BaselineTrainer -> ModelStore
        post-commit callback -> Scorer.evaluate -> score_log
```

`CaptureRepository` commits each vector/checkpoint before invoking the scoring callback. Ordinary callback errors update a separate `scoringError` StateFlow; cancellation still propagates. Enrollment actions run through `StatusViewModel`, which serializes UI submissions and exposes errors/busy state. All data remains local; no network permission is added.

## Storage and retention

| Data | Actual storage |
|---|---|
| Raw sensor samples, sessions, feature vectors, scores | Room `motion.db`, schema version 3 |
| Baseline | `filesDir/model/baseline.json` and platform-managed atomic recovery files |
| Enrollment state and start timestamp | SharedPreferences `enrollment` |
| Retraining toggles, policy, and last-run status | SharedPreferences `retrain` |

Raw samples have a ten-minute buffer during capture/cleanup; vectors have thirty-day retention. Cleanup also runs at startup, including during enrollment; there is no worker enforcing an exact deletion deadline while the app is stopped. Score history currently has no automatic age-based purge; confirmed reset purges scores, vectors, and raw samples. Session metadata is retained subject to existing session cleanup.

## Documents and verification

| Document | Content |
|---|---|
| [`project_setup.md`](project_setup.md) | Build layout and tooling, with deferred design identified |
| [`components.md`](components.md) | Actual runtime components and future policy boundaries |
| [`enrollment.md`](enrollment.md) | State transitions, calibration, errors, and limitations |
| [`model_lifecycle.md`](model_lifecycle.md) | Serialization, validation, atomic storage, scoring |
| [`permissions_manifest.md`](permissions_manifest.md) | Permissions and future distribution considerations |
| [`configuration.md`](configuration.md) | Actual constant ownership versus proposed tunables |
| [`testing.md`](testing.md) | Executed checks, commands, and pending acceptance work |

Synthetic emulator tests verify implementation behavior, not identity accuracy. See `testing.md` for the latest executed checks. Do not install, reset, or run connected tests on a phone containing an ongoing collection without separate explicit approval.
