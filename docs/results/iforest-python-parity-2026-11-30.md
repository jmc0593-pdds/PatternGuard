# Isolation Forest Port Parity vs scikit-learn — 2026-11-30

## Objective and scope

Numerically verify that the pure-Kotlin `IsolationForest` in `kotlinAlgorithm/lib` reproduces scikit-learn's scoring semantics: mean path length `E(h)` including the leaf-size correction `c(n)`, and the anomaly score `2^(-E(h)/c(n))` in `(0,1]` where higher means more anomalous (equal to `-score_samples`).

**In scope:** scoring parity given identical tree structure, normalizer, and configuration — the `restore`/`pathLength`/`anomalyScore` path that `Scorer` uses on-device.

**Out of scope:** training equivalence. sklearn and the Kotlin port use different random number generators and split-selection mechanics, so `IsolationForest.fit` cannot reproduce a given sklearn forest bit-for-bit and no such claim is made. This result does not validate model quality, thresholds, or detection performance.

## Method

- `prototype/src/export_iforest_fixture.py` trains `sklearn.ensemble.IsolationForest` on deterministic numpy data (`default_rng`, fixed seeds) and exports each estimator's `tree_` structure (`feature`, `threshold`, `children`, `n_node_samples`) into the `baseline.json` node shape used by `android/app/.../model/ModelArtifact.kt`.
- Expected values are computed in Python by traversing the exported nodes: per-probe per-tree `depth + c(leafSize)`, mean path length, and `2^(-E(h)/c(n))` with sklearn's `_average_path_length` (`np.euler_gamma`).
- The exporter cross-checks its own traversal against `-model.score_samples(probes)` and aborts beyond tolerance, so the fixture cannot silently encode a traversal bug.
- The fixture asserts no probe equals any split threshold. This matters because sklearn routes `x[f] <= threshold` to the left child while the Kotlin port routes `x[f] < split`; the edge is unreachable in this fixture and remains a **known semantic difference** at exact-threshold inputs.
- Kotlin side: `SklearnParityTest` (`lib/src/test/.../SklearnParityTest.kt`) parses the fixture with `org.json` (test-only dependency; `lib` main stays dependency-free), builds `ForestArtifact`/`ArtifactNode`, calls `IsolationForest.restore`, and compares within the repo tolerance `1e-9 + 1e-7·|expected|`. Per-tree parity is checked by restoring single-tree artifacts (a one-tree forest's `pathLength` equals that tree's path length), avoiding internal access.
- `averagePathLength(n)` is compared directly against the recorded sklearn `c(n)` table for `n = 1..256`.

## Fixture

`kotlinAlgorithm/lib/src/test/resources/iforest_sklearn_fixture.json`, SHA-256
`a9c7c1b10124d51b353f156ecbb052fef628df1a67b5b36edbe4b5c59f62e548` (deterministic: regenerating produces identical bytes).

| Case | Dims | Training rows | Trees | max_samples → normalizer | Probes |
|---|---:|---:|---:|---:|---:|
| `small_3d` | 3 | 40 | 8 | 32 → c(32) | 6 (inlier, outlier, boundary, near-mean, random) |
| `production_17d` | 17 | 300 | 100 | 256 → c(256) | 8 (zero vector, extreme outlier, random) |

Environment: Python 3.14.3, scikit-learn **1.9.1**, numpy **2.5.5**, `prototype/.venv`.

## Results

`.\gradlew.bat :lib:test` — all tests pass, including `SklearnParityTest`.

- **Maximum |Kotlin − expected| deviation across every comparison: `3.07e-12`** (test stdout, `TEST-com.patternguard.isolationforest.SklearnParityTest.xml`). This covers 8×6 + 100×8 = 848 per-tree path lengths, 14 mean path lengths, and 14 anomaly scores.
- `averagePathLength(n)` matches the sklearn `c(n)` table within tolerance for all `n = 1..256`.
- The residual deviation is consistent with the port's truncated Euler-Mascheroni constant (`0.5772156649` vs `np.euler_gamma = 0.5772156649015329`) propagating through `c(n)` and `2^x`; it is orders of magnitude below any decision-relevant scale.
- Full `.\gradlew.bat build` passes with no regressions in `featureExtractor` or `benchmarks` smoke tasks.

## Interpretation and limitations

- Scoring parity is established: for identical forest structure the Kotlin port produces sklearn-equivalent path lengths and anomaly scores to within ~3e-12.
- The verified surface is `restore` + traversal + leaf correction + normalizer + scoring — the exact code path `android`'s `Scorer` exercises against `baseline.json`. `ModelArtifact.fromJson`/`ModelStore` persistence on Android is covered separately by `ModelLifecycleTest`; no on-device check is included here.
- Exact-threshold inputs can diverge (`<` vs `<=` routing): for a probe exactly equal to a split, sklearn goes left and Kotlin goes right. Random continuous inputs make this measure-zero, but synthetic inputs copied from stored splits could hit it. Not treated as a defect; documented as a semantic edge.
- Leaf correction uses `n_node_samples` exported from sklearn leaves; the port's `fit` may produce different leaf sizes for the same data (different subsampling/splits) — again a training-scope difference, not a scoring defect.
- `decision_function`/`offset_` semantics were not compared; the project's convention is the raw `2^(-E(h)/c(n))` score, matching `-score_samples`.

## Provenance and reproduction

1. `cd prototype && python -m venv .venv && .venv\Scripts\activate && pip install -r requirements.txt` (use a single Python version; 3.14 was used here — a 3.12 venv picked up cp314 wheels in this environment).
2. `python -m src.export_iforest_fixture` — rewrites the fixture deterministically (verify SHA-256 above).
3. `cd kotlinAlgorithm && .\gradlew.bat :lib:test` — parity assertions rerun.

Files: `prototype/src/export_iforest_fixture.py`, `kotlinAlgorithm/lib/src/test/resources/iforest_sklearn_fixture.json`, `kotlinAlgorithm/lib/src/test/kotlin/com/patternguard/isolationforest/SklearnParityTest.kt`, plus the `org.json:json:20250517` test-only catalog entry. No HMOG or biometric data is used; all vectors are synthetic.

## Conclusion

The Kotlin Isolation Forest port reproduces sklearn's scoring semantics within floating-point noise (~3e-12 max deviation over 848+ comparisons). Capstone scope item 3 — comparing deterministic Python reference fixtures against Kotlin results — is satisfied at the scoring level, with training equivalence and exact-threshold routing explicitly documented as out of scope / known edges.
