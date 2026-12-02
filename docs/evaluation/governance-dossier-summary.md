# Governance dossier — Project findings and defense preparation

Source: [Governance Dossier - 25009590.docx](../artifacts/final/Governance%20Dossier%20-%2025009590.docx). Companion: [Capstone rubric preparation](rubric-prep.md).

Prepared 2026-12-01 from the local dossier, whose original evidence cutoff is 2026-11-30 and whose history includes a 2026-12-01 Artifact 1 synchronization. This is a summary of the dossier's findings, not a new audit, test execution, legal opinion, or confirmation that an open gap has been closed. Section numbers, evidence IDs (`E*`) and gap IDs (`BR-*`) below refer to the dossier.

## 1. Overall conclusion

**Continue bounded local research; do not authorize unrestricted production.** The project demonstrates an implemented motion-anomaly pipeline and a substantial governance analysis, but not validated authentication effectiveness, operational compliance, or independent assurance.

The dossier evaluates more than whether the application works: it asks whether the data, decisions, risks, controls and deployment recommendation are supported by evidence. Its central distinction is **documented design ≠ implemented control ≠ tested control ≠ sustained operation**.

- **Actual system:** local Android motion capture, enrollment, Kotlin Isolation Forest scoring, local review and retraining. Windows are 30 seconds; the canonical record has 29 values and the motion model uses 17 inputs.
- **Meaning of the output:** an anomaly score, not an identity probability, proof of intrusion, or determination of malicious use.
- **Excluded current capabilities:** autonomous phone locking, broad cross-application capture, AccessibilityService, UsageStats capture, cloud scoring and a third-party LLM. Native Android authentication remains independent.
- **Readiness assessment:** 22 matrix rows: **0 Met, 14 Partial, 5 Gap, 3 Pending decision**. These are conditional readiness findings, not a certification or proof that local research is unlawful.
- **Open-gap register:** 19 gaps; 15 block current unrestricted production, one conditions future provider adoption, one conditions future locking, and two concern assurance/submission.

Source: executive summary; §§2–3, 6, 8.

## 2. What the nine artifacts found about PatternGuard

| Artifact | Main project finding | Evaluation implication / unresolved limit |
|---|---|---|
| **A1 — System description and risk** | The updated architecture separates implemented layers from future work. The inventory evaluates 26 assets with confidentiality/integrity/availability, threats, controls and residual risks; trust boundaries TB-1–TB-5 are documented. Reactor is **Descoped**, with future locking risk kept distinct from current capability. | A concrete system boundary is a strength. Internal high impact does not establish legal AI Act high-risk classification. Explain the motion-only scope rather than presenting the original proposal as fully implemented. (§4.1; E1-01–03; BR-06) |
| **A2 — Data provenance and governance** | Six data categories are identified. Raw motion samples **are persisted in Room**, contrary to the historical claim that raw data is never persisted. Current cleanup uses a ten-minute raw-sample buffer while running and a 30-day vector window; score logs lack demonstrated age-based cleanup. DPIA screening exists, but not a complete signed DPIA. | Local processing is not enough to prove minimization, encryption, lawful processing or consent. Secondary-user processing, participant consent records and HMOG license/purpose need resolution. (§4.2; E2-01/02, E9-07/08; BR-04/08/09/10) |
| **A3 — Third-party models and supply chain** | Neither BehaviorVault nor TypingDNA was adopted. BehaviorVault remains an architecture reference; its estimated 20–25% EER was not measured. TypingDNA contains copied local/TFLite test language inconsistent with a REST API. | The current scorer is the project's own Kotlin implementation. Candidate assessments must not be described as successful integrations or executed model tests. Future adoption needs separate provenance, suitability and contractual review. (§4.3; E3-01/02; BR-06/16) |
| **A4 — Bias and performance** | Historical HMOG experiments found strongly unequal owner false-alert rates across tasks. Task-specific thresholds reduced the aggregate gap but redistributed errors and left many individual owners above the target. The Android pilot is a separate, weak exploratory evaluation. | This is evidence of a contextual fairness/security trade-off, not proof of equitable authentication. HMOG task labels are not protected-group labels, and oracle task thresholds are not an installed Android mitigation. (§4.4; E4-01–03, E9-02; BR-02/15/17) |
| **A5 — Transparency and human oversight** | Technical documentation, proposed notices and oversight arrangements exist. The proposed notice correctly says unusual motion does not identify an intruder. A two-working-day response and monthly review are design targets, not proven services. | Local labels do not establish independent review, a staffed appeals channel or effective human intervention. Do not claim SHAP/LIME explanations, calibrated identity confidence, or a live support SLA. (§4.5; E5-01; BR-01/13) |
| **A6 — Threat model and access control** | STRIDE highlights enrollment/retraining poisoning, storage exposure and excessive future reaction authority. Three attack scenarios are qualitative design exercises, **not executed adversarial tests**. Current eligibility filters and atomic model publication address only part of the risk. | A low anomaly score does not establish that training data came from the owner. App-private storage and disabled backups do not prove application-layer Room encryption; atomic replacement is not an immutable historical rollback archive. (§4.6; E6-01–03, E9-05–08; BR-10/15) |
| **A7 — Accountability and escalation** | FAIR records 12 risks; RACI assigns 14 decisions; seven triggers define escalation. The financial estimates mix EUR prose and dollar headers and lack empirical calibration. Jorge Cardona is the only real contributor. | Academic role names do not prove independent reviewers, staffed security functions, signed risk acceptance or 24/7 coverage. Distinguish containment, suspension and restart authority. (§4.7; E7-01; BR-05/07/11) |
| **A8 — Regulatory conformity and evidence** | The historical ten-obligation map and five evidence gaps are consolidated into the 22-row matrix. Existing code and reports improve the evidence base, but oversight, accuracy/robustness, logging, DPIA and operational monitoring remain incomplete. | No row is declared Met. Code inspection, a plan and operational proof have different evidential strength. Legal applicability and evaluator access remain unresolved. (§4.8; E8-01; BR-01–06/12/14) |
| **A9 — Monitoring and incident response** | A ten-signal monitoring/response plan proposes thresholds, severity, owners and notification decisions. It explicitly does not demonstrate centralized telemetry, staffed on-call response or an exercised monitoring service. | Reviewing anomalies alone cannot estimate owner FPR: representative legitimate windows are needed. Preliminary device/resource reports do not establish production readiness or close incident-response gaps. (§4.9; E9-01–04; BR-02/05/15/18) |

## 3. Numbers worth knowing for the defense

### Historical HMOG: contextual errors, not current Android accuracy

Protocol: scikit-learn Isolation Forest, ten-second windows, 29 features, contamination 0.05, seed 42, 100 owner models and random 70/30 window splits without a temporal holdout. Reported rates are macro averages by owner; adjacent windows may overstate generalization.

| HMOG result | Finding |
|---|---|
| Baseline global owner FPR / intruder TPR | **4.98% / 14.22%**; global AUC **0.7019** |
| Baseline owner FPR: writing vs map | **1.59% vs 12.27%**: **10.68 percentage-point** task gap |
| After task-specific thresholds | Aggregate task FPR gap **0.66 points**, but **42% of owners** still exceed a five-point individual task gap (previously 90%) |
| Security/usability trade-off | Map FPR improves **12.27% → 5.85%**, while map TPR falls **21.54% → 12.02%**; writing FPR worsens **1.59% → 5.19%** |

The chosen fairness objective reduces contextual owner false-alert differences; it does not simultaneously establish equal intruder detection. Protected-group fairness was not measured. The proposed monitor requires at least 30 confirmed legitimate windows per context and investigation of a gap above five points, at every fit and at least weekly. It is **not operational**. (§4.4; E4-01–03)

### Android pilot and later verification: keep claims separate

| Evidence | What it supports | What it does not support |
|---|---|---|
| Three non-owner sessions: **5/43** historical participant-window alerts vs **1/33** strict-interior alerts | Descriptive alert fractions of **11.6% vs 3.0%** reveal sensitivity to handoff boundaries. | Validated TPR, stable detection accuracy, independent replication or time-to-detection. |
| Retrospectively declared-owner control: **8/420 = 1.90%** | A descriptive owner alert fraction; zero-margin sensitivity is 10/427 = 2.34%. | Independently verified population FPR or strong ground truth. |
| Identical exported forests: maximum reported scoring deviation **3.07e-12** | Narrow Kotlin/scikit-learn scoring parity, including 848 per-tree path lengths. | Equal training, extractor behavior, calibration or authentication quality; exact split-threshold equality is excluded. |
| CPU/memory comparisons and one enabled/disabled battery pair | Preliminary resource observations; battery contrast approximately **+0.6 percentage points/hour**. | Isolated service energy cost, sustained efficiency, replicated battery impact or projected autonomy. |

The pilot/demo used **schema 1.1.0 with gravity**; updated code uses **schema 1.2.0 with linear acceleration**. The dossier records installation/re-enrollment as deferred. Do not silently transfer pilot conclusions to the new signal contract or claim that the correction improved detection. (§§2.2, 4.4, 4.9; E9-02–04/12/13)

## 4. Priority gaps and what would close them

These are dossier closure requirements, not tasks completed by this summary. Dates are proposed/inherited targets, not signed commitments.

| Gap group | Required evidence / action | Proposed owner and timing |
|---|---|---|
| **BR-01/03 — Oversight and audit trail** | Verified review channel and case audit; link decisions to model generation, known context/quality and reviewer reasons. | AI Officer / Compliance / Platform; before production. |
| **BR-02/15/17 — Model validity and provenance** | Representative labels, contextual monitoring, independent held-out evaluation, fit provenance and verification of remaining training/extractor/field differences. | Data Science / Platform; before production; contextual monitor target 2027-01-15. |
| **BR-04/06/08 — Privacy and legal scope** | Reassess motion-only DPIA need/proportionality, lawful basis and secondary users; preserve valid consent records where relied on; verify HMOG use and obtain qualified legal applicability review. | Compliance; before production/distribution; DPIA target 2026-12-15. |
| **BR-09/10 — Retention and security** | Reconcile documentation with persisted data; approve/test deletion periods and stopped-app limits; verify storage protection and robustness in an authorized isolated environment. | Platform / Compliance / CISO / Data Science; before production. |
| **BR-05/07/11/14 — Operational governance** | Assign real capacity, exercise containment/suspension, ratify FAIR currency and assumptions, record decisions and assess missing provider/deployer management requirements. | AI Officer / Compliance / Business Risk; before production. |
| **BR-12 — Submission access** | Identify exact submitted snapshots, verify evaluator read access and reconcile hashes. | Project owner; before final submission. This is a submission condition, not a current production blocker. |

Future locking requires separate safeguards and approval (**BR-13**); future provider adoption requires separate review (**BR-16**). Neither is a current implemented capability. **BR-19** separately requires an approved acceptable-use policy and an export-exception process for the current scope, owned by CISO and required before production (target 2026-12-01). The full 19-row register, including assurance/resource limits, remains authoritative in dossier §6.

## 5. Governance questions likely to matter in evaluation

1. **“What did the artifacts reveal beyond the working application?”** Context-dependent false alerts, a usability/detection trade-off, unverified training provenance, retention contradictions, incomplete privacy/oversight controls and operational-readiness gaps. Point to A2/A4/A6/A8, not just the demo.
2. **“Is this a reliable authentication system?”** Not established. It is a local motion-anomaly research implementation. The physical pilot has three non-owner sessions, retrospective labels and boundary-sensitive results. Native authentication must remain independent. (§4.4; E9-02)
3. **“Did the fairness mitigation solve bias?”** No. It reduced an aggregate task gap using known HMOG task labels, worsened some outcomes, and left 42% of owners above the individual gap target. It did not measure protected-group fairness. (§4.4; E4-03)
4. **“Why can retraining still be poisoned under STRICT?”** Both policies exclude confirmed INTRUDER data, but STRICT can admit unscored/non-alerting vectors without an OWNER label. Anomaly filtering is not identity attribution. (§4.6; E9-06/07)
5. **“Are data protected because everything is local?”** Local-only processing reduces remote exposure, but raw samples persist, score-log age cleanup is incomplete and application-layer database encryption is not demonstrated. (§4.2; E9-05/07/08)
6. **“Were the attacks and third-party models tested?”** The cited attack scenarios are design predictions; candidate-model figures are not executed validation. Kotlin scoring parity is a different, narrowly scoped reported verification. (§§4.3–4.6; E3-01/02, E6-02/03, E9-12)
7. **“Is it legally high-risk or compliant?”** Neither conclusion is established. High-risk treatment is a conservative academic hypothesis; applicability depends on actual purpose, role, jurisdiction and current law. NIST is voluntary guidance, and no ISO certification is claimed. (§2.3; BR-06)
8. **“Who actually accepts risk and responds to incidents?”** The document proposes accountable roles, but there is one real contributor, no demonstrated independent assurance or staffed 24/7 service, and approvals remain pending. (§4.7; BR-05/07/11)
9. **“Why does the matrix have zero Met rows?”** It evaluates evidence-backed operational readiness, not only the existence of documents or code. Partial progress is acknowledged without upgrading incomplete controls to compliant operation. (§3)
10. **“What deployment decision follows?”** Continue bounded research with appropriate consent and native Android access preserved; do not authorize unrestricted production until the blocking gaps have verifiable closure and approval. (§§1, 6)

## 6. How to use this perspective alongside the capstone rubric

- **Strengths to demonstrate:** explicit architecture and asset boundaries; an implemented local pipeline; reproducible historical metrics; recognition of fairness/security trade-offs; traceable evidence; honest limits and concrete closure requirements.
- **Claims to avoid:** “intruder detection is validated,” “bias is solved,” “STRICT guarantees owner-only training,” “local means encrypted/compliant,” “attacks were successfully blocked,” or “roles and plans prove operational readiness.”
- **Keep the rubrics distinct:** the [governance rubric](../artifacts/final/rubric.md) awards document integration, technical/regulatory accuracy, traceability, decision usefulness, honesty about limits and oral defense. The capstone rubric separately evaluates functionality, engineering, AI techniques and experimentation. Governance evidence complements those criteria; it does not replace model validation.
- **Defense narrative:** “The implementation works within a bounded research scope. The artifacts show where its evidence is strong, where it fails to support deployment claims, and what must be verified before expanding its authority.”

### Source consistency issues to acknowledge

The local dossier's cover/footer still say **v1.2**, while its history records **v1.3** for the 2026-12-01 A1 update. Annex B contains shared links, although surrounding text still describes shared URLs as pending. This summary does not infer missing uploads or successful access: **the exact submitted version and evaluator permissions still need reconciliation**. These are document-control/access observations, not new findings that the application's controls failed.
