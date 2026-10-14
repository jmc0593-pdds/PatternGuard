# Data Model

The feature extractor works on four Room entities. Raw events arrive from Android callbacks, gestures are derived from the touch stream, and the final `FeatureVector` is the long-lived artifact consumed by the Isolation Forest and the retraining pipeline.

## Entity overview

```
RawTouchEvent ──► GestureEvent ──┐
                                  ├──► FeatureVector
RawSensorEvent ───────────────────┘
```

## `RawTouchEvent`

One row per `MotionEvent` dispatched by the capture layer.

| Field | Type | Description |
|---|---|---|
| `id` | `Long` (PK) | Auto-generated primary key |
| `timestamp` | `Long` | Nanoseconds since boot (`elapsedRealtimeNanos`), used for ordering and windowing |
| `action` | `Int` | Android `MotionEvent.getActionMasked()` value |
| `x` | `Float` | X coordinate in screen pixels |
| `y` | `Float` | Y coordinate in screen pixels |
| `pressure` | `Float` | Normalized pressure (`0..1`) |
| `size` | `Float` | Normalized touch size (`0..1`) |
| `pointerId` | `Int` | Pointer index / id for multi-touch |

**Index**: composite index on `(timestamp)` for fast range queries.

## `RawSensorEvent`

One row per accelerometer or gyroscope sample.

| Field | Type | Description |
|---|---|---|
| `id` | `Long` (PK) | Auto-generated primary key |
| `timestamp` | `Long` | Nanoseconds since boot, matching the sensor event timestamp |
| `type` | `String` | `"ACCEL"` or `"GYRO"` |
| `x` | `Float` | X axis value |
| `y` | `Float` | Y axis value |
| `z` | `Float` | Z axis value |

**Index**: composite index on `(timestamp, type)` for filtered range queries.

## `GestureEvent`

Derived from `RawTouchEvent` sequences by the gesture detector running inside the extraction worker.

| Field | Type | Description |
|---|---|---|
| `id` | `Long` (PK) | Auto-generated primary key |
| `startTimestamp` | `Long` | Timestamp of the first `ACTION_DOWN` |
| `endTimestamp` | `Long` | Timestamp of the last `ACTION_UP` |
| `type` | `String` | `"TAP"`, `"SWIPE"`, or `"SCROLL"` |
| `durationMs` | `Float` | `endTimestamp - startTimestamp` in milliseconds |
| `distancePx` | `Float` | Euclidean distance between start and end points |
| `velocityPxMs` | `Float` | `distancePx / durationMs` |
| `meanPressure` | `Float` | Average pressure across the gesture samples |
| `meanSize` | `Float` | Average touch size across the gesture samples |
| `startX` | `Float` | Start X coordinate |
| `startY` | `Float` | Start Y coordinate |
| `endX` | `Float` | End X coordinate |
| `endY` | `Float` | End Y coordinate |

**Index**: index on `(endTimestamp)` because gestures are assigned to the window that contains their end timestamp.

### Gesture classification rules

| Type | Heuristic |
|---|---|
| `TAP` | Short duration (< 200 ms) and small displacement (< 20 px) |
| `SWIPE` | Quick straight movement with a clear start/end |
| `SCROLL` | Longer continuous movement, often with intermediate points; lower velocity than a swipe |

These thresholds are configurable and will be tuned in the Python prototype.

## `FeatureVector`

One row per completed time window. This is the only entity that lives beyond the ring buffer.

| Field | Type | Description |
|---|---|---|
| `id` | `Long` (PK) | Auto-generated primary key |
| `windowStart` | `Long` | Window start timestamp in nanoseconds |
| `windowEnd` | `Long` | Window end timestamp in nanoseconds |
| `sourceLabels` | `String` | Comma-separated list of signal sources used, e.g. `"touch,accel,gyro"` |
| `values` | `String` | JSON array of the 27 feature values in the fixed order defined in `feature_schema.md` |
| `ingestionTime` | `Long` | Timestamp when the vector was produced |

**Index**: unique index on `(windowStart, windowEnd)` to prevent duplicate vectors, plus a range index on `(windowEnd)` for retraining queries.

## Lifecycle rules

| Entity | Enrollment phase | Normal operation |
|---|---|---|
| `RawTouchEvent` | Kept until enrollment ends or max 30 days | Purged when older than the ring buffer (default 5–10 min) |
| `RawSensorEvent` | Kept until enrollment ends or max 30 days | Purged when older than the ring buffer (default 5–10 min) |
| `GestureEvent` | Kept with raw events | Derived on demand from buffered raw events; not persisted separately in production |
| `FeatureVector` | Kept indefinitely during calibration | Kept for the retraining sliding window (default 30 days) |

## Notes

- `timestamp` fields are stored as `Long` nanoseconds from `SystemClock.elapsedRealtimeNanos()` to avoid clock skew when the device sleeps.
- `FeatureVector.values` is stored as JSON for flexibility during experimentation. Once the schema is frozen, consider a typed `@Embedded` class for better query performance.
- The gesture detector must be deterministic: the same raw touch sequence must always produce the same `GestureEvent` list, otherwise re-extraction from the enrollment buffer would yield inconsistent vectors.
