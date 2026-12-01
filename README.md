# PatternGuard

Continuous, implicit authentication of the primary user on Android using
behavioral signals and on-device anomaly detection.

Capstone project — Jorge Mario Cardona Oliva (25009590).

## Problem

Modern smartphones protect the initial unlock with a PIN, fingerprint, or
face — but once the device is unlocked, anyone can use it freely until it
locks again. If the owner lends the phone to someone, or loses it while it
is still unlocked, there is no built-in mechanism that detects the current
user is not the owner.

PatternGuard adds a passive security layer: in the background it analyzes
how the user touches the screen, holds and moves the phone, and uses apps,
to estimate whether the current user is the owner — with no friction for
the legitimate user.

## Approach

All training and inference run **100% on-device**. No sensor or behavioral
data ever leaves the phone.

```
Sensors / touch / usage signals
        │
        ▼
Windowed feature extractor  (canonical 29-dim feature vectors)
        │
        ▼
Room DB buffer              (enrollment + sliding-window retraining)
        │
        ▼
Isolation Forest            (one-class anomaly detection, pure Kotlin)
        │
        ▼
Reactor                     (notification / lock / event log)
```

- **Enrollment** builds the owner's behavioral baseline during an initial
  calibration period.
- **Isolation Forest**, implemented from scratch in pure Kotlin, scores
  each feature vector for anomalousness.
- **WorkManager** re-trains the model periodically over a sliding window
  of recent data, simulating continuous learning.
- The Python prototype validated the feature schema and algorithm on the
  public HMOG dataset before the Kotlin port.

## Repository layout

| Directory | Contents |
| --- | --- |
| `android/` | Android app: ForegroundService sensor capture (SensorManager), touch/scroll capture via AccessibilityService, UsageStatsManager, Room DB, enrollment/calibration UI, periodic retraining, reactor. |
| `kotlinAlgorithm/` | Reusable pure-Kotlin JVM libraries: Isolation Forest (`lib`), feature extractor (`featureExtractor`), and JMH `benchmarks`. Consumed by the app as a Gradle composite build. |
| `prototype/` | Python validation prototype over the research-only HMOG dataset (loader, gesture detection, features, session-based evaluation). |
| `docs/` | Project description, architecture docs (`android_app`, `feature_extractor`, `window_statistics`), capstone artifacts and evidence, experiment results, presentations. |

## Build & test

**Android app** — open `android/` as the Android Studio project
(JDK 21, Android SDK 36):

```powershell
cd android
.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
```

See `android/AGENTS.md` for instrumented-test, emulator, and device rules.

**Kotlin JVM libraries** — run from `kotlinAlgorithm/` (Java 21 toolchain):

```powershell
cd kotlinAlgorithm
.\gradlew.bat :lib:test :featureExtractor:test build :benchmarks:benchmarkSmoke
```

See `kotlinAlgorithm/AGENTS.md` for extraction and benchmark contracts.

**Python prototype** — see `prototype/README.md` for setup, data
placement, and the evaluation CLI.

## Privacy & data handling

- The app has **no network permission**; the Room database is excluded
  from backup/transfer; biometric payloads are never logged.
- Raw samples are bounded by a 10-minute retention buffer; feature
  vectors are retained for 30 days.
- The HMOG dataset is research-only: git-ignored, never committed, and
  deleted after the validation phase.

## Status

Experimental capstone project. The extraction schema and model-selection
configuration remain candidates under evaluation — tests do not establish
identity or authentication claims.
