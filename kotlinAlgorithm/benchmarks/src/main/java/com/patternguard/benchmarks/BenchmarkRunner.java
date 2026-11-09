package com.patternguard.benchmarks;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Arrays;
import org.openjdk.jmh.runner.Runner;
import org.openjdk.jmh.runner.options.CommandLineOptions;

public class BenchmarkRunner {
    public static void main(String[] args) throws Exception {
        for (int i = 0; i + 1 < args.length; i++) {
            if (args[i].equals("-rff")) {
                Path results = Path.of(args[i + 1]);
                Files.createDirectories(results.getParent());
                Files.writeString(Path.of(args[i + 1] + ".environment.txt"),
                    "started=" + Instant.now() + "\n" + SyntheticWorkloads.environment() +
                    "\narguments=" + Arrays.toString(args) + "\n");
            }
        }
        var results = new Runner(new CommandLineOptions(args)).run();
        if (results.isEmpty() || results.stream().anyMatch(result -> !Double.isFinite(result.getPrimaryResult().getScore()))) {
            throw new IllegalStateException("Benchmarks must produce nonempty finite primary results");
        }
    }
}
