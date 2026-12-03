# kotlinAlgorithm

Reusable pure-Kotlin/JVM libraries used by PatternGuard. They have no Android dependencies, so they can be tested and benchmarked on the desktop JVM and are consumed by the app through a Gradle composite build (`includeBuild("../kotlinAlgorithm")` in `android/settings.gradle.kts`).

Contracts and rules: [`AGENTS.md`](AGENTS.md). Numerical specs: [`../docs/architecture/feature_extractor`](../docs/architecture/feature_extractor/README.md) and [`../docs/architecture/window_statistics`](../docs/architecture/window_statistics/README.md).

## Modules

| Module | Package | Purpose |
| --- | --- | --- |
| `lib` | `com.patternguard.isolationforest` | From-scratch Isolation Forest: `IsolationForest`, `IsolationTree`, `IsolationForestConfig`, path-length normalization, sample validation, and `ForestArtifact` serialization. Deterministic for a given seed. |
| `featureExtractor` | `com.patternguard.features` | Window-based extraction of the canonical 29-value feature vector from sensor and gesture events (`WindowFeatureExtractor`, `GestureDetector`, `RunningStatistics`, `FeatureSchema`). |
| `benchmarks` | `com.patternguard.benchmarks` | JMH benchmarks (extraction, forest, pipeline) over fixed synthetic workloads. |

### Isolation Forest defaults

`IsolationForestConfig`: 100 trees, subsample size 256, `maxDepth = ceil(log2(subsampleSize))`, seed 42. `SklearnParityTest` compares scores against a scikit-learn fixture (`lib/src/test/resources/iforest_sklearn_fixture.json`).

### Feature extraction rules

- Timestamps are session-scoped `Long` nanoseconds. Deliver events chronologically; completion watermarks advance only after all earlier source events have arrived, and late arrivals are rejected.
- A session must use either raw touch detection or preclassified gestures for a given gesture, not both.
- The 30-second window and the 17-input model projection are experimental candidates, not production approval. Missing-source quality policy and Android adapters live outside this module.

## Requirements

Java 21 toolchain and the checked-in Gradle Wrapper. Run commands from this directory.

## Build and test

```powershell
.\gradlew.bat :lib:test :featureExtractor:test      # unit and integration tests
.\gradlew.bat build                                 # all modules
.\gradlew.bat :benchmarks:benchmarkSmoke            # benchmark discovery/execution check
.\gradlew.bat :benchmarks:benchmarkFull             # representative JMH matrix
```

`benchmarkFull` writes results and environment metadata under `benchmarks/build/results/`, which must remain ignored by git.

## Caveats

Benchmarks use fixed synthetic data, not HMOG or real biometric data. Desktop JVM latency and allocation numbers do not establish Android battery usage, retained model memory, or on-device performance.
