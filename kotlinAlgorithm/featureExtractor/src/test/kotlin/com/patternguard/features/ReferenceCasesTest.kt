package com.patternguard.features

import kotlin.math.abs
import kotlin.test.*

class ReferenceCasesTest {
    private val session = SessionId("reference")
    private fun close(expected: Double, actual: Double) = assertTrue(abs(actual - expected) <= 1e-9 + 1e-7 * abs(expected), "$actual != $expected")
    @Test fun complete29ValueFixture() {
        val extractor = WindowFeatureExtractor(session, 0)
        extractor.acceptGesture(GestureEvent(session, 1_000_000_000, 1_100_000_000, GestureType.TAP, 100.0, 0.0, 0.0, null, null))
        extractor.acceptGesture(GestureEvent(session, 2_000_000_000, 2_100_000_000, GestureType.SWIPE, 100.0, 50.0, 0.5, 0.3, 0.5))
        extractor.accept(RawSensorEvent(session, 5_000_000_000, SensorKind.ACCEL, 3.0, 4.0, 0.0))
        extractor.accept(RawSensorEvent(session, 5_000_000_000, SensorKind.GYRO, 0.0, 0.0, 2.0))
        val vector = extractor.finish(15_000_000_000).vectors.single()
        val expected = doubleArrayOf(1.0,1.0,0.0,100.0,0.0,0.5,0.0,0.5,50.0,0.3,0.5,0.0,
            3.0,0.0,4.0,0.0,0.0,0.0,5.0,0.0,0.0,0.0,0.0,0.0,2.0,0.0,2.0,0.0,2.0/15)
        expected.forEachIndexed { index, value -> close(value, vector.values[index]) }
        assertEquals(setOf("touch", "accel", "gyro"), vector.metadata.availableSources)
        val copy = vector.values
        copy[0] = 1000.0
        assertEquals(1.0, vector.values[0])
    }
    @Test fun pressureIsAveragedPerGestureAndTapStdIsPopulation() {
        val extractor = WindowFeatureExtractor(session, 0)
        extractor.acceptGesture(GestureEvent(session, 0, 100_000_000, GestureType.TAP, 100.0, 0.0, 0.0, null, null))
        extractor.acceptGesture(GestureEvent(session, 200_000_000, 400_000_000, GestureType.TAP, 200.0, 0.0, 0.0, null, null))
        for ((index, pressure) in listOf(0.2, 0.8).withIndex()) {
            val start = (index + 1) * 1_000_000_000L
            extractor.accept(RawTouchEvent(session, start, TouchAction.DOWN, 0.0, 0.0, pressure))
            if (index == 0) {
                extractor.accept(RawTouchEvent(session, start + 10_000_000, TouchAction.MOVE, 20.0, 0.0, pressure))
                extractor.accept(RawTouchEvent(session, start + 20_000_000, TouchAction.MOVE, 50.0, 0.0, pressure))
            }
            extractor.accept(RawTouchEvent(session, start + 100_000_000, TouchAction.UP, 300.0, 0.0, if (index == 0) pressure else null))
        }
        val vector = extractor.finish(15_000_000_000).vectors.single()
        close(150.0, vector.values[3]); close(50.0, vector.values[4]); close(0.5, vector.values[9])
        assertEquals(2, vector.metadata.pressureGestureCount)
    }
    @Test fun perSampleMagnitude() {
        val extractor = WindowFeatureExtractor(session, 0)
        extractor.accept(RawSensorEvent(session, 0, SensorKind.ACCEL, 3.0, 4.0, 0.0))
        extractor.accept(RawSensorEvent(session, 1, SensorKind.ACCEL, 0.0, 0.0, 0.0))
        val values = extractor.finish(15_000_000_000).vectors.single().values
        close(5.0, values[18]); close(2.5, values[19])
    }
}
