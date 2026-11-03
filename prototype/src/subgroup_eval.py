"""Per-subgroup performance evaluation (Artifact 4, step 1).

Same protocol as ``evaluator.evaluate_subject`` (70/30 owner split, every
other subject is an intruder, Isolation Forest with contamination 0.05) but
every vector keeps its HMOG context labels so metrics can be reported per
subgroup instead of only globally:

* ``context``: sit | walk              (Activity.csv ``Gesture_scenario``)
* ``task``:    reading | writing | map (derived from ``TaskID``)

Operating point: the deployed threshold, i.e. ``decision_function < 0``
(equivalent to ``predict == -1``; flags ~5 % of the owner's training data).

Metrics per subgroup (macro-averaged over owner models):
* ``owner_fpr``   share of the owner's held-out vectors flagged as anomalous
                  (legitimate user wrongly alerted/locked)
* ``intruder_tpr`` share of other subjects' vectors flagged (intruder caught)
* ``auc``          owner-test vs intruder vectors from the same subgroup

Usage (from prototype/):

    python -m src.subgroup_eval --data-dir data/hmog --out-dir output
"""

from __future__ import annotations

import argparse
from pathlib import Path

import numpy as np
import pandas as pd
from sklearn.ensemble import IsolationForest
from sklearn.metrics import roc_auc_score

from . import aggregator, features, gesture_detector, loader

TASK_NAMES = {0: "reading", 1: "writing", 2: "map"}
MIN_GROUP_VECTORS = 5
MIN_TRAIN_FOR_THRESHOLD = 20


def task_type(task_id: str) -> str:
    try:
        return TASK_NAMES[((int(task_id) - 1) % 6) // 2]
    except (ValueError, KeyError):
        return ""


def build_labeled_vectors(data_dir: Path, window_ms: int, feature_set: str,
                          use_cache: bool = True):
    """Return (X, subject, context, task) arrays, one row per window."""
    cache = Path(data_dir) / "cache" / f"labeled_vectors_{window_ms}_{feature_set}.npz"
    if use_cache and cache.exists():
        z = np.load(cache)
        return z["X"], z["subj"], z["ctx"], z["task"]
    idx = features.FEATURE_SETS[feature_set]
    xs, subj, ctx, task = [], [], [], []
    for s in loader.iter_sessions_lazy(data_dir, use_cache=use_cache):
        det = gesture_detector.detect(s.touch)
        res = aggregator.build_vectors(s.touch, s.accel, s.gyro, det.gestures,
                                       window_size_ms=window_ms)
        if res.X.size == 0:
            continue
        n = len(res.X)
        xs.append(res.X[:, idx])
        subj += [s.session.subject_id] * n
        ctx += [s.session.scenario] * n
        task += [task_type(s.session.task_id)] * n
    out = np.vstack(xs), np.array(subj), np.array(ctx), np.array(task)
    if use_cache:
        np.savez(cache, X=out[0], subj=out[1], ctx=out[2], task=out[3])
    return out


def _thresholds(labels_tr, s_tr, contamination):
    """Per-level threshold: (1-contamination) quantile of the owner's own
    training scores in that level; levels with too little data keep 0.0
    (the global deployed threshold)."""
    return {lvl: float(np.quantile(s_tr[labels_tr == lvl], 1 - contamination))
            for lvl in set(labels_tr)
            if lvl and (labels_tr == lvl).sum() >= MIN_TRAIN_FOR_THRESHOLD}


def evaluate(X, subj, ctx, task, contamination=0.05, random_state=42,
             mitigation=None):
    """Return a long DataFrame: one row per (owner, axis, level).

    ``mitigation`` None keeps one global threshold; "task" / "context" use a
    per-level threshold calibrated on the owner's training vectors, applied
    to every vector using that vector's own label (oracle context)."""
    lab = {"task": task, "context": ctx}.get(mitigation)
    rows = []
    for owner in sorted(set(subj)):
        own_idx = np.flatnonzero(subj == owner)
        oth_idx = np.flatnonzero(subj != owner)
        if len(own_idx) < 4 or len(oth_idx) == 0:
            continue
        rng = np.random.default_rng(random_state)
        perm = rng.permutation(len(own_idx))
        n_train = max(1, int(round(len(own_idx) * 0.7)))
        tr, te = own_idx[perm[:n_train]], own_idx[perm[n_train:]]
        model = IsolationForest(contamination=contamination,
                                random_state=random_state).fit(X[tr])
        d_te = -model.decision_function(X[te])
        d_ot = -model.decision_function(X[oth_idx])
        if lab is None:
            fl_te, fl_ot = d_te > 0, d_ot > 0
        else:
            thr = _thresholds(lab[tr], -model.decision_function(X[tr]), contamination)
            t_te = np.array([thr.get(l, 0.0) for l in lab[te]])
            t_ot = np.array([thr.get(l, 0.0) for l in lab[oth_idx]])
            fl_te, fl_ot = d_te > t_te, d_ot > t_ot

        groups = [("global", "all", np.ones(len(te), bool), np.ones(len(oth_idx), bool))]
        for axis, arr in (("context", ctx), ("task", task)):
            for level in sorted(set(arr)):
                if not level:
                    continue
                groups.append((axis, level, arr[te] == level, arr[oth_idx] == level))
        for axis, level, m_te, m_ot in groups:
            n_te, n_ot = int(m_te.sum()), int(m_ot.sum())
            if n_te < MIN_GROUP_VECTORS or n_ot == 0:
                continue
            y = np.r_[np.zeros(n_te), np.ones(n_ot)]
            auc = roc_auc_score(y, np.r_[d_te[m_te], d_ot[m_ot]])
            rows.append({"mitigation": mitigation or "none", "owner": owner, "axis": axis, "level": level,
                         "n_owner_test": n_te, "n_intruder": n_ot,
                         "fp": int(fl_te[m_te].sum()), "tp": int(fl_ot[m_ot].sum()),
                         "owner_fpr": fl_te[m_te].mean(),
                         "intruder_tpr": fl_ot[m_ot].mean(), "auc": auc})
    return pd.DataFrame(rows)


def summarize(per_owner: pd.DataFrame) -> pd.DataFrame:
    out = []
    for (mit, axis, level), g in per_owner.groupby(["mitigation", "axis", "level"], sort=False):
        k = len(g)
        se = lambda c: 1.96 * g[c].std(ddof=1) / np.sqrt(k) if k > 1 else np.nan
        out.append({
            "mitigation": mit, "axis": axis, "level": level, "n_owners": k,
            "n_owner_test": int(g.n_owner_test.sum()),
            "n_intruder": int(g.n_intruder.sum()),
            "owner_fpr": g.owner_fpr.mean(), "owner_fpr_ci95": se("owner_fpr"),
            "owner_fpr_pooled": g.fp.sum() / g.n_owner_test.sum(),
            "intruder_tpr": g.intruder_tpr.mean(), "intruder_tpr_ci95": se("intruder_tpr"),
            "intruder_tpr_pooled": g.tp.sum() / g.n_intruder.sum(),
            "auc": g.auc.mean(), "auc_ci95": se("auc"),
        })
    return pd.DataFrame(out)


def gap_summary(per_owner: pd.DataFrame, threshold: float = 0.05) -> dict:
    """Sit-vs-walk owner-FPR gap per owner (the proposed production metric)."""
    ctx = per_owner[per_owner.axis == "context"].pivot(
        index="owner", columns="level", values="owner_fpr").dropna()
    gap = (ctx["walk"] - ctx["sit"])
    task = per_owner[per_owner.axis == "task"].pivot(
        index="owner", columns="level", values="owner_fpr").dropna()
    tgap = task.max(axis=1) - task.min(axis=1)
    return {
        "n_owners_both_contexts": int(len(gap)),
        "mean_walk_minus_sit_fpr": float(gap.mean()),
        "mean_abs_context_gap": float(gap.abs().mean()),
        "share_owners_context_gap_gt_threshold": float((gap.abs() > threshold).mean()),
        "n_owners_all_tasks": int(len(tgap)),
        "mean_task_gap_max_min": float(tgap.mean()),
        "share_owners_task_gap_gt_threshold": float((tgap > threshold).mean()),
        "threshold": threshold,
    }


def _markdown_table(df: pd.DataFrame) -> str:
    fmt = lambda v: f"{v:.4f}" if isinstance(v, float) else str(v)
    head = "| " + " | ".join(df.columns) + " |"
    sep = "|" + "---|" * len(df.columns)
    body = ["| " + " | ".join(fmt(v) for v in r) + " |" for r in df.itertuples(index=False)]
    return "\n".join([head, sep, *body])


def _legacy_main(argv=None) -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--data-dir", type=Path, default=Path("data/hmog"))
    ap.add_argument("--out-dir", type=Path, default=Path("output"))
    ap.add_argument("--window-ms", type=int, default=10_000)
    ap.add_argument("--feature-set", default="full",
                    choices=list(features.FEATURE_SETS))
    ap.add_argument("--contamination", type=float, default=0.05)
    ap.add_argument("--random-state", type=int, default=42)
    args = ap.parse_args(argv)

    args.out_dir.mkdir(parents=True, exist_ok=True)
    X, subj, ctx, task = build_labeled_vectors(args.data_dir, args.window_ms,
                                               args.feature_set)
    print(f"{len(set(subj))} subjects, {len(X)} vectors, window={args.window_ms}ms, "
          f"set={args.feature_set}")
    per_owner = pd.concat([
        evaluate(X, subj, ctx, task, args.contamination, args.random_state, m)
        for m in (None, "task", "context")], ignore_index=True)
    per_owner.to_csv(args.out_dir / "subgroup_per_owner.csv", index=False)
    summary = summarize(per_owner)
    summary.to_csv(args.out_dir / "subgroup_report.csv", index=False)
    gaps = {m: gap_summary(per_owner[per_owner.mitigation == m])
            for m in per_owner.mitigation.unique()}

    lines = [f"# Subgroup report (window={args.window_ms} ms, set={args.feature_set}, "
             f"contamination={args.contamination}, seed={args.random_state})", "",
             "Operating point: deployed threshold (decision_function < 0). "
             "Macro average over owner models; CI95 = 1.96*SE across owners.", "",
             _markdown_table(summary), "", "## Gaps", ""]
    for m, g in gaps.items():
        lines += [f"### mitigation={m}"] + [f"- {k}: {v}" for k, v in g.items()] + [""]
    (args.out_dir / "subgroup_report.md").write_text("\n".join(lines), encoding="utf-8")
    print(summary.to_string(index=False))
    for m, g in gaps.items():
        print(m, g)
    return 0


def subgroup_gaps(rows: pd.DataFrame, seed=42) -> dict:
    from .evaluator import bootstrap_ci

    result = {}
    selected = rows[rows.operating_point == "fpr_05"]
    for mitigation, group in selected.groupby("mitigation"):
        metrics = {}
        for axis, levels in (("context", ["sit", "walk"]),
                             ("task", ["reading", "writing", "map"])):
            pivot = group[group.axis == axis].pivot(index="owner", columns="level", values="owner_fpr")
            if not set(levels).issubset(pivot.columns):
                metrics[axis] = {"status": "unavailable", "n_owners": 0}
                continue
            pivot = pivot[levels].dropna()
            if pivot.empty:
                metrics[axis] = {"status": "unavailable", "n_owners": 0}
                continue
            gaps = (pivot.walk - pivot.sit).abs() if axis == "context" else pivot.max(axis=1) - pivot.min(axis=1)
            low, high = bootstrap_ci(gaps.to_numpy(), seed)
            metrics[axis] = {"status": "available", "n_owners": len(gaps),
                             "mean_abs_gap": float(gaps.mean()), "ci95_low": low, "ci95_high": high,
                             "share_owners_gap_gt_005": float((gaps > 0.05).mean())}
            if axis == "context":
                metrics[axis]["mean_walk_minus_sit"] = float((pivot.walk - pivot.sit).mean())
        result[mitigation] = metrics
    return result


def write_reports(rows: pd.DataFrame, out: Path, seed=42):
    import json
    from .evaluator import summarize_scores

    if rows.empty or set(rows.partition) != {"test"}:
        raise ValueError("Final subgroup reports require test scores from the frozen winner")
    summary = summarize_scores(rows, seed)
    rows.to_csv(out / "test_per_owner.csv", index=False)
    summary.to_csv(out / "test_summary.csv", index=False)
    gaps = subgroup_gaps(rows, seed)
    (out / "test_gaps.json").write_text(json.dumps(gaps, indent=2, allow_nan=False), encoding="utf-8")
    columns = ["mitigation", "operating_point", "axis", "level", "n_owners", "owner_fpr", "intruder_tpr", "auc"]
    lines = ["# Reserved-session evaluation of the calibration-selected winner", "",
        "Thresholds use owner calibration only. Alerts: negative decision_function > threshold.",
        "Native is the training-derived threshold; fpr_01/fpr_05 are calibration targets, not guaranteed test rates.",
        "Counts of intruder evaluations reuse windows across owner models; they are not unique samples.",
        "Bootstrap resamples owner models, not windows; intervals remain approximate because intruders are shared.",
        "Task/context mitigations, when present, are oracle-label experiments, not a deployable classifier.", "",
        _markdown_table(summary[columns]), "", "## FPR gaps at fpr_05", "",
        "```json", json.dumps(gaps, indent=2), "```", "",
        "Sequential diagnostics use recorded window end times from session origin. Undetected sessions are censored.",
        "First-alert times are not estimates of real owner-to-intruder transitions or lockout policy behavior."]
    (out / "test_report.md").write_text("\n".join(lines), encoding="utf-8")
    return summary


def main(argv=None) -> int:
    import json

    ap = argparse.ArgumentParser(description="Regenerate winner subgroup reports from a completed validation run")
    ap.add_argument("--run-dir", type=Path, required=True)
    args = ap.parse_args(argv)
    manifest = json.loads((args.run_dir / "manifest.json").read_text(encoding="utf-8"))
    selection = json.loads((args.run_dir / "selection.json").read_text(encoding="utf-8"))
    if manifest.get("status") != "complete" or selection.get("test_used") is not False:
        ap.error("Requires a completed run with calibration-only selection")
    rows = pd.read_csv(args.run_dir / "test_per_owner.csv", dtype={"owner": str})
    write_reports(rows, args.run_dir, manifest["parameters"]["random_state"])
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
