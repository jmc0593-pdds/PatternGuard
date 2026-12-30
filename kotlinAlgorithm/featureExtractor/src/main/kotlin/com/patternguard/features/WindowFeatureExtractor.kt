package com.patternguard.features

import kotlin.math.hypot

class WindowFeatureExtractor(
    private val sessionId: SessionId,
    private val sessionStartNanos: Long,
    private val config: WindowConfig = WindowConfig(),
    thresholds: GestureThresholds = GestureThresholds(),
) {
    private class Bucket {
        val sensors = Array(2) { Array(4) { RunningStatistics() } }
        val taps = RunningStatistics()
        val swipeVelocity = RunningStatistics()
        val swipeDistance = RunningStatistics()
        val pressure = RunningStatistics()
        val size = RunningStatistics()
        val scroll = RunningStatistics()
        var scrollCount = 0L
        val rejected = mutableMapOf<RejectionReason, Int>()
        fun result(session: SessionId, start: Long, end: Long): WindowResult {
            val sensorCounts = SensorKind.entries.associateWith { sensors[it.ordinal][0].count }
            val gestureCounts = mapOf(GestureType.TAP to taps.count, GestureType.SWIPE to swipeVelocity.count, GestureType.SCROLL to scrollCount)
            val metadata = WindowMetadata(session, start, end, sensorCounts, gestureCounts, pressure.count, size.count, rejected)
            if (sensorCounts.values.all { it == 0L } && gestureCounts.values.all { it == 0L }) return WindowResult(null, metadata)
            val values = mutableListOf(taps.count.toDouble(), swipeVelocity.count.toDouble(), scrollCount.toDouble(),
                taps.mean, taps.std, swipeVelocity.mean, swipeVelocity.std, swipeVelocity.max,
                swipeDistance.mean, pressure.mean, size.mean, scroll.mean)
            sensors.forEach { block ->
                for (axis in 0..2) { values.add(block[axis].mean); values.add(block[axis].std) }
                values.add(block[3].max)
                values.add(block[3].std)
            }
            values.add(gestureCounts.values.sum() / ((end - start) / 1_000_000_000.0))
            return WindowResult(FeatureVector(values.toDoubleArray(), metadata), metadata)
        }
    }

    private val detector = GestureDetector(sessionId, thresholds)
    private val buckets = sortedMapOf<Long, Bucket>()
    private val outside = mutableMapOf<RejectionReason, Int>()
    private var nextStart = config.firstCompleteStart(sessionStartNanos)
    private var watermark = sessionStartNanos
    private var lastTimestamp = sessionStartNanos
    private var closed = false

    fun accept(event: CaptureEvent) {
        check(!closed) { "Extractor is closed" }
        require(event.sessionId == sessionId) { "Capture sessions must not be mixed" }
        if (event.timestampNanos < 0) { increment(outside, RejectionReason.INVALID_TIMESTAMP); return }
        chronological(event.timestampNanos)
        when (event) {
            is RawTouchEvent -> {
                val result = detector.accept(event)
                result.rejected.forEach { (reason, count) -> reject(event.timestampNanos, reason, count) }
                result.gesture?.let(::aggregateGesture)
            }
            is RawSensorEvent -> {
                val magnitude = hypot(hypot(event.x, event.y), event.z)
                if (!event.x.isFinite() || !event.y.isFinite() || !event.z.isFinite() || !magnitude.isFinite()) {
                    reject(event.timestampNanos, RejectionReason.INVALID_SENSOR)
                } else bucket(event.timestampNanos)?.let { bucket ->
                    val stats = bucket.sensors[event.kind.ordinal]
                    doubleArrayOf(event.x, event.y, event.z, magnitude).forEachIndexed { index, value -> stats[index].add(value) }
                }
            }
        }
    }

    fun acceptGesture(gesture: GestureEvent) {
        check(!closed) { "Extractor is closed" }
        require(gesture.sessionId == sessionId) { "Capture sessions must not be mixed" }
        chronological(gesture.endTimestampNanos)
        aggregateGesture(gesture)
    }

    private fun aggregateGesture(gesture: GestureEvent) {
        if (gesture.startTimestampNanos < sessionStartNanos || gesture.endTimestampNanos <= gesture.startTimestampNanos ||
            !gesture.durationMs.isFinite() || gesture.durationMs <= 0 || !geometryValid(gesture)) {
            reject(gesture.endTimestampNanos, RejectionReason.INVALID_GEOMETRY)
            return
        }
        val b = bucket(gesture.endTimestampNanos) ?: return
        when (gesture.type) {
            GestureType.TAP -> b.taps.add(gesture.durationMs)
            GestureType.SWIPE -> {
                b.swipeVelocity.add(gesture.velocityPxMs)
                b.swipeDistance.add(gesture.distancePx)
                gesture.meanPressure?.takeIf { it.isFinite() && it >= 0 }?.let(b.pressure::add)
                gesture.meanSize?.takeIf { it.isFinite() && it >= 0 }?.let(b.size::add)
            }
            // SCROLL always counts; the velocity statistic only takes measured
            // deltas (-1 marks not-observed deltas or unreliable dt).
            GestureType.SCROLL -> {
                b.scrollCount++
                if (gesture.velocityPxMs >= 0 && gesture.velocityPxMs.isFinite()) b.scroll.add(gesture.velocityPxMs)
            }
        }
    }

    /** SCROLL may mark distance/velocity not observed (-1); other gestures need finite non-negative geometry. */
    private fun geometryValid(gesture: GestureEvent): Boolean {
        val distanceOk = gesture.distancePx.isFinite() && gesture.distancePx >= 0 ||
            gesture.type == GestureType.SCROLL && gesture.distancePx == -1.0
        val velocityOk = gesture.velocityPxMs.isFinite() && gesture.velocityPxMs >= 0 ||
            gesture.type == GestureType.SCROLL && gesture.velocityPxMs == -1.0
        return distanceOk && velocityOk
    }

    fun advanceTo(completedThroughNanos: Long): ExtractionResult {
        check(!closed) { "Extractor is closed" }
        require(completedThroughNanos >= watermark) { "Completion watermark must not decrease" }
        watermark = completedThroughNanos
        val results = mutableListOf<WindowResult>()
        while (nextStart <= completedThroughNanos && completedThroughNanos - nextStart >= config.durationNanos) {
            val end = Math.addExact(nextStart, config.durationNanos)
            results.add((buckets.remove(nextStart) ?: Bucket()).result(sessionId, nextStart, end))
            nextStart = end
        }
        val diagnostics = outside.toMap()
        outside.clear()
        return ExtractionResult(results, diagnostics)
    }

    fun finish(completedThroughNanos: Long): ExtractionResult {
        require(completedThroughNanos >= lastTimestamp) { "Session end precedes delivered events" }
        val result = advanceTo(completedThroughNanos)
        val unfinished = detector.finish()
        closed = true
        val diagnostics = result.rejectedOutsideWindows.toMutableMap()
        buckets.values.forEach { bucket -> bucket.rejected.forEach { (reason, count) -> increment(diagnostics, reason, count) } }
        buckets.clear()
        unfinished.forEach { (reason, count) -> increment(diagnostics, reason, count) }
        return result.copy(rejectedOutsideWindows = diagnostics)
    }

    private fun chronological(timestamp: Long) {
        require(timestamp >= sessionStartNanos && timestamp >= watermark) { "Event precedes session or completion watermark" }
        require(timestamp >= lastTimestamp) { "Events must be chronological" }
        lastTimestamp = timestamp
    }

    private fun bucket(timestamp: Long): Bucket? {
        if (timestamp < nextStart) return null
        val start = timestamp - timestamp % config.durationNanos
        return buckets.getOrPut(start) { Bucket() }
    }

    private fun reject(timestamp: Long, reason: RejectionReason, count: Int = 1) {
        increment(bucket(timestamp)?.rejected ?: outside, reason, count)
    }

    companion object {
        private fun increment(target: MutableMap<RejectionReason, Int>, reason: RejectionReason, count: Int = 1) {
            target[reason] = (target[reason] ?: 0) + count
        }

        fun extractBatch(sessionId: SessionId, sessionStartNanos: Long, completedThroughNanos: Long,
            events: List<CaptureEvent>, config: WindowConfig = WindowConfig(), thresholds: GestureThresholds = GestureThresholds()): ExtractionResult {
            val extractor = WindowFeatureExtractor(sessionId, sessionStartNanos, config, thresholds)
            events.sortedBy { it.timestampNanos }.forEach(extractor::accept)
            return extractor.finish(completedThroughNanos)
        }
    }
}
