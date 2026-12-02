# Rubric preparation — Capstone defense (Luis Leal)

Source: `rúbrica capstone Luis Leal.pdf`. Total 100 pts + up to 25 bonus.
This file maps each criterion to the project's evidence and anticipated questions.
Prepared 2026-12-01, aligned with `docs/presentations/final/`.

Complementary perspective: [Governance dossier — project findings and defense preparation](governance-dossier-summary.md) summarizes the nine artifacts, evidence limits, open gaps and governance questions relevant to the defense.

## 1. Functionality & objectives (25 pts)

Subscores: general objective (10) · specific objectives (10) · edge cases/errors (5).

**Evidence:**
- Working app: capture service, enrollment flow, scoring, review queue, diagnostics — real screenshots in `docs/presentations/final/screenshots/`.
- Edge cases handled: schema-version rejection of stale enrollments (1.1.0→1.2.0 forces re-enrollment), "source not observed" labels for missing dims, `Recovery required` state in Settings, rejected/late/invalid sample counters in Diagnostics.
- Validation gates refuse to silently mix distributions — a deliberate correctness choice.

**Anticipated questions:**
- *"Does it detect intruders?"* → Exploratory evidence only: 1/33 interior-window alerts, 1.90% owner false-alert fraction, 3 sessions cannot establish detection. Say it plainly — the rubric rewards working scope, not oversold claims.
- *"What works end-to-end?"* → Capture → 29-dim vectors → Room → scoring → threshold alerts → review queue → retraining worker. Demo live.

**Gap to mention if asked:** touch/usage channels are schema-reserved but not collected (motion-only deliverable).

## 2. Technical quality (20 pts)

Subscores: structure (5) · modularity/reuse (5) · naming/readability (5) · dependency management (5).

**Evidence:**
- Three-module repo: `android/` app, `kotlinAlgorithm/` reusable JVM libs (`lib`, `featureExtractor`, `benchmarks`), `prototype/` Python.
- `lib` is **dependency-free pure Kotlin** (test-only `org.json`); composite build consumes sources — clean dependency story.
- `docs/architecture/` documents components, model lifecycle, feature schema, signal contracts.
- AGENTS.md per module documents build/test/verification contracts.

## 3. AI techniques (20 pts) — "model training" track

Subscores: preprocessing (5) · train/val/test split (3) · model selection/config (6) · documented training (6).

**Evidence:**
- Isolation Forest implemented from scratch in pure Kotlin: isolation trees, path length, `c(n)` normalizer, `2^(-E(h)/c(n))` scoring.
- **Parity vs scikit-learn: 3.07e-12 max deviation** over 848 path lengths + scores (`docs/results/iforest-python-parity-2026-11-30.md`).
- Python prototype validated on public HMOG before the port; enrollment→train→validation(threshold)→test split defined.
- Justification ready: one-class anomaly detection because no labeled "intruder" data exists — strong answer for "why Isolation Forest?".

**Weak point (be honest):** threshold calibration is per-device from enrollment; no EER/FAR/FRR validated yet — flagged in next steps.

## 4. Experimentation & evaluation (15 pts)

Subscores: experiment design (4) · metrics (4) · execution/logging (4) · analysis (3).

**Evidence — five dated result reports in `docs/results/`:**
- Physical-device pilot: 3 participant sessions, retrospective owner control (420 windows), boundary-sensitivity analysis (11.6% → 3.0% under strict interior selection).
- CPU/memory A/B: 3 runs, `/proc/stat` + `dumpsys meminfo` methodology.
- Battery: paired enabled/disabled idle discharge (~0.6 pts/h delta), with explicit noise caveats.
- Gravity reconciliation: contract-level fix with verification on both targets.
- Every report documents provenance, reproduction script, and limitations — this is the strongest differentiator.

**Anticipated question:** *"Why isn't there a real accuracy metric?"* → No public owner-vs-intruder dataset exists; retrospective labels are approximate; honest boundary analysis was chosen over fabricated precision numbers.

## 5. Documentation (10 pts)

README (build/test/privacy), per-module AGENTS.md, `docs/architecture/`, `docs/results/`, `docs/ui/` mockups+screenshots, prototype handoff + README. Covered.

## 6. Demo & presentation (10 pts)

- Demo: app on the `PatternGuard` AVD (or Pixel 8) — status, capture running, diagnostics with live counters, settings, review.
- Deck: `docs/presentations/final/slides_vivid.html` (15 slides) or `slides.pdf` export.
- Practice the honest-numbers narrative: pilot results are exploratory, not accuracy claims.

## Penalties to avoid

| Risk | Mitigation |
|---|---|
| **Proposal mismatch (−15): touch/usage descoped** | Justify explicitly: scope reduction documented in `docs/results/physical-device-pilot-2026-11-28.md` ("outside the settled capstone scope") + `.devin/rules/capstone-scope.md`; consent UI already says "Touch is not collected". Frame as deliberate, documented scoping — not silent omission. |
| Dependencies unspecified (−5) | `prototype/requirements.txt`, Gradle version catalogs — covered. |
| No instructions (−5) | README build/test commands per module — covered. |

## Bonuses to claim (cap +15 total)

- **Automated tests (+4)**: `:lib:test` incl. `SklearnParityTest`, `:featureExtractor:test`, app unit tests, instrumented tests (`PipelineInstrumentedTest`, `ServiceCaptureInstrumentedTest`, lifecycle tests), Python `tests/`.
- **Efficiency/optimization considerations (+3)**: JMH `benchmarks` module, CPU/memory/battery measurement reports.
- **Exceptional documentation (+3)**: dated evidence reports with reproduction scripts and explicit limitations.
- Deployment (+5): not applicable — on-device app, no backend; don't claim.
- Open-source/dataset publication (+5): not claimed.

## Likely tough questions — short answers

1. *"Why did detection mostly miss?"* → Motion-only signal + threshold calibrated on owner; participant windows scored below threshold. Documented honestly; multi-signal is the next experiment.
2. *"Is 11.6% or 3.0% the real detection rate?"* → Neither is a validated rate: boundary-inclusive vs strict-interior selection; the spread itself shows boundary sensitivity — a finding, not a failure.
3. *"Did you just wrap scikit-learn?"* → No: from-scratch Kotlin port, verified against sklearn to 3e-12; different training RNG/splits documented as out of scope.
4. *"Why AccessibilityService in the proposal but not the app?"* → Privacy + scope decision; system-wide accessibility capture was deliberately excluded and the consent UI reflects it.
5. *"Battery cost?"* → ~0.6 pts/h idle delta, single paired run — preliminary; batterystats attribution is the documented next step.
