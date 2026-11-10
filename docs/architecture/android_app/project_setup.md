# Project Setup

## Repository layout

The Android app is a **new, separate Gradle project** at the repository root. `kotlinAlgorithm/` remains an independent pure-JVM project that the app consumes; it is not converted into an Android project.

```
patternGuard/
├── kotlinAlgorithm/        # pure Kotlin/JVM (Isolation Forest + feature extractor)
│   ├── lib/                # :lib — IsolationForest
│   ├── featureExtractor/   # :featureExtractor — WindowFeatureExtractor
│   └── benchmarks/
├── android/                # NEW — Android application project
│   ├── settings.gradle.kts
│   ├── build.gradle.kts
│   ├── gradle.properties
│   └── app/
│       ├── build.gradle.kts
│       └── src/main/…
├── prototype/              # Python validation (research only)
└── docs/
```

Single-module `app` is sufficient for the MVP; splitting app modules is deferred until the codebase justifies it.

## Consuming `kotlinAlgorithm` — composite build (primary)

`android/settings.gradle.kts` uses a Gradle composite build so the libraries are built from source on every app build. This keeps the iteration loop fast while the algorithm code is still evolving, and requires no publishing step.

```kotlin
// android/settings.gradle.kts
pluginManagement { repositories { google(); mavenCentral(); gradlePluginPortal() } }
dependencyResolutionManagement { repositories { google(); mavenCentral() } }
rootProject.name = "patternguard-android"
include(":app")
includeBuild("../kotlinAlgorithm")   // composite build
```

```kotlin
// android/app/build.gradle.kts
dependencies {
    implementation("com.patternguard:featureExtractor")   // substituted with :featureExtractor
    implementation("com.patternguard:lib")                // substituted with :lib
}
```

For dependency substitution to work, both modules must declare a `group` and `version` in `kotlinAlgorithm` (currently unset). Required addition to each module's `build.gradle.kts`:

```kotlin
group = "com.patternguard"
version = "0.1.0"
```

**Fallback:** if composite builds cause friction with AGP, publish the jars locally (`./gradlew publishToMavenLocal` in `kotlinAlgorithm`, adding `maven-publish` and `mavenLocal()` to the app's repositories). This alternative is documented but not the default.

## Bytecode / toolchain constraint (required change)

`kotlinAlgorithm` currently compiles with a **Java 21 toolchain**. D8/AGP desugaring supports Java 17 bytecode reliably; Java 21 class files are not safe to feed into an Android build. Before the app consumes the modules, each `kotlinAlgorithm` module must target JVM 17 for its **published** artifact:

```kotlin
kotlin.compilerOptions { jvmTarget = org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17 }
java.toolchain.languageVersion = JavaLanguageVersion.of(21) // toolchain may stay 21
```

Desktop tests/benchmarks keep running on the 21 toolchain; only the emitted bytecode level changes. This constraint is recorded here so the change in `kotlinAlgorithm` is explicit and reviewable.

## Android project configuration

| Setting | Value | Notes |
|---|---|---|
| `applicationId` | `com.patternguard` | |
| `minSdk` | 26 | Foreground-service types and reliable sensor batching |
| `targetSdk` | latest stable at implementation time | Re-verify FGS-type requirements for that API level |
| `compileSdk` | matching targetSdk | |
| Language | Kotlin (same version as `kotlinAlgorithm` where possible) | |
| UI | Jetpack Compose + Material 3 | |
| Async | Coroutines + Flow/StateFlow | |
| Local DB | Room (KSP) | |
| Background | WorkManager | |
| Settings | DataStore (preferences) | |
| DI | Constructor injection via a small `AppContainer` (no framework) | Hilt only if wiring becomes painful |

## Package structure (inside `app`)

| Package | Responsibility |
|---|---|
| `com.patternguard.capture` | Sensor listeners, touch dispatch adapter, session identity |
| `com.patternguard.extraction` | Coroutine extraction loop bridging Room ↔ `WindowFeatureExtractor` |
| `com.patternguard.model` | Scorer, model store, serialization, threshold calibration |
| `com.patternguard.reactor` | Score→decision policy, hysteresis, alert emission |
| `com.patternguard.data` | Room entities/DAOs/database, DataStore settings |
| `com.patternguard.enrollment` | Enrollment state machine and calibration logic |
| `com.patternguard.worker` | `RetrainWorker` and related WorkManager plumbing |
| `com.patternguard.ui` | Compose screens and ViewModels |

## Build and test commands

From `android/`:

```powershell
.\gradlew.bat :app:assembleDebug
.\gradlew.bat :app:testDebugUnitTest
.\gradlew.bat :app:connectedDebugAndroidTest   # requires emulator/device
```

The `kotlinAlgorithm` modules are built automatically by the composite build; their own test suites still run from `kotlinAlgorithm/` per its `AGENTS.md`.
