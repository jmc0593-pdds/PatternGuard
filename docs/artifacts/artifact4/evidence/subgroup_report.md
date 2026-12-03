# Subgroup report (window=10000 ms, set=full, contamination=0.05, seed=42)

Operating point: deployed threshold (decision_function < 0). Macro average over owner models; CI95 = 1.96*SE across owners.

| mitigation | axis | level | n_owners | n_owner_test | n_intruder | owner_fpr | owner_fpr_ci95 | owner_fpr_pooled | intruder_tpr | intruder_tpr_ci95 | intruder_tpr_pooled | auc | auc_ci95 |
|---|---|---|---|---|---|---|---|---|---|---|---|---|---|
| none | global | all | 100 | 37658 | 12427074 | 0.0498 | 0.0028 | 0.0503 | 0.1422 | 0.0174 | 0.1421 | 0.7019 | 0.0137 |
| none | context | sit | 100 | 18317 | 6028803 | 0.0420 | 0.0036 | 0.0418 | 0.1098 | 0.0121 | 0.1097 | 0.6978 | 0.0151 |
| none | context | walk | 100 | 19341 | 6398271 | 0.0573 | 0.0042 | 0.0583 | 0.1728 | 0.0237 | 0.1727 | 0.7071 | 0.0170 |
| none | task | map | 100 | 9628 | 3192849 | 0.1227 | 0.0103 | 0.1209 | 0.2154 | 0.0201 | 0.2153 | 0.6403 | 0.0203 |
| none | task | reading | 100 | 11136 | 3683889 | 0.0408 | 0.0055 | 0.0394 | 0.0756 | 0.0137 | 0.0755 | 0.6766 | 0.0194 |
| none | task | writing | 100 | 16894 | 5550336 | 0.0159 | 0.0031 | 0.0172 | 0.1444 | 0.0200 | 0.1443 | 0.7686 | 0.0205 |
| task | global | all | 100 | 37658 | 12427074 | 0.0547 | 0.0028 | 0.0547 | 0.1951 | 0.0155 | 0.1950 | 0.7019 | 0.0137 |
| task | context | sit | 100 | 18317 | 6028803 | 0.0431 | 0.0034 | 0.0424 | 0.1572 | 0.0113 | 0.1572 | 0.6978 | 0.0151 |
| task | context | walk | 100 | 19341 | 6398271 | 0.0656 | 0.0047 | 0.0663 | 0.2308 | 0.0219 | 0.2307 | 0.7071 | 0.0170 |
| task | task | map | 100 | 9628 | 3192849 | 0.0585 | 0.0057 | 0.0573 | 0.1202 | 0.0164 | 0.1201 | 0.6403 | 0.0203 |
| task | task | reading | 100 | 11136 | 3683889 | 0.0554 | 0.0052 | 0.0557 | 0.1301 | 0.0200 | 0.1300 | 0.6766 | 0.0194 |
| task | task | writing | 100 | 16894 | 5550336 | 0.0519 | 0.0051 | 0.0525 | 0.2814 | 0.0224 | 0.2813 | 0.7686 | 0.0205 |
| context | global | all | 100 | 37658 | 12427074 | 0.0517 | 0.0028 | 0.0519 | 0.1475 | 0.0179 | 0.1474 | 0.7019 | 0.0137 |
| context | context | sit | 100 | 18317 | 6028803 | 0.0508 | 0.0040 | 0.0514 | 0.1390 | 0.0182 | 0.1389 | 0.6978 | 0.0151 |
| context | context | walk | 100 | 19341 | 6398271 | 0.0526 | 0.0039 | 0.0524 | 0.1554 | 0.0209 | 0.1554 | 0.7071 | 0.0170 |
| context | task | map | 100 | 9628 | 3192849 | 0.1269 | 0.0108 | 0.1246 | 0.2230 | 0.0210 | 0.2229 | 0.6403 | 0.0203 |
| context | task | reading | 100 | 11136 | 3683889 | 0.0418 | 0.0054 | 0.0402 | 0.0786 | 0.0144 | 0.0786 | 0.6766 | 0.0194 |
| context | task | writing | 100 | 16894 | 5550336 | 0.0172 | 0.0033 | 0.0182 | 0.1497 | 0.0204 | 0.1496 | 0.7686 | 0.0205 |

## Gaps

### mitigation=none
- n_owners_both_contexts: 100
- mean_walk_minus_sit_fpr: 0.015338406188399677
- mean_abs_context_gap: 0.025634386904859027
- share_owners_context_gap_gt_threshold: 0.12
- n_owners_all_tasks: 100
- mean_task_gap_max_min: 0.11211622977212979
- share_owners_task_gap_gt_threshold: 0.9
- threshold: 0.05

### mitigation=task
- n_owners_both_contexts: 100
- mean_walk_minus_sit_fpr: 0.0225091429861773
- mean_abs_context_gap: 0.030944764584441526
- share_owners_context_gap_gt_threshold: 0.2
- n_owners_all_tasks: 100
- mean_task_gap_max_min: 0.04665131579216781
- share_owners_task_gap_gt_threshold: 0.42
- threshold: 0.05

### mitigation=context
- n_owners_both_contexts: 100
- mean_walk_minus_sit_fpr: 0.0017523281825126413
- mean_abs_context_gap: 0.021296126253244382
- share_owners_context_gap_gt_threshold: 0.06
- n_owners_all_tasks: 100
- mean_task_gap_max_min: 0.11609042265374216
- share_owners_task_gap_gt_threshold: 0.9
- threshold: 0.05
