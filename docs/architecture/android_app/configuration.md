# Configuration

Current constants are owned by `extraction.GuardConfig` (30-second windows, two-second grace, raw/vector retention, channel/batch sizing), `ModelConfig`/`ModelArtifact`/`FeatureSchema` (schema and configurable projection via the `FEATURE_SET` build config field), `EnrollmentManager` (minimums/quantile), and `IsolationForestConfig`. There are no DataStore overrides or settings UI. The tables retain design names for traceability; Reactor, retraining, retention ranges, and gesture-adapter settings below are proposals, not implemented tunables. Model-reliability work does not change existing defaults or promote experimental candidates to validated contracts.

## Extraction

| Constant | Default | Status | Source |
|---|---|---|---|
| `WINDOW_MS` | `30_000` | Provisional (experimental winner) | `model_contract.json` |
| `WINDOW_STEP_MS` | `30_000` (no overlap) | Candidate | `windowing.md` |
| `EXTRACTION_SCHEMA_VERSION` | `"1.2.0"` (accel = linear acceleration, gravity removed) | Candidate contract | `feature_vector_spec.json` |
| `VECTOR_LENGTH` | 29 | Candidate | `feature_schema.md` |
| `FEATURE_SET` | `"motion_plus_touch"` (`[0,2,11]+[12..28]`, 20 dims) | Build config; changing it invalidates stored baselines | `app/build.gradle.kts`, `ModelConfig` |
| `GESTURE_THRESHOLDS` | `GestureThresholds()` defaults | Candidate | `CaptureEvents.kt` |
| `SENSOR_SAMPLING` | `SENSOR_DELAY_GAME` | MVP default, battery lever | `components.md` |

## Isolation Forest

| Constant | Default | Status |
|---|---|---|
| `numberOfTrees` | 100 | `IsolationForestConfig` default |
| `subsampleSize` | 256 | `IsolationForestConfig` default |
| `maxDepth` | `ceil(log2(subsampleSize))` = 8 | Derived |
| `randomSeed` | 42 | Deterministic fit |

## Retention (mirrors `retention_policy.md`)

| Constant | Default | Range |
|---|---|---|
| `ENROLLMENT_MAX_DAYS` (proposal) | 30; no enrollment deadline is enforced | Proposed only |
| `RAW_RING_BUFFER_MINUTES` | 10; cleanup also runs during enrollment | Fixed in code; proposed range 1–30 is not exposed |
| `FEATURE_VECTOR_RETENTION_DAYS` | 30 | Fixed in code; proposed range 7–90 is not exposed |

## Enrollment and threshold

| Constant | Default | Status |
|---|---|---|
| `ENROLLMENT_MIN_VECTORS` | 300 | MVP heuristic |
| `ENROLLMENT_MIN_DURATION_HOURS` | 4 | MVP heuristic |
| `CALIBRATION_SPLIT` | last 20% by persistence time/id | Android chronological split; not Python's balanced session split |
| `TARGET_FPR` | 0.05 (`fpr_05`) | Provisional operating point |

## Reactor (future design; not implemented)

| Constant | Default | Status |
|---|---|---|
| `CONSECUTIVE_ANOMALY_WINDOWS` | 2 | MVP heuristic — reduces single-window false alerts |
| `ALERT_COOLDOWN_MINUTES` | 10 | Notification rate limit |
| `MODE` | `OBSERVE` (log + notify only) | Frozen for MVP |

## Retraining (implemented)

| Constant | Default | Status |
|---|---|---|
| `RETRAIN_INTERVAL` | 24 h (periodic, ≥15 min floor) | Implemented via `PeriodicWorkRequest` |
| `RETRAIN_CONSTRAINTS` | `BatteryNotLow` | Implemented |
| `RETRAIN_MIN_VECTORS` | `ENROLLMENT_MIN_VECTORS` | Implemented; run skips below it |
| `RETRAIN_WINDOW_DAYS` | 30 | Implemented; matches `FEATURE_VECTOR_RETENTION_DAYS` |
| `RETRAIN_ENABLED` | `true` | User toggle; disabling cancels the periodic work |
| `RETRAIN_POLICY` | `STRICT` | `STRICT` quarantines unreviewed alert windows; `ADAPTIVE` trains on every non-INTRUDER window. Owner labels (`OWNER`/`INTRUDER` on `feature_vector`) are recorded in both modes; INTRUDER vectors are always excluded |

## Invariants

- `MODEL_INPUT_INDICES` must stay consistent with `model_contract.json` and `ModelArtifact.model_input`.
- Changing `WINDOW_MS`, the schema, or the projection requires a `extraction_schema_version` bump, full re-enrollment, and is never silently migrated.
- Provisional values may only be promoted to "frozen" after on-device validation evidence, recorded in docs.
