package com.patternguard.features

enum class FeatureSet { FULL, TOUCH_ONLY, MOTION_ONLY, SENSOR_ONLY, MOTION_PLUS_TOUCH, MOTION_PLUS_TOUCH_PLUS_USAGE, USAGE_ONLY }

object FeatureSchema {
    const val VERSION = "1.3.0"
    const val VECTOR_LENGTH = 37
    const val LEGACY_VECTOR_LENGTH = 29
    val names: List<String> get() = listOf(
        "tap_count", "swipe_count", "scroll_count", "tap_mean_duration", "tap_std_duration",
        "swipe_mean_velocity", "swipe_std_velocity", "swipe_max_velocity", "swipe_mean_distance",
        "swipe_mean_pressure", "swipe_mean_size", "scroll_mean_velocity",
        "acc_mean_x", "acc_std_x", "acc_mean_y", "acc_std_y", "acc_mean_z", "acc_std_z",
        "acc_max_magnitude", "acc_std_magnitude", "gyro_mean_x", "gyro_std_x", "gyro_mean_y",
        "gyro_std_y", "gyro_mean_z", "gyro_std_z", "gyro_max_magnitude", "gyro_std_magnitude", "gesture_density",
        "distinct_app_count", "app_switch_count", "app_usage_entropy", "top_app_fraction",
        "screen_on_fraction", "session_age_minutes", "hour_sin", "hour_cos",
    )

    fun indices(set: FeatureSet): IntArray = when (set) {
        FeatureSet.FULL -> IntArray(VECTOR_LENGTH) { it }
        FeatureSet.TOUCH_ONLY -> (0..11).toList().plus(28).toIntArray()
        FeatureSet.MOTION_ONLY -> (12..28).toList().toIntArray()
        FeatureSet.SENSOR_ONLY -> (12..27).toList().toIntArray()
        FeatureSet.MOTION_PLUS_TOUCH -> listOf(0, 2, 11).plus(12..28).toIntArray()
        FeatureSet.MOTION_PLUS_TOUCH_PLUS_USAGE -> listOf(0, 2, 11).plus(12..36).toIntArray()
        FeatureSet.USAGE_ONLY -> (28..36).toList().toIntArray()
    }

    fun project(values: DoubleArray, set: FeatureSet): DoubleArray {
        val selected = indices(set)
        require(values.size in LEGACY_VECTOR_LENGTH..VECTOR_LENGTH && values.size > selected.max() && values.all { it.isFinite() }) {
            "Expected ${LEGACY_VECTOR_LENGTH}..${VECTOR_LENGTH} finite values covering index ${selected.max()}"
        }
        return selected.map { values[it] }.toDoubleArray()
    }
}
