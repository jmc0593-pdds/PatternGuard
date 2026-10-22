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

2. **Run the evaluation**:

   ```bash
   python -m src.run --data-dir data/hmog --out-dir output
   # quick check on a few subjects:
   python -m src.run --subjects 100669 151985 --window-sizes 15000 --feature-sets full
   ```

   Compares window sizes {10 s, 15 s, 30 s} × feature sets {full,
   touch_only, motion_only} using an Isolation Forest
   (`contamination=0.05`, `random_state=42`).

## Outputs

- `output/window_comparison.csv` — metrics per configuration
  (`mean_auc`, `std_auc`, `fpr_5pct`, `vector_length`, `vectors_per_minute`)
- `output/per_subject_<window>_<set>.csv` — per-subject diagnostics
- `output/feature_importance.csv` — permutation importance of the winner
- `output/frozen_schema.json` — the schema to port to Kotlin

## Layout

```
prototype/
├── src/
│   ├── loader.py           # HMOG -> RawTouchEvent/RawSensorEvent DataFrames
│   ├── gesture_detector.py # TAP/SWIPE/SCROLL heuristics (configurable)
│   ├── features.py         # 29-dim schema, subsets, stat helpers
│   ├── aggregator.py       # windowing + FeatureVector construction
│   ├── evaluator.py        # Isolation Forest owner-vs-rest metrics
│   └── run.py              # end-to-end CLI
└── tests/
    └── test_reference_cases.py
```
