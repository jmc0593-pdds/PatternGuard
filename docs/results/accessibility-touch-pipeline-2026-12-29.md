# Accessibility touch capture — implementation and on-device verification (2026-12-29)

## What was built

End-to-end touch capture through `AccessibilityService`, per the plan approved
2026-12-29:

- `TouchCaptureAccessibilityService` converts `TYPE_VIEW_CLICKED` → TAP and
  `TYPE_VIEW_SCROLLED` → SCROLL `GestureEvent`s. `eventTime` (uptime ms) is
  converted to `elapsedRealtimeNanos`. Events are only forwarded while a
  capture session is active (`PatternGuardApplication.currentSessionId`).
- `raw_gesture_event` Room table (migration 3→4) persists gestures like raw
  sensor samples; same 10-minute ring-buffer retention. `capture_session`
  gained `touchAvailable`; `feature_vector` gained `gestureCount`.
- `CaptureEngine.acceptGestures` validates gestures like samples (session,
  chronology, geometry); `finalizeThrough` merges sensor rows and gesture rows
  by timestamp and feeds `WindowFeatureExtractor.accept` / `acceptGesture`.
- `FeatureSet.MOTION_PLUS_TOUCH` (20 dims: `tap_count`, `scroll_count`,
  `scroll_mean_velocity`, `gesture_density` + 16 motion). Configured via
  `BuildConfig.FEATURE_SET = "motion_plus_touch"` → `ModelConfig`.
- `ModelArtifact` records and validates `feature_set`; a stored `motion_only`
  baseline fails validation → `RECOVERY_REQUIRED` → re-enrollment. `Scorer`
  projects with the artifact's feature set.
- `SettingsScreen` "Touch signals" card: service status + deep-link to
  accessibility settings.

## Semantics (from the 2026-12-29 spike)

- `VIEW_CLICKED` is sparse (views opt in) — `tap_count` is approximate.
- `VIEW_SCROLLED` with `scrollDeltaX/Y = -1` (view publishes no deltas) still
  counts a scroll with distance/velocity 0 — verified necessary on-device.
- Scroll velocity = `|Δ| / dt`, `dt` = time since previous scroll event for
  the same source package, clamped to 1–500 ms.
- No coordinates, pressure, size, or tap durations — those features stay 0
  ("not observed").

## On-device verification (Pixel 8)

Capture session with the service enabled produced:

- `raw_gesture_event`: 254 SCROLL + 1 TAP rows; deltas 556/382/141 px seen on
  views that publish them.
- `feature_vector`: `gestureCount` 5–60 per 30 s window, `sourceLabels =
  accel,gyro,touch`, nonzero `scroll_count` and `gesture_density`.
- `touchAvailable = 1` recorded on the session.

## Verified builds

`:app:assembleDebug`, `:app:assembleDebugAndroidTest`,
`:app:testDebugUnitTest`, `:app:lintDebug`, `:featureExtractor:test` — all
green, including a new `accessibilityGesturesReachTheWindowVector` unit test.

## Follow-ups

- Re-enrollment required to train the 20-dim baseline.
- `VIEW_CLICKED`/`scrollDelta` coverage depends on app views; scroll_count is
  the most reliable touch signal.
