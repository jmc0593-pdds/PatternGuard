package com.patternguard.features

import kotlin.test.*

class GestureDetectorTest {
    private val session = SessionId("test")
    private fun event(ms: Long, action: TouchAction, x: Double = 0.0, pointer: Int = 0, pressure: Double? = null) =
        RawTouchEvent(session, ms * 1_000_000, action, x, 0.0, pressure, pointerId = pointer)
    private fun gesture(ms: Long, distance: Double): DetectionResult {
        val detector = GestureDetector(session)
        detector.accept(event(0, TouchAction.DOWN))
        return detector.accept(event(ms, TouchAction.UP, distance))
    }
    @Test fun exactClassificationBoundaries() {
        assertEquals(GestureType.TAP, gesture(199, 19.0).gesture?.type)
        assertEquals(1, gesture(200, 19.0).rejected[RejectionReason.UNCLASSIFIED])
        assertEquals(GestureType.SCROLL, gesture(100, 20.0).gesture?.type)
        assertEquals(GestureType.SCROLL, gesture(100, 200.0).gesture?.type)
        assertEquals(GestureType.SWIPE, gesture(100, 201.0).gesture?.type)
        assertEquals(1, gesture(0, 0.0).rejected[RejectionReason.NONPOSITIVE_DURATION])
    }
    @Test fun pointerIsolationAndAttributeAvailability() {
        val detector = GestureDetector(session)
        detector.accept(event(0, TouchAction.DOWN, pointer = 0, pressure = 2.0))
        detector.accept(event(0, TouchAction.DOWN, pointer = 1))
        val first = detector.accept(event(100, TouchAction.UP, pointer = 0, pressure = 4.0)).gesture!!
        assertEquals(3.0, first.meanPressure)
        assertNull(detector.accept(event(100, TouchAction.UP, pointer = 1)).gesture!!.meanPressure)
    }
    @Test fun cancellationIncompleteAndUnmatched() {
        val detector = GestureDetector(session)
        assertEquals(1, detector.accept(event(0, TouchAction.UP)).rejected[RejectionReason.UNMATCHED_TOUCH])
        detector.accept(event(1, TouchAction.DOWN))
        assertEquals(1, detector.accept(event(2, TouchAction.DOWN)).rejected[RejectionReason.CANCELED])
        assertEquals(1, detector.accept(event(3, TouchAction.CANCEL)).rejected[RejectionReason.CANCELED])
        detector.accept(event(4, TouchAction.DOWN))
        assertEquals(1, detector.finish()[RejectionReason.INCOMPLETE])
    }
    @Test fun geometryOrderingAndSessions() {
        val detector = GestureDetector(session)
        detector.accept(event(0, TouchAction.DOWN, Double.NaN))
        assertEquals(1, detector.accept(event(100, TouchAction.UP)).rejected[RejectionReason.INVALID_GEOMETRY])
        assertFailsWith<IllegalArgumentException> { detector.accept(event(99, TouchAction.MOVE)) }
        assertFailsWith<IllegalArgumentException> { detector.accept(event(101, TouchAction.DOWN).copy(sessionId = SessionId("other"))) }
    }
    @Test fun largeAbsoluteTimestampsKeepNanosecondPrecision() {
        val detector = GestureDetector(session)
        val start = 9_000_000_000_000_000_000L
        detector.accept(RawTouchEvent(session, start, TouchAction.DOWN, 0.0, 0.0))
        val gesture = detector.accept(RawTouchEvent(session, start + 123, TouchAction.UP, 0.0, 0.0)).gesture!!
        assertEquals(0.000123, gesture.durationMs)
    }
    @Test fun curvedPathIsScroll() {
        val detector = GestureDetector(session)
        detector.accept(event(0, TouchAction.DOWN))
        detector.accept(event(25, TouchAction.MOVE, 1000.0))
        assertEquals(GestureType.SCROLL, detector.accept(event(100, TouchAction.UP, 300.0)).gesture!!.type)
    }
}
