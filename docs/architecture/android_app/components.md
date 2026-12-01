# Components

Current Android runtime wiring; numerical behavior is owned by the `kotlinAlgorithm` modules. Deferred policies below are not implemented features.

## MonitoringForegroundService and MotionSensorSource

- A user-started `specialUse` foreground service owns motion listeners, buffering, extraction, and a persistent capture notification with Stop action.
- `START_STICKY` allows Android-controlled process recovery with a new session; it does not guarantee restart after force-stop or reboot. No boot receiver is implemented.
- `TYPE_LINEAR_ACCELERATION` and `TYPE_GYROSCOPE` use `SENSOR_DELAY_GAME`. The accelerometer channel delivers gravity-free linear acceleration (schema ≥1.2.0, matching HMOG). Callbacks copy values and preserve `SensorEvent.timestamp` nanoseconds.
- A bounded channel (4096 samples), batches of 256, and serialized processing avoid blocking sensor callbacks. Dropped/late/invalid/initial-partial samples are counted.
- Session identity combines wall-clock milliseconds, monotonic start nanoseconds, and a UUID. Sessions never mix.
- No wake lock is held. Screen-off delivery and batching are device-specific; nominal sampling is not a measured delivery guarantee.
- Touch is not collected. The reusable extractor supports touch, but there is no Android touch adapter in the current app.

## CaptureEngine and CaptureRepository

1. Persist a session and raw samples through Room.
2. Process complete session-scoped 30-second grid windows after a two-second finalization grace. Initial partial windows are excluded.
3. Extract chronologically with a fresh stateless `WindowFeatureExtractor` for each completed window.
4. Persist the canonical 29-value vector, metadata, and checkpoint transactionally. Empty-source windows advance the checkpoint without a vector. Vector values use a validated comma-separated converter, not JSON.
5. Invoke the post-commit callback after the transaction. `EnrollmentManager.scoreWindow` evaluates only in ACTIVE state.
6. Run existing cleanup: ten-minute raw buffer, thirty-day vectors/session cleanup, also during enrollment and at startup. There is no stopped-process deletion worker or score-log age purge.

Unique session/window keys make repeated vector persistence idempotent. Sensor/extraction/storage failures still follow the service retry/failure policy. Ordinary post-commit scoring/logging exceptions are isolated in `CaptureRepository.scoringError`, leaving the vector/checkpoint committed and allowing capture to proceed. The next successful callback clears this transient error. Cancellation propagates rather than being reported as a scoring error. Score logging is not exactly-once under arbitrary replay and is not a security enforcement mechanism.

## ModelStore, ModelArtifact, and Scorer

`ModelStore` validates the artifact, serializes before writing, and uses Android `AtomicFile` for replacement and recovery. The same output stream is written, flushed, explicitly synced, and finished; failed writes use `failWrite`. Loads/writes/resets are synchronized within the shared store instance. Corrupt/incompatible baselines are reported, not silently removed. See [`model_lifecycle.md`](model_lifecycle.md).

`Scorer` loads lazily for evaluation and metadata access, returning null when no baseline exists. `evaluate(vector29)` projects to 17 inputs and returns score, threshold, and strict anomaly flag from one immutable baseline snapshot. `invalidate()` clears the cache after successful training/reset. Enrollment uses this combined evaluation for score logs, avoiding a threshold read from a different model generation.

## EnrollmentManager and UI

State is stored in SharedPreferences `enrollment`:

```text
IDLE -> ENROLLING -> CALIBRATING -> ACTIVE
           ^              |
           +--- failure --+
```

- Start is allowed from IDLE or ACTIVE; recalibration leaves the old stored model intact until replacement succeeds.
- Cancel from ENROLLING returns to ACTIVE if a valid previous model exists, otherwise IDLE. An unreadable previous model surfaces a retryable error.
- Finish persists CALIBRATING before dispatching training. Failure/cancellation returns an unfinished calibration to ENROLLING; loading a persisted CALIBRATING state also resumes ENROLLING.
- Training uses the first 80% of chronologically retrieved enrollment vectors, and calibration the last 20%. One-vector enrollment deliberately reuses training data and is low confidence.
- Successful replacement invalidates the scorer and activates observation scoring. No automatic profile updates occur.
- Reset is disallowed during calibration. After explicit UI confirmation it removes the baseline and purges vectors/raw samples/score history; session rows are not purged by this operation. File and Room deletion are not one cross-resource transaction; partial reset failures are reported for retry.

`StatusViewModel` owns enrollment jobs, busy state, and recoverable error text. UI submissions are serialized; finish is disabled with no vectors. Compose shows enrollment/scoring errors separately from capture errors. The reset dialog supports keeping data without invoking reset.

## Deferred components

There is no `Reactor`, hysteresis/cooldown policy, anomaly notification, `AlertLogScreen`, `RetrainWorker`, WorkManager schedule, DataStore settings, or `BootReceiver`. Earlier architecture proposals for those components are future work, not acceptance evidence. Any future policy must handle missing sources explicitly and be evaluated before identity/security claims or autonomous actions.
