# Feature Extractor — PatternGuard

This folder contains the design artifacts for the **PatternGuard feature extractor**, the component that turns raw Android sensor and touch streams into fixed-length feature vectors for the on-device Isolation Forest model.

## Purpose

Modern smartphones authenticate the user only at unlock time. PatternGuard adds a continuous, implicit authentication layer by comparing ongoing behavior against the owner's baseline. The feature extractor is the bridge between low-level signals and the machine-learning model: it defines what is measured, how events are grouped, and how statistical summaries are produced.

## Scope of this design

| Area | Decision |
|---|---|
| **Signals** | Touch events + accelerometer + gyroscope |
| **Windowing** | Hybrid: fixed 15-second windows (candidate) that contain aggregated per-gesture descriptors |
| **Runtime** | Coroutine-based extraction loop inside the ForegroundService; WorkManager only for periodic retraining |
| **Validation** | Python prototype on the public HMOG dataset |
| **Retention** | Full raw-event retention during enrollment; short ring buffer after enrollment |

## Documents

### Integration (this folder)

| File | Content |
|---|---|
| [`data_model.md`](data_model.md) | Room entities: `RawTouchEvent`, `RawSensorEvent`, `GestureEvent`, `FeatureVector` |
| [`pipeline.md`](pipeline.md) | End-to-end data flow from capture to model scoring |
| [`retention_policy.md`](retention_policy.md) | Raw-event and feature-vector lifecycle |
| [`python_prototype.md`](../../../prototype/python_prototype.md) | HMOG-based validation plan |

### Window statistics (canonical definition)

The statistical contract lives in [`../window_statistics`](../window_statistics/README.md):

| File | Content |
|---|---|
| [`window_statistics/README.md`](../window_statistics/README.md) | Shared formulas, conventions, quality rules, and reference cases |
| [`window_statistics/windowing.md`](../window_statistics/windowing.md) | Windowing strategy, gesture assignment, and boundary handling |
| [`window_statistics/feature_schema.md`](../window_statistics/feature_schema.md) | Exact feature names, units, and vector layout |
| [`window_statistics/feature_vector_spec.json`](../window_statistics/feature_vector_spec.json) | Machine-readable schema for code generation and tests |

## Quick reference

> **App implementation note**: the Android app architecture ([`../android_app`](../android_app/README.md)) adopts the experimental winner — **30-second windows** and the **17-input `motion_only` projection** — as its provisional implementation default. The 15 s / 29-dimension values below remain the documented candidate schema defaults; neither is frozen.

- **Default window size**: 15 seconds (10 s and 30 s will be compared in Python).
- **Default vector length**: 29 dimensions (candidate schema, not frozen).
- **Primary output**: one `FeatureVector` row per completed window.
- **Long-lived data**: `FeatureVector` rows only; raw events are temporary by design.
