# Project Setup

## Repository layout

The Android app is an implemented, separate Gradle project at `android/`. Model lifecycle and enrollment are implemented and covered by focused synthetic emulator tests; see [`testing.md`](testing.md). WorkManager, Reactor, touch adapters, boot-start, and DataStore references below are deferred design areas, not existing runtime features. `kotlinAlgorithm/` remains an independent pure-JVM project that the app consumes; it is not converted into an Android project.

```
patternGuard/
├── kotlinAlgorithm/        # pure Kotlin/JVM (Isolation Forest + feature extractor)
│   ├── lib/                # :lib — IsolationForest
│   ├── featureExtractor/   # :featureExtractor — WindowFeatureExtractor
│   └── benchmarks/
├── android/                # implemented Android application project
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
    implementation("com.patternguard:featureExtractor:0.1.0")   // substituted with :featureExtractor
    implementation("com.patternguard:lib:0.1.0")                // substituted with :lib
}
```

Both reusable modules already declare the group/version required by composite dependency substitution:

```kotlin
group = "com.patternguard"
version = "0.1.0"
```

**Fallback:** if composite builds cause friction with AGP, publish the jars locally (`./gradlew publishToMavenLocal` in `kotlinAlgorithm`, adding `maven-publish` and `mavenLocal()` to the app's repositories). This alternative is documented but not the default.

## Bytecode / toolchain constraint (implemented)

The reusable libraries and Android app already emit JVM 17 bytecode using a Java 21 toolchain. This is implemented in both library Gradle files, not an outstanding prerequisite:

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
| `targetSdk` | 36 | Re-verify FGS requirements before upgrading |
| `compileSdk` | 36 | Installed Android SDK required |
| Language | Kotlin (same version as `kotlinAlgorithm` where possible) | |
| UI | Jetpack Compose + Material 3 | |
| Async | Coroutines + Flow/StateFlow | |
| Local DB | Room (KSP) | |
| Background | Foreground capture service | WorkManager retraining is deferred |
| Settings | SharedPreferences `enrollment` | No DataStore settings UI |
| DI | Constructor injection via a small `AppContainer` (no framework) | Hilt only if wiring becomes painful |

## Package structure (inside `app`)

| Package | Responsibility |
|---|---|
| `com.patternguard.capture` | Motion sensor listeners, service, session identity; no touch adapter |
| `com.patternguard.extraction` | Coroutine extraction loop bridging Room ↔ `WindowFeatureExtractor` |
| `com.patternguard.model` | Scorer, model store, serialization, threshold calibration |
| `com.patternguard.reactor` (future) | Not implemented: hysteresis and anomaly notifications |
| `com.patternguard.data` | Room entities/DAOs/database, post-commit scoring boundary |
| `com.patternguard.enrollment` | Enrollment state machine and calibration logic |
| `com.patternguard.worker` (future) | Not implemented: automatic retraining |
| `com.patternguard.ui` | Compose screens and ViewModels |

## Build and test commands

From `android/`:

```powershell
.\gradlew.bat :app:assembleDebug
.\gradlew.bat :app:testDebugUnitTest
adb -s emulator-5554 emu avd name
$env:ANDROID_SERIAL = "emulator-5554"
.\gradlew.bat :app:connectedDebugAndroidTest "-Pandroid.testInstrumentationRunnerArguments.class=com.patternguard.ModelLifecycleTest,com.patternguard.EnrollmentLifecycleTest,com.patternguard.EnrollmentUiTest,com.patternguard.PipelineInstrumentedTest"   # requires emulator/device
.\gradlew.bat :app:archiveConnectedResults
```

Verify that the selected serial is the booted AVD named `PatternGuard`; the example serial must be changed if it belongs to another target. Connected tests may uninstall app data and must not target the phone collecting data. See [`testing.md`](testing.md) for current results and complete commands. The `kotlinAlgorithm` modules are built automatically by the composite build; their own test suites still run from `kotlinAlgorithm/` per its `AGENTS.md`.
