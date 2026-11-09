package com.patternguard.features

import com.patternguard.isolationforest.IsolationForest
import com.patternguard.isolationforest.IsolationForestConfig
import kotlin.test.*

class PipelineIntegrationTest {
    @Test fun rawEventsToModelForBothProjections() {
        val session = SessionId("integration")
        val events = (0 until 40).flatMap { window ->
            val start = window * 1_000_000_000L
            listOf<CaptureEvent>(
                RawTouchEvent(session, start, TouchAction.DOWN, 0.0, 0.0),
                RawTouchEvent(session, start + 100_000_000, TouchAction.UP, 1.0, 1.0),
                RawSensorEvent(session, start + 200_000_000, SensorKind.ACCEL, window.toDouble(), 1.0, 2.0),
                RawSensorEvent(session, start + 300_000_000, SensorKind.GYRO, 0.0, 1.0, window / 10.0),
            )
        }
        val vectors = WindowFeatureExtractor.extractBatch(session, 0, 40_000_000_000, events, WindowConfig(1_000_000_000)).vectors
        assertEquals(40, vectors.size)
        for (set in listOf(FeatureSet.FULL, FeatureSet.MOTION_ONLY)) {
            val training = vectors.take(30).map { it.project(set) }
            val forest = IsolationForest.fit(training, IsolationForestConfig(numberOfTrees = 10, subsampleSize = 16))
            vectors.drop(30).forEach { assertTrue(forest.anomalyScore(it.project(set)).isFinite()) }
        }
    }
}
