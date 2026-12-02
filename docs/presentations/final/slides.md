---
marp: true
theme: default
paginate: true
backgroundColor: #fff
style: |
  section {
    font-family: 'Segoe UI', Arial, sans-serif;
  }
  h1 {
    color: #1a5276;
  }
  img.diagram {
    max-height: 480px;
    display: block;
    margin: 0 auto;
  }
  table {
    font-size: 0.8em;
  }
---

# PatternGuard

## Continuous Recognition of the Primary User on Android
### via Sensors and On-Device Anomaly Detection

Jorge Mario Cardona Oliva — 25009590
Capstone Project — Final Presentation

---

## The problem

Smartphones protect the **initial unlock** (PIN, fingerprint, face), but once unlocked...

- Anyone can use the device freely until it locks again
- If the phone is lent out (child, sibling) or lost/stolen while unlocked, **no built-in mechanism** detects that the current user is not the owner

**A real exposure window with no security coverage**

---

## The solution: PatternGuard

**Continuous, implicit authentication**

A background system that analyzes behavioral patterns:

- How they hold and move the phone — **implemented** (accel + gyro)
- How they touch and scroll the screen — *future* (schema-ready)
- How long they use each app — *future* (out of capstone scope)

→ Estimates the **probability** that the current user is the owner — **zero friction** for the legitimate user.

All training and inference run **100% on-device**. No sensor or behavioral data ever leaves the phone.

---

## System architecture & stack

<img class="diagram" src="pattern_guard_diagram.png" />

| Layer | Technology |
|---|---|
| Capture | ForegroundService + SensorManager — linear accel + gyro. Touch/usage: schema-ready, out of scope |
| Features | `featureExtractor` — pure-Kotlin JVM lib, 29-dim windowed vectors |
| Storage | Room DB (SQLite) — 10-min raw buffer / 30-day vectors |
| Model | Isolation Forest from scratch — `kotlinAlgorithm/lib`, zero deps |
| Retraining | WorkManager, sliding window |
| UI | Jetpack Compose, Material 3 |

---

## What was built

| Component | Implementation |
|---|---|
| Signal capture | ForegroundService + SensorManager (linear accel + gyro); touch/usage dims reserved in schema, not collected |
| Feature extraction | Windowed extractor → canonical 29-dim vectors, Room DB buffer |
| Anomaly model | **Isolation Forest implemented from scratch in pure Kotlin** |
| Lifecycle | Enrollment calibration + WorkManager periodic retraining (sliding window) |
| Validation | Python prototype on the public HMOG dataset before the Kotlin port |

---

## Evaluation approach

No public "owner vs. intruder" dataset exists — the problem is inherently personal.

- **Enrollment** generates the owner's real training data
- **HMOG** (Hand Movement, Orientation and Grasp): multi-subject public dataset to prototype the Isolation Forest in Python
- **Physical-device pilot**: Pixel 8, 3 short sessions with 3 distinct non-owner participants (2026-11-28)
- Owner declared exclusive use outside the loaned intervals → retrospective owner control (420 windows)

---

## Result: Kotlin port parity

Numerical verification that the pure-Kotlin Isolation Forest reproduces scikit-learn's scoring semantics:

- Fixture trained with sklearn, exported to the Android `baseline.json` format
- **848 per-tree path lengths + 14 mean path lengths + 14 anomaly scores**
- **Max deviation: 3.07e-12** — floating-point noise only
- Known edge documented: `x < split` (Kotlin) vs `x <= split` (sklearn) at exact-threshold inputs

✅ Scoring-level parity established; training equivalence explicitly out of scope (different RNG/split mechanics).

---

## Result: signal contract fix (gravity)

**Found and reconciled during evaluation:**

- HMOG accelerometer data = **linear acceleration** (gravity removed by the collector)
- Android `TYPE_ACCELEROMETER` = raw acceleration **including gravity** (~9.8 m/s² offset)

→ The on-device feature distribution was systematically shifted vs. the evaluation distribution.

**Fix:** capture channel switched to `TYPE_LINEAR_ACCELERATION` (fused sensor = the exact HMOG contract). Schema version bumped `1.1.0 → 1.2.0`; stale enrollments rejected loudly, forcing re-enrollment instead of silently mixing distributions.

Verified 2026-12-01 on both targets (Pixel 8 + AVD) via `dumpsys sensorservice`.

---

## Result: intruder pilot (honest numbers)

3 participant sessions, threshold 0.5898:

| Selection | Windows | Alerts | Alert fraction |
|---|---:|---:|---:|
| Historical (boundary-inclusive) | 43 | 5 | 11.6% |
| Strict interior (sensing-time) | 33 | 1 | **3.0%** |
| Owner control (±1 min margin) | 420 | 8 | **1.90%** |

**What this shows — and what it doesn't:**
- Most participant windows scored **below** threshold → missed detection, not proven equivalence
- Possible **owner-motion false positive** observed (score 0.645 while owner recalled running up stairs)
- 3 short sessions cannot establish population TPR/FPR or EER — reported as exploratory evidence only

---

## Result: resource overhead (preliminary)

Pixel 8, monitoring enabled vs disabled:

| Metric | Enabled | Disabled | Contrast |
|---|---|---|---|
| CPU (one-core equivalent, ~64 s runs) | 10.7% / 15.6% | 3.9% | +6.8 to +11.7 pts |
| Idle battery drain (~2 h unplugged) | ~2.95 pts/h | ~2.36 pts/h | ~+0.6 pts/h |
| Memory (mean reported PSS) | ~131 MiB | ~181 MiB* | — |

\* Uncontrolled: cache/GC/swap effects; no leak or stability claim.

**Honest caveat:** single paired battery run (~1-point integer resolution) and uncontrolled conditions — directional observations, not an isolated service energy benchmark.

---

## Limitations — stated plainly

- **Detection performance is not established**: participant windows mostly fell below threshold; motion-only signal may be insufficient alone
- Persistence time ≠ sensing time; handover boundaries are approximate
- No validated time-to-detection; no EER/FAR/FRR
- Resource numbers are preliminary single-pair observations
- Model-version provenance not yet recorded per score row

**No authentication or identity claims are made.** These results define the next experiment, not a finished product.

---

## Next steps

- Re-enroll under the 1.2.0 gravity-free contract and re-run the participant protocol
- Multi-signal evaluation: add touch/typing/usage features beyond motion-only
- Longer, randomized sessions with recorded consent and precise handover timing
- Per-app `batterystats` attribution + repeated paired battery runs
- HMOG-based EER/FAR/FRR evaluation across subjects

---

## PatternGuard on device

Real captures from the Pixel AVD — monitoring running, sensors registered, 14,868 stored vectors.

<img src="screenshots/status-capture-running.png" height="380" />
<img src="screenshots/review-empty.png" height="380" />
<img src="screenshots/settings.png" height="380" />
<img src="screenshots/diagnostics.png" height="380" />

---

## Live demo

- Enrollment / calibration flow
- Monitoring status and anomaly scoring
- Diagnostics view

*(UI evidence: `docs/ui/` — 8 screens, light & dark)*

---

# Thank you!

## Questions
