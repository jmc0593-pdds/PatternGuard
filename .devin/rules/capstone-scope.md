# Capstone scope decisions

Decisions recorded 2026-11-27, revised 2026-12-29. When the user asks for project status, report only remaining work — treat these decisions as settled unless the user reopens them.

## Touch capture is back in scope

Decision revised 2026-12-29: the capstone includes system-wide touch signals, and the capture pipeline must extend beyond `MOTION_ONLY`. The project targets internal/sideloaded builds; Google Play distribution is not a goal.

- `AccessibilityService` is in scope for system-wide touch. Constraint: it only delivers `AccessibilityEvent`s (touch interaction start/end, clicks, scrolls). It does not expose pointer coordinates, pressure, or contact size, so `swipe_mean_pressure` and `swipe_mean_size` remain not observed outside the app's own UI. In-app raw touch may be captured via `dispatchTouchEvent` for full fidelity.
- `UsageStatsManager` (session durations, app usage) remains descoped to documented future work.
- The model `FeatureSet` must become configurable (`MOTION_ONLY` remains the default for existing baselines; see `FeatureSchema.kt` and `ModelArtifact.kt`).

Known risks accepted with this decision:

- Google Play restricts `AccessibilityService` to apps whose primary purpose is accessibility; a security app reading other apps' UI fits the spyware/keylogger pattern the policy blocks. Accepted because distribution is internal/sideloaded.
- The permission flow is manual and high-friction (Settings → Accessibility), hurting enrollment usability.
- An `AccessibilityService` observes UI events across all apps — a large privacy surface. Mitigate by collecting only gesture metadata, never UI text or node hierarchies.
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
