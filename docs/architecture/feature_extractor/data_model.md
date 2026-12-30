# Data Model

The feature extractor works on four Room entities. Raw events arrive from Android callbacks, gestures are derived from the touch stream, and the final `FeatureVector` is the long-lived artifact consumed by the Isolation Forest and the retraining pipeline. Statistical definitions live in [`../window_statistics`](../window_statistics/README.md); this document only describes storage.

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
| `sessionId` | `Long` | Capture-session identity (boot epoch + service start); events are never compared across sessions |
| `timestamp` | `Long` | Nanoseconds since boot (`elapsedRealtimeNanos`), valid only within `sessionId` |
| `action` | `Int` | Android `MotionEvent.getActionMasked()` value |
| `x` | `Float` | X coordinate in screen pixels |
| `y` | `Float` | Y coordinate in screen pixels |
| `pressure` | `Float` | Pressure as reported by the device; availability and range are device-dependent, not assumed 0..1 |
| `size` | `Float` | Touch size as reported by the device; same availability caveat |
| `pointerId` | `Int` | Pointer index / id for multi-touch |

**Index**: composite index on `(sessionId, timestamp)` for fast range queries.

## `RawSensorEvent`

One row per accelerometer or gyroscope sample.

| Field | Type | Description |
|---|---|---|
| `id` | `Long` (PK) | Auto-generated primary key |
| `sessionId` | `Long` | Capture-session identity |
| `timestamp` | `Long` | Nanoseconds since boot, matching the sensor event timestamp |
| `type` | `String` | `"ACCEL"` or `"GYRO"` |
| `x` | `Float` | X axis value |
| `y` | `Float` | Y axis value |
| `z` | `Float` | Z axis value |

**Index**: composite index on `(sessionId, timestamp, type)` for filtered range queries.

## `GestureEvent`

Derived from `RawTouchEvent` sequences by the gesture detector running inside the extraction loop. Computed attributes (duration in ms, Euclidean displacement in px, velocity as displacement/duration in px/ms, per-gesture mean pressure/size) follow the formulas in [`window_statistics/README.md`](../window_statistics/README.md).

| Field | Type | Description |
|---|---|---|
| `id` | `Long` (PK) | Auto-generated primary key |
| `sessionId` | `Long` | Capture-session identity inherited from its raw events |
| `startTimestamp` | `Long` | Timestamp of the first `ACTION_DOWN` |
| `endTimestamp` | `Long` | Timestamp of the last `ACTION_UP` |
| `type` | `String` | `"TAP"`, `"SWIPE"`, or `"SCROLL"` |
| `durationMs` | `Float` | `endTimestamp - startTimestamp` in milliseconds |
| `distancePx` | `Float` | Euclidean displacement between start and end points |
| `velocityPxMs` | `Float` | `distancePx / durationMs` |
| `meanPressure` | `Float?` | Average pressure across the gesture samples; null if pressure unsupported |
| `meanSize` | `Float?` | Average touch size across the gesture samples; null if size unsupported |
| `startX` | `Float` | Start X coordinate |
| `startY` | `Float` | Start Y coordinate |
| `endX` | `Float` | End X coordinate |
| `endY` | `Float` | End Y coordinate |

**Index**: index on `(sessionId, endTimestamp)` because gestures are assigned to the window that contains their end timestamp.

### `RawGestureEvent` (accessibility-derived, implemented)

On Android there is no raw touch stream: `TouchCaptureAccessibilityService`
converts `TYPE_VIEW_CLICKED`/`TYPE_VIEW_SCROLLED` into gesture rows persisted
in `raw_gesture_event` (`sessionId`, `timestampNanos` = end, `startNanos`,
`type` = TAP/SCROLL, `durationMs`, `distancePx`, `velocityPxMs`,
`ingestedAtMillis`). These rows feed `WindowFeatureExtractor.acceptGesture`
per window, like the `GestureEvent` above. Pressure/size are absent (not
observed), tap duration is a placeholder, and scroll velocity is
`scrollDelta` divided by the time since the previous scroll event for the
same source package. See `docs/results/accessibility-touch-spike-2026-12-29.md`.

### Gesture classification rules

| Type | Heuristic |
|---|---|
| `TAP` | Short duration (< 200 ms) and small displacement (< 20 px) |
| `SWIPE` | Quick straight movement with a clear start/end |
| `SCROLL` | Longer continuous movement, often with intermediate points; lower velocity than a swipe |

These thresholds are configurable and will be tuned in the Python prototype. Canceled, incomplete, unclassified, or nonpositive-duration gesture candidates are rejected before aggregation.

## `FeatureVector`

One row per completed time window. This is the only entity that lives beyond the ring buffer.

| Field | Type | Description |
|---|---|---|
| `id` | `Long` (PK) | Auto-generated primary key |
| `sessionId` | `Long` | Capture-session identity of the window's events |
| `windowStart` | `Long` | Window start timestamp in nanoseconds |
| `windowEnd` | `Long` | Window end timestamp in nanoseconds |
| `sourceLabels` | `String` | Comma-separated list of signal sources that contributed usable observations, e.g. `"touch,accel,gyro"` |
| `values` | `String` | JSON array of the 29 feature values in the fixed order defined in [`feature_schema.md`](../window_statistics/feature_schema.md) |
| `ingestionTime` | `Long` | Timestamp when the vector was produced |

**Index**: unique index on `(sessionId, windowStart, windowEnd)` to prevent duplicate vectors, plus a range index on `(windowEnd)` for retraining queries.

Quality diagnostics (rejected sample counts, per-attribute availability such as pressure/size) may be stored in a companion table keyed by `(sessionId, windowStart, windowEnd)` — they are intentionally not part of `values`.

## Lifecycle rules

| Entity | Enrollment phase | Normal operation |
|---|---|---|
| `RawTouchEvent` | Kept until enrollment ends or max 30 days | Purged when older than the ring buffer (default 5–10 min) |
| `RawGestureEvent` | Same as raw events | Purged with the same ring buffer (`deleteGesturesBefore`/`deleteInactiveGestures`) |
| `RawSensorEvent` | Kept until enrollment ends or max 30 days | Purged when older than the ring buffer (default 5–10 min) |
| `GestureEvent` | Kept with raw events | Derived on demand from buffered raw events; not persisted separately in production |
| `FeatureVector` | Kept indefinitely during calibration | Kept for the retraining sliding window (default 30 days) |

## Notes

- `timestamp` fields are stored as `Long` nanoseconds from `SystemClock.elapsedRealtimeNanos()` to avoid clock skew when the device sleeps; `sessionId` prevents mixing events across reboots.
- `FeatureVector.values` is stored as JSON for flexibility during experimentation. Once the schema is frozen, consider a typed `@Embedded` class for better query performance.
- The gesture detector must be deterministic: the same raw touch sequence must always produce the same `GestureEvent` list, otherwise re-extraction from the enrollment buffer would yield inconsistent vectors.
