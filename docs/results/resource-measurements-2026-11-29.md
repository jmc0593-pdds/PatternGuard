# Preliminary CPU and Memory Measurements — 2026-11-29

## Objective and scope

Record the observed resource usage of the PatternGuard Android process with monitoring enabled and disabled on a Pixel 8. These short exploratory measurements do not establish sustained energy efficiency or isolate the monitoring service from the rest of the application.

The measurement commands were read-only. The owner stopped and restarted monitoring through the application between runs. No force-stop, enrollment reset, database replacement, or model change was performed for these measurements. Monitoring was active at the end of the final run.

## Method

- Three sequential conditions: enabled A, disabled, enabled B. Runs were separated in time, not contiguous or randomized.
- Each run used seven samples, separated by a requested ten-second sleep plus ADB and memory-query overhead, yielding approximately 64 seconds between the first and last CPU samples.
- The owner was asked to leave the phone idle on the same application screen with USB connected. Interaction, screen brightness/state, connectivity, thermal conditions, and competing workloads were not continuously verified or controlled.
- CPU time came from the sum of `utime` and `stime` in `/proc/<pid>/stat`. `getconf CLK_TCK` returned 100. Elapsed time came from `/proc/uptime`.
- CPU percentage = `100 * delta(utime + stime) / CLK_TCK / delta(uptime)`. This is percentage of one logical-core equivalent, not percentage of the whole multicore processor. It is not frequency-normalized.
- Memory came from `dumpsys meminfo com.patternguard`: total reported PSS, RSS, and swap PSS, in KiB, converted to MiB by dividing by 1024. Android's reported PSS total must be interpreted alongside swap accounting; it is not interchangeable with resident memory.
- The same application process persisted through all three runs; there was no process restart within any run.
- Foreground-service presence was verified before and after the disabled run and enabled B. A preceding inspection showed the service active before enabled A; its state was not rechecked at the end of A. Service presence alone does not prove uninterrupted vector production.

## Results

Times are host-reported local times, UTC−06:00, on 2026-11-29. Start timestamps precede the first CPU sample by command overhead.

| Condition | Run start | Elapsed CPU interval | CPU, one-core equivalent | RSS range, MiB | Reported PSS range, MiB |
|---|---|---:|---:|---:|---:|
| Enabled A | 20:23:36 | 63.73 s | 10.69% | 128.06–131.30 | 131.02–134.11 |
| Disabled | 20:48:48 | 64.30 s | 3.90% | 183.57–191.71 | 177.91–182.63 |
| Enabled B | 21:11:08 | 64.35 s | 15.57% | 138.52–148.93 | 129.07–139.21 |

| Condition | First/last process CPU ticks | First/last uptime, s | Mean RSS, MiB | Mean reported PSS, MiB | Swap PSS range, MiB |
|---|---|---|---:|---:|---:|
| Enabled A | 618330 / 619011 | 853512.02 / 853575.75 | 129.04 | 131.97 | 73.71–73.74 |
| Disabled | 636715 / 636966 | 855024.06 / 855088.36 | 187.61 | 180.65 | 62.60–67.65 |
| Enabled B | 649020 / 650022 | 856364.47 / 856428.82 | 140.85 | 131.11 | 65.81–66.88 |

### Observed memory samples

Values below are KiB as reported by Android, retained for reproducibility without including unrelated process listings or device identifiers.

| Condition | Sample | PSS | RSS | Swap PSS |
|---|---:|---:|---:|---:|
| Enabled A | 0 | 137325 | 134456 | 75501 |
| Enabled A | 1 | 134456 | 131416 | 75513 |
| Enabled A | 2 | 135708 | 132676 | 75505 |
| Enabled A | 3 | 134532 | 131500 | 75505 |
| Enabled A | 4 | 134164 | 131132 | 75505 |
| Enabled A | 5 | 135512 | 132504 | 75481 |
| Enabled A | 6 | 134254 | 131264 | 75481 |
| Disabled | 0 | 186334 | 187980 | 69272 |
| Disabled | 1 | 182177 | 188752 | 64491 |
| Disabled | 2 | 183549 | 190436 | 64463 |
| Disabled | 3 | 183457 | 190472 | 64431 |
| Disabled | 4 | 187011 | 196308 | 64155 |
| Disabled | 5 | 186667 | 196084 | 64139 |
| Disabled | 6 | 185696 | 194732 | 64099 |
| Enabled B | 0 | 142549 | 152508 | 68484 |
| Enabled B | 1 | 132987 | 143072 | 67555 |
| Enabled B | 2 | 133820 | 144220 | 67392 |
| Enabled B | 3 | 132764 | 143164 | 67392 |
| Enabled B | 4 | 132211 | 141856 | 67560 |
| Enabled B | 5 | 133279 | 142944 | 67556 |
| Enabled B | 6 | 132167 | 141844 | 67544 |

## Battery inspection, not a discharge test

A preceding inspection reported 27% battery, USB power connected, charging status, battery temperature 35.5 °C, and charge counter 1,184,000 µAh. These were point observations before the sampling runs, not conditions verified throughout every run.

No matched initial/final unplugged readings were collected. Therefore no battery drain rate, energy cost, or projected battery life is reported. The previously observed 21% CPU from `dumpsys cpuinfo` was a historical system sampling interval and is not used in the three-run comparison above.

## Interpretation and limitations

- Both enabled runs had higher process CPU usage than the disabled run: approximately +6.78 and +11.67 percentage points of a core. These are observed contrasts, not isolated causal service costs.
- The enabled runs themselves differ materially. Whole-process activity, UI work, database cleanup, scoring, scheduling, thermal conditions, and other workloads could contribute. These causes were not instrumented or established.
- Disabled-run resident memory exceeded both enabled runs. This does not establish that disabling monitoring increases memory usage: cache retention, garbage collection, swap residency, and time/order effects were not controlled.
- The samples do not establish a memory leak, long-term stability, peak resource use, screen-off performance, or battery efficiency.
- ADB and `dumpsys meminfo` introduce measurement overhead. There was no warm-up specification, repeated trial series, randomized ordering, or confidence-interval analysis.
- No APK hash, build variant, versioned model identifier, or complete OS/build configuration was archived with these runs. Treat the result as an observation of the installed application, not a release benchmark.

## Provenance and reproduction

Results were transcribed from the ADB sampling outputs in the development session. Enabled A's output was also available in a temporary tool-output log; temporary logs are not durable evidence archives. The tables preserve the measurements needed to recompute the reported CPU averages and memory summaries. No raw biometric samples or vectors are included.

To repeat the protocol, explicitly select the authorized device and condition; check `dumpsys activity services com.patternguard` before and after each run. Obtain the current PID with `pidof com.patternguard`, read `/proc/<pid>/stat` and `/proc/uptime`, and collect `dumpsys meminfo com.patternguard` seven times with ten-second sleeps. Reject a run if the PID changes. Compute CPU using the formula above and summarize memory samples without mixing RSS and swap. Do not stop monitoring automatically or change model/enrollment state to reproduce this report.

## Completion status and next step

The preliminary short CPU/memory comparison is documented. The pending battery-discharge measurement was subsequently performed; see `battery-discharge-2026-11-30.md` for the paired enabled/disabled idle-discharge result (enabled drained ~0.6 percentage points/hour faster, a preliminary single-pair observation). The owner accepted these results as sufficient for the monitoring-overhead scope item on 2026-11-30.

Repeat CPU/memory sampling under better-controlled conditions only if a stronger service-overhead claim is required. This report does not require or recommend model tuning.
