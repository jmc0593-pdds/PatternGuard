package com.patternguard.features

import kotlin.test.*

class FeatureSchemaTest {
    @Test fun exactOrderAndProjections() {
        val expected = "tap_count swipe_count scroll_count tap_mean_duration tap_std_duration swipe_mean_velocity swipe_std_velocity swipe_max_velocity swipe_mean_distance swipe_mean_pressure swipe_mean_size scroll_mean_velocity acc_mean_x acc_std_x acc_mean_y acc_std_y acc_mean_z acc_std_z acc_max_magnitude acc_std_magnitude gyro_mean_x gyro_std_x gyro_mean_y gyro_std_y gyro_mean_z gyro_std_z gyro_max_magnitude gyro_std_magnitude gesture_density distinct_app_count app_switch_count app_usage_entropy top_app_fraction screen_on_fraction session_age_minutes hour_sin hour_cos".split(" ")
        assertEquals(expected, FeatureSchema.names)
        val values = DoubleArray(37) { it.toDouble() }
        assertContentEquals(values, FeatureSchema.project(values, FeatureSet.FULL))
        assertContentEquals(((0..11).toList() + 28).map { it.toDouble() }.toDoubleArray(), FeatureSchema.project(values, FeatureSet.TOUCH_ONLY))
        assertContentEquals((12..28).map { it.toDouble() }.toDoubleArray(), FeatureSchema.project(values, FeatureSet.MOTION_ONLY))
        assertContentEquals((12..27).map { it.toDouble() }.toDoubleArray(), FeatureSchema.project(values, FeatureSet.SENSOR_ONLY))
        assertContentEquals((listOf(0, 2, 11) + (12..28)).map { it.toDouble() }.toDoubleArray(), FeatureSchema.project(values, FeatureSet.MOTION_PLUS_TOUCH))
        assertContentEquals((listOf(0, 2, 11) + (12..36)).map { it.toDouble() }.toDoubleArray(), FeatureSchema.project(values, FeatureSet.MOTION_PLUS_TOUCH_PLUS_USAGE))
        assertContentEquals((28..36).map { it.toDouble() }.toDoubleArray(), FeatureSchema.project(values, FeatureSet.USAGE_ONLY))
        assertFailsWith<IllegalArgumentException> { FeatureSchema.project(DoubleArray(17), FeatureSet.FULL) }
    }
    @Test fun legacyVectorsProjectOnlyLowerIndexSets() {
        val legacy = DoubleArray(29) { it.toDouble() }
        assertContentEquals((12..28).map { it.toDouble() }.toDoubleArray(), FeatureSchema.project(legacy, FeatureSet.MOTION_ONLY))
        assertFailsWith<IllegalArgumentException> { FeatureSchema.project(legacy, FeatureSet.FULL) }
        assertFailsWith<IllegalArgumentException> { FeatureSchema.project(legacy, FeatureSet.MOTION_PLUS_TOUCH_PLUS_USAGE) }
        assertFailsWith<IllegalArgumentException> { FeatureSchema.project(legacy, FeatureSet.USAGE_ONLY) }
    }
}
