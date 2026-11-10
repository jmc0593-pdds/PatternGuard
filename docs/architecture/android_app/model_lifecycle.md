# Model Lifecycle

Serialization, versioning, and replacement of the trained Isolation Forest. The Kotlin `IsolationForest` class is immutable and in-memory; persistence is the app's responsibility.

## ModelArtifact

A single file `filesDir/model/baseline.json` written **atomically** (write `baseline.json.tmp`, then rename). JSON keeps the format inspectable for a capstone project; a compact binary format is a future optimization.

```jsonc
{
  "format_version": 1,
  "extraction_schema_version": "1.1.0",
  "window_ms": 30000,
  "model_input": {
    "feature_set": "motion_only",
    "indices": [12,13,14,15,16,17,18,19,20,21,22,23,24,25,26,27,28],
    "names": [ /* same order as model_contract.json */ ]
  },
  "config": { "numberOfTrees": 100, "subsampleSize": 256, "maxDepth": 8, "randomSeed": 42 },
  "normalizer": 7.98,              // c(effectiveSubsampleSize) — average path length
  "trees": [
    {
      "root": { "feature": 3, "split": 0.412, "left": {…}, "right": {…} }
      // leaves: { "leafSize": 12 }
    }
  ],
  "threshold": 0.0621,
  "operating_point": "fpr_05",
  "trained_at": "2026-11-09T12:00:00Z",
  "training_vectors": 412,
  "calibration_vectors": 103
}
```

### Serialization contract

- Nodes: `{ "feature": Int, "split": Double, "left": Node, "right": Node }`; leaves: `{ "leafSize": Int }`. A node has either `feature` or `leafSize`, never both.
- All doubles serialized with full precision; NaN/Infinity never emitted (the extractor already rejects non-finite inputs).
- `normalizer` is stored explicitly so deserialization needs no training-set knowledge.
- Deserialization reconstructs an `IsolationForest` equivalent to the trained one: identical `pathLength`/`anomalyScore` outputs for any input. A round-trip unit test must verify score equality on fixed inputs.

## Versioning and compatibility

| Field | Rule |
|---|---|
| `format_version` | Reject file if major version unsupported |
| `extraction_schema_version` | Must equal the app's schema version; mismatch ⇒ refuse to load, prompt recalibration |
| `window_ms` | Must equal `WINDOW_MS`; vectors from different durations are not interchangeable |
| `model_input.indices` | Must equal the configured projection; the scorer validates length = 17 |

## Score and threshold semantics

- `anomalyScore` ∈ `(0,1]`, higher = more anomalous. It is **not** a probability of owner identity and is not comparable to scikit-learn's `decision_function`.
- Alert rule is strict `score > threshold`.
- Threshold is owner-calibrated (95th percentile of calibration scores, `fpr_05`). It is part of the artifact and recalibrated on every fit.

## Storage locations

| Data | Location |
|---|---|
| Serialized model | `filesDir/model/baseline.json` (internal storage, app-private) |
| Enrollment state, config, threshold display | DataStore preferences |
| Feature vectors, raw events, alert log | Room (`patternguard.db`) |

## Replacement and reset

- `ModelStore.swap(artifact)`: serialize to temp file, fsync, rename; the `Scorer` swaps its in-memory reference under a lock. A failed write leaves the old model intact.
- `ModelStore.reset()`: delete file + in-memory reference; callers also purge Room rows (see `retention_policy.md` user-control rule).
- The service loads the model lazily on first scoring need after start.
