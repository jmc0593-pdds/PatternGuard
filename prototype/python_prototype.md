# Python Validation Prototype

This document describes the Python prototype used to validate the feature extractor design before it is implemented in Kotlin. The prototype uses the public **HMOG (Hand Movement, Orientation and Grasp)** dataset, registered in `../docs/artifacts/artifact2/dataset_inventory.md` as **DAT-04**.

The canonical statistical contract — formulas, quality rules, and reference cases — lives in [`../docs/architecture/window_statistics`](../docs/architecture/window_statistics/README.md). The prototype must implement exactly those rules and pass the reference cases before any authentication evaluation.

## Goals

1. Confirm that the chosen signals (touch + motion) can separate an owner from other users.
2. Compare three candidate window sizes: **10 s**, **15 s**, and **30 s** — each is a separate training/evaluation configuration; their vectors are never mixed.
3. Compare feature subsets: **full**, **touch_only**, **motion_only**, and **sensor_only**.
4. Produce a candidate feature schema that the Kotlin implementation will follow.
5. Detect obvious flaws in gesture classification thresholds or feature definitions early.

The comparison completed with protocol `session-balanced-v2` (see below);
**30 s / `motion_only` (17 inputs)** was selected on calibration data as the
provisional implementation default — a candidate, not production approval.

## Dataset

- **Name**: HMOG — Hand Movement, Orientation and Grasp
- **Usage**: Research-only, offline validation; never bundled in the distributed app.
- **Files of interest**:
  - `tap_fv*.txt` or equivalent touch event files
  - `acc*.txt` accelerometer files
  - `gyro*.txt` gyroscope files
- **Mapping**: map HMOG columns to the internal schema (`RawTouchEvent`, `RawSensorEvent`) so the same feature code can later be ported to Kotlin.
- Each HMOG file/session maps to a distinct `sessionId` analogue: timestamps are normalized per session and never compared across files.

## Environment

```text
Python >= 3.11
pandas
numpy
scikit-learn
matplotlib (optional, for visualization)
```

## Repository layout for the prototype

```
prototype/
├── README.md
├── requirements.txt
├── data/
│   └── hmog/              # raw HMOG files, not committed
├── src/
│   ├── __init__.py
│   ├── loader.py          # read HMOG files into DataFrames
│   ├── gesture_detector.py # same heuristics as the Android detector
│   ├── aggregator.py      # builds FeatureVector rows from windows
│   ├── features.py        # full feature schema
│   ├── evaluator.py       # session partition, calibration, scoring
│   ├── subgroup_eval.py   # subgroup reports for completed runs
│   ├── export_iforest_fixture.py # sklearn → Kotlin parity fixture
│   └── run.py             # end-to-end session-based runner
├── tests/                 # reference cases + unit/e2e tests
└── output/                # git-ignored validation_v2_* run directories
```

## Methodology

### 0. Pass the reference cases first

Before running HMOG, `aggregator.py` and `features.py` must reproduce the expected values in [`window_statistics/README.md`](../docs/architecture/window_statistics/README.md) — "Reference cases". A prototype that computes e.g. a sample standard deviation or pools pressure across gestures produces incomparable vectors and invalidates all downstream metrics.

### 1. Load data

```python
loader.read_session(subject_id, session_id, task_id)
```

Returns three DataFrames:

- `touch`: columns `timestamp, action, x, y, pressure, size, pointer_id`
- `accel`: columns `timestamp, x, y, z`
- `gyro`: columns `timestamp, x, y, z`

All timestamps are converted to a monotonic clock in milliseconds, per session.

### 2. Detect gestures

```python
gesture_detector.detect(touch_df)
```

Produces a DataFrame with the same columns as the `GestureEvent` entity:

- `start_timestamp`, `end_timestamp`, `type`, `duration_ms`, `distance_px`, `velocity_px_ms`, `mean_pressure`, `mean_size`, `start_x`, `start_y`, `end_x`, `end_y`

Classification heuristics must match the Android implementation:

| Type | Condition |
|---|---|
| `TAP` | `duration_ms < 200` and `distance_px < 20` |
| `SWIPE` | `velocity_px_ms > 2.0` and straight trajectory |
| `SCROLL` | continuous movement, longer duration, lower velocity |

Canceled, incomplete, unclassified, or nonpositive-duration candidates are excluded, per the canonical quality policy.

### 3. Build feature vectors

```python
aggregator.build_vectors(touch_df, accel_df, gyro_df, gesture_df,
                          window_size_ms=15_000,
                          step_ms=15_000)
```

Returns a matrix `X` of shape `(n_windows, 29)` and a label `y` per window, computed exactly per [`feature_schema.md`](../docs/architecture/window_statistics/feature_schema.md): population standard deviation, equal weight per gesture, per-sample magnitudes, integer counts, and `gesture_density` as the only duration-normalized value.

### 4. Evaluate with Isolation Forest — session-balanced protocol (v2)

Per subject, sessions are partitioned deterministically into disjoint blocks:
**12 train / 6 calibration / 6 test**, with each task/context combination
contributing two training, one calibration, and one test repetition
(`evaluator.session_partition`). Subjects without 24 distinct qualifying
sessions are explicitly excluded.

- Train `sklearn.ensemble.IsolationForest` on the owner's **train** sessions only.
- Calibrate owner thresholds on the owner's **calibration** sessions at target
  FPRs 1 % and 5 % (`fpr_01`, `fpr_05`), higher-quantile rule, strict
  `score > threshold`.
- Select the winning (window, feature set) on **calibration** metrics only —
  intruder TPR, then AUC, then simpler/lower-dimensional configurations.
- Evaluate the frozen selection once on **reserved test** sessions; test data
  never influences training, thresholds, or selection.

```python
from sklearn.ensemble import IsolationForest

model = IsolationForest(contamination=0.05, random_state=42)
model.fit(owner_train_sessions)

scores = -model.decision_function(vectors)
alert = scores > calibrated_threshold
```

### 5. Compare configurations

- `window_size_ms` ∈ `{10_000, 15_000, 30_000}`
- `feature_set` ∈ `{full, touch_only, motion_only, sensor_only}`

## Expected output — `output/validation_v2_<run_id>/`

The runner refuses a nonempty `--out-dir`; each run is a new timestamped
directory containing:

- `manifest.json` — versions, parameters, dataset fingerprints, coverage
  exclusions, limitations, completion status.
- `session_split.csv`, `coverage.csv`, `excluded_sessions.csv`,
  `session_coverage_<window>.json` — partition and coverage audit.
- `calibration_comparison.csv`, `calibration_per_owner_*.csv`,
  `calibration_summary_*.csv` — development metrics for all configurations.
- `selection.json` — calibration-only winner.
- `model_contract.json` — extraction schema, 17-input order, owner thresholds.
- `feature_importance.csv` — calibration permutation importance.
- `test_per_owner.csv`, `test_summary.csv`, `test_report.md`, `test_gaps.json`,
  `test_session_diagnostics.csv`, `test_session_summary.csv` — reserved-test
  results and diagnostics.

`output/` is git-ignored; preserve approved aggregates separately, never raw
HMOG data or caches.

### `model_contract.json`

Machine-readable candidate contract: extraction schema, the selected model
input order, and per-owner thresholds. Replaces the retired
`frozen_schema.json` flow — the output is a *candidate*, never an automatic
production approval.

## Decision criteria

The selection rule is fixed in code (`select_configuration`): maximize
calibration intruder TPR at the `fpr_05` operating point; break ties by AUC,
fewer dimensions, longer window, then name. A calibration FPR target is not a
guaranteed test FPR, and window-level metrics are not lockout rates.

## Deliverables

1. A completed `validation_v2_*` run directory (manifest `status: complete`).
2. `model_contract.json` as the candidate extraction/model contract.
3. Subgroup reports and session diagnostics for the reserved test partition.

## Risks and mitigations

| Risk | Mitigation |
|---|---|
| HMOG touch format does not match Android `MotionEvent` | Build an explicit mapping table in `loader.py` and document any assumptions |
| HMOG motion sampling rate differs from Android | Statistics are sample-weighted by design; record sample counts as diagnostics and compare per-subject sensitivity before trusting results |
| One subject dominates the results | Report per-subject metrics, not just aggregates |
| Gesture detector is too brittle | Test multiple threshold sets and choose the most stable across subjects |

## After validation

With the candidate contract selected:

1. Keep [`feature_schema.md`](../docs/architecture/window_statistics/feature_schema.md) and [`feature_vector_spec.json`](../docs/architecture/window_statistics/feature_vector_spec.json) in sync with any schema changes (e.g., schema 1.2.0 made accelerometer features linear acceleration / gravity-removed).
2. Port the validated `gesture_detector.py` and `aggregator.py` logic to Kotlin — done in `kotlinAlgorithm/`; `export_iforest_fixture.py` additionally verifies the Kotlin Isolation Forest port numerically against sklearn fixtures.
3. Remove the HMOG dataset from the development machine when validation is finished (per DAT-04 retention rules; deletion is a separate approved action).
