# Extraction Pipeline

This document describes the end-to-end flow from raw Android events to a feature vector consumed by the Isolation Forest.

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
                   │ every window interval
                   ▼
┌─────────────────────────────────────────────────────────────┐
│ FeatureExtractorWorker (CoroutineWorker)                  │
│  1. Determine next window to process                      │
│  2. Query raw events in [start, end)                       │
│  3. Detect gestures from touch events                       │
│  4. Aggregate motion sensor statistics                      │
│  5. Build FeatureVector according to schema                 │
│  6. Insert FeatureVector into Room                        │
│  7. Invoke IsolationForest scorer                         │
│  8. Delete raw events outside the ring buffer             │
└──────────────────┬──────────────────────────────────────────┘
                   │ vector + score
                   ▼
┌─────────────────────────────────────────────────────────────┐
│ Consumers                                                   │
│  • IsolationForest baseline / retraining sliding window   │
│  • Reactor: alert, lock, or log based on anomaly score     │
└─────────────────────────────────────────────────────────────┘
```

## Capture layer

### Motion sensors

The `ForegroundService` registers listeners for:

- `Sensor.TYPE_ACCELEROMETER`
- `Sensor.TYPE_GYROSCOPE`

Each `onSensorChanged` callback writes a `RawSensorEvent` row to Room. The timestamp used is `event.timestamp` (sensor time in nanoseconds) or `SystemClock.elapsedRealtimeNanos()` if needed for consistency.

### Touch events

For the MVP, touch events are captured only while the user interacts with the PatternGuard app itself or a dedicated calibration activity. Each `MotionEvent` is mapped to a `RawTouchEvent` row. System-wide touch capture via `AccessibilityService` is out of scope for the MVP.

## Worker scheduling

- **Initial delay**: none; worker runs as soon as the service starts.
- **Repeat interval**: 15 seconds, matching the default window size.
- **Backoff policy**: exponential backoff on failure, capped at 5 minutes.
- **Constraints**: requires battery not low (configurable).
- **Unique work name**: `patternguard.feature_extractor` to prevent duplicate workers.

```kotlin
val request = PeriodicWorkRequestBuilder<FeatureExtractorWorker>(
    15, TimeUnit.SECONDS,
    5, TimeUnit.SECONDS   // flex interval
).build()
WorkManager.getInstance(context)
    .enqueueUniquePeriodicWork(
        "patternguard.feature_extractor",
        ExistingPeriodicWorkPolicy.KEEP,
        request
    )
```

## Worker steps

### 1. Determine the window

The worker keeps track of the last processed `windowEnd`. The next window is:

```
windowStart = lastWindowEnd
windowEnd   = windowStart + windowDurationMs
```

If the current time is before `windowEnd`, the worker returns early.

### 2. Query raw events

```kotlin
touchEvents  = rawTouchDao.inRange(windowStart, windowEnd)
sensorEvents = rawSensorDao.inRange(windowStart, windowEnd)
```

### 3. Detect gestures

Run the gesture detector on `touchEvents`. The detector must buffer events by `pointerId` and produce a list of `GestureEvent` objects whose `endTimestamp` falls inside `[windowStart, windowEnd)`.

### 4. Aggregate features

- Compute gesture-derived statistics from the gesture list.
- Split sensor events by type (`ACCEL` / `GYRO`) and compute per-axis means, standard deviations, and magnitude stats.

### 5. Build and insert the `FeatureVector`

- Serialize the 29 values as a JSON array in the fixed order defined in `feature_schema.md`.
- Insert into `FeatureVector` table with `windowStart`, `windowEnd`, `sourceLabels`, and `ingestionTime`.

### 6. Score and react

The worker invokes the Isolation Forest scorer synchronously with the new vector. The resulting anomaly score is passed to the `Reactor` component (or logged if the Reactor is not yet integrated).

### 7. Cleanup

- If enrollment is active: do **not** delete raw events.
- If enrollment is complete: delete `RawTouchEvent` and `RawSensorEvent` rows with `timestamp < windowEnd - ringBufferMs`.

The cleanup runs in the same database transaction as the vector insertion when possible, so a failure leaves raw events intact for retry.

## Idempotency and retries

- The `FeatureVector` table has a unique index on `(windowStart, windowEnd)`. Re-running the worker for the same window results in an `UPSERT` / `ON CONFLICT REPLACE` behavior, depending on Room configuration.
- If feature extraction fails, raw events remain in the buffer and the next worker invocation retries the same window.

## Threading

- All database reads/writes happen on the worker's coroutine dispatcher (`Dispatchers.Default`).
- The gesture detector and statistical aggregations are CPU-bound and run on the same dispatcher.
- Sensor callbacks must not block; they only insert rows.

## Interaction with enrollment

During enrollment, the worker still runs every 15 seconds and produces `FeatureVector` rows, but it does **not** trigger anomaly scoring or raw-event cleanup. The stored raw events and vectors are used later to build the owner's baseline model.

## Interaction with retraining

A separate `WorkManager` retrain job queries `FeatureVector` rows from the last 30 days, rebuilds the Isolation Forest, and updates the model. The feature extractor itself does not perform retraining; it only produces vectors.
