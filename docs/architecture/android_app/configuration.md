# Configuration

All tunables live in one `GuardConfig` object (defaults below), overridable via DataStore for the user-facing subset. **Status** distinguishes frozen contracts from provisional candidates that may still change with evidence.

## Extraction

| Constant | Default | Status | Source |
|---|---|---|---|
| `WINDOW_MS` | `30_000` | Provisional (experimental winner) | `model_contract.json` |
| `WINDOW_STEP_MS` | `30_000` (no overlap) | Candidate | `windowing.md` |
| `EXTRACTION_SCHEMA_VERSION` | `"1.1.0"` | Candidate contract | `feature_vector_spec.json` |
| `VECTOR_LENGTH` | 29 | Candidate | `feature_schema.md` |
| `MODEL_INPUT_INDICES` | `[12..28]` (17 dims) | Provisional | `model_contract.json` `model_input` |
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
| `ENROLLMENT_MAX_DAYS` | 30 | 7–90 |
| `RAW_RING_BUFFER_MINUTES` | 10 | 1–30 |
| `FEATURE_VECTOR_RETENTION_DAYS` | 30 | 7–90 |

## Enrollment and threshold

| Constant | Default | Status |
|---|---|---|
| `ENROLLMENT_MIN_VECTORS` | 300 | MVP heuristic |
| `ENROLLMENT_MIN_DURATION_HOURS` | 4 | MVP heuristic |
| `CALIBRATION_SPLIT` | last 20% of enrollment vectors | Mirrors Python protocol |
| `TARGET_FPR` | 0.05 (`fpr_05`) | Provisional operating point |

## Reactor

| Constant | Default | Status |
|---|---|---|
| `CONSECUTIVE_ANOMALY_WINDOWS` | 2 | MVP heuristic — reduces single-window false alerts |
| `ALERT_COOLDOWN_MINUTES` | 10 | Notification rate limit |
| `MODE` | `OBSERVE` (log + notify only) | Frozen for MVP |

## Retraining

| Constant | Default | Status |
|---|---|---|
| `RETRAIN_INTERVAL` | 24 h (periodic, ≥15 min floor) | MVP default |
| `RETRAIN_CONSTRAINTS` | `BatteryNotLow` | MVP default |
| `RETRAIN_MIN_VECTORS` | `ENROLLMENT_MIN_VECTORS` | Skip run otherwise |

## Invariants

- `MODEL_INPUT_INDICES` must stay consistent with `model_contract.json` and `ModelArtifact.model_input`.
- Changing `WINDOW_MS`, the schema, or the projection requires a `extraction_schema_version` bump, full re-enrollment, and is never silently migrated.
- Provisional values may only be promoted to "frozen" after on-device validation evidence, recorded in docs.
