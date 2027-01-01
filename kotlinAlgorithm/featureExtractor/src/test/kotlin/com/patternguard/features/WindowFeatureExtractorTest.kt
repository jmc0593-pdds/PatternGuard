package com.patternguard.features

import kotlin.test.*

class WindowFeatureExtractorTest {
    private val session = SessionId("window")
    private fun sensor(time: Long, value: Double = 1.0) = RawSensorEvent(session, time, SensorKind.ACCEL, value, 0.0, 0.0)
    @Test fun halfOpenWindowsAndCompletion() {
        val extractor = WindowFeatureExtractor(session, 0, WindowConfig(100))
        extractor.accept(sensor(0))
        extractor.accept(sensor(100, 2.0))
        val first = extractor.advanceTo(100).vectors.single()
        assertEquals(1.0, first.values[12])
        assertTrue(extractor.advanceTo(100).windows.isEmpty())
        assertEquals(2.0, extractor.advanceTo(200).vectors.single().values[12])
        assertFailsWith<IllegalArgumentException> { extractor.accept(sensor(199)) }
        assertFailsWith<IllegalArgumentException> { extractor.advanceTo(199) }
    }
    @Test fun skipStartupAndTrailingPartialWindows() {
        val extractor = WindowFeatureExtractor(session, 30, WindowConfig(100))
        extractor.accept(sensor(40))
        extractor.accept(sensor(110))
        extractor.accept(sensor(210))
        val result = extractor.finish(250)
        assertEquals(1, result.vectors.size)
        assertEquals(100, result.vectors.single().metadata.windowStartNanos)
    }
    @Test fun emptyAndMalformedWindowsRetainDiagnostics() {
        val extractor = WindowFeatureExtractor(session, 0, WindowConfig(100))
        extractor.accept(sensor(-1))
        extractor.accept(sensor(1, Double.NaN))
        val result = extractor.finish(200)
        assertTrue(result.vectors.isEmpty())
        assertEquals(2, result.windows.size)
        assertEquals(1, result.windows.first().metadata.rejectedCounts[RejectionReason.INVALID_SENSOR])
        assertEquals(1, result.rejectedOutsideWindows[RejectionReason.INVALID_TIMESTAMP])
    }
    @Test fun crossBoundaryGestureAndPendingState() {
        val extractor = WindowFeatureExtractor(session, 0)
        extractor.accept(RawTouchEvent(session, 14_000_000_000, TouchAction.DOWN, 0.0, 0.0))
        assertTrue(extractor.advanceTo(15_000_000_000).vectors.isEmpty())
        extractor.accept(RawTouchEvent(session, 16_000_000_000, TouchAction.UP, 100.0, 0.0))
        val vector = extractor.finish(30_000_000_000).vectors.single()
        assertEquals(15_000_000_000, vector.metadata.windowStartNanos)
        assertEquals(1.0, vector.values[2])
    }
    @Test fun exactGestureEndBoundaryAndMissingAttributes() {
        val extractor = WindowFeatureExtractor(session, 0)
        extractor.acceptGesture(GestureEvent(session, 14_000_000_000, 15_000_000_000, GestureType.SWIPE, 1000.0, 300.0, 0.3, null, -1.0))
        val result = extractor.finish(30_000_000_000)
        assertNull(result.windows.first().vector)
        val vector = result.vectors.single()
        assertEquals(0.0, vector.values[9]); assertEquals(0.0, vector.values[10])
        assertEquals(0, vector.metadata.pressureGestureCount)
        assertEquals(setOf("touch"), vector.metadata.availableSources)
    }
    @Test fun orderedBatchIsRepeatableAndSessionsAreIsolated() {
        val events = listOf(sensor(100), sensor(0))
        val a = WindowFeatureExtractor.extractBatch(session, 0, 200, events, WindowConfig(100))
        val b = WindowFeatureExtractor.extractBatch(session, 0, 200, events, WindowConfig(100))
        assertTrue(a.vectors.zip(b.vectors).all { (x,y) -> x.values.contentEquals(y.values) })
        val extractor = WindowFeatureExtractor(session, 0)
        assertFailsWith<IllegalArgumentException> { extractor.accept(sensor(0).copy(sessionId = SessionId("other"))) }
        extractor.accept(sensor(100))
        assertFailsWith<IllegalArgumentException> { extractor.accept(sensor(99)) }
    }
    @Test fun partialWindowRejectionsAreNotLostOnFinish() {
        val extractor = WindowFeatureExtractor(session, 0, WindowConfig(100))
        extractor.accept(sensor(210, Double.NaN))
        val result = extractor.finish(250)
        assertEquals(1, result.rejectedOutsideWindows[RejectionReason.INVALID_SENSOR])
        assertTrue(result.vectors.isEmpty())
    }
    @Test fun scrollWithUnknownVelocityCountsWithoutBiasingMean() {
        val extractor = WindowFeatureExtractor(session, 0, WindowConfig(100))
        extractor.acceptGesture(GestureEvent(session, 0, 50, GestureType.SCROLL, 50.0, -1.0, -1.0, null, null))
        extractor.acceptGesture(GestureEvent(session, 50, 80, GestureType.SCROLL, 30.0, 60.0, 2.0, null, null))
        val result = extractor.finish(200)
        val vector = result.vectors.single()
        assertEquals(2.0, vector.values[2])
        assertEquals(2.0, vector.values[11])
        assertNull(vector.metadata.rejectedCounts[RejectionReason.INVALID_GEOMETRY])
    }
    @Test fun invalidDerivedGestureDoesNotEmitVector() {
        val extractor = WindowFeatureExtractor(session, 0)
        extractor.acceptGesture(GestureEvent(session, 0, 100_000_000, GestureType.SWIPE, 100.0, Double.NaN, 1.0, null, null))
        val result = extractor.finish(15_000_000_000)
        assertTrue(result.vectors.isEmpty())
        assertEquals(1, result.windows.single().metadata.rejectedCounts[RejectionReason.INVALID_GEOMETRY])
    }
    @Test fun appSpansAggregateEntropySwitchesAndTopFraction() {
        val extractor = WindowFeatureExtractor(session, 0, WindowConfig(100))
        val wall = 1_700_000_000_000L
        // app A for 60ns, app B for 40ns, back to A for 20ns crossing into the next window.
        extractor.acceptContext(AppSpanEvent(session, 0, 60, "aa", wall))
        extractor.acceptContext(AppSpanEvent(session, 60, 100, "bb", wall))
        extractor.acceptContext(AppSpanEvent(session, 100, 120, "aa", wall))
        val result = extractor.finish(200)
        assertEquals(2, result.vectors.size)
        val first = result.vectors[0]
        assertEquals(2.0, first.values[29])
        assertEquals(2.0, first.values[30])
        val expectedEntropy = -(0.6 * (kotlin.math.ln(0.6) / kotlin.math.ln(2.0)) + 0.4 * (kotlin.math.ln(0.4) / kotlin.math.ln(2.0)))
        assertEquals(expectedEntropy, first.values[31], 1e-9)
        assertEquals(0.6, first.values[32], 1e-9)
        assertEquals(setOf("usage"), first.metadata.availableSources)
        val second = result.vectors[1]
        assertEquals(1.0, second.values[29])
        assertEquals(1.0, second.values[30])
        assertEquals(1.0, second.values[32])
    }
    @Test fun screenSpansClipToWindowsAndSessionAgePopulates() {
        val extractor = WindowFeatureExtractor(session, 0, WindowConfig(100))
        val wall = 1_700_000_000_000L
        extractor.acceptContext(ScreenSpanEvent(session, 0, 150, true, wall, wall - 120_000L))
        extractor.acceptContext(ScreenSpanEvent(session, 150, 200, false, wall, wall - 120_000L))
        val result = extractor.finish(300)
        assertEquals(0.5, result.vectors[1].values[33], 1e-9)
        assertEquals(2.0, result.vectors[1].values[34], 1e-9)
        assertNotEquals(0.0, result.vectors[1].values[35] + result.vectors[1].values[36])
    }
    @Test fun tickPopulatesTimeFeaturesWithoutOtherContext() {
        val extractor = WindowFeatureExtractor(session, 0, WindowConfig(100))
        val wall = java.time.LocalDateTime.of(2026, 6, 15, 6, 0).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
        extractor.acceptContext(ContextTickEvent(session, 50, wall, wall - 60_000L))
        val vector = extractor.finish(200).vectors.single()
        assertEquals(0.0, vector.values[29])
        assertEquals(1.0, vector.values[34], 1e-9)
        assertEquals(1.0, vector.values[35], 1e-6)
        assertEquals(0.0, vector.values[36], 1e-6)
    }
    @Test fun timeOfDayUsesInjectedZone() {
        val tokyo = java.time.ZoneId.of("Asia/Tokyo")
        val wall = java.time.LocalDateTime.of(2026, 6, 15, 6, 0).atZone(tokyo).toInstant().toEpochMilli()
        val extractor = WindowFeatureExtractor(session, 0, WindowConfig(100), zoneId = tokyo)
        extractor.acceptContext(ContextTickEvent(session, 50, wall, 0L))
        val vector = extractor.finish(200).vectors.single()
        assertEquals(1.0, vector.values[35], 1e-6)
        assertEquals(0.0, vector.values[36], 1e-6)
    }
    @Test fun spanStraddlingFirstWindowIsClippedToLiveWindows() {
        val extractor = WindowFeatureExtractor(session, 50, WindowConfig(100))
        extractor.acceptContext(AppSpanEvent(session, 60, 250, "aa", 1_700_000_000_000L))
        val result = extractor.finish(300)
        assertEquals(2, result.vectors.size)
        assertEquals(1.0, result.vectors[0].values[32], 1e-9)
    }
    @Test fun malformedContextIsRejectedNotFatal() {
        val extractor = WindowFeatureExtractor(session, 0, WindowConfig(100))
        extractor.acceptContext(AppSpanEvent(session, 50, 50, "aa", 0L))
        extractor.acceptContext(AppSpanEvent(session, 60, 70, "bb", 0L))
        val result = extractor.finish(200)
        assertEquals(1, result.windows[0].metadata.rejectedCounts[RejectionReason.INVALID_CONTEXT])
        assertEquals(1.0, result.vectors.single().values[29])
    }
    @Test fun incompleteGesturesAndConfiguration() {
        assertFailsWith<IllegalArgumentException> { WindowConfig(0) }
        assertFailsWith<IllegalArgumentException> { GestureThresholds(tapMaxDurationMs = Double.NaN) }
        val extractor = WindowFeatureExtractor(session, 0)
        extractor.accept(RawTouchEvent(session, 0, TouchAction.DOWN, 0.0, 0.0))
        assertEquals(1, extractor.finish(15_000_000_000).rejectedOutsideWindows[RejectionReason.INCOMPLETE])
        assertFailsWith<IllegalStateException> { extractor.accept(sensor(20_000_000_000)) }
    }
}
