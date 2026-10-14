# Windowing Strategy

The feature extractor uses a **hybrid** windowing model: the Isolation Forest consumes one fixed-length vector per **fixed time window**, but that vector includes statistics computed over the discrete gestures detected inside the window.

## Primary unit: fixed time windows

- **Default duration**: 15 seconds.
- **Alternatives to evaluate in Python**: 10 seconds and 30 seconds.
- **Alignment**: windows are aligned to a base monotonic clock (`elapsedRealtimeNanos`). The first window starts at the first multiple of the window duration after service start; incomplete windows at startup are skipped.
- **Non-overlapping**: by default, windows are consecutive with no overlap (`[0,15), [15,30), …`).

### Example

| Window index | Start (s) | End (s) |
|---|---|---|
| 0 | 0 | 15 |
| 1 | 15 | 30 |
| 2 | 30 | 45 |

## Hybrid aspect: per-gesture aggregation

Inside each window, the touch stream is segmented into gestures (`TAP`, `SWIPE`, `SCROLL`). For each gesture the detector computes per-gesture metrics (duration, velocity, pressure, etc.). Those per-gesture values are then aggregated into window-level statistics:

- `count` per gesture type
- `mean` and `std` of gesture duration/velocity
- `max` velocity

The result is a single `FeatureVector` per window that contains both time-window motion statistics and gesture-derived behavior statistics.

## Gesture assignment to windows

A gesture belongs to the window that contains its **end timestamp**. This rule prevents a single gesture from being counted twice and keeps window boundaries deterministic.

```
Window A: [0, 15)
Window B: [15, 30)

Swipe starts at 14 s and ends at 16 s → assigned to Window B
```

To make this possible, the gesture detector must buffer raw touch events until the corresponding `ACTION_UP` is received. Because the worker runs on completed windows only, the ring buffer naturally holds enough history for cross-boundary gestures.

## Ring buffer and boundary handling

- Raw events are retained in Room for at least the ring-buffer duration (default 5–10 minutes), so a gesture that crosses a window boundary is still available when the later window is processed.
- A gesture whose `ACTION_UP` has not yet arrived when a window closes will not be assigned to that window; it will be assigned to the window that contains its eventual end timestamp.
- No partial gestures are emitted into the `FeatureVector`.

## Overlap support (future)

The default MVP uses non-overlapping windows for simplicity. However, the design is forward-compatible with sliding windows because raw events are kept in a ring buffer. A future configuration could set:

- `windowDurationMs = 30000`
- `windowStepMs = 10000`

The worker would then read raw events in `[t - 30s, t)` and emit a vector every 10 seconds.

## Empty or sparse windows

If a window contains no raw events, the worker should **skip emitting a `FeatureVector`** for that window rather than emitting a zero vector. Zero vectors would confuse the Isolation Forest by making "no activity" look like a valid behavior sample.

If a window contains motion samples but no touch events, only motion features are computed and touch/gesture features are set to zero. Conversely, if there are touch events but no motion samples, only touch features are computed.
