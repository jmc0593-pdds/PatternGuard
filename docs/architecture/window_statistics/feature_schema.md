# Feature Schema

This document defines the exact feature vector produced by the feature extractor. The vector has a **fixed length of 37 dimensions** and a **fixed order**. Any change to the schema must update this document, `feature_vector_spec.json`, and the Isolation Forest consumer.

## Design principles

1. **Fixed length per window**: the Isolation Forest requires all training and inference samples to have the same dimensionality.
2. **Statistical, not raw**: dimensions are counts, means, standard deviations, and maxima rather than individual sensor samples.
3. **Explicit units**: counts stay integers; only `gesture_density` is normalized by window duration. Vectors from different window durations are not interchangeable — each duration is trained and evaluated separately.
4. **Small dimensionality**: the MVP targets < 30 dimensions to keep on-device training fast and battery-friendly.
5. **Candidate design**: this schema is not frozen. It must pass the reference cases in `README.md` and the HMOG window-size comparison before becoming a contract for Kotlin.

For shared computation rules (population standard deviation, per-sample magnitudes, gesture weighting, tolerance), see [README.md](README.md).

## Feature table

### Touch / gesture-derived features (12 dimensions)

Computed over completed gestures assigned to the window; every gesture has equal weight.

| # | Name | Type | Unit | Source | Description |
|---|---|---|---|---|---|
| 0 | `tap_count` | int | count | `GestureEvent` | Number of tap gestures in the window |
| 1 | `swipe_count` | int | count | `GestureEvent` | Number of swipe gestures in the window |
| 2 | `scroll_count` | int | count | `GestureEvent` | Number of scroll gestures in the window |
| 3 | `tap_mean_duration` | float | ms | `GestureEvent` | Mean duration of tap gestures |
| 4 | `tap_std_duration` | float | ms | `GestureEvent` | Population std. dev. of tap gesture durations |
| 5 | `swipe_mean_velocity` | float | px/ms | `GestureEvent` | Mean displacement velocity of swipe gestures |
| 6 | `swipe_std_velocity` | float | px/ms | `GestureEvent` | Population std. dev. of swipe velocities |
| 7 | `swipe_max_velocity` | float | px/ms | `GestureEvent` | Maximum swipe velocity |
| 8 | `swipe_mean_distance` | float | px | `GestureEvent` | Mean Euclidean displacement of swipe gestures |
| 9 | `swipe_mean_pressure` | float | normalized | `GestureEvent` | Mean of per-gesture mean pressures during swipes |
| 10 | `swipe_mean_size` | float | normalized | `GestureEvent` | Mean of per-gesture mean touch sizes during swipes |
| 11 | `scroll_mean_velocity` | float | px/ms | `GestureEvent` | Mean displacement velocity of scroll gestures |

### Motion sensor features (16 dimensions)

All values are computed over the valid accelerometer or gyroscope samples that fall inside the window. Magnitudes are computed per sample as `sqrt(x²+y²+z²)` before taking max/std. Since schema version 1.2.0, accelerometer features describe **linear acceleration with gravity removed** (Android `TYPE_LINEAR_ACCELERATION`, consistent with HMOG); earlier versions included gravity.

| # | Name | Type | Unit | Source | Description |
|---|---|---|---|---|---|
| 12 | `acc_mean_x` | float | m/s² | `RawSensorEvent` type=ACCEL | Mean X-axis acceleration |
| 13 | `acc_std_x` | float | m/s² | `RawSensorEvent` type=ACCEL | Population std. dev. X-axis acceleration |
| 14 | `acc_mean_y` | float | m/s² | `RawSensorEvent` type=ACCEL | Mean Y-axis acceleration |
| 15 | `acc_std_y` | float | m/s² | `RawSensorEvent` type=ACCEL | Population std. dev. Y-axis acceleration |
| 16 | `acc_mean_z` | float | m/s² | `RawSensorEvent` type=ACCEL | Mean Z-axis acceleration |
| 17 | `acc_std_z` | float | m/s² | `RawSensorEvent` type=ACCEL | Population std. dev. Z-axis acceleration |
| 18 | `acc_max_magnitude` | float | m/s² | `RawSensorEvent` type=ACCEL | Max per-sample `sqrt(x²+y²+z²)` |
| 19 | `acc_std_magnitude` | float | m/s² | `RawSensorEvent` type=ACCEL | Population std. dev. of per-sample magnitude |
| 20 | `gyro_mean_x` | float | rad/s | `RawSensorEvent` type=GYRO | Mean X-axis angular velocity |
| 21 | `gyro_std_x` | float | rad/s | `RawSensorEvent` type=GYRO | Population std. dev. X-axis angular velocity |
| 22 | `gyro_mean_y` | float | rad/s | `RawSensorEvent` type=GYRO | Mean Y-axis angular velocity |
| 23 | `gyro_std_y` | float | rad/s | `RawSensorEvent` type=GYRO | Population std. dev. Y-axis angular velocity |
| 24 | `gyro_mean_z` | float | rad/s | `RawSensorEvent` type=GYRO | Mean Z-axis angular velocity |
| 25 | `gyro_std_z` | float | rad/s | `RawSensorEvent` type=GYRO | Population std. dev. Z-axis angular velocity |
| 26 | `gyro_max_magnitude` | float | rad/s | `RawSensorEvent` type=GYRO | Max per-sample `sqrt(x²+y²+z²)` |
| 27 | `gyro_std_magnitude` | float | rad/s | `RawSensorEvent` type=GYRO | Population std. dev. of per-sample magnitude |

### Hybrid / global features (1 dimension)

| # | Name | Type | Unit | Source | Description |
|---|---|---|---|---|---|
| 28 | `gesture_density` | float | gestures/s | `GestureEvent` | Total gestures divided by window duration in seconds |

### App-usage / context features (8 dimensions, schema 1.3.0)

App identity is app-agnostic: sources emit only an HMAC-SHA256-truncated `appKey`
per foreground span, never a raw package name. Spans are clipped per window by
the extractor. All rows carry a wall-clock stamp and the interactive-session
(unlock) epoch, so time features populate from any context row; a periodic
`TICK` heartbeat keeps them populated when no span was emitted.

| # | Name | Type | Unit | Source | Description |
|---|---|---|---|---|---|
| 29 | `distinct_app_count` | int | count | `AppSpanEvent` | Distinct app keys with clipped foreground time in the window |
| 30 | `app_switch_count` | int | count | `AppSpanEvent` | Foreground-app transitions; a switch is counted where the new span starts |
| 31 | `app_usage_entropy` | float | bits | `AppSpanEvent` | Shannon entropy over per-app clipped foreground time |
| 32 | `top_app_fraction` | float | fraction | `AppSpanEvent` | Dominant app's share of tracked foreground time |
| 33 | `screen_on_fraction` | float | fraction | `ScreenSpanEvent` | Fraction of the window with the screen interactive |
| 34 | `session_age_minutes` | float | minutes | `ContextEvent` | Minutes since the current interactive session began (USER_PRESENT or screen-on), at the last context row in the window |
| 35 | `hour_sin` | float | cyclic | `ContextEvent` | Sine of wall-clock hour-of-day at the last context row |
| 36 | `hour_cos` | float | cyclic | `ContextEvent` | Cosine of wall-clock hour-of-day at the last context row |

## Total

- Touch/gesture: 12
- Motion: 16
- Hybrid/global: 1
- App-usage/context: 8
- **Total vector length: 37**

The `feature_vector_spec.json` file reflects this 37-dimensional layout.

## Handling missing data

| Scenario | Rule |
|---|---|
| No valid gestures of a given type | `count = 0`; related `mean`/`std`/`max` features are `0.0` |
| Only one observation for std. dev. | Std. dev. is `0.0` |
| No valid motion samples in the window | All motion features are `0.0` |
| Gesture lacks valid pressure/size measurements | That gesture is omitted from the affected attribute's mean only; count/duration/velocity still apply |
| No context rows in the window | All usage/context features (29–36) are `0.0`; `usage` is absent from `sourceLabels` |
| Window with no usable observations at all | Skip emitting a `FeatureVector` |

Zeros caused by missing data are indistinguishable from measured zeros inside the vector; availability metadata (per source) is required to tell them apart. See [README.md](README.md) — "Quality and diagnostics".

## Model input projections (`FeatureSet`)

| Set | Indices | Size | Notes |
|---|---|---|---|
| `FULL` | 0–36 | 37 | All features |
| `TOUCH_ONLY` | 0–11, 28 | 13 | Gesture-derived only |
| `MOTION_ONLY` | 12–28 | 17 | Sensors + gesture density |
| `SENSOR_ONLY` | 12–27 | 16 | Sensors only |
| `MOTION_PLUS_TOUCH` | 0, 2, 11, 12–28 | 20 | Motion plus the touch features feasible via `AccessibilityService`: `tap_count`, `scroll_count`, `scroll_mean_velocity`, `gesture_density` |
| `MOTION_PLUS_TOUCH_PLUS_USAGE` | 0, 2, 11, 12–36 | 28 | `MOTION_PLUS_TOUCH` plus the app-usage/context features |
| `USAGE_ONLY` | 28–36 | 9 | Gesture density plus usage/context only |

**Android touch source.** On device, touch features are derived from
`AccessibilityService` events, not raw `MotionEvent`s: `TYPE_VIEW_CLICKED`
contributes tap counts and `TYPE_VIEW_SCROLLED` contributes scroll distance and
velocity from `scrollDeltaX/Y`. Accessibility events carry no pointer
coordinates, no DOWN/UP boundaries, and no pressure or contact size, so
`swipe_*`, `tap_*_duration`, `swipe_mean_pressure`, and `swipe_mean_size`
remain `0.0` and are labeled not observed via `sourceLabels`. See
`docs/results/accessibility-touch-spike-2026-12-29.md`.

**App-usage source.** On device, app spans come from `UsageStatsManager`
`queryEvents` (`ACTIVITY_RESUMED/PAUSED`) when `PACKAGE_USAGE_STATS` access is
granted, and from `AccessibilityService` `TYPE_WINDOW_STATE_CHANGED` otherwise.
Screen-interactive spans and the unlock epoch come from a dynamic receiver
(`ACTION_SCREEN_ON/OFF`, `ACTION_USER_PRESENT`) registered by the monitoring
service; a heartbeat tick keeps hour/session-age features populated. Package
names are hashed (`UsageAccessStatus.appKey`) before leaving the source.

## Future extensions

The following features are intentionally excluded from the MVP but reserved for future versions:

- Zero-crossing rate per motion axis
- `mean_motion_during_swipe` — average accelerometer magnitude while a swipe is active
- Typing dynamics features (dwell time, flight time) when a custom IME is added
- Per-app foreground-time features for a fixed owner app vocabulary learned at enrollment

Adding any of these requires incrementing the schema version and retraining the Isolation Forest.
