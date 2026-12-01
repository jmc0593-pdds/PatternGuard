# Python Prototype: Status and Remaining Work

Last updated: 2026-11-03.

## Purpose

Resume the Python validation work without repeating completed experiments or confusing an experimental result with production approval. The next capstone implementation phase can proceed with a pure Kotlin/JVM Isolation Forest and an internal Android MVP; the Python improvements below are not all prerequisites for starting Kotlin.

## Completed and Verified

- Shared timestamp origin across touch, accelerometer, and gyroscope within each session.
- Separate version-3 parsed-session cache, preserving older caches.
- Session-aware feature vectors, source/sample diagnostics, and exclusion of trailing incomplete windows using the last observed session timestamp.
- Deterministic, balanced session partitions per subject: 12 training, 6 calibration, and 6 test sessions. Each task/context combination contributes two training repetitions, one calibration repetition, and one test repetition. This is not a verified chronological or cross-day split.
- Owner-only threshold calibration for target FPRs of 1% and 5%, using the higher quantile and a strict score-greater-than-threshold alert rule.
- Configuration selection using calibration only; the selected model is evaluated on reserved test sessions without refitting.
- Twelve configurations: windows of 10, 15, and 30 seconds, each with `full`, `touch_only`, `motion_only`, and `sensor_only` features.
- Winner-specific task/context reports, owner-bootstrap confidence intervals, FPR gaps, and session-level alert/censoring diagnostics.
- Finite permutation importances computed on two-class calibration data, not test data.
- A model contract distinguishing the 29 extracted features from the selected model inputs; no automatic production approval or canonical Kotlin schema freeze.
- Latest executed test suite: **31 tests passed**. Updated smoke run and full HMOG run completed successfully.
- Post-run checks reproduced the selection and summary metrics, checked finite importances, and confirmed disjoint 12/6/6 session assignments. No changes to versioned historical artifact evidence were found.

No evaluation is still running at this handoff. Source changes and new tests were not committed during this work; inspect Git status before continuing.

## Results to Resume From

Full run: `output/validation_v2_full_20261103/`.

- Manifest status: `complete`.
- Eligible subjects: **98**. Subjects `526319` and `796581` were excluded for incomplete session inventories, with 23 sessions each.
- Winner selected on calibration: **30 seconds, `motion_only`, 17 inputs**.
- `motion_only` includes `gesture_density`; it is not a pure motion-sensor configuration. `sensor_only` contains the 16 accelerometer/gyroscope features without that touch-derived anchor.

Reserved-test macro averages for the winner:

| Operating point | Owner FPR | Intruder TPR | ROC AUC |
|---|---:|---:|---:|
| Target calibration FPR 1% | 1.85% | 8.65% | 0.7529 |
| Target calibration FPR 5% | 6.14% | 25.08% | 0.7529 |
| Native model threshold | 9.28% | 33.04% | 0.7529 |

These are window-level metrics, not false lockouts per session or probabilities of owner identity. A calibration target does not guarantee the same FPR on unseen sessions. The results justify continued experimental development, not autonomous security enforcement.

### Important run files

- `manifest.json`: versions, parameters, coverage exclusions, dataset fingerprints, and completion status.
- `session_split.csv`, `coverage.csv`, `excluded_sessions.csv`, `session_coverage_<window>.json`: partition and coverage audit.
- `calibration_comparison.csv`, `calibration_per_owner_*.csv`, `calibration_summary_*.csv`: development results for all configurations.
- `selection.json`: calibration-only selection decision.
- `model_contract.json`: extraction schema, selected input order, and owner thresholds.
- `feature_importance.csv`: sampled-owner calibration permutation importance.
- `test_per_owner.csv`, `test_summary.csv`, `test_report.md`, `test_gaps.json`: reserved-test results.
- `test_session_diagnostics.csv`, `test_session_summary.csv`: alert and censoring diagnostics.

Both `output/` and HMOG data/caches are Git-ignored. A fresh clone will not contain these results. Preserve approved aggregate results separately if needed, but never bundle or commit raw HMOG data or raw-data caches.

## Remaining Python Work

### Priority 1: Close engineering and reproducibility gaps

Closed 2026-11-30 (test suite now 36 tests, all passing):

- [x] End-to-end synthetic CLI test — `tests/test_cli_e2e.py` covers extraction, partitioning, calibration selection, contract export, subgroup/test reporting, and the nonempty-output-directory guard.
- [x] Runner-level test-data independence — `test_selection_is_deterministic_and_test_data_independent` varies only test-partition session data and asserts identical selection and calibrated thresholds.
- [x] Stale vector cache and corrupt/mismatched cache-metadata tests — `test_source_change_invalidates_vector_cache`, `test_corrupt_cache_metadata_raises_instead_of_silent_reuse` (archive fingerprint changes force re-extraction; forged/malformed metadata raises).
- [x] Provenance strengthened — `dataset_fingerprint` now hashes `evaluator.py`, `subgroup_eval.py`, and `run.py` alongside the extraction modules. Caveat retained: raw archive *contents* are still not hashed (name/size/mtime only).
- [x] Legacy paths retired — `_legacy_main`/`build_subject_vectors` removed from `run.py`; the 70/30 `evaluate_subject`/`evaluate_all`/`SubjectResult` protocol removed from `evaluator.py` (module docstring records the retirement). `subgroup_eval.py` report regeneration remains supported.
- [x] `README.md` and `python_prototype.md` updated to the session-based protocol, `validation_v2_*` output layout, and current commands.

Still open:

- [ ] Tests for missing subgroups, oracle-threshold fallback (`--oracle-mitigations`), and aggregate/report regeneration edge cases.
- [ ] Improve run observability: durable progress logs, current subject/window/configuration, explicit failed/interrupted status, and validated checkpoint/resume behavior. Do not interpret a manually maintained task indicator as a live process monitor.
- [ ] Review parsed-session (pickle) cache invalidation with the same rigor applied to the vector cache.
- [ ] Review and commit the implementation, tests, and handoff after checking the diff. No commit or push has been made automatically.

### Priority 2: Improve evaluation before making stronger claims

- [ ] Review low-performing owners, feature availability/sample counts, task/context gaps, and the full session-level diagnostics rather than relying on global AUC.
- [ ] Evaluate temporal evidence aggregation, persistence, and hysteresis as explicit policies. Measure false authentication requests per session and time to detection, retaining undetected sessions as censored observations.
- [ ] Define acceptance criteria before tuning: acceptable user interruptions, detection rate, observation delay, coverage, and resource usage. A window FPR is not a lockout rate.
- [ ] Keep context/task-specific calibration optional and labeled as an oracle experiment. The completed full run did not enable `--oracle-mitigations`; no deployable task/context classifier has been validated.
- [ ] If changing features, normalization, model settings, or algorithms, use development data to make those decisions and reserve new independent evaluation data. The current test results have already been inspected; do not repeatedly tune against them and still call them an untouched final test.
- [ ] Preserve explicit limitations: shared intruders make owner-bootstrap intervals approximate; balanced repetitions do not establish cross-day generalization; HMOG does not provide real owner-to-intruder handover timing.

## Bridge to the Kotlin/Android Capstone Phase

Bridge implementation status was reconciled with the current repository after the Android model-reliability verification (results dated 2026-11-18 UTC). The Python experiment results and historical handoff above remain unchanged.

The project description explicitly requires a from-scratch pure Kotlin Isolation Forest. Retain it as the baseline rather than switching algorithms solely because the exploratory result is imperfect.

- [x] Implement a pure Kotlin/JVM core independently of Android UI/services: subsampling, random splits, stopping conditions, leaf-size path correction, average path length, and anomaly-score normalization. The implementation and artifact restore tests now live in `kotlinAlgorithm/lib`; this completes the engineering bridge, not biometric validation.
- [ ] Prepare small deterministic Python reference fixtures for fixed trees and inputs. Test model correctness separately from biometric recognition quality. Equal seeds across Kotlin and scikit-learn do not guarantee identical random forests.
- [x] Specify score orientation and threshold semantics. Kotlin/Android use an anomaly score in `(0,1]`, higher is more anomalous, with strict `score > threshold`; it is not the probability that the current user is the owner.
- [x] Port the extractor with the existing numerical reference cases and explicit feature order. `kotlinAlgorithm/featureExtractor` implements the numerical bridge. The 30-second/17-input configuration remains provisional, not an approved final schema; Android source availability still differs from HMOG.
- [x] Resolve the signal mismatch before claiming equivalence: resolved capture-side on 2026-11-30 — the Android accelerometer channel now maps to `TYPE_LINEAR_ACCELERATION` (gravity removed), matching HMOG. Schema bumped to 1.2.0 so prior gravity-inclusive artifacts/vectors are rejected and require re-enrollment. Residual caveat: linear acceleration is a vendor-fused virtual sensor; see `docs/results/signal-contract-gravity-2026-11-30.md`.
- [x] Build an internal-app observation-mode prototype with local enrollment/calibration and protected storage. Android now implements motion capture, validated atomic model persistence, lazy scoring, and score logs. Synthetic checks on the `PatternGuard` API-36 emulator passed 18 focused instrumented tests; see `docs/architecture/android_app/testing.md` for commands, run identity, and limits. This does not complete physical-device model acceptance or the independent pilot evaluation below.
- [ ] Collect consented, independent sessions across days/devices and controlled handovers; measure battery, CPU, memory, false alerts per session, and detection delay.
- [ ] Defer autonomous blocking and unverified automatic profile updates until the complete policy is validated. Preserve a conventional authentication/recovery path.

## Commands for Resuming

Run from `prototype/` using Git Bash on Windows:

```bash
./.venv/Scripts/python.exe -m pytest tests/ -q

./.venv/Scripts/python.exe -u -m src.run \
  --subjects 100669 151985 171538 \
  --window-sizes 10000 \
  --feature-sets full sensor_only \
  --out-dir output/validation_v2_smoke_NEW_RUN_ID

./.venv/Scripts/python.exe -u -m src.run \
  --window-sizes 10000 15000 30000 \
  --feature-sets full touch_only motion_only sensor_only \
  --out-dir output/validation_v2_full_NEW_RUN_ID
```

Replace `NEW_RUN_ID` with a fresh identifier. The runner rejects a nonempty output directory. Do not repeat the full experiment merely to inspect existing results; start with the completed manifest, report, and tests. Use `--no-cache` only when an explicit raw-data rebuild is required.

The independent subgroup CLI accepts `--run-dir` for a completed new-protocol run and regenerates its report files from saved per-owner results; it does not independently retrain or choose a default 10-second/full model. Preserve a copy first if exact original generated reports must remain immutable.

## Historical Evidence and Data Handling

- Do not overwrite `docs/artifacts/artifact4/evidence/` or `docs/artifacts/artifact5/evidence/` without a separate, explicit evidence-update decision.
- Older top-level `output/window_comparison.csv`, `output/frozen_schema.json`, and subgroup reports belong to the previous protocol. Do not mix their metrics or contract with the session-based run.
- Keep raw HMOG data research-only and local. Apply the documented retention policy when validation is finished; deletion is a separate explicitly approved action, not part of resuming this checklist.
