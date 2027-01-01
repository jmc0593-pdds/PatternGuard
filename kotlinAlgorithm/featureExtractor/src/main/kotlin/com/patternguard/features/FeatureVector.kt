package com.patternguard.features

class WindowMetadata internal constructor(
    val sessionId: SessionId,
    val windowStartNanos: Long,
    val windowEndNanos: Long,
    sensorCounts: Map<SensorKind, Long>,
    gestureCounts: Map<GestureType, Long>,
    val pressureGestureCount: Long,
    val sizeGestureCount: Long,
    rejectedCounts: Map<RejectionReason, Int>,
    val contextObserved: Boolean = false,
) {
    private val sensors = sensorCounts.toMap()
    private val gestures = gestureCounts.toMap()
    private val rejections = rejectedCounts.toMap()
    val sensorCounts: Map<SensorKind, Long> get() = sensors.toMap()
    val gestureCounts: Map<GestureType, Long> get() = gestures.toMap()
    val rejectedCounts: Map<RejectionReason, Int> get() = rejections.toMap()
    val availableSources: Set<String> get() = buildSet {
        sensors.filterValues { it > 0 }.keys.forEach { add(it.name.lowercase()) }
        if (gestures.values.any { it > 0 }) add("touch")
        if (contextObserved) add("usage")
    }
    val schemaVersion: String get() = FeatureSchema.VERSION
}

class FeatureVector(values: DoubleArray, val metadata: WindowMetadata) {
    private val data = values.copyOf()
    init { require(data.size == FeatureSchema.VECTOR_LENGTH && data.all { it.isFinite() }) }
    val values: DoubleArray get() = data.copyOf()
    fun project(set: FeatureSet): DoubleArray = FeatureSchema.project(data, set)
}

data class WindowResult(val vector: FeatureVector?, val metadata: WindowMetadata)
data class ExtractionResult(val windows: List<WindowResult>, val rejectedOutsideWindows: Map<RejectionReason, Int> = emptyMap()) {
    val vectors: List<FeatureVector> get() = windows.mapNotNull { it.vector }
}
