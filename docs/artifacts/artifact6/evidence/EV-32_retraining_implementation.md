# EV-32 — Retraining implementation update

**Supports:** `3 Injection & permissions`, WorkManager retraining row. Updates the limitation recorded in EV-29.

**Evidence:** The periodic retrain job is now implemented: `RetrainWorker` (WorkManager `PeriodicWorkRequest`, 24 h, `BatteryNotLow`) delegates to `RetrainManager`, which re-fits the Isolation Forest on `feature_vector` rows from the last 30 days and publishes through `ModelStore.swap` with `Scorer` invalidation. Cadence is restricted (unique periodic work, battery constraint), inputs are quality-gated (minimum vector count, skip during enrollment or without a baseline), and the swap remains atomic.

**Secondary-user window policy (EV-29 gap):** `feature_vector.ownerLabel` (Room v3) records the owner review of anomalous windows (`OWNER`/`INTRUDER`). Under `RETRAIN_POLICY = STRICT` (default), unreviewed alert windows are quarantined and INTRUDER vectors never re-enter training; under `ADAPTIVE`, all non-INTRUDER vectors train so both policies can be compared during development. Labels are stored under both policies as evaluation data.

**Limitation:** WorkManager timing, battery-constraint behavior on physical devices, and recognition-quality effects of each policy remain untested; `RetrainLifecycleTest` verifies eligibility, skips, swap, and labels on synthetic in-memory data only.
