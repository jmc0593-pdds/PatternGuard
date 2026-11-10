# Components

Runtime components of the MVP and their contracts. Numerical behavior is owned by [`../window_statistics`](../window_statistics/README.md) and the `kotlinAlgorithm` modules; this document covers Android wiring.

## MonitoringForegroundService

Long-running service that owns all continuous capture and the extraction loop.

| Aspect | Spec |
|---|---|
| Type | `foregroundServiceType="specialUse"` (sensor monitoring does not fit the standard health/media types; justification string required in manifest, see [`permissions_manifest.md`](permissions_manifest.md)) |
| Start | Explicitly by the user from the UI (and optionally via `BootReceiver` if monitoring was active before reboot) |
| Stop | User stop action from notification or UI; service also stops itself when monitoring is disabled |
| `onStartCommand` | `START_STICKY` — restart after process death; a new capture session starts on restart |
| Notification | Persistent low-importance notification while running, with a stop action |
| Wake behavior | No wake lock by default; sensors use `SensorManager` batching (`maxReportLatencyUs`) to reduce wakeups |

### Sensor capture

- Registers `SensorEventListener` for `Sensor.TYPE_ACCELEROMETER` and `Sensor.TYPE_GYROSCOPE`.
- Sampling: `SENSOR_DELAY_GAME` (≈50 Hz nominal) as the default; make the delay a configuration constant because it is the main battery lever.
- Each callback maps to `RawSensorEvent(sessionId, timestampNanos = event.timestamp, kind, x, y, z)` inserted into Room. Callbacks must never block; insertion is dispatched to a single-threaded executor/coroutine.
- `event.timestamp` is already on the `elapsedRealtimeNanos` clock on all supported devices; do not substitute wall-clock time.

### Capture session identity

`SessionId` = `"<bootEpochMillis>-<serviceStartNanos>"`. Generated at service start. All raw events, gestures, windows and vectors inherit it; `WindowFeatureExtractor` enforces that sessions are never mixed.

### Touch capture (MVP)

Touch is captured only while the user interacts with PatternGuard's own screens, via `dispatchTouchEvent` on the root activity (or a Compose-level wrapper that forwards `MotionEvent`s). Each event maps to `RawTouchEvent(sessionId, timestampNanos = event.eventTime * 1_000_000, action, x, y, pressure, size, pointerId)`. This limitation is deliberate: it exercises the full pipeline during enrollment/demo without `AccessibilityService`.

## ExtractionLoop

Coroutine inside the service's `SupervisorJob` scope on `Dispatchers.Default`.

```
while (isActive) {
    val window = planner.nextWindow()
    delay(max(0, window.endMs - SystemClock.elapsedRealtime()))
    runExtraction(window)
}
```

Steps per completed window (mirrors `../feature_extractor/pipeline.md`):

1. Read `RawSensorEvent` and `RawTouchEvent` rows in `[lookbackStart, windowEnd)` for the current `SessionId` (`lookbackStart` bounded by the ring buffer so cross-boundary gestures resolve).
2. Feed events in chronological order to a `WindowFeatureExtractor` instance scoped to the session (`WindowConfig(durationNanos = 30_000_000_000L)`).
3. Advance the completion watermark to `windowEnd`; collect `ExtractionResult`.
4. For each emitted `FeatureVector` (29 dims): insert a `feature_vector` Room row (values JSON, `sourceLabels` from `WindowMetadata`, window bounds, session id, ingestion time).
5. If enrollment is **not** active: project the vector to the 17 model inputs and hand it to the `Scorer`; pass each score to the `Reactor`.
6. Cleanup per [`retention_policy.md`](../feature_extractor/retention_policy.md): delete raw rows older than `windowEnd - RAW_RING_BUFFER` when not enrolling; delete vectors older than `FEATURE_VECTOR_RETENTION_DAYS`. Cleanup runs in the same Room transaction as vector insertion where possible.

Failure rule: if extraction throws, raw rows remain; the next iteration retries. Duplicate windows are prevented by the unique `(sessionId, windowStart, windowEnd)` index (UPSERT semantics).

## Scorer

Thin wrapper holding the currently loaded `ModelArtifact` (see [`model_lifecycle.md`](model_lifecycle.md)).

- `project(vector: DoubleArray): DoubleArray` — selects the 17 indices defined in configuration.
- `score(vector): Double` — `forest.anomalyScore(project(vector))`, in `(0,1]`, higher = more anomalous.
- Emits `null` (no score) when no baseline model exists yet.
- The active model reference is swapped atomically when retraining completes; scoring always uses a consistent immutable snapshot.

## Reactor (observation mode)

Converts per-window scores into at most one user-facing signal, with hysteresis to avoid alert spam:

| Element | Spec |
|---|---|
| Input | anomaly score + `WindowMetadata` (source availability) |
| Threshold | calibrated during enrollment (`fpr_05` operating point) |
| Alert rule | fire only after `CONSECUTIVE_ANOMALY_WINDOWS` (default 2) consecutive windows with `score > threshold`; reset the counter on any normal or missing-source window |
| Missing sources | a window whose metadata lacks the motion source never contributes to the anomaly streak (per the quality policy — missing is not measured normal) |
| Actions | (1) insert `alert_log` Room row (score, threshold, window bounds, session, metadata summary — **no raw coordinates**); (2) high-importance notification "Unusual usage pattern detected" with a deep link to `AlertLogScreen` |
| Cooldown | minimum `ALERT_COOLDOWN` between notifications (default 10 min); log rows are written regardless |
| Hard exclusions | no lock, no blocking, no auto-recalibration on alert |

## RetrainWorker

`PeriodicWorkRequest` (minimum interval 15 min; default daily).

- Constraints: `BatteryNotLow`; optionally `DeviceIdle`/charging — default: battery not low only.
- Input: `feature_vector` rows with `windowEnd` within `FEATURE_VECTOR_RETENTION_DAYS`.
- Refits `IsolationForest.fit` on the projected 17-input vectors with the configured `IsolationForestConfig`, recalibrates the threshold on the score distribution (owner-only data by construction), and calls `ModelStore.swap` for atomic replacement.
- Skips the run (and logs) if the vector count is below `RETRAIN_MIN_VECTORS`.
- Never runs during active enrollment (enrollment owns the training path).

## EnrollmentManager

State machine persisted in DataStore:

```
IDLE → ENROLLING → CALIBRATING → ACTIVE
  ↑        │           │           │
  └────────┴─ reset ───┴───────────┘
```

- `ENROLLING`: extraction produces vectors but scoring and raw-event cleanup are disabled (see `pipeline.md` interaction with enrollment).
- `CALIBRATING`: triggered by user or by reaching minimum data; runs baseline training on `Dispatchers.Default`, then threshold calibration.
- `ACTIVE`: scoring + Reactor enabled.
- Reset deletes raw events, vectors, the stored model, and returns to `IDLE` (per GDPR user-control requirement in `retention_policy.md`).

Details in [`enrollment.md`](enrollment.md).

## BootReceiver (optional)

`RECEIVE_BOOT_COMPLETED` receiver that restarts `MonitoringForegroundService` **only if** monitoring was enabled and enrollment is complete. Disabled by default in the MVP; the user can enable "start on boot" in settings.
