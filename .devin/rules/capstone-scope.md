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

Closed since 2026-11-29/30 (kept for traceability — do not reopen without new evidence):

- ~~Multi-subject pilot~~ — exploratory three-participant pilot documented in `docs/results/physical-device-pilot-2026-11-28.md`.
- ~~Battery/CPU/memory measurement~~ — `docs/results/resource-measurements-2026-11-29.md` + `battery-discharge-2026-11-30.md`; owner accepted the preliminary results as sufficient.
- ~~Kotlin Isolation Forest fixtures~~ — `docs/results/iforest-python-parity-2026-11-30.md`; scoring parity vs sklearn within ~3e-12.
- ~~Gravity mismatch~~ — resolved capture-side: ACCEL now maps to `TYPE_LINEAR_ACCELERATION` (schema 1.2.0); see `docs/results/signal-contract-gravity-2026-11-30.md`. Sensor availability verified on Pixel 8 and the PatternGuard AVD (2026-12-01). Still requires device re-enrollment (user-approved reset pending).

Still open:

- Final governance dossier for the project (only template/example exist in `docs/artifacts/final/`).
- Final presentation/demo.
- Prototype Python debt: end-to-end CLI test, refresh `README.md`/`python_prototype.md` to the session-based protocol, commit pending work. (In progress 2026-11-30.)
