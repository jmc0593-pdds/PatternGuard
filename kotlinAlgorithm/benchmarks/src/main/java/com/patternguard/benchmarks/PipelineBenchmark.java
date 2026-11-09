package com.patternguard.benchmarks;

import com.patternguard.features.CaptureEvent;
import com.patternguard.isolationforest.IsolationForest;
import com.patternguard.isolationforest.IsolationForestConfig;
import java.util.List;
import org.openjdk.jmh.annotations.*;

@State(Scope.Thread)
public class PipelineBenchmark {
    @Param({"17", "29"}) public int dimensions;
    @Param({"10", "15", "30"}) public int windowSeconds;
    @Param({"50"}) public int sensorRateHz;
    @Param({"1"}) public int gesturesPerSecond;
    @Param({"100"}) public int trees;
    @Param({"1000"}) public int trainingSize;
    private List<CaptureEvent> events;
    private IsolationForest forest;

    @Setup(Level.Trial)
    public void setup() {
        System.out.println(SyntheticWorkloads.environment());
        events = SyntheticWorkloads.events(windowSeconds, sensorRateHz, gesturesPerSecond);
        forest = IsolationForest.Companion.fit(SyntheticWorkloads.training(trainingSize, dimensions),
            new IsolationForestConfig(trees, 256, 8, SyntheticWorkloads.SEED));
    }

    @Benchmark public double pipeline() {
        return forest.anomalyScore(SyntheticWorkloads.project(SyntheticWorkloads.extract(events, windowSeconds), dimensions));
    }
}
