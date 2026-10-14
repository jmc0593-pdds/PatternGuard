# Feature Schema

This document defines the exact feature vector produced by the feature extractor. The vector has a **fixed length of 27 dimensions** and a **fixed order**. Any change to the schema must update this document, `feature_vector_spec.json`, and the Isolation Forest consumer.

## Design principles

1. **Fixed length per window**: the Isolation Forest requires all training and inference samples to have the same dimensionality.
2. **Statistical, not raw**: dimensions are counts, means, standard deviations, and maxima rather than individual sensor samples.
3. **Normalized by window duration**: counts and densities are divided by the actual window duration so that windows of different lengths remain comparable.
4. **Small dimensionality**: the MVP targets < 30 dimensions to keep on-device training fast and battery-friendly.

## Feature table

### Touch / gesture-derived features (12 dimensions)

| # | Name | Type | Unit | Source | Description |
|---|---|---|---|---|---|
| 0 | `tap_count` | int | count | `RawTouchEvent` | Number of tap gestures in the window |
| 1 | `swipe_count` | int | count | `RawTouchEvent` | Number of swipe gestures in the window |
| 2 | `scroll_count` | int | count | `RawTouchEvent` | Number of scroll gestures in the window |
| 3 | `tap_mean_duration` | float | ms | `GestureEvent` | Mean duration of tap gestures |
| 4 | `tap_std_duration` | float | ms | `GestureEvent` | Std. dev. of tap gesture durations |
| 5 | `swipe_mean_velocity` | float | px/ms | `GestureEvent` | Mean velocity of swipe gestures |
| 6 | `swipe_std_velocity` | float | px/ms | `GestureEvent` | Std. dev. of swipe velocities |
| 7 | `swipe_max_velocity` | float | px/ms | `GestureEvent` | Maximum swipe velocity |
| 8 | `swipe_mean_distance` | float | px | `GestureEvent` | Mean swipe distance |
| 9 | `swipe_mean_pressure` | float | normalized | `GestureEvent` | Mean touch pressure during swipes |
| 10 | `swipe_mean_size` | float | normalized | `GestureEvent` | Mean touch size during swipes |
| 11 | `scroll_mean_velocity` | float | px/ms | `GestureEvent` | Mean scroll velocity |

### Motion sensor features (14 dimensions)

All values are computed over the accelerometer or gyroscope samples that fall inside the window.

| # | Name | Type | Unit | Source | Description |
|---|---|---|---|---|---|
| 12 | `acc_mean_x` | float | m/s² | `RawSensorEvent` type=ACCEL | Mean X-axis acceleration |
| 13 | `acc_std_x` | float | m/s² | `RawSensorEvent` type=ACCEL | Std. dev. X-axis acceleration |
| 14 | `acc_mean_y` | float | m/s² | `RawSensorEvent` type=ACCEL | Mean Y-axis acceleration |
| 15 | `acc_std_y` | float | m/s² | `RawSensorEvent` type=ACCEL | Std. dev. Y-axis acceleration |
| 16 | `acc_mean_z` | float | m/s² | `RawSensorEvent` type=ACCEL | Mean Z-axis acceleration |
| 17 | `acc_std_z` | float | m/s² | `RawSensorEvent` type=ACCEL | Std. dev. Z-axis acceleration |
| 18 | `acc_max_magnitude` | float | m/s² | `RawSensorEvent` type=ACCEL | Max `sqrt(x²+y²+z²)` |
| 19 | `acc_std_magnitude` | float | m/s² | `RawSensorEvent` type=ACCEL | Std. dev. of magnitude |
| 20 | `gyro_mean_x` | float | rad/s | `RawSensorEvent` type=GYRO | Mean X-axis angular velocity |
| 21 | `gyro_std_x` | float | rad/s | `RawSensorEvent` type=GYRO | Std. dev. X-axis angular velocity |
| 22 | `gyro_mean_y` | float | rad/s | `RawSensorEvent` type=GYRO | Mean Y-axis angular velocity |
| 23 | `gyro_std_y` | float | rad/s | `RawSensorEvent` type=GYRO | Std. dev. Y-axis angular velocity |
| 24 | `gyro_mean_z` | float | rad/s | `RawSensorEvent` type=GYRO | Mean Z-axis angular velocity |
| 25 | `gyro_std_z` | float | rad/s | `RawSensorEvent` type=GYRO | Std. dev. Z-axis angular velocity |
| 26 | `gyro_max_magnitude` | float | rad/s | `RawSensorEvent` type=GYRO | Max `sqrt(x²+y²+z²)` |
| 27 | `gyro_std_magnitude` | float | rad/s | `RawSensorEvent` type=GYRO | Std. dev. of magnitude |

Wait — that is 16 motion dimensions. Corrected total below.

### Hybrid / global features (1 dimension)

| # | Name | Type | Unit | Source | Description |
|---|---|---|---|---|---|
| 28 | `gesture_density` | float | gestures/s | `GestureEvent` | Total gestures divided by window duration in seconds |

## Corrected total

- Touch/gesture: 12
- Motion: 16
- Hybrid/global: 1
- **Total vector length: 29**

The `feature_vector_spec.json` file reflects this 29-dimensional layout.

## Handling missing data

| Scenario | Rule |
|---|---|
| No gestures of a given type | `count = 0`; all related `mean`/`std`/`max` features are `0.0` |
| Only one sample for std. dev. | Std. dev. is `0.0` |
| No motion samples in the window | All motion features are `0.0` |
| Empty window (no events at all) | Skip emitting a `FeatureVector` |

## Future extensions

The following features are intentionally excluded from the MVP but reserved for future versions:

- Zero-crossing rate per motion axis
- `mean_motion_during_swipe` — average accelerometer magnitude while a swipe is active
- Typing dynamics features (dwell time, flight time) when a custom IME is added
- App-usage/session features from `UsageStatsManager`

Adding any of these requires incrementing the schema version and retraining the Isolation Forest.
