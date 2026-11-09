plugins {
    alias(libs.plugins.kotlin.jvm)
    java
}

repositories { mavenCentral() }
dependencies {
    implementation(project(":lib"))
    implementation(project(":featureExtractor"))
    implementation(libs.jmh.core)
    annotationProcessor(libs.jmh.generator)
}
java { toolchain { languageVersion = JavaLanguageVersion.of(21) } }

fun registerBenchmark(name: String, smoke: Boolean) = tasks.register<JavaExec>(name) {
    group = "benchmark"
    description = if (smoke) "Run a reduced benchmark discovery and execution check" else "Run the representative synthetic JVM benchmark matrix"
    dependsOn(tasks.classes)
    classpath = sourceSets.main.get().runtimeClasspath
    mainClass = "com.patternguard.benchmarks.BenchmarkRunner"
    javaLauncher = javaToolchains.launcherFor { languageVersion = JavaLanguageVersion.of(21) }
    val output = layout.buildDirectory.file("results/$name.json")
    outputs.file(output)
    outputs.upToDateWhen { false }
    args("com.patternguard.benchmarks.*Benchmark.*", "-foe", "true", "-t", "1",
        "-wi", if (smoke) "1" else "2", "-i", if (smoke) "1" else "3",
        "-w", if (smoke) "100ms" else "300ms", "-r", if (smoke) "100ms" else "300ms",
        "-f", if (smoke) "1" else "2", "-bm", if (smoke) "avgt" else "sample,thrpt",
        "-tu", "ms", "-prof", "gc", "-rf", "json", "-rff", output.get().asFile.absolutePath,
        "-jvmArgs", "-Xms256m -Xmx512m")
    if (smoke) args("-p", "dimensions=17", "-p", "trainingSize=256", "-p", "windowSeconds=10", "-p", "trees=10")
    doFirst { output.get().asFile.parentFile.mkdirs() }
}

registerBenchmark("benchmarkSmoke", true)
registerBenchmark("benchmarkFull", false)
