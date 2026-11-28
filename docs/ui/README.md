# PatternGuard UI design

Visual mockups for the Android app. Language: English. Themes: light and dark. Tone: sober.

Open `mockups.html` in a browser to see all screens, with a Light/Dark toggle. PNG exports sit beside it (`NN-screen-light.png` and `NN-screen-dark.png`, plus `overview-*.png`). All numbers in the mockups are illustrative.

## Information architecture

Three tabs in a bottom navigation bar, plus a separate enrollment flow and a developer sub-screen.

| Area | Purpose | Replaces in `MainActivity.kt` |
|---|---|---|
| Status | Is the phone OK right now? Score, threshold, capture control | Header, capture buttons, last score, next window text |
| Review | Manual validation of anomalous windows ("It was me" / "Not me", plus "Mark all as me" with a confirmation dialog) | Pending list inside `RetrainSection` |
| Settings | Baseline, retraining, privacy, link to Diagnostics | `RetrainSection` controls, Recalibrate/Reset in `EnrollmentSection`, consent |
| Enrollment flow | First-time setup, progress, calibration, recovery | `EnrollmentSection` states IDLE, ENROLLING, CALIBRATING, RECOVERY_REQUIRED |
| Diagnostics (DEV) | Session metrics and the 28-feature vector | Sample counters, latest vector dump |

## Screens

1. Status, normal
2. Status, unusual motion (shows the pending-review banner)
3. Status, first launch (no baseline yet, opens enrollment)
4. Enrollment in progress
5. Review, pending
6. Review, empty
7. Settings
8. Diagnostics (dev and testing)

## Design decisions

- Honest language. The score is an anomaly score, not a probability of identity, and the app only observes (blocking is off). The UI says "Normal motion" and "Unusual motion", never "92% you" or a lock icon that implies protection.
- Review gets a tab badge because it is the only place that needs user action, and Strict retraining depends on it.
- Amber, not red, for unusual motion. Red is reserved for destructive actions (Reset baseline, "Not me").
- Enrollment is a flow, not a tab. It appears from the Status screen while there is no active baseline.
- Diagnostics is kept for development and testing, behind Settings, tagged DEV. It can be hidden in release builds with a build flag.
- Light and dark share one set of tokens (see `:root` in `mockups.html`), so they map directly to a Material 3 `ColorScheme`.

## Tokens (light / dark)

| Token | Light | Dark |
|---|---|---|
| background | #EEF1F4 | #0F1519 |
| surface | #FFFFFF | #172027 |
| text | #14202B | #E6ECF1 |
| accent | #1F5F7A | #6FB7D1 |
| ok | #2E7D5B | #5CC49B |
| warn | #B45309 | #E8A24A |
| bad | #B3261E | #F08A82 |

## Next step

Translate each screen into Jetpack Compose with a `NavigationBar` of three destinations. Keep `StatusViewModel` as the source of state and split it per screen if it grows.
