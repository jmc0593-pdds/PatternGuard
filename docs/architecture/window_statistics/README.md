# Window Statistics — PatternGuard

## Scope and status

This folder is the canonical definition of window statistics. The current **candidate** produces 29 values per complete 15-second window. Mathematical definition is separate from experimental validation: neither the window size nor feature selection is frozen.

The HMOG comparison has since completed and selected **30-second windows** with a **17-input `motion_only` projection** as the provisional implementation default for the app (see [`../android_app/configuration.md`](../android_app/configuration.md) and `prototype/output/validation_v2_full_20261103/model_contract.json`). The 29-dimension extraction schema below remains the canonical vector layout; the 17-input selection is a projection of it, not a schema change.

| Document | Responsibility |
|---|---|
| [feature_schema.md](feature_schema.md) | Ordered feature list, units, and aggregation rules |
| [feature_vector_spec.json](feature_vector_spec.json) | Machine-readable contract |
| [windowing.md](windowing.md) | Time boundaries, gesture assignment, and availability |
| [Feature extractor](../feature_extractor/README.md) | Capture, persistence, scheduling, and validation integration |

## Mathematical conventions

For N valid scalar observations x_i:

- Mean: `mean(x) = sum(x_i) / N`.
- Population standard deviation: `std(x) = sqrt(sum((x_i - mean(x))²) / N)`; divisor N, not N−1.
- Maximum: largest valid observation.
- With N=1, standard deviation is zero. With N=0, the related features are zero and availability metadata must distinguish absence from a measured zero.
- Compute internally in double precision using a numerically stable algorithm (for example Welford). Clamp only tiny negative variance caused by rounding to zero. Reject non-finite results; never serialize NaN or infinity.
- Reference comparisons use `abs(actual - expected) <= 1e-9 + 1e-7 * abs(expected)` on unrounded double-precision values. Displayed decimals below are explanatory, not the expected source values.

### Sensors

Each valid sample contributes equally; no time weighting or interpolation is applied. A sample is valid only if its timestamp belongs to the capture session and all three axes are finite. Compute axis means/std over these samples. For each sample compute `m_i = sqrt(x_i² + y_i² + z_i²)`; magnitude features are `max(m)` and `std(m)`, not the magnitude of axis aggregates. Units are m/s² for accelerometer and rad/s for gyroscope. Since schema version 1.2.0 the accelerometer signal is **linear acceleration (gravity removed)**, matching the HMOG `Accelerometer.csv` contract; on Android it maps to `TYPE_LINEAR_ACCELERATION`. Earlier versions captured raw accelerometer values including gravity.

Irregular sampling can bias sample-weighted statistics; do not claim sampling-rate invariance. Record sample counts as diagnostic metadata, outside the 29 values.

### Gestures

Input is a completed, classified gesture with a positive duration. Convert nanoseconds to milliseconds using division by 1,000,000. `distancePx` is Euclidean displacement between endpoints, not accumulated trajectory length. `velocityPxMs = distancePx / durationMs`.

Each gesture has equal weight in window statistics. Pressure and size are first averaged over valid measurements within each gesture; the window then averages those gesture means. Do not pool all raw measurements across gestures. Missing optional pressure/size does not invalidate a gesture: omit that gesture from the affected attribute's mean only. Its count, duration, distance, and velocity remain usable.

Pressure/size availability and calibration are device dependent. Do not assume universal support or a strict upper bound of 1. Retain finite nonnegative reported values without clipping; mark unsupported or invalid values unavailable. Cross-device comparability requires later validation.

Counts remain integer totals. Only `gesture_density = (tap_count + swipe_count + scroll_count) / window_duration_seconds` is divided by duration. Do not divide means, standard deviations, maxima, or counts by duration. Train and evaluate each window duration separately; vectors from different durations are not interchangeable.

## Quality and diagnostics

Exclude canceled, incomplete, unclassified, malformed, or nonpositive-duration gestures. Exclude sensor samples with invalid timestamps or non-finite axes. A completed gesture requires finite endpoints and derived distance/velocity. Filter invalid optional attributes independently. Record rejected observation counts and reasons without storing raw coordinates in logs or adding feature dimensions.

A window with no usable sensor samples and no valid completed gestures emits no vector. Raw touch events for a pending gesture alone do not make a usable window. A source is available only when it contributes usable observations; absence is not measured inactivity. Keep availability, valid sample counts, per-attribute counts, rejection counts, capture-session identity, window boundaries, and schema version as metadata outside the vector. The current Room design needs these extensions when implemented; `sourceLabels` alone cannot represent all quality distinctions. Until quality-aware scoring is validated, do not interpret missing-source zero values as evidence of normal behavior.

## Reference cases for future implementations

These are deterministic acceptance fixtures, not results from an implemented extractor.

| Input | Expected |
|---|---|
| Scalars [1, 2, 3] | mean=2; population std=sqrt(2/3) ≈ 0.816496580927726 |
| Scalar [7] | mean=7; std=0; max=7 |
| Sensor samples (3,4,0), (0,0,0) | magnitude max=5; magnitude std=2.5 |
| Tap durations 100 and 200 ms | count=2; mean=150; std=50 |
| Two swipes with pressure samples [0.2,0.2,0.2] and [0.8] | swipe_mean_pressure=0.5, not 0.35 |
| 2 taps, 1 swipe, 0 scrolls in 15 seconds | counts=(2,1,0); gesture_density=3/15=0.2 |
| Sensor sample exactly at window start/end | start included; end excluded and assigned to next window |
| Gesture starts at 14 s, ends at 16 s | full gesture assigned to [15,30), never to [0,15) |
| Gesture ends exactly at 15 s | assigned to [15,30) |
| No observations, or only canceled/incomplete gestures | no vector |
| Acceleration only | touch and gyro features zero; metadata identifies missing sources |
| Sensor (NaN,1,2) plus valid sensor (1,2,3) | reject first sample; axis std values zero; rejection count=1 |
| No valid pressure measurements in otherwise valid swipe | pressure mean=0; pressure availability/count indicates absence; swipe still counted |
| Gesture with zero duration or cancellation | excluded from all gesture aggregates |
| Same timestamps from different boot sessions | never combined; process under distinct session identities |

### Complete 29-value fixture

Window `[0,15)` seconds, within one capture session:

- One tap from 1.0 to 1.1 seconds (100 ms).
- One swipe from 2.0 to 2.1 seconds, endpoints (0,0) and (30,40): distance=50 px, duration=100 ms, velocity=0.5 px/ms. Pressure samples [0.2,0.4], size samples [0.4,0.6]. Gesture classification is an input here, not a test of classification thresholds.
- No scrolls.
- One accelerometer sample (3,4,0), one gyroscope sample (0,0,2), both inside the window.

In the schema's index order, expected vector (values such as 0.3 are compared using the tolerance above):

```json
[1,1,0,100,0,0.5,0,0.5,50,0.3,0.5,0,3,0,4,0,0,0,5,0,0,0,0,0,2,0,2,0,0.13333333333333333]
```

The final value is exactly `2/15` before floating-point rounding. All three sources are available. Reprocessing identical inputs under the same schema/session/window must produce the same vector.

## Definition completion checklist

- All 29 positions have explicit inputs, formulas, units, and missing-data behavior.
- JSON and Markdown agree on layout, population standard deviation, weighting, and count semantics.
- Boundary cases and quality exclusions have deterministic expected outcomes.
- The future prototype must pass these fixtures before evaluating authentication performance.
- Experimental selection and freezing remain separate deliverables; this document alone establishes neither accuracy nor battery efficiency.
