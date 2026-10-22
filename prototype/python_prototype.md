# Python Validation Prototype

This document describes the Python prototype used to validate the feature extractor design before it is implemented in Kotlin. The prototype uses the public **HMOG (Hand Movement, Orientation and Grasp)** dataset, registered in `../docs/artifacts/artifact2/dataset_inventory.md` as **DAT-04**.

The canonical statistical contract — formulas, quality rules, and reference cases — lives in [`../docs/architecture/window_statistics`](../docs/architecture/window_statistics/README.md). The prototype must implement exactly those rules and pass the reference cases before any authentication evaluation.

## Goals

1. Confirm that the chosen signals (touch + motion) can separate an owner from other users.
2. Compare three candidate window sizes: **10 s**, **15 s**, and **30 s** — each is a separate training/evaluation configuration; their vectors are never mixed.
3. Compare feature subsets: **full schema**, **touch-only**, and **motion-only**.
4. Produce a frozen feature schema that the Kotlin implementation will follow.
5. Detect obvious flaws in gesture classification thresholds or feature definitions early.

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
│   ├── evaluator.py       # train Isolation Forest, compute metrics
│   └── run.py             # end-to-end script
└── output/
    ├── window_comparison.csv
    ├── feature_importance.csv
    └── frozen_schema.json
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

### 4. Evaluate with Isolation Forest

For each subject `s` in HMOG:

- Treat all sessions of `s` as **owner** data.
- Treat all sessions of all other subjects as **intruder** data.
- Train a `sklearn.ensemble.IsolationForest` on 70 % of the owner's vectors.
- Score the remaining 30 % of owner vectors and 100 % of intruder vectors.
- Compute ROC AUC and the false positive rate at a chosen working point.

```python
from sklearn.ensemble import IsolationForest

model = IsolationForest(contamination=0.05, random_state=42)
model.fit(owner_train)

owner_scores = -model.decision_function(owner_test)
intruder_scores = -model.decision_function(intruders)
```

### 5. Compare configurations

Run the evaluator for:

- `window_size_ms` ∈ `{10_000, 15_000, 30_000}`
- `feature_set` ∈ `{full, touch_only, motion_only}`

Collect the following metrics for each combination:

| Metric | Description |
|---|---|
| `mean_auc` | Mean ROC AUC across all owner subjects |
| `std_auc` | Std. dev. of ROC AUC |
| `fpr_5pct` | False positive rate on owner data at a 5 % intruder-detection threshold |
| `vector_length` | Number of dimensions |
| `vectors_per_minute` | How many vectors are produced per minute of data |

## Expected output

### `window_comparison.csv`

```csv
window_ms,feature_set,mean_auc,std_auc,fpr_5pct,vector_length,vectors_per_minute
10000,full,...
15000,full,...
30000,full,...
15000,touch_only,...
15000,motion_only,...
```

### `frozen_schema.json`

A copy of [`feature_vector_spec.json`](../docs/architecture/window_statistics/feature_vector_spec.json) with the final chosen window size and `status: "frozen"`. It becomes the contract for the Kotlin implementation.

## Decision criteria

Choose the configuration that:

1. Maximizes ROC AUC.
2. Keeps the false positive rate on owner data below 5 %.
3. Keeps vector dimensionality low (≤ 30).
4. Produces enough vectors per minute to allow quick anomaly detection.

If two configurations are close, prefer the simpler one (fewer dimensions, longer window) for better on-device efficiency.

## Deliverables

1. `window_comparison.csv` with all evaluated configurations.
2. `frozen_schema.json` containing the chosen window size and feature list.
3. A short report (≤ 2 pages) explaining the winner and any surprises.

## Risks and mitigations

| Risk | Mitigation |
|---|---|
| HMOG touch format does not match Android `MotionEvent` | Build an explicit mapping table in `loader.py` and document any assumptions |
| HMOG motion sampling rate differs from Android | Statistics are sample-weighted by design; record sample counts as diagnostics and compare per-subject sensitivity before trusting results |
| One subject dominates the results | Report per-subject metrics, not just aggregates |
| Gesture detector is too brittle | Test multiple threshold sets and choose the most stable across subjects |

## After validation

Once `frozen_schema.json` is approved:

1. Update [`feature_schema.md`](../docs/architecture/window_statistics/feature_schema.md) if any changes were made.
2. Update [`feature_vector_spec.json`](../docs/architecture/window_statistics/feature_vector_spec.json).
3. Port the validated `gesture_detector.py` and `aggregator.py` logic to Kotlin.
4. Remove the HMOG dataset from the development machine (per DAT-04 retention rules).
