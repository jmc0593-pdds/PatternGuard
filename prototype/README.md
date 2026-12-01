# PatternGuard Python Validation Prototype

Validates the feature extractor design on the public **HMOG** dataset
(DAT-04, research-only) before the Kotlin implementation. The canonical
statistical contract lives in
[`docs/architecture/window_statistics`](../docs/architecture/window_statistics/README.md);
the methodology and layout are defined in [`python_prototype.md`](python_prototype.md).

## Setup

```bash
cd prototype
python -m venv .venv
.venv\Scripts\activate        # Windows
# source .venv/bin/activate   # Unix
pip install -r requirements.txt
```

## Data

Place the official `hmog_dataset.zip` in `data/hmog/` (the loader reads the
nested per-subject zips directly — no extraction needed). Per-subject
`*.zip` files also work. See [`data_description.md`](data_description.md)
for the full column reference.

The dataset is research-only (DAT-04): it is git-ignored, must never be
committed or bundled, and must be deleted after the validation phase.

## Steps

1. **Reference cases first** — `aggregator.py` and `features.py` must pass
   every fixture in `window_statistics/README.md`:

   ```bash
   pytest tests/
   ```

2. **Run the session-based evaluation** (`session-balanced-v2` protocol —
   see [`python_prototype.md`](python_prototype.md)). The runner refuses a
   nonempty `--out-dir`; use a fresh run id:

   ```bash
   # smoke check on a few subjects
   python -u -m src.run --subjects 100669 151985 171538 \
     --window-sizes 10000 --feature-sets full sensor_only \
     --out-dir output/validation_v2_smoke_NEW_RUN_ID

   # full run
   python -u -m src.run \
     --window-sizes 10000 15000 30000 \
     --feature-sets full touch_only motion_only sensor_only \
     --out-dir output/validation_v2_full_NEW_RUN_ID
   ```

   Sessions partition per subject into 12 train / 6 calibration / 6 test;
   thresholds calibrate on owner calibration scores; the configuration is
   selected on calibration only and evaluated once on reserved test
   sessions (`contamination=0.05`, `random_state=42`).

## Outputs — `output/validation_v2_<run_id>/`

- `manifest.json` — versions, parameters, fingerprints, status
- `calibration_comparison.csv`, `selection.json` — development metrics and the calibration-only winner
- `model_contract.json` — candidate extraction/model contract
- `feature_importance.csv`, `coverage.csv`, `session_split.csv` — diagnostics and partition audit
- `test_summary.csv`, `test_report.md`, `test_gaps.json`, `test_session_*` — reserved-test results

`output/` and the HMOG data/caches are git-ignored. Older top-level
`window_comparison.csv`/`frozen_schema.json` belong to the retired
per-vector protocol — do not mix metrics.

## Layout

```
prototype/
├── src/
│   ├── loader.py           # HMOG -> RawTouchEvent/RawSensorEvent DataFrames
│   ├── gesture_detector.py # TAP/SWIPE/SCROLL heuristics (configurable)
│   ├── features.py         # 29-dim schema, subsets, stat helpers
│   ├── aggregator.py       # windowing + FeatureVector construction
│   ├── evaluator.py        # session partition, calibration, scoring
│   ├── subgroup_eval.py    # subgroup reports for completed runs
│   ├── export_iforest_fixture.py # sklearn -> Kotlin parity fixture
│   └── run.py              # end-to-end session-based CLI
└── tests/                  # reference cases, unit, and e2e CLI tests
```
