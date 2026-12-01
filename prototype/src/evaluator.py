"""Isolation Forest evaluation under the session-balanced protocol (v2).

Sessions are partitioned per subject into disjoint train/calibration/test
blocks; owner thresholds are calibrated on owner calibration scores only and
the frozen selection is evaluated once on reserved test sessions. The older
70/30 per-vector protocol was retired on 2026-11-30; historical results under
it live in top-level ``output/`` artifacts and are not comparable.
"""

from __future__ import annotations

from dataclasses import dataclass

import numpy as np
import pandas as pd
from sklearn.ensemble import IsolationForest
from sklearn.metrics import roc_auc_score


PROTOCOL_VERSION = "session-balanced-v2"
OPERATING_POINTS = {"fpr_01": 0.01, "fpr_05": 0.05}


@dataclass
class OwnerModel:
    model: IsolationForest
    thresholds: dict[str, float]
    group_thresholds: dict


def session_partition(inventory: pd.DataFrame) -> tuple[pd.DataFrame, pd.DataFrame]:
    required = {"subject", "session", "task", "context"}
    if not required.issubset(inventory):
        raise ValueError(f"Missing session fields: {required - set(inventory.columns)}")
    rows, excluded = [], []
    expected = {(t, c) for t in ("reading", "writing", "map") for c in ("sit", "walk")}
    for owner, group in inventory.groupby("subject", sort=True):
        try:
            valid = len(group) == 24 and group.session.nunique() == 24
            valid &= set(zip(group.task, group.context)) == expected
            numbered = group.assign(repetition_order=group.session.str.rsplit("_", n=1).str[-1].astype(int))
            valid &= numbered.repetition_order.nunique() == 24
            valid &= numbered.groupby(["task", "context"]).size().eq(4).all()
        except (ValueError, TypeError):
            valid = False
        if not valid:
            excluded.append({"subject": owner, "reason": "requires 24 distinct sessions, four per known task/context"})
            continue
        for _, block in numbered.groupby(["task", "context"], sort=True):
            block = block.sort_values("repetition_order").copy()
            block["partition"] = ["train", "train", "calibration", "test"]
            rows.append(block)
    columns = list(inventory.columns) + ["repetition_order", "partition"]
    return (pd.concat(rows, ignore_index=True) if rows else pd.DataFrame(columns=columns),
            pd.DataFrame(excluded, columns=["subject", "reason"]))


def calibrate_threshold(scores: np.ndarray, target_fpr: float) -> float:
    scores = np.asarray(scores)
    if not len(scores) or not np.isfinite(scores).all() or not 0 < target_fpr < 1:
        raise ValueError("Calibration requires finite owner scores and a target between zero and one")
    return float(np.quantile(scores, 1 - target_fpr, method="higher"))


def binary_auc(owner_scores: np.ndarray, intruder_scores: np.ndarray) -> float | None:
    if not len(owner_scores) or not len(intruder_scores):
        return None
    return float(roc_auc_score(np.r_[np.zeros(len(owner_scores)), np.ones(len(intruder_scores))],
                               np.r_[owner_scores, intruder_scores]))


def fit_owners(X: np.ndarray, meta: pd.DataFrame, contamination=0.05,
               random_state=42) -> dict[str, OwnerModel]:
    if len(X) != len(meta) or not np.isfinite(X).all():
        raise ValueError("Feature rows must match metadata and be finite")
    fitted = {}
    for owner in sorted(meta.subject.unique()):
        own = meta.subject.to_numpy() == owner
        tr = own & meta.partition.eq("train").to_numpy()
        ca = own & meta.partition.eq("calibration").to_numpy()
        if tr.sum() < 20 or ca.sum() < 20:
            raise ValueError(f"Insufficient training/calibration observations for {owner}")
        model = IsolationForest(contamination=contamination, random_state=random_state).fit(X[tr])
        scores = -model.decision_function(X[ca])
        thresholds = {name: calibrate_threshold(scores, target) for name, target in OPERATING_POINTS.items()}
        thresholds["native"] = 0.0
        grouped = {}
        for axis in ("task", "context"):
            labels = meta.loc[ca, axis].to_numpy()
            for level in sorted(set(labels)):
                selected = labels == level
                if selected.sum() >= 20:
                    grouped[(axis, level)] = {
                        name: calibrate_threshold(scores[selected], target)
                        for name, target in OPERATING_POINTS.items()}
        fitted[owner] = OwnerModel(model, thresholds, grouped)
    return fitted


def score_owners(fitted: dict[str, OwnerModel], X: np.ndarray, meta: pd.DataFrame,
                 partition: str, mitigations=("none",)) -> pd.DataFrame:
    if partition not in ("calibration", "test"):
        raise ValueError("Evaluation partition must be calibration or test")
    if not set(mitigations).issubset({"none", "task", "context"}):
        raise ValueError("Unknown mitigation")
    selected = meta.partition.eq(partition).to_numpy()
    frame, vectors = meta.loc[selected].reset_index(drop=True), X[selected]
    rows = []
    for owner, fitted_owner in fitted.items():
        scores = -fitted_owner.model.decision_function(vectors)
        own = frame.subject.eq(owner).to_numpy()
        groups = [("global", "all", np.ones(len(frame), dtype=bool))]
        for axis in ("task", "context"):
            groups += [(axis, level, frame[axis].eq(level).to_numpy())
                       for level in sorted(frame[axis].unique()) if level]
        for mitigation in mitigations:
            for point, threshold in fitted_owner.thresholds.items():
                if mitigation != "none" and point == "native":
                    continue
                thresholds = np.full(len(frame), threshold)
                if mitigation != "none":
                    thresholds = np.array([
                        fitted_owner.group_thresholds.get((mitigation, level), {}).get(point, threshold)
                        for level in frame[mitigation]])
                flagged = scores > thresholds
                for axis, level, mask in groups:
                    a, b = own & mask, ~own & mask
                    if not a.any() or not b.any():
                        continue
                    rows.append({"owner": owner, "partition": partition,
                        "mitigation": mitigation, "operating_point": point,
                        "axis": axis, "level": level, "n_owner": int(a.sum()),
                        "n_intruder_evaluations": int(b.sum()), "fp": int(flagged[a].sum()),
                        "tp": int(flagged[b].sum()), "owner_fpr": float(flagged[a].mean()),
                        "intruder_tpr": float(flagged[b].mean()), "auc": binary_auc(scores[a], scores[b])})
    return pd.DataFrame(rows)


def bootstrap_ci(values: np.ndarray, seed=42, draws=1000) -> tuple[float, float]:
    values = np.asarray(values, dtype=float)
    values = values[np.isfinite(values)]
    if not len(values):
        raise ValueError("Bootstrap requires observations")
    rng = np.random.default_rng(seed)
    means = values[rng.integers(0, len(values), size=(draws, len(values)))].mean(axis=1)
    return tuple(float(v) for v in np.quantile(means, [0.025, 0.975]))


def summarize_scores(rows: pd.DataFrame, seed=42) -> pd.DataFrame:
    output = []
    keys = ["partition", "mitigation", "operating_point", "axis", "level"]
    for key, group in rows.groupby(keys, sort=True):
        row = dict(zip(keys, key))
        row.update(n_owners=len(group), n_owner=int(group.n_owner.sum()),
                   n_intruder_evaluations=int(group.n_intruder_evaluations.sum()),
                   owner_fpr_pooled=float(group.fp.sum() / group.n_owner.sum()),
                   intruder_tpr_pooled=float(group.tp.sum() / group.n_intruder_evaluations.sum()))
        for metric in ("owner_fpr", "intruder_tpr", "auc"):
            row[metric] = float(group[metric].mean())
            row[f"{metric}_ci95_low"], row[f"{metric}_ci95_high"] = bootstrap_ci(group[metric], seed)
            row[f"{metric}_p10"], row[f"{metric}_p50"], row[f"{metric}_p90"] = (
                float(v) for v in group[metric].quantile([0.1, 0.5, 0.9]))
        output.append(row)
    return pd.DataFrame(output)


def session_diagnostics(fitted: dict[str, OwnerModel], X: np.ndarray,
                        meta: pd.DataFrame, point="fpr_05") -> pd.DataFrame:
    mask = meta.partition.eq("test").to_numpy()
    frame = meta.loc[mask].reset_index(drop=True)
    rows = []
    for owner, fitted_owner in fitted.items():
        scores = -fitted_owner.model.decision_function(X[mask])
        flags = scores > fitted_owner.thresholds[point]
        for (subject, session), group in frame.groupby(["subject", "session"], sort=True):
            indices = group.index.to_numpy()
            ends = group.window_end_ms.to_numpy()
            detected = ends[flags[indices]]
            rows.append({"owner": owner, "subject": subject, "session": session,
                "role": "owner" if subject == owner else "intruder", "operating_point": point,
                "n_windows": len(group), "alerted": bool(len(detected)),
                "first_alert_ms": float(detected.min()) if len(detected) else None,
                "observed_until_ms": float(ends.max()), "censored": not bool(len(detected)),
                "observed_window_ms": float((group.window_end_ms - group.window_start_ms).sum())})
    return pd.DataFrame(rows)
