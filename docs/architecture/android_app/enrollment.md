# Enrollment and Calibration

Owner baseline construction, entirely on-device.

## Flow

```
[StatusScreen] "Start enrollment"
        │
        ▼
[EnrollmentScreen] monitoring runs; progress = collected vectors vs. minimum
        │  (user may pause/resume; raw events kept, cleanup suspended)
        ▼
Minimum met → "Finish enrollment" enabled (auto-trigger optional)
        │
        ▼
[CALIBRATING] train baseline + calibrate threshold (Dispatchers.Default)
        │
        ▼
[ACTIVE] scoring + Reactor observation mode
```

## Screens

| Screen | Content |
|---|---|
| `EnrollmentScreen` | Explains what is captured (motion + in-app touch), that nothing leaves the device, and consent copy. Live progress: collected owner vectors, elapsed enrollment time, minimum target. Pause/resume and cancel buttons. |
| `CalibratingScreen` | Indeterminate progress while the baseline is trained and the threshold calibrated; then a result summary (vectors used, calibrated threshold, chosen operating point). |
| `StatusScreen` | Current state (IDLE/ENROLLING/CALIBRATING/ACTIVE), last window score, monitoring on/off toggle, "recalibrate" and "reset baseline" actions. |

## Minimum data criteria (before baseline training)

| Criterion | Default | Rationale |
|---|---|---|
| `ENROLLMENT_MIN_VECTORS` | 300 vectors (≈2.5 h of captured activity at 30 s/window) | Subsample size is 256; training on fewer than ~2× subsample is not meaningful |
| `ENROLLMENT_MIN_DURATION_HOURS` | 4 h wall-clock of enrollment | Spreads capture across contexts; guards against a single-session unrepresentative baseline |
| `ENROLLMENT_MAX_DAYS` | 30 | Hard cap on raw-event retention per `retention_policy.md` |

If the user finishes early, the app warns that the baseline may be weak but still allows completion (educational MVP choice; record it).

## Baseline training

1. Load all `feature_vector` rows for the enrollment period, project each to the 17 model inputs.
2. Split chronologically: first **80% → train**, last **20% → calibration set**.
3. `IsolationForest.fit(trainVectors, IsolationForestConfig())` — deterministic given config + data (`randomSeed = 42`).
4. Persist via `ModelStore.swap` (see [`model_lifecycle.md`](model_lifecycle.md)).

## Threshold calibration

- Score every calibration-set vector with the fitted forest.
- Threshold = the **95th percentile** of owner scores (operating point `fpr_05`, matching the Python protocol: strict `score > threshold` ⇒ alert).
- Persist the threshold inside the `ModelArtifact`.
- If calibration scores are degenerate (all equal), fall back to `threshold = that score` and flag the baseline as low-confidence in the result summary — never invent a percentile.

## Semantics and limits (must be stated in code comments and UX copy)

- The score is an **anomaly score in `(0,1]`**, not P(owner). A 5% target FPR on calibration data does not guarantee 5% on unseen sessions (the HMOG run measured 6.14% on reserved test data).
- Enrollment data is owner-only by construction; there are no labeled intruder samples.
- Recalibration is always possible; the previous baseline is replaced atomically and old vectors/raw events are purged on reset.
