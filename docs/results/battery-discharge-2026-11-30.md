# Preliminary Battery Discharge Comparison — 2026-11-30

## Objective and scope

Compare unplugged idle battery drain of the PatternGuard Android application on a Pixel 8 with the monitoring foreground service enabled versus disabled. One paired observation per condition. This is a preliminary single-pair comparison, not a sustained battery-life benchmark and not an isolated measurement of the service's energy cost.

The owner toggled monitoring through the application. All ADB commands were read-only. No force-stop, enrollment reset, database replacement, or model change was performed.

## Method

- Two non-contiguous unplugged idle periods on the same day: enabled in the morning, disabled in the afternoon.
- For each period the owner reported the disconnect time, the start battery percentage, the end battery percentage read from the screen before reconnecting, and the end time. ADB readings were taken while connected before and after each period.
- Battery level is the integer percentage shown by Android. Charge counter (µAh), temperature (decidegrees °C), charging status, and service presence came from `dumpsys battery` and `dumpsys activity services com.patternguard` on device `49191FDJH00221`.
- Intended conditions for both periods: screen off, phone idle in one place, no charging, no settings changes. Screen state, connectivity, and ambient conditions were requested but not continuously verified.
- A second unrelated device remained connected to the host throughout; all commands explicitly targeted the Pixel 8.

## Results

Times are local, UTC−06:00, on 2026-11-30.

| Period | Monitoring | Start | Start battery | End | End battery | Duration | Drain | Observed rate |
|---|---|---|---:|---|---:|---:|---:|---:|
| 1 | Enabled | 09:37 | 89% | 11:39 | 83% | 2 h 02 min | −6 points | ~2.95 pts/h |
| 2 | Disabled | 14:42 | ~92% (approx.) | ~16:49 | 87% | ~2 h 07 min | −5 points | ~2.36 pts/h |

### Connected-state readings

| Reading | Timestamp | Level | Charge counter | Temperature | Charge status | Monitoring service |
|---|---|---:|---:|---:|---|---|
| Pre-period 1 | morning, before disconnect | 88%–89% | 3,574,000 µAh | 27.9 °C | Charging | Active |
| Post-period 1 | 11:40:08 | 83% | 3,396,000 µAh | 27.2 °C | Just reconnected | Active |
| Pre-period 2 | 14:10:33 | 84% | 3,498,000 µAh | 32.6 °C | Charging | Stopped (verified, 0 service records) |
| Post-period 2 | 16:49:37 | 87% | 3,662,000 µAh | 26.8 °C | Just reconnected | Stopped |

Monitoring service state was verified active before disconnect and after reconnect for period 1, and stopped before disconnect and after reconnect for period 2. Service presence does not by itself prove uninterrupted vector production.

### Charge counter interpretation

- Period 1: 3,574,000 → 3,396,000 µAh = **−178 mAh over 2.033 h**, approximately **87.6 mA average draw**. Both readings were taken while connected: the first during charging before disconnect, the second seconds after reconnect. The interval between them covers the unplugged period plus brief charging edges in both directions; treat the figure as approximate.
- Period 2: **no valid charge-counter delta**. The pre-period reading (3,498,000 µAh at 14:10) was taken while still charging at 84%; the phone continued charging to ~92% before disconnect, and the post-period reading (3,662,000 µAh) includes charge added after reconnection. The mixed charge/discharge interval cannot be attributed to idle drain.

## Interpretation and limitations

- Observed drain rates: ~2.95 percentage points/hour with monitoring enabled versus ~2.36 points/hour disabled, a difference of roughly **0.6 points/hour**. At these magnitudes the whole device draws roughly 60–90 mA idle; the enabled-disabled contrast is a fraction of that.
- **A single paired run is preliminary.** Two-point difference on integer battery percentages (~1 point resolution) cannot exclude measurement noise. The sign of the difference is consistent with the earlier CPU observations (enabled runs used more CPU), but this test does not isolate the service.
- Period 2's start level (~92%) is approximate: the phone was in active use before the idle window began at 14:42, and the disconnect happened a few minutes earlier. Its true starting percentage may differ from the reported value.
- Periods differed in start level (89% vs ~92%), time of day, recent-usage history, and initial battery temperature (27.9 °C vs elevated post-charge temperature, ~32.6 °C at the pre-period reading). Percentage-based drain is not linear across the discharge curve.
- The phone was idle with screen off; results do not represent active-use battery cost, screen-on cost, or varied daily conditions.
- No battery-stats historical tooling (`dumpsys batterystats` reset-based attribution) was used; app-level energy attribution is not established.
- Do not convert these rates into "hours of battery life" claims. Repeat paired measurements — ideally longer periods, randomized order, matched start levels, and batterystats-based per-app attribution — before reporting a service energy-overhead figure.

## Provenance

Owner-reported start/end times and screen percentages were combined with read-only ADB readings transcribed during the session. No raw biometric data is included. Related prior measurement: `resource-measurements-2026-11-29.md` (short-run CPU/memory; battery explicitly pending there).

## Completion status and next step

One preliminary enabled/disabled idle-discharge pair is documented: enabled drained faster by ~0.6 percentage points/hour, within range of level-resolution and uncontrolled-condition noise. To strengthen the claim, repeat with matched start levels and longer idle periods, or use per-app batterystats attribution. Sustained resource evaluation for the capstone scope item remains open pending that replication decision.
