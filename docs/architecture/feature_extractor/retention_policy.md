# Retention Policy

This document defines how long each type of feature-extractor data is kept, aligning with the governance rules in `docs/artifact2/dataset_inventory.md` (DAT-01 and DAT-06).

## Goals

1. **Privacy-first**: raw touch coordinates and sensor traces are temporary by design.
2. **Model utility**: feature vectors and enrollment data are kept long enough to train and retrain the Isolation Forest.
3. **Storage bounded**: no table grows without an explicit upper limit.

## Phases

### Phase 1 — Enrollment / calibration

Triggered while the owner is building the baseline.

| Data | Retention | Reason |
|---|---|---|
| `RawTouchEvent` | Kept until enrollment completes, or max 30 days | Allows re-extraction with different feature/window settings during development |
| `RawGestureEvent` (accessibility-derived) | Same retention as raw events (`raw_gesture_event`) | Touch metadata needed for re-extraction |
| `RawSensorEvent` | Kept until enrollment completes, or max 30 days | Same as above |
| `GestureEvent` | Derived from raw events; kept with raw buffer | Re-derivation must be possible |
| `FeatureVector` | Kept indefinitely during enrollment | Grows the training set for the baseline model |

Enrollment must be explicitly started and stopped by the user. The 30-day hard cap prevents unbounded storage if the user forgets to finish calibration.

### Phase 2 — Normal operation

Triggered after the baseline model is trained.

| Data | Retention | Reason |
|---|---|---|
| `RawTouchEvent` | Ring buffer of 5–10 minutes (default: 10 min) | Supports cross-boundary gestures and overlapping windows; then purged |
| `RawGestureEvent` | Same ring buffer, same cleanup queries as raw sensor events | Gestures must survive until their window is committed |
| `RawSensorEvent` | Ring buffer of 5–10 minutes (default: 10 min) | Same as above |
| `GestureEvent` | Not persisted separately; derived on demand inside the worker | Avoids duplicate storage |
| `FeatureVector` | Retraining sliding window (default: 30 days) | Used by periodic Isolation Forest retraining and for audit/debugging |

## Cleanup mechanics

The cleanup runs at the end of every extraction-loop iteration (see [`pipeline.md`](pipeline.md)).

```kotlin
if (enrollmentActive) {
    // do not delete raw events
} else {
    val cutoff = windowEnd - ringBufferMs
    rawTouchDao.deleteOlderThan(cutoff)
    rawSensorDao.deleteOlderThan(cutoff)
}

val vectorCutoff = windowEnd - retrainWindowMs
featureVectorDao.deleteOlderThan(vectorCutoff)
```

- Cleanup is **idempotent**: running it multiple times for the same window does not corrupt state.
- Cleanup uses the **window end timestamp** as the reference point, not the current time, to avoid race conditions with delayed sensor samples.

## Configurable constants

| Constant | Default | Range | Notes |
|---|---|---|---|
| `ENROLLMENT_MAX_DAYS` | 30 | 7–90 | Hard cap on raw-event retention during enrollment |
| `RAW_RING_BUFFER_MINUTES` | 10 | 1–30 | Minutes of raw events kept after enrollment |
| `FEATURE_VECTOR_RETENTION_DAYS` | 30 | 7–90 | Days of feature vectors kept for retraining |

These values are stored in a configuration class / `SharedPreferences` and can be adjusted without changing the schema.

## GDPR / privacy alignment

- **Legal basis**: legitimate interest for fraud prevention (Art. 6(1)(f)) plus explicit consent for behavioral biometric data (Art. 9).
- **Raw events**: categorized as highly sensitive behavioral biometric signals; kept only seconds to minutes in normal operation (DAT-06).
- **Feature vectors**: aggregated, less sensitive, but still personal; kept for the retraining window and deleted when no longer needed (DAT-01).
- **User control**: the owner can reset the baseline at any time, which triggers deletion of all feature vectors and raw-event buffers.

## Edge cases

| Scenario | Handling |
|---|---|
| Worker crash before cleanup | Raw events stay in the buffer; next run retries extraction and cleanup |
| Device reboot during enrollment | Raw events are in Room and persist across reboots until enrollment ends or 30-day cap |
| User disables retraining | `FeatureVector` retention can be shortened to the minimum needed for anomaly scoring (e.g. 7 days) |
| Very low activity | Tables stay small naturally; cleanup still runs every window |

## Verification checklist

- [ ] No raw event row survives longer than `RAW_RING_BUFFER_MINUTES` after enrollment.
- [ ] No feature vector row survives longer than `FEATURE_VECTOR_RETENTION_DAYS`.
- [ ] Enrollment mode prevents raw-event deletion.
- [ ] Cleanup is part of the same worker transaction as feature insertion.
- [ ] Constants are centralized and documented.
