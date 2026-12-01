# Model Lifecycle

Serialization, versioning, and replacement of the trained Isolation Forest. The Kotlin `IsolationForest` class is immutable and in-memory; persistence is the app's responsibility.

## ModelArtifact

A single logical file `filesDir/model/baseline.json` is written using Android `AtomicFile`. `ModelStore.swap` validates and serializes before opening the write, then writes, flushes, and fsyncs the same stream before `finishWrite`; exceptions invoke `failWrite`. `AtomicFile.openRead` handles interrupted-write/legacy-backup recovery. Platform-managed `.new`/`.bak` files are implementation details, not additional baselines. No fallback deletes the previous baseline to force replacement. After finishing, the store checks that the published bytes match the serialized artifact so a platform rename failure cannot be silently treated as successful training. JSON keeps the format inspectable for a capstone project; a compact binary format is a future optimization.

```jsonc
{
  "format_version": 1,
  "extraction_schema_version": "1.2.0",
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
      "feature": 3, "split": 0.412, "size": 256, "left": {…}, "right": {…}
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

- Internal nodes: `{ "feature": Int, "split": Double, "size": Int, "left": Node, "right": Node }`; leaves: `{ "leafSize": Int }`. Tree entries are nodes directly, without a `root` wrapper. A leaf cannot contain internal-node fields. Internal size must equal the sum of its children. JSON tree parsing rejects depths greater than 256.
- All doubles serialized with full precision; NaN/Infinity never emitted (the extractor already rejects non-finite inputs).
- `normalizer` is stored explicitly so deserialization needs no training-set knowledge.
- Metadata validation requires positive train/calibration counts, a parseable ISO instant, operating point `fpr_05`, and a finite threshold in `(0,1]`. Forest dimensions must equal the projection length; tree count must match configuration. Forest restoration rejects invalid indices, split values, normalizer, and node sizes.
- Deserialization reconstructs an equivalent `IsolationForest`. Existing JVM tests cover object export/restore path-length and score equality; `ModelLifecycleTest` covers JSON/disk score equality, malformed artifacts, strict threshold boundaries, invalidation, replacement, and recovery.
- Missing baseline files return null. Corrupt/incompatible files throw a recoverable error and are preserved for explicit user action. Existing valid version-1 artifacts remain supported; the former truncation bug may have produced empty files, which require recalibration rather than invented recovery data.

## Versioning and compatibility

| Field | Rule |
|---|---|
| `format_version` | Reject file if major version unsupported |
| `extraction_schema_version` | Must equal the app's schema version; mismatch ⇒ refuse to load, prompt recalibration. Version 1.2.0 changed the accelerometer signal to linear acceleration (gravity removed); artifacts and stored vectors produced under 1.1.0 included gravity and are rejected |
| `window_ms` | Must equal `WINDOW_MS`; vectors from different durations are not interchangeable |
| `model_input` | Feature set, indices, and ordered names must match the configured 17-input projection |

## Score and threshold semantics

- `anomalyScore` ∈ `(0,1]`, higher = more anomalous. It is **not** a probability of owner identity and is not comparable to scikit-learn's `decision_function`.
- Alert rule is strict `score > threshold`.
- Threshold is owner-calibrated (95th percentile of calibration scores, `fpr_05`). It is part of the artifact and recalibrated on every fit.

## Storage locations

| Data | Location |
|---|---|
| Serialized model | `filesDir/model/baseline.json` (internal storage, app-private) |
| Enrollment state and start time | SharedPreferences `enrollment`; result summary is currently in-memory |
| Feature vectors, raw sensor events, capture sessions, score log | Room (`motion.db`, schema version 2) |

## Periodic retraining

A `PeriodicWorkRequest` (`baseline_retrain`, 24 h interval, `BatteryNotLow` constraint) runs `RetrainWorker`, which delegates to `RetrainManager`. The run queries `feature_vector` rows persisted in the last 30 days (the sliding retrain window, matching vector retention), re-fits the Isolation Forest with the same deterministic split/calibration used by enrollment (`BaselineTrainer`), and replaces the baseline through `ModelStore.swap`. The scorer is invalidated only after a successful swap; a failed run keeps the previous model and records the error in the `retrain` SharedPreferences.

Eligibility depends on the user-selected `RETRAIN_POLICY`:

- `STRICT` (default): a vector trains when it has no `score_log` row, scored non-alert, or its alert was confirmed `OWNER`. Unreviewed alerts are quarantined; confirmed `INTRUDER` vectors are always excluded.
- `ADAPTIVE`: every non-`INTRUDER` vector trains, accepting drift/contamination risk for adaptability. Unreviewed alerts still train.

Runs skip (successfully, without disturbing the schedule) when retraining is disabled, no baseline exists, enrollment is `ENROLLING`/`CALIBRATING`, or the eligible set has fewer than `ENROLLMENT_MIN_VECTORS` vectors. `RETRAIN_ENABLED` toggles schedule cancellation/re-enqueue; the 30-day vector retention is unchanged when disabled.

The owner reviews pending anomalous windows from the status screen ("It was me" → `OWNER`, "Not me" → `INTRUDER`), persisted as `feature_vector.ownerLabel` (schema v3). Labels take effect on the next run and are recorded under both policies as evaluation ground truth.

## Replacement and reset

- `ModelStore.swap(artifact)` uses validated atomic persistence. The enrollment caller invalidates `Scorer` only after successful replacement; the next access restores the new immutable snapshot. Store operations are synchronized within the shared `ModelStore` instance.
- `Scorer.evaluate` returns score and threshold from the same baseline generation. Score, anomaly, threshold, and artifact accessors all trigger lazy loading; missing files return null and failed loads remain retryable.
- `EnrollmentManager.reset()` invokes store deletion, scorer invalidation, and Room raw/vector/score purge only after explicit UI confirmation. Atomic side files and the legacy `baseline.json.tmp` file are also removed on confirmed reset. Session metadata remains. File deletion and Room purge are not one transaction; reset failures are surfaced for retry.
- Synthetic emulator tests verify deterministic correctness and recovery scenarios, not power-loss durability, identity recognition, or real-device resource costs. See [`testing.md`](testing.md) for executed checks.
