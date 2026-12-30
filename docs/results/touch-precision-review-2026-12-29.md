# Touch pipeline precision review — pending improvements (2026-12-29)

Findings from a code review of the AccessibilityService touch capture
implemented 2026-12-29 (see `accessibility-touch-pipeline-2026-12-29.md` and
`accessibility-touch-spike-2026-12-29.md`). Suggested scope for a follow-up
plan: items 1–6 + 9.

## HIGH

### 1. Stale gestures in the process-global channel crash the next session
- `PatternGuardApplication.kt` companion: `touchGestures` channel is never
  drained/closed. Queued rows keep the OLD `sessionId`; after restart,
  `CaptureEngine.acceptGestures` hits `require(gesture.sessionId == session.id)`
  → `monitor()` catches → `captureError`, capture dies.
- Fix: drain `touchGestures` + reset `touchDropped` before `engine.start()`
  and on stop; downgrade the session-mismatch `require` to a counted rejection.

### 2. `-1` deltas recorded as velocity=0 bias `scroll_mean_velocity`
- `TouchCaptureAccessibilityService.kt`: distance=0/velocity=0 rows are added
  to the same `RunningStatistics` as real scrolls in
  `WindowFeatureExtractor.aggregateGesture`. `scroll_mean_velocity` is the only
  continuous touch feature — views that don't publish deltas drag it to ~0.
- Fix: mark not-observed: emit `velocityPxMs = NaN`, and in `aggregateGesture`
  count the SCROLL in `gestureCounts`/`scroll_count` but skip `b.scroll.add`
  when velocity is not finite. (Scroll events still need `distancePx>=0` —
  accept NaN velocity for SCROLL only, or a dedicated flag.)

## MEDIUM

### 3. `dt` floor of 1 ms vs 50 ms-quantized eventTime
- `MIN_SCROLL_DT_MS=1`; `eventTime` has 1 ms granularity and events arrive in
  ~50 ms batches → same-timestamp events produce dt=1 ms → velocity inflated
  ~50×. Clamping a multi-second gap to 500 ms also inflates ~4×.
- Fix: floor dt at ~16 ms (one frame); when `dt < notificationTimeout` merge
  consecutive deltas into one gesture; when `dt > MAX_SCROLL_DT_MS` mark
  velocity unknown (per fix 2) instead of clamping.

### 4. Scroll-dt keyed only by packageName
- Same package with multiple scrollable views interleaves events → wrong dt
  attribution (~2× velocity). Null packageName shares key `""`. `lastScrollAt`
  persists across sessions (only cleared on unbind).
- Fix: key on `packageName + className` (className is on the event; no
  content access needed). Clear `lastScrollAt` when `currentSessionId` changes.

### 5. Gestures crossing window start are rejected as INVALID_GEOMETRY
- `finalizeThrough` builds the extractor with `sessionStartNanos = window start`;
  `aggregateGesture` rejects `startTimestampNanos < sessionStartNanos`. Every
  TAP ending in the first 1 ms and every SCROLL ending in the first ~500 ms of
  each 30 s window is dropped (~1.5% systematic loss at boundaries).
- Fix: in `finalizeThrough`, clamp `startNanos` to `max(row.startNanos, start)`.

### 6. Mixed-sign deltas discard real distance
- `distance = if (dX>=0 && dY>=0) hypot else 0` — a view reporting valid dY
  with dX=-1 loses the real measurement.
- Fix: `hypot(max(dX,0.0), max(dY,0.0))`; only "unknown" when both are -1.

## LOW

### 7. Shared counters conflate sensor and gesture diagnostics
`acceptGestures` adds into `samples/lateSamples/invalidSamples/partialSamples`.
Fix: separate gesture counters in `capture_session` + split diagnostics string.

### 8. `updateAvailability` ignores touch
`check(accel || gyro)` forbids touch-only sessions; `touchAvailable` never
refreshed mid-session. Fix: include touch in the check; poll
`AccessibilityStatus.isEnabled` periodically.

### 9. Per-event clock offset can mark `invalid` by microseconds
`eventTimeNanos` recomputes `elapsedRealtimeNanos - uptimeMillis*1e6` per
event; jitter can push a timestamp a few µs into the future → counted invalid.
Fix: compute the offset once per service bind (or per batch) and/or allow a
small future-tolerance in `acceptGestures`.

### 10. Merge tie-break compares `id` across two tables
Harmless today (extractor allows `>=`) but fragile; prefer
`(timestamp, sourceKind)` with documented priority.

### 11. Coverage/config
Consider `flagIncludeNotImportantViews` in
`accessibility_service_config.xml` for more scroll/click coverage (no content
access). TAP `durationMs=1.0` is fine while indices 3–4 are excluded; document
that they are dead features under MOTION_PLUS_TOUCH.

## Verified non-issues (don't re-check)

- Merge ordering satisfies `chronological` (equal timestamps allowed; gestures
  bucket by endTimestamp).
- `touchDropped.getAndSet(0)` is race-safe.
- `commitWindow` replay idempotency, migration 3→4, DAO schema — consistent.
- Feature indices `[0,2,11]+[12..28]` and artifact-stored `feature_set` —
  no train/score skew (Scorer, EnrollmentManager, RetrainManager all use the
  same projection).

## Verification after fixes

- `:featureExtractor:test` for extractor changes (NaN-velocity SCROLL case
  needs a new unit test asserting `scroll_count` increments but
  `scroll_mean_velocity` ignores it).
- `:app:testDebugUnitTest` — extend `accessibilityGesturesReachTheWindowVector`
  for boundary-clamp and unknown-velocity cases.
- On-device rerun: scroll in apps with `-1` deltas → `scroll_mean_velocity`
  should reflect only measured deltas.

## Implementation status (2026-12-29, commit 3948f1f)

Items 1–6 and 9 implemented; items 7, 8, 10, 11 deferred.

- **Not-observed marker**: `-1.0` is used instead of `NaN` — NaN binds as NULL
  in SQLite and crashes `raw_gesture_event` inserts (`REAL NOT NULL`). The
  sentinel matches the platform `scrollDeltaX/Y = -1` convention.
- Item 2 adds a dedicated `scrollCount` in `Bucket` so unmeasured scrolls
  increment `scroll_count` without feeding `scroll_mean_velocity`.
- Item 1 downgrades the session-mismatch `require` in `acceptGestures` to a
  counted invalid, and `MonitoringForegroundService` drains `touchGestures` /
  resets `touchDropped` on start, stop, and exit.
- Items 3–4: `MIN_SCROLL_DT_MS` = 16 ms; gaps > 500 ms emit `velocityPxMs=-1`;
  `lastScrollAt` is keyed by `packageName/className` and cleared on session
  change.
- Item 5 clamps `startNanos` to the window start in `finalizeThrough`.
- Item 9 caches the uptime→elapsedRealtime offset per bind and allows a 1 ms
  future tolerance in `acceptGestures` (`GuardConfig.FUTURE_TOLERANCE_NANOS`).

### Verified

- `:featureExtractor:test`, `:app:testDebugUnitTest`, `:app:lintDebug`,
  `:app:assembleDebug` — all pass, including new tests
  `scrollWithUnknownVelocityCountsWithoutBiasingMean`,
  `staleUnknownAndFutureGesturesAreCountedNotFatal`, and
  `gesturesCrossingWindowStartAreCounted`.
- On-device (Pixel 8, API 36): scrolls with real deltas produce finite
  velocities (~1.3–3.5 px/ms); a >500 ms gap produced a row with
  `dt=500, distancePx=408, velocityPxMs=-1`; the finalized window counted
  `scroll_count=12` with `scroll_mean_velocity=1.23` computed only over the
  11 measured velocities. Restarts end cleanly (`STOPPED`/`INTERRUPTED`),
  `invalidSamples=0`.
