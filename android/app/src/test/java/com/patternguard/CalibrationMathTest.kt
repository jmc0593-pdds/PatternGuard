package com.patternguard

import com.patternguard.enrollment.CalibrationMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class CalibrationMathTest {

    @Test
    fun trainSplitKeepsCalibrationNonempty() {
        assertEquals(1, CalibrationMath.trainSplitIndex(1))
        assertEquals(1, CalibrationMath.trainSplitIndex(2))
        assertEquals(8, CalibrationMath.trainSplitIndex(10))
        assertEquals(80, CalibrationMath.trainSplitIndex(100))
        assertEquals(240, CalibrationMath.trainSplitIndex(300))
    }

    @Test
    fun thresholdPicksNearestRankQuantile() {
        val scores = (1..100).map { it / 100.0 }
        assertEquals(0.95, CalibrationMath.threshold(scores, 0.95), 1e-12)
        val five = listOf(0.1, 0.2, 0.3, 0.4, 0.5)
        assertEquals(0.5, CalibrationMath.threshold(five, 0.95), 1e-12)
    }

    @Test
    fun degenerateScoresReturnThatScore() {
        assertEquals(0.5, CalibrationMath.threshold(listOf(0.5, 0.5, 0.5), 0.95), 1e-12)
    }

    @Test
    fun thresholdRejectsEmptyAndNonFinite() {
        assertThrows(IllegalArgumentException::class.java) {
            CalibrationMath.threshold(emptyList(), 0.95)
        }
        assertThrows(IllegalArgumentException::class.java) {
            CalibrationMath.threshold(listOf(Double.NaN), 0.95)
        }
    }
}
