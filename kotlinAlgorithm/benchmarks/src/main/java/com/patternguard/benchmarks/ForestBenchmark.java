package com.patternguard.benchmarks;

import com.patternguard.isolationforest.IsolationForest;
import com.patternguard.isolationforest.IsolationForestConfig;
import java.util.List;
import org.openjdk.jmh.annotations.*;

@State(Scope.Thread)
public class ForestBenchmark {
    @Param({"17", "29"}) public int dimensions;
    @Param({"256", "1000", "5000"}) public int trainingSize;
    @Param({"100"}) public int trees;
    private List<double[]> data;
    private IsolationForest forest;
    private IsolationForestConfig config;

    @Setup(Level.Trial)
    public void setup() {
        System.out.println(SyntheticWorkloads.environment());
        data = SyntheticWorkloads.training(trainingSize, dimensions);
        config = new IsolationForestConfig(trees, 256, 8, SyntheticWorkloads.SEED);
        forest = IsolationForest.Companion.fit(data, config);
    }

    @Benchmark public IsolationForest fit() { return IsolationForest.Companion.fit(data, config); }
    @Benchmark public double inference() { return forest.anomalyScore(data.get(0)); }
    @Benchmark public double[] batchScoring() { return forest.scoreAll(data); }
}
