# AccessibilityService touch spike — 2026-12-29

## Purpose

Verify empirically which touch signals an `AccessibilityService` can actually
capture on the target device before designing the touch adapter. The 29-value
feature schema assumes pointer coordinates, pressure, and contact size; the
spike checks how much of that is recoverable from `AccessibilityEvent`s.

## Setup

- Device: Pixel 8 (`49191FDJH00221`, shiba), API 36 target.
- Probe: `TouchProbeAccessibilityService` (`capture/TouchProbeAccessibilityService.kt`),
  config `res/xml/accessibility_service_config.xml` (`typeAllMask`, 50 ms
  notification timeout, no content retrieval).
- Enabled via `settings put secure enabled_accessibility_services`; events logged
  to logcat under tag `TouchProbe` (metadata only, no UI text).
- Observation window: ~2 minutes of normal device use (launcher, Twitter);
  taps, swipes, and scrolls across several apps.

## Results

| Event type | Count | Fields observed |
|---|---|---|
| `TYPE_VIEW_SCROLLED` | 302 | `scrollDeltaX/Y` in real pixels (e.g. 470, 420, 183), `maxScrollX/Y`, `eventTime`, `fromIndex`/`toIndex`/`itemCount` for lists |
| `TYPE_VIEW_CLICKED` | 1 | occurrence + package/class only |
| `TYPE_TOUCH_INTERACTION_START/END` | 0 | not delivered |
| `TYPE_GESTURE_DETECTION_*`, `TYPE_TOUCH_EXPLORATION_*` | 0 | not delivered |

## Findings

1. **No coordinates, pressure, or contact size in any event.** The raw-touch
   contract (`RawTouchEvent` x/y/pressure/size) is unreachable through
   accessibility APIs.
2. **`TYPE_TOUCH_INTERACTION_*` is never delivered.** These events are only
   dispatched when a service requests `FLAG_REQUEST_TOUCH_EXPLORATION_MODE`,
   which switches the whole device into explore-by-touch behavior and breaks
   normal interaction — not viable. Consequence: no DOWN/UP boundaries, so tap
   duration and complete-gesture timing cannot be measured.
3. **`TYPE_VIEW_CLICKED` is sparse and unreliable.** Many view hierarchies
   (Compose, custom views) never emit click events — one click recorded despite
   multiple taps. Usable only as an approximate `tap_count`.
4. **`TYPE_VIEW_SCROLLED` is the strongest signal.** It arrives at roughly
   100 ms cadence during flings and carries true pixel deltas, so a real
   `scroll_mean_velocity` (px per event interval) is derivable. Fling trains
   also indirectly mark fast swipe motion.
5. **Cross-app coverage works.** Events arrived from the launcher and Twitter
   without requesting content retrieval — consistent with the privacy stance of
   collecting only gesture metadata.
6. **Clock mismatch.** `AccessibilityEvent.getEventTime()` uses `uptimeMillis`;
   sensor samples use `elapsedRealtimeNanos`. The adapter must convert
   (offset = `elapsedRealtime - uptime`, sampled at capture time) so events land
   in the correct 30 s window.

## Feature coverage vs. the 29-value schema

| Feature | Feasible via AccessibilityService |
|---|---|
| `tap_count` | approximate (depends on views emitting CLICKED) |
| `tap_mean/std_duration` | no (no DOWN/UP) |
| `swipe_count`, `swipe_*_velocity`, `swipe_mean_distance` | not directly; scroll fling trains only hint at it |
| `swipe_mean_pressure`, `swipe_mean_size` | no |
| `scroll_count`, `scroll_mean_velocity` | yes (px deltas, ~100 ms cadence) |
| `gesture_density` | partial (clicks + scroll events only) |

Implication: a `FULL`/`TOUCH_ONLY` model would train mostly on zeros for
touch. A dedicated feature set (e.g. motion + scroll/tap counts) or in-app
`dispatchTouchEvent` capture is needed for the remaining features.

## Decision inputs

- Touch exploration flag rejected: system-wide UX side effects.
- Play policy, privacy surface, and battery concerns noted in
  `capstone-scope.md` remain accepted risks for internal/sideloaded builds.
- Spike service left disabled after the run; re-enable with the same
  `settings put` command.
