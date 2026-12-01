# HMOG Dataset — Data Description

Reference for the PatternGuard prototype. Summarized from
`data/hmog/data_description.pdf` (bundled with the official download) and
verified against the actual CSV files.

- **Source**: https://hmog-dataset.github.io/hmog/ (Sitová et al., IEEE TIFS 2016, DAT-04).
- **Layout**: one zip per subject in `data/hmog/` (`<SubjectID>.zip`). Each zip
  contains `<SubjectID>/<SubjectID>_session_<1-24>/` — 24 sessions per subject.
- **Retention**: research-only, offline validation. Never committed
  (`.gitignore`), never bundled, deleted after the validation phase.

## Sessions and tasks

Each subject performs 24 sessions across 3 tasks × 2 conditions × 4 repetitions:

| TaskID | Task + Condition |
|---|---|
| 1, 7, 13, 19 | Reading + Sitting |
| 2, 8, 14, 20 | Reading + Walking |
| 3, 9, 15, 21 | Writing + Sitting |
| 4, 10, 16, 22 | Writing + Walking |
| 5, 11, 17, 23 | Map navigation + Sitting |
| 6, 12, 18, 24 | Map navigation + Walking |

`Gesture_scenario`: `1` = sit, `2` = walk. `ContentID`: 1–3, the sub-task
within a session.

## Timestamp semantics (important)

Two timestamp families appear in every file:

- `Systime` — absolute Unix epoch in **milliseconds** (e.g. `1396226205545`).
  Comparable across files and sessions.
- `EventTime` / `PressTime` / `BeginTime` / `CurrentTime` — **relative to
  system boot**. Nanoseconds for sensor files (e.g. `6785135066000`),
  milliseconds for touch-derived files (e.g. `6787169`). Only valid within
  one boot/session — never compare across subjects or sessions.

For windowing, the prototype uses the relative clock rebased per session
(equivalent to Android `elapsedRealtimeNanos`), not `Systime`.

`Phone_orientation` (last column in every file): `0` = portrait,
`1` = rotated 90° counter-clockwise, `3` = rotated 90° clockwise.

## File inventory per session

### Activity.csv — session metadata
`ID, SubjectID, Session_number, Start_time, End_time,
Relative_Start_time, Relative_End_time, Gesture_scenario, TaskID, ContentID`

`ID` = SubjectID + Session_number + ContentID + runtime counter.
`ActivityID` in the event files joins to this `ID`.

### Accelerometer.csv
`Systime, EventTime, ActivityID, X, Y, Z, Phone_orientation`

Linear acceleration (gravity removed: "acceleration minus G") in m/s².

### Gyroscope.csv (named "Gyroscrope" in the PDF, `Gyroscope.csv` on disk)
`Systime, EventTime, ActivityID, X, Y, Z, Phone_orientation`

Angular speed around each axis in rad/s.

### Magnetometer.csv
`Systime, EventTime, ActivityID, X, Y, Z, Phone_orientation`

Ambient magnetic field in µT. **Not used** by the prototype schema.

### TouchEvent.csv — raw touch stream
`Systime, EventTime, ActivityID, Pointer_count, PointerID, ActionID,
X, Y, Pressure, Contact_size, Phone_orientation`

- `Pointer_count`: 1 single touch, 2 multi-touch.
- `PointerID`: 0 = first pointer, 1 = second pointer.
- `ActionID`: `0` or `5` = DOWN, `1` or `6` = UP, `2` = MOVE.
- `X`, `Y`: touch coordinates in px. `Pressure`, `Contact_size` as reported.

This is the file mapped to `RawTouchEvent` in the prototype loader.

### KeyPressEvent.csv — soft-keyboard events
`Systime, PressTime, PressType, ActivityID, KeyID, Phone_orientation`

`PressType`: 0 = down, 1 = up. **Not used** (typing dynamics are a future
extension, see `feature_schema.md`).

### OneFingerTouchEvent.csv — taps
`Systime, PressTime, ActivityID, TapID, Tap_type, Action_type, X, Y,
Pressure, Contact_size, Phone_orientation`

`TapID` ≥ 0; `-1` = touch inside suggestion list, `-2` = inside text edit.
`Tap_type`: 0 = finger-up of tap, 1 = confirmed single-tap down, 2 = first
down of double tap, 3 = second action of double tap. `Action_type`: 0 DOWN,
1 UP, 2 MOVE.

### PinchEvent.csv — multi-touch pinch/zoom
`Systime, PressTime, ActivityID, EventType, PinchID, Time_delta,
Focus_X, Focus_Y, Span, Span_X, Span_Y, ScaleFactor, Phone_orientation`

`EventType`: 0 = begins, 1 = in progress, 2 = ends.

### ScrollEvent.csv — scroll tracking
`Systime, BeginTime, CurrentTime, ActivityID, ScrollID,
Start_action_type, Start_X, Start_Y, Start_pressure, Start_size,
Current_action_type, Current_X, Current_Y, Current_pressure, Current_size,
Distance_X, Distance_Y, Phone_orientation`

`Distance_X/Y`: distance scrolled since the last `onScroll` call.

### StrokeEvent.csv — completed flings/strokes
`Systime, Begin_time, End_time, ActivityID, Start_action_type,
Start_X, Start_Y, Start_pressure, Start_size, End_action_type,
End_X, End_Y, End_pressure, End_size, Speed_X, Speed_Y, Phone_orientation`

`Speed_X/Y`: fling velocity in px/second.

### Answer files (per task, not sensor data)
- Reading sessions: `Reading{1,2,3}answer` — selected quiz options.
- Writing sessions: `Writing{1,2,3}answer` — typed text.

## Mapping to the internal schema (loader.py)

| HMOG file | Internal entity | Notes |
|---|---|---|
| `TouchEvent.csv` | `RawTouchEvent` | `EventTime` (ms, boot-relative) → `timestamp`; `ActionID` 0/5→DOWN, 1/6→UP, 2→MOVE; `Pressure`/`Contact_size` kept unclipped; `PointerID` → `pointer_id` |
| `Accelerometer.csv` | `RawSensorEvent` type=ACCEL | `EventTime` (ns) → ms; X,Y,Z used as-is (gravity already removed by HMOG — matches the Android contract since schema 1.2.0, which captures `TYPE_LINEAR_ACCELERATION`) |
| `Gyroscope.csv` | `RawSensorEvent` type=GYRO | Same timestamp handling |
| `Activity.csv` | session metadata | `TaskID`/`Gesture_scenario` → session/task identity |
| `StrokeEvent.csv`, `ScrollEvent.csv`, `OneFingerTouchEvent.csv` | cross-check only | Pre-segmented gestures; the prototype re-derives gestures from `TouchEvent.csv` to mirror the Android detector |
| `Magnetometer.csv`, `KeyPressEvent.csv`, `PinchEvent.csv`, answers | unused | Outside the 29-feature schema |

## Known caveats

- **Accelerometer is linear acceleration** (gravity removed by the HMOG
  collector). The Android capture contract was updated in schema 1.2.0 to
  `TYPE_LINEAR_ACCELERATION` (gravity removed) so both sides now agree.
  Vectors and models recorded under schema 1.1.0 included gravity and are not
  comparable; schema-version validation refuses them at retraining time.
- **Multi-touch**: `Pointer_count=2` events occur in pinch sessions; the
  gesture detector segments per `PointerID` like Android `MotionEvent`.
- **Sampling rates differ from Android target rates**; statistics are
  sample-weighted by design — check `sensor_sample_counts` diagnostics.
- **Task mix matters**: reading/writing/map sessions have very different
  touch profiles; per-subject metrics are reported for this reason.
