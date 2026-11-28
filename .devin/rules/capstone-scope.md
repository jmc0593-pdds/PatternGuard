# Capstone scope decisions

Decisions recorded 2026-11-27. When the user asks for project status, report only remaining work — treat these decisions as settled unless the user reopens them.

## System-wide signal capture will NOT be implemented

`AccessibilityService` (touch/scroll outside the app) and `UsageStatsManager` (session durations, app usage) are descoped to documented future work. The shipped capture pipeline stays `MOTION_ONLY` (accelerometer/gyroscope + `gesture_density` marked as not observed).

Rationale (do not re-litigate without new evidence):

- HMOG validation selected `motion_only` (17 inputs) as the winning configuration; touch/typing signals were not needed for the chosen model.
- Google Play restricts `AccessibilityService` to apps whose primary purpose is accessibility; a security app reading other apps' UI fits the spyware/keylogger pattern the policy blocks (documented risk in `Project description.md`).
- The permission flow is manual and high-friction (Settings → Accessibility), hurting enrollment usability.
- An `AccessibilityService` observes UI text/hierarchy across all apps — a large privacy surface that conflicts with the project's minimal-collection stance.
- Battery cost of an always-on accessibility service plus the sensor foreground service is the worst-case scenario the risk register already flags.

## Remaining capstone work (current gap list)

- Multi-subject pilot on the physical phone: 2-3 consented intruder sessions, label windows as INTRUDER, measure TPR and time-to-detection (advisor feedback requires multiple impostors, not one).
- Battery/CPU/memory measurement of the monitoring service during sustained capture.
- Deterministic Python reference fixtures to numerically verify the Kotlin Isolation Forest port.
- Resolve HMOG-vs-Android gravity mismatch before claiming extractor equivalence (HMOG acceleration excludes gravity; Android includes it).
- Final governance dossier for the project (only template/example exist in `docs/artifacts/final/`).
- Final presentation/demo.
- Prototype Python debt: end-to-end CLI test, refresh `README.md`/`python_prototype.md` to the session-based protocol, commit pending work.
