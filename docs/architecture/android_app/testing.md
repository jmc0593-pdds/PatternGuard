# Testing and Verification

## Reused verification (already exists)

- `kotlinAlgorithm` unit/integration tests and the window-statistics reference cases cover the numerical core; they run from `kotlinAlgorithm/` (`./gradlew.bat :lib:test :featureExtractor:test`).
- The app does **not** re-test mathematics; it tests Android wiring and lifecycle.

## Unit tests (app, JVM)

| Area | Tests |
|---|---|
| `model` | Serialization round-trip: deserialize → identical `anomalyScore` on fixed inputs; reject mismatched `format_version`/`extraction_schema_version`/`model_input` |
| `model` | Threshold calibration: known score distribution → 95th percentile; degenerate (all-equal) scores fall back without crash |
| `extraction` | Adapter mapping `MotionEvent`/`SensorEvent` → `RawTouchEvent`/`RawSensorEvent` (action mapping, ns conversion, session tag) |
| `reactor` | Hysteresis: single anomalous window = log only; N consecutive = notification; missing-source window resets/blocks the streak; cooldown suppresses duplicate notifications but not log rows |
| `enrollment` | State-machine transitions, minimum-data gating, reset purge |

## Instrumented tests (device/emulator)

- Room DAOs: range queries, unique `(sessionId, windowStart, windowEnd)` upsert, retention deletes.
- Extraction loop with injected synthetic event sequences → expected vector count/metadata (reuse reference-case inputs through the Android boundary).
- ForegroundService start/stop/restart: session id changes on restart; no leaked listeners.
- `RetrainWorker` run against a seeded Room DB → new `ModelArtifact` swapped.

## Manual acceptance checklist (MVP)

- [ ] Enroll → collect ≥ minimum vectors → baseline trained → status becomes ACTIVE.
- [ ] New vectors produce scores within a few seconds of each 30 s window close.
- [ ] Hand the phone to a second person for in-app use → anomaly streak → notification + `alert_log` rows.
- [ ] Kill/reboot → service restarts per policy; new capture session; no mixed-session crash.
- [ ] Reset → model file, vectors, and raw buffer all purged.
- [ ] Battery: report %/h drain with continuous monitoring on a physical device; log it in the run notes (desktop benchmarks do not establish device cost).

## Explicitly out of scope

Recognition quality claims (real-world FPR/TPR, time-to-detect) require the consented multi-day pilot described in `prototype/PROTOTYPE_HANDOFF.md`; the MVP verifies the pipeline works, not that authentication is accurate.
