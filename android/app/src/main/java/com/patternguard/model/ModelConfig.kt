package com.patternguard.model

import com.patternguard.BuildConfig
import com.patternguard.features.FeatureSet

/**
 * The feature set the model trains and scores on, fixed per build via the
 * `FEATURE_SET` build config field (snake_case name of the FeatureSet enum).
 * Changing it invalidates stored baselines: artifacts record their feature
 * set and fail validation on load, forcing re-enrollment.
 */
object ModelConfig {
    val featureSet: FeatureSet = FeatureSet.valueOf(BuildConfig.FEATURE_SET.uppercase())
    val featureSetName: String = BuildConfig.FEATURE_SET
}
