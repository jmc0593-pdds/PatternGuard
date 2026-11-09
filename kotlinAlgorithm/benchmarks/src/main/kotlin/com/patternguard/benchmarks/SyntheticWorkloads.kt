package com.patternguard.benchmarks

import com.patternguard.features.*
import kotlin.random.Random

object SyntheticWorkloads {
    private val session = SessionId("synthetic-benchmark")
    const val SEED = 42L

    @JvmStatic fun training(size: Int, dimensions: Int): List<DoubleArray> {
        val random = Random(SEED)
        return List(size) { DoubleArray(dimensions) { random.nextDouble(-1.0, 1.0) } }
    }

    @JvmStatic fun events(windowSeconds: Int, sensorRateHz: Int, gesturesPerSecond: Int): List<CaptureEvent> {
        require(windowSeconds > 0 && sensorRateHz in 1..10000 && gesturesPerSecond in 1..10)
        val random = Random(SEED)
        val sensors = (0 until windowSeconds * sensorRateHz).flatMap { index ->
            val time = index * (1_000_000_000L / sensorRateHz)
            SensorKind.entries.map { kind -> RawSensorEvent(session, time, kind,
                random.nextDouble(-2.0, 2.0), random.nextDouble(-2.0, 2.0), random.nextDouble(-2.0, 2.0)) }
        }
        val touches = (0 until windowSeconds * gesturesPerSecond).flatMap { index ->
            val start = index * (1_000_000_000L / gesturesPerSecond)
            listOf(RawTouchEvent(session, start, TouchAction.DOWN, 0.0, 0.0, 0.2, 0.4),
                RawTouchEvent(session, start + 10_000_000, TouchAction.MOVE, 40.0, 0.0, 0.3, 0.5),
                RawTouchEvent(session, start + 50_000_000, TouchAction.UP, 200.0, 0.0, 0.4, 0.6))
        }
        return (sensors + touches).sortedBy { it.timestampNanos }
    }

    @JvmStatic fun extract(events: List<CaptureEvent>, windowSeconds: Int): FeatureVector {
        val duration = windowSeconds * 1_000_000_000L
        val extractor = WindowFeatureExtractor(session, 0, WindowConfig(duration))
        events.forEach(extractor::accept)
        return extractor.finish(duration).vectors.single()
    }

    @JvmStatic fun project(vector: FeatureVector, dimensions: Int): DoubleArray =
        vector.project(if (dimensions == 17) FeatureSet.MOTION_ONLY else FeatureSet.FULL)

    @JvmStatic fun environment(): String = buildString {
        append("seed=$SEED; java=${System.getProperty("java.version")}; vm=${System.getProperty("java.vm.name")}; ")
        append("os=${System.getProperty("os.name")}/${System.getProperty("os.arch")}; ")
        append("cpu=${System.getenv("PROCESSOR_IDENTIFIER")}; processors=${Runtime.getRuntime().availableProcessors()}; ")
        append("jvmArgs=${java.lang.management.ManagementFactory.getRuntimeMXBean().inputArguments}")
    }
}
