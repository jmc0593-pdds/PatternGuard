# Preliminary Physical-Device Pilot — 2026-11-28

Three short sessions with three distinct non-owner participants provide exploratory evidence about motion-only anomaly detection, not a definitive authentication evaluation.

## Protocol and provenance

- Device: Pixel 8 running the Android application with accelerometer/gyroscope capture.
- The owner reported approximate handover times and later confirmed that the three sessions involved three different people. Consent was not independently recorded in this result file.
- Times below are local times used during the investigation (CST, UTC−06:00). They are vector persistence times unless stated otherwise, not reconstructed sensing-window boundaries.
- Counts and scores were rechecked using read-only SQLite queries against the local snapshot `/tmp/vo.db`. Vectors were joined to scores on session ID, window start, and window end. This temporary snapshot is not a durable evidence archive.
- All 43 selected vectors have an `INTRUDER` label in that snapshot. Labels were applied retrospectively using the approximate reported intervals. Labels do not independently establish exact ground truth at handover boundaries.
- No capture, labels, model parameters, or phone database were changed while preparing this report.

## Observed results

The threshold for all selected scores was **0.58979804162672855**.

| Session | Owner-reported approximate interval | Selected persistence interval | Vector IDs | Scored windows | Alerts | Alert fraction | Mean score | Score range |
|---|---|---|---|---:|---:|---:|---:|---|
| S1 | 16:39–16:45, approximate end subsequently accepted | 16:39:02–16:46:06 | 33148–33162 | 15 | 3 | 20.0% | 0.5097 | 0.4114–0.6517 |
| S2 | 18:09–18:15 | 18:09:01–18:15:31 | 33255–33268 | 14 | 2 | 14.3% | 0.4780 | 0.4157–0.6808 |
| S3 | 18:33–18:39 | 18:33:01–18:39:31 | 33291–33304 | 14 | 0 | 0.0% | 0.5099 | 0.4404–0.5563 |
| Total | Three distinct participants | Selected intervals above | 43 vectors | 43 | 5 | **11.6%** | — | — |

Earlier conversational estimates gave the S2 mean as approximately 0.44. The verified mean across its 14 selected windows is **0.4780**, including the two terminal alerts.

### Alert timestamps

| Session | Vector ID | Persistence time | Score, rounded |
|---|---:|---|---:|
| S1 | 33149 | 16:39:31 | 0.5939 |
| S1 | 33161 | 16:45:31 | 0.5959 |
| S1 | 33162 | 16:46:06 | 0.6517 |
| S2 | 33267 | 18:15:01 | 0.679 |
| S2 | 33268 | 18:15:31 | 0.681 |

Two of the three selected sessions contain at least one alert. S3 contains none. The S2 alerts occur near the reported return time, so attribution to the participant rather than handback is uncertain.

The approximately 30-second gap between S1's reported start and first persisted alert is **not a validated time-to-detection**. Actual window boundaries, capture alignment, processing delay, and approximate handover times must be reconciled first.

## Owner-motion observation

An additional alert at **18:40:31**, vector **33306**, score approximately **0.645**, lies outside S3's selected interval. Its snapshot label is `OWNER`.

The owner tentatively recalled already holding the phone and associated such alerts with running up the stairs at home. This is a **possible owner-motion false positive**, not confirmed activity ground truth. The existing label must not be treated as stronger evidence than that recollection.

## Interpretation and limitations

- The provisional 5/43 fraction is an alert fraction over retrospectively selected participant windows. It can be described as a preliminary window-level detection estimate only with these boundary caveats; it is not a validated population TPR.
- The 2/3 session alert count does not establish reliable session-level detection performance. Sessions are short, there is only one per participant, and windows within a session are correlated.
- S1's selected interval extends beyond the initially reported end. S2 and S3 selections include persistence times after the nominal end minute begins. Boundary windows may mix owner and participant behavior.
- Persistence time is not sensing time. Reconstruct actual window intervals using each capture session's wall-clock and monotonic anchors before refining the evaluation.
- The owner subsequently confirmed that all captured use outside the three participant sessions was exclusively theirs. This supports the retrospective owner control below, without requiring additional collection. The historical 1170/18313 alert fraction (approximately 6.4%) mixes periods and is not the owner-control result. No population FPR/FRR or EER is established by this pilot.
- Scores below the threshold show that these participant windows were not flagged; they do not prove that the participants moved identically to the owner or establish a causal failure mechanism.
- Earlier database copies were taken while capture could be active; subsequent replacements may have omitted recent WAL data or changes after extraction. SQLite integrity checks do not prove completeness. Data loss is neither established nor ruled out by the available checks.
- This report contains aggregate scores and window IDs, not raw biometric vectors or participant identities. Temporary database copies contain sensitive data and are not suitable for committing to the repository.
- The observations support investigating detection limitations, but do not justify promising improvement from a particular threshold or temporal aggregation rule. Do not optimize and evaluate on the same three sessions.

## Retrospective owner control and boundary sensitivity

The owner confirmed exclusive use outside the three reported loans. This declaration supplies retrospective ground truth; no new control session is required for this exploratory deliverable.

### Selection rules

- Use scored windows whose reconstructed sensing interval is fully within 2026-11-28, local UTC−06:00. Reconstruct each endpoint as `startedAtMillis + (windowNanos - startNanos) / 1e6` using its capture session. This assumes stable wall-clock alignment within each session; clock changes were not independently audited.
- Use reported loans as half-open intervals: [16:39,16:45), [18:09,18:15), [18:33,18:39). These are operational approximations, not exact handover measurements.
- Preserve the historical participant ID cohorts above. For the principal owner control, exclude those IDs and any window overlapping a loan expanded by one minute on both sides. Also calculate a zero-margin comparison. Thus no owner-control window belongs to a historical participant cohort.
- For participant sensitivity analysis, select only windows fully contained within each reported loan, without the one-minute expansion. This is an alternative cohort, not an additional independent sample.

### Owner-control results

| Owner cohort | Windows | Alerts | Non-alerts | Estimated false-alert fraction | Mean score | Score range |
|---|---:|---:|---:|---:|---:|---|
| Principal: one-minute handover exclusion | 420 | 8 | 412 | **1.90%** | 0.3853 | 0.3202–0.6477 |
| Sensitivity: zero-minute exclusion | 427 | 10 | 417 | **2.34%** | 0.3882 | 0.3202–0.6851 |

Principal sensing-time coverage spans approximately 14:02:59–18:31:59; zero-margin coverage spans 14:02:59–18:40:29. These endpoints do not imply continuous capture: stopped-service gaps remain excluded. All included scores use threshold 0.58979804162672855.

The 470 scored windows on the pilot date partition into 43 historical participant windows, 420 principal owner windows, and seven excluded boundary windows. The zero-margin partition is 43 + 427 + 0. These are counts of available scored windows, not all possible wall-clock windows.

### Participant interior-window sensitivity

| Session | Windows | Alerts | Non-alerts | Alert fraction | Mean score | Score range |
|---|---:|---:|---:|---:|---:|---|
| S1 interior | 11 | 0 | 11 | 0.0% | 0.4782 | 0.4114–0.5575 |
| S2 interior | 11 | 1 | 10 | 9.1% | 0.4516 | 0.4157–0.6794 |
| S3 interior | 11 | 0 | 11 | 0.0% | 0.5024 | 0.4404–0.5563 |
| Total interior | 33 | 1 | 32 | **3.0%** | — | — |

Threshold remains identical across these cohorts. Historical participant non-alert counts are S1: 12, S2: 12, S3: 14 (38 total). Historical selected persistence coverage is given in the earlier table; interior sensing coverage is constrained to the reported intervals above.

The historical 5/43 and 2/3 session counts therefore depend strongly on boundary inclusion. Strict interior selection gives 1/33 and one of three sessions with an alert. Neither selection establishes exactly who caused a handover-window alert. Precise detection latency is not established; sessions without qualifying alerts are reported as not detected, not as zero latency.

### Model independence and evidence quality

The historical investigation reported retraining on 2026-11-27, before this pilot date. However, no locally verified versioned model history or membership manifest establishes which artifact scored each window. The score table stores thresholds but no model version. A constant threshold cannot prove a constant model or held-out independence. Owner results are therefore descriptive estimated false-alert fractions based on declared ownership, not independently validated generalization performance.

The selected snapshot has SHA-256 `dbc29c56211c00e784bcecbbb216c04e3fce65ced383a4cbf328758aecf6b25b`; its latest joined score/vector persistence timestamp is 2026-11-28 18:40:31.630 UTC−06:00. SQLite integrity returned `ok`. Across the snapshot there are 18,438 score rows, no duplicate score keys and no scores lacking a matching vector. There are 14,868 vectors without scores across all dates; these are not treated as normal detections or included in the scored-window denominator. Structural validity does not resolve the historical completeness caveat above.

### Reproduction

Run the following with Python's standard library against the identified snapshot. It opens SQLite read-only, emits cohort counts and score summaries, and does not access the phone. A different snapshot can contain additional data and must not silently substitute for the recorded hash. Percentages above are rounded to two decimals for owner results and one decimal for participant results; scores are rounded to four decimals.

```python
import datetime as dt
import hashlib
import sqlite3
from pathlib import Path
from statistics import mean

path = Path('/tmp/vo.db')
print('sha256', hashlib.sha256(path.read_bytes()).hexdigest())
db = sqlite3.connect(path.resolve().as_uri() + '?mode=ro', uri=True)
rows = list(db.execute('''
SELECT v.id, s.score, s.alert, s.threshold,
       c.startedAtMillis + (v.windowStartNanos-c.startNanos)/1000000.0,
       c.startedAtMillis + (v.windowEndNanos-c.startNanos)/1000000.0
FROM feature_vector v
JOIN capture_session c ON c.id=v.sessionId
JOIN score_log s ON s.sessionId=v.sessionId
 AND s.windowStartNanos=v.windowStartNanos
 AND s.windowEndNanos=v.windowEndNanos
'''))
zone = dt.timezone(dt.timedelta(hours=-6))
def timestamp(day, hour):
    return dt.datetime.fromisoformat(day + 'T' + hour).replace(
        tzinfo=zone).timestamp() * 1000

def local(hour):
    return timestamp('2026-11-28', hour)

loans = [(local(a), local(b)) for a, b in
         [('16:39', '16:45'), ('18:09', '18:15'), ('18:33', '18:39')]]
day = [r for r in rows if local('00:00') <= r[4]
       and r[5] <= timestamp('2026-11-29', '00:00')]
ranges = [(33148, 33162), (33255, 33268), (33291, 33304)]
historical = {r[0] for r in day
              if any(a <= r[0] <= b for a, b in ranges)}

def show(name, cohort):
    n = len(cohort)
    alerts = sum(r[2] for r in cohort)
    print(name, n, alerts, n-alerts,
          100*alerts/n if n else None,
          (min(r[1] for r in cohort), mean(r[1] for r in cohort),
           max(r[1] for r in cohort)) if n else None,
          sorted({r[3] for r in cohort}))

for i, (a, b) in enumerate(ranges, 1):
    show(f'S{i} historical', [r for r in day if a <= r[0] <= b])
for i, (a, b) in enumerate(loans, 1):
    show(f'S{i} interior', [r for r in day if a <= r[4] and r[5] <= b])
for margin in (60000, 0):
    owner = [r for r in day if r[0] not in historical and all(
        r[5] <= a-margin or r[4] >= b+margin for a, b in loans)]
    assert not historical.intersection(r[0] for r in owner)
    show(f'owner margin_ms={margin}', owner)
    print('excluded', len(day)-len(historical)-len(owner))
db.close()
```

### Conclusion and completion criterion

This exploratory evaluation deliverable is complete for the available snapshot and declared approximate intervals. It documents both missed participant windows and owner alerts, rather than claiming identity verification. Boundary sensitivity is substantial, and three short sessions cannot establish population performance or EER. Additional collection is optional rather than a prerequisite to continuing the capstone. The next task is sustained-capture battery, CPU, and memory measurement, not threshold tuning on these same sessions.

## Remaining capstone work

The project scope list is recorded in `../../.devin/rules/capstone-scope.md`; advisor-feedback analysis is in `../feedback_analysis.md`.

1. **Pilot evaluation deliverable:** completed as an exploratory retrospective report with the owner declaration, control results, and boundary sensitivity analysis below. Consent records, model-version provenance, and precise handover timing remain evidence limitations, not claims resolved by this report.
2. **Measure monitoring overhead:** battery, CPU, and memory during sustained capture, with documented device conditions and an appropriate comparison interval.
3. **Verify the Kotlin Isolation Forest port:** compare deterministic Python reference fixtures numerically against Kotlin results.
4. **Resolve the gravity mismatch:** HMOG acceleration excludes gravity while the Android input includes it; do not claim extractor equivalence until reconciled.
5. **Close Python prototype debt:** end-to-end CLI coverage and README/protocol documentation aligned with session-based evaluation.
6. **Complete the final governance dossier:** replace template/example-only deliverables with project-specific evidence, findings, limitations, and residual risks.
7. **Prepare the final presentation and demo:** present measured results honestly, including missed participant windows and possible owner-motion alerts.

Any threshold-sensitivity analysis or temporal aggregation experiment should remain separate from final evaluation, with calibration data and held-out evaluation sessions explicitly distinguished. System-wide accessibility/usage capture remains outside the settled capstone scope.
