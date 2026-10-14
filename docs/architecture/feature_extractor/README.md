# Feature Extractor — PatternGuard

This folder contains the design artifacts for the **PatternGuard feature extractor**, the component that turns raw Android sensor and touch streams into fixed-length feature vectors for the on-device Isolation Forest model.

## Purpose

Modern smartphones authenticate the user only at unlock time. PatternGuard adds a continuous, implicit authentication layer by comparing ongoing behavior against the owner's baseline. The feature extractor is the bridge between low-level signals and the machine-learning model: it defines what is measured, how events are grouped, and how statistical summaries are produced.

## Scope of this design

| Area | Decision |
|---|---|
| **Signals** | Touch events + accelerometer + gyroscope |
| **Windowing** | Hybrid: fixed 15-second windows that contain aggregated per-gesture descriptors |
| **Runtime** | `CoroutineWorker` scheduled over a Room raw-event buffer |
| **Validation** | Python prototype on the public HMOG dataset |
| **Retention** | Full raw-event retention during enrollment; short ring buffer after enrollment |

## Documents

| File | Content |
|---|---|
| [`data_model.md`](data_model.md) | Room entities: `RawTouchEvent`, `RawSensorEvent`, `GestureEvent`, `FeatureVector` |
| [`windowing.md`](windowing.md) | Windowing strategy, gesture assignment, and boundary handling |
| [`feature_schema.md`](feature_schema.md) | Exact feature names, units, and vector layout |
| [`pipeline.md`](pipeline.md) | End-to-end data flow from capture to model scoring |
| [`retention_policy.md`](retention_policy.md) | Raw-event and feature-vector lifecycle |
| [`python_prototype.md`](python_prototype.md) | HMOG-based validation plan |
| [`feature_vector_spec.json`](feature_vector_spec.json) | Machine-readable schema for code generation and tests |

## Quick reference

- **Default window size**: 15 seconds (10 s and 30 s will be compared in Python).
- **Default vector length**: 27 dimensions.
- **Primary output**: one `FeatureVector` row per completed window.
- **Long-lived data**: `FeatureVector` rows only; raw events are temporary by design.
