package com.patternguard.benchmarks;

import com.patternguard.features.CaptureEvent;
import com.patternguard.features.FeatureVector;
import java.util.List;
import org.openjdk.jmh.annotations.*;

@State(Scope.Thread)
public class ExtractionBenchmark {
    @Param({"10", "15", "30"}) public int windowSeconds;
    @Param({"50"}) public int sensorRateHz;
    @Param({"1"}) public int gesturesPerSecond;
    private List<CaptureEvent> events;

    @Setup(Level.Trial)
    public void setup() {
        System.out.println(SyntheticWorkloads.environment());
        events = SyntheticWorkloads.events(windowSeconds, sensorRateHz, gesturesPerSecond);
    }

    @Benchmark public FeatureVector extraction() { return SyntheticWorkloads.extract(events, windowSeconds); }
}
