# Enrollment and Calibration

Implemented owner-baseline construction runs entirely on-device through the enrollment section of the Compose status page. Separate enrollment/calibration screens, automatic completion, and automatic retraining are not implemented.

## Flow and recovery

```text
IDLE or ACTIVE -> Start enrollment -> ENROLLING
ENROLLING -> Finish enrollment -> CALIBRATING -> ACTIVE
                                  |
                                  +-- failure/cancellation -> ENROLLING
```

- Starting records the wall-clock start timestamp in SharedPreferences `enrollment`. Capture must be started separately with consent; enrollment itself does not start sensors.
- Progress counts persisted vectors since enrollment start and elapsed wall-clock time. Capture may be stopped/resumed independently. Raw cleanup is not suspended during enrollment.
- Cancel returns to ACTIVE when a valid previous baseline exists, otherwise IDLE. An unreadable previous baseline produces a recoverable error rather than silent deletion.
- Finish persists CALIBRATING before dispatching training to `Dispatchers.Default`. Unfinished failures/cancellation return to ENROLLING. Process recreation maps persisted CALIBRATING back to ENROLLING.
- The previous baseline survives unsuccessful recalibration; scoring remains gated by ACTIVE state.
- The UI submits actions through `StatusViewModel`, exposes a busy state, prevents duplicate submissions, and displays recoverable errors. Finish is disabled with zero vectors; the manager also rejects empty input.

## Minimum data criteria

| Criterion | Current value | Interpretation |
|---|---|---|
| `MIN_VECTORS` | 300 | About 2.5 hours of nonempty 30-second windows; an MVP heuristic, not a recognition guarantee |
| `MIN_DURATION_MILLIS` | 4 hours | Wall-clock spread; not measured active-use time |
| Vector retention | 30 days | Existing cleanup applies during capture and startup |

Early completion with nonempty data remains permitted. The manager derives `earlyFinish` from actual count/time as well as the caller's explicit early flag; missing minimums cannot be hidden by passing false. Low confidence is set for early completion or identical calibration scores. At the 300-vector minimum the chronological training partition has 240 vectors, below the configured 256 subsample cap; the forest uses the available training size. These minimums are not promoted as empirically sufficient.

## Training and threshold

1. Query `feature_vector` rows with `persistedAtMillis >= enrollmentStartedAtMillis`, ordered by persistence time and id. This is the implementation's chronological order, not a verified cross-day/session partition or immunity to wall-clock changes.
2. Project canonical 29-value vectors to the 17 `motion_only` inputs, indices 12–28.
3. First 80% train, last 20% calibrate. With one vector only, reuse the training vector for calibration and mark low confidence; this is not an independent evaluation.
4. Fit deterministic Kotlin `IsolationForest` using defaults: 100 trees, subsample cap 256, maximum depth 8, seed 42.
5. Score calibration inputs and select the nearest-rank 95th percentile. Identical scores yield that score and a low-confidence result.
6. Check cancellation before publishing, atomically persist the validated artifact, invalidate the scorer, and switch to ACTIVE. A completed publication is not rolled back solely because cancellation arrives on return from the background dispatcher.

The anomaly score is in `(0,1]`, higher means more anomalous, and alerts use strict `score > threshold`. It is not P(owner). A target 5% calibration FPR does not guarantee 5% on unseen sessions. The historical HMOG reserved-test FPR of 6.14% does not measure this Android capture setup.

## Observation scoring and reset

While ACTIVE, the repository's post-commit callback obtains a consistent score/threshold snapshot and inserts `score_log`. A scoring/logging error preserves the already committed vector/checkpoint, surfaces a separate message, and permits later windows to continue. Cancellation propagates. No locking, blocking, anomaly notification, hysteresis, or automatic baseline update is enabled.

Reset requires the UI's explicit destructive-action confirmation. It removes the stored model, cached scorer, vectors, raw samples, and score history; session metadata remains. It is disallowed during calibration. File and Room deletion are not a cross-resource transaction; partial failure is reported and can be retried. The training result summary/low-confidence flags are currently in memory and are not restored after process recreation; persisted state/model still support scoring.

## Verification and pending evaluation

`EnrollmentLifecycleTest` uses isolated in-memory Room, test-specific preferences, a temporary baseline directory, deterministic timestamps, and synthetic vectors. It covers chronological fit/calibration, minimum and early completion, single/empty/degenerate input, cancel/recreation, failed replacement/retry, reset, observation logging, and capture continuation/cancellation boundaries. `EnrollmentUiTest` checks reset confirmation and busy-state controls. See [`testing.md`](testing.md) for executed results.

No current owner-only enrollment data establishes intruder detection performance. Independent held-out real sessions, controlled consented handovers, context/source coverage, false alerts per session, detection delay, and physical-device resource measurements remain pending. Do not tune against future evaluation sessions or treat synthetic tests as biometric validation.
