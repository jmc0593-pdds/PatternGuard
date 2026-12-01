# Extraction Pipeline

This document describes the end-to-end flow from raw Android events to a feature vector consumed by the Isolation Forest. The windowing and statistical rules are defined in [`../window_statistics`](../window_statistics/README.md).

## High-level diagram

```
┌─────────────────────────────────────────────────────────────┐
│ Capture layer                                               │
│  • ForegroundService registers SensorManager listeners      │
│  • In-app touch dispatch writes to Room                     │
│  (MVP only; system-wide AccessibilityService comes later)   │
└──────────────────┬──────────────────────────────────────────┘
                   │ raw events
                   ▼
┌─────────────────────────────────────────────────────────────┐
│ Room buffer                                                 │
│  • RawTouchEvent                                            │
│  • RawSensorEvent                                           │
└──────────────────┬──────────────────────────────────────────┘
                   │ every completed window
                   ▼
┌─────────────────────────────────────────────────────────────┐
│ Extraction loop (inside ForegroundService, coroutine)      │
│  1. Determine next window to process                       │
│  2. Query raw events with pre-window history               │
│  3. Detect gestures from touch events                      │
│  4. Aggregate motion sensor statistics                     │
│  5. Build FeatureVector according to schema                │
│  6. Insert FeatureVector into Room                         │
│  7. Invoke IsolationForest scorer                          │
│  8. Delete raw events outside the ring buffer              │
└──────────────────┬──────────────────────────────────────────┘
                   │ vector + score
                   ▼
┌─────────────────────────────────────────────────────────────┐
│ Consumers                                                   │
│  • IsolationForest baseline / retraining sliding window    │
│  • Reactor: alert, lock, or log based on anomaly score     │
└─────────────────────────────────────────────────────────────┘
```

## Capture layer

### Motion sensors

The `ForegroundService` registers listeners for:

- `Sensor.TYPE_LINEAR_ACCELERATION` (gravity removed; matches the HMOG signal contract since schema 1.2.0)
- `Sensor.TYPE_GYROSCOPE`

Each `onSensorChanged` callback writes a `RawSensorEvent` row to Room. The timestamp used is `event.timestamp` (sensor time in nanoseconds) or `SystemClock.elapsedRealtimeNanos()` if needed for consistency. Every event is tagged with the current capture-session identity so samples are never mixed across reboots or service restarts.

### Touch events

For the MVP, touch events are captured only while the user interacts with the PatternGuard app itself or a dedicated calibration activity. Each `MotionEvent` is mapped to a `RawTouchEvent` row. System-wide touch capture via `AccessibilityService` is out of scope for the MVP.

## Extraction loop scheduling

**`PeriodicWorkRequest` cannot run every 15 seconds**: WorkManager's minimum periodic interval is 15 minutes (flex of at least 5 minutes). The design is therefore split:

- **Window extraction** runs as a coroutine loop inside the always-running `ForegroundService`. After each completed window it computes `windowEnd` for the next one and `delay(windowEnd - now)` until it is due. This keeps extraction accurate to the window size without depending on WorkManager timing.
- **WorkManager** is reserved for the periodic **retraining** job (see "Interaction with retraining") with an interval well above its minimum, plus the battery constraint already defined.

If the ForegroundService is later replaced, the extraction loop must be replaced by an equivalent scheduler; `AlarmManager` with exact alarms is the fallback but must not be used at a 15-second cadence in normal operation.

```kotlin
// Inside the ForegroundService scope
while (isActive) {
    val window = windowPlanner.nextWindow()
    val waitMs = window.end - SystemClock.elapsedRealtime()
    if (waitMs > 0) delay(waitMs)
    runExtraction(window)
}
```

## Extraction steps

### 1. Determine the window

The loop keeps track of the last processed `windowEnd`. The next window is:

```
windowStart = lastWindowEnd
windowEnd   = windowStart + windowDurationMs
```

If the current time is before `windowEnd`, the loop sleeps until it is due. See [`windowing.md`](../window_statistics/windowing.md) for alignment and capture-session rules.

### 2. Query raw events

```kotlin
// Sensor samples: only what falls inside the window.
sensorEvents = rawSensorDao.inRange(windowStart, windowEnd, sessionId)

// Touch events: history BEFORE the window is also required, because a
// gesture that started before windowStart may end inside the window.
touchEvents = rawTouchDao.inRange(gestureLookbackStart, windowEnd, sessionId)
```

`gestureLookbackStart` is bounded by the ring buffer (default 10 minutes of history). The gesture detector, not the query, decides which gestures belong to the window — by end timestamp.

### 3. Detect gestures

Run the gesture detector on `touchEvents`. The detector must buffer events by `pointerId` and produce a list of `GestureEvent` objects whose `endTimestamp` falls inside `[windowStart, windowEnd)`. Canceled, incomplete, unclassified, or nonpositive-duration gestures are excluded.

### 4. Aggregate features

- Compute gesture-derived statistics from the gesture list (equal weight per gesture).
- Split sensor events by type (`ACCEL` / `GYRO`) and compute per-axis means, population standard deviations, and per-sample magnitude stats.

All formulas live in [`window_statistics/README.md`](../window_statistics/README.md); this pipeline only orchestrates their application.

### 5. Build and insert the `FeatureVector`

- Serialize the 29 values as a JSON array in the fixed order defined in [`feature_schema.md`](../window_statistics/feature_schema.md).
- Insert into `FeatureVector` table with `windowStart`, `windowEnd`, `sourceLabels`, `ingestionTime`, and the capture-session identity.

### 6. Score and react

The worker invokes the Isolation Forest scorer synchronously with the new vector. The resulting anomaly score is passed to the `Reactor` component (or logged if the Reactor is not yet integrated).

### 7. Cleanup

- If enrollment is active: do **not** delete raw events.
- If enrollment is complete: delete `RawTouchEvent` and `RawSensorEvent` rows with `timestamp < windowEnd - ringBufferMs`.

The cleanup runs in the same database transaction as the vector insertion when possible, so a failure leaves raw events intact for retry.

## Idempotency and retries

- The `FeatureVector` table has a unique index on `(windowStart, windowEnd)` scoped by capture session. Re-running extraction for the same window results in an `UPSERT` / `ON CONFLICT REPLACE` behavior, depending on Room configuration.
- If feature extraction fails, raw events remain in the buffer and the next extraction retries the same window.

## Threading

- All database reads/writes happen on the extraction coroutine's dispatcher (`Dispatchers.Default`).
- The gesture detector and statistical aggregations are CPU-bound and run on the same dispatcher.
- Sensor callbacks must not block; they only insert rows.

## Interaction with enrollment

During enrollment, the loop still produces a `FeatureVector` per completed window, but it does **not** trigger anomaly scoring or raw-event cleanup. The stored raw events and vectors are used later to build the owner's baseline model.

## Interaction with retraining

A separate `WorkManager` retrain job (periodic interval ≥ 15 minutes) queries `FeatureVector` rows from the last 30 days, rebuilds the Isolation Forest, and updates the model. The feature extractor itself does not perform retraining; it only produces vectors.
