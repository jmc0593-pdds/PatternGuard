# Signal Contract Reconciliation: Accelerometer Gravity — 2026-11-30

## Decision

The Android capture channel `SensorKind.ACCEL` now maps to `Sensor.TYPE_LINEAR_ACCELERATION` instead of `Sensor.TYPE_ACCELEROMETER` (`MotionSensorSource.kt`). `FeatureSchema.VERSION` is bumped `1.1.0 → 1.2.0`, so previously stored `baseline.json` artifacts and feature vectors carrying schema `1.1.0` are rejected by the existing validation gates (`ModelArtifact.fromJson`, `EnrollmentManager` vector check) and force re-enrollment rather than silently mixing distributions.

## Problem

- HMOG `Accelerometer.csv` is **linear acceleration** (gravity removed by the collector; `prototype/data_description.md`).
- Android `TYPE_ACCELEROMETER` reports raw acceleration **including gravity** (~9.8 m/s² static offset distributed across axes by orientation).
- Accelerometer features (indices 12–19) and the derived swipe-motion features feed `FeatureSet.MOTION_ONLY` (indices 12–28), the selected 17-input model projection. With gravity included on-device but excluded in the HMOG training distribution, axis means and per-sample magnitudes are systematically shifted; extractor equivalence between evaluation and device could not be claimed.

## Options considered

- **Evaluation-side reconstruction (rejected):** adding gravity back to HMOG data is impossible — the dataset records no device orientation, so the gravity direction per sample is unknown. Per-session mean-as-gravity estimation conflates orientation with motion and was rejected as inventing missing data.
- **Gravity estimation on-device (rejected):** a custom low-pass/alpha filter re-implements what `TYPE_LINEAR_ACCELERATION` already provides via sensor fusion, with worse and less auditable behavior.
- **Gravity-invariant feature subset (rejected):** restricting to std-like features discards legitimately useful signal and changes the 29-value schema shape anyway.
- **Capture-side fused sensor (chosen):** `TYPE_LINEAR_ACCELERATION` is defined as "acceleration minus gravity" — exactly the HMOG contract. No schema-shape, index, or code-path change is needed downstream; only the signal source type changes.

## Impact

- All `acc_*` features (12–19) are now computed over gravity-free samples on-device, consistent with the HMOG evaluation distribution.
- **Device re-enrollment is required.** The Pixel 8's existing enrollment vectors and trained baseline were captured under the 1.1.0 gravity-inclusive contract and are stale. The version gate surfaces this loudly (enrollment state leaves ACTIVE / artifact refused); the actual reset is a user-approved action and was not performed as part of this change.
- `TYPE_LINEAR_ACCELERATION` is a **virtual fused sensor**; its implementation is vendor-dependent and may be absent on some targets. `MotionSensorSource.available()`/`start()` already degrade gracefully to "source not observed" per kind. **Verified 2026-12-01** on both capstone targets via `dumpsys sensorservice`: the Pixel 8 (`49191FDJH00221`) exposes two linear-acceleration providers (Google fused + AOSP) delivering live ~0 events at rest, and the `PatternGuard` AVD (API 36, `emulator-5554`) exposes the AOSP composite sensor.

## Documentation updated

- `docs/architecture/window_statistics/README.md` — signal contract sentence flipped (gravity removed since 1.2.0).
- `docs/architecture/window_statistics/feature_schema.md` and `feature_vector_spec.json` — accel feature semantics and `schema_version`.
- `docs/architecture/feature_extractor/pipeline.md` — registered sensor types.
- `docs/architecture/android_app/README.md`, `components.md`, `configuration.md`, `model_lifecycle.md` — sensor type, schema version, compatibility note.
- `prototype/data_description.md` — caveat rewritten: both sides now agree; 1.1.0 data is non-comparable.
- `prototype/src/run.py` — manifest limitation reworded (vendor-fusion caveat replaces the gravity mismatch).
- `prototype/PROTOTYPE_HANDOFF.md`, `.devin/rules/capstone-scope.md` — gap item closed.

## Residual caveats

- Fused-sensor processing differs between HMOG's collector and each Android vendor; contract-level equivalence is claimed, not identical raw-signal provenance.
- Devices without `TYPE_LINEAR_ACCELERATION` would lose the accel source entirely (windows would emit with accel features zero + "not observed" labels). Acceptable for the capstone targets, recorded here for future targets.
- No claim of improved recognition performance is made; this reconciles signal *semantics*. Any re-evaluation uses the new contract's data.

## Reproduction / verification

- Grep: `MotionSensorSource.kt` maps `SensorKind.ACCEL`→`TYPE_LINEAR_ACCELERATION`; `FeatureSchema.VERSION == "1.2.0"`.
- `cd kotlinAlgorithm && .\gradlew.bat build` and `cd android && .\gradlew.bat :app:assembleDebug :app:testDebugUnitTest` — unit-level regression.
- On-device (pending, requires user): install updated build, confirm `dumpsys sensorservice` exposes the fused sensor, observe enrollment state demanding recalibration, then re-enroll.
