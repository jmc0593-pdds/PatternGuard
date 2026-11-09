# Kotlin JVM development

- Run commands from `kotlinAlgorithm/` with the checked-in Gradle Wrapper and a Java 21 toolchain.
- Run unit and integration tests with `.\gradlew.bat :lib:test :featureExtractor:test` and verify all modules with `.\gradlew.bat build`.
- Run benchmark discovery/execution checks with `.\gradlew.bat :benchmarks:benchmarkSmoke`.
- Run the representative JMH matrix with `.\gradlew.bat :benchmarks:benchmarkFull`. Results and environment metadata are generated under `benchmarks/build/results/` and must remain ignored.
- Benchmarks use fixed synthetic data, not HMOG or real biometric data. Desktop JVM allocation and latency results do not establish Android battery usage, retained model memory, or device performance.
- Extraction uses session-scoped Long nanosecond timestamps. Deliver events chronologically and advance completion watermarks only after all earlier source events have arrived. Late arrivals are rejected. A session must use either raw touch detection or preclassified gestures for a given gesture, not both.
- The extraction schema and the 30-second/17-input experimental selection remain candidates, not production approval. Missing-source quality policy and Android adapters are separate from numerical extraction.
