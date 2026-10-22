"""Isolation Forest evaluation per the prototype methodology.

For each owner subject: train on 70 % of the owner's vectors, score the
remaining 30 % plus all intruder vectors, and report ROC AUC plus the
false positive rate at a 5 % intruder-detection working point.
"""

from __future__ import annotations

from dataclasses import dataclass

import numpy as np
import pandas as pd
from sklearn.ensemble import IsolationForest
from sklearn.metrics import roc_auc_score


@dataclass
class SubjectResult:
    subject_id: str
    auc: float
    fpr_5pct: float
    n_owner_train: int
    n_owner_test: int
    n_intruder: int


def evaluate_subject(owner_vectors: np.ndarray,
                     intruder_vectors: np.ndarray,
                     contamination: float = 0.05,
                     random_state: int = 42) -> SubjectResult | None:
    """Train/score one owner-vs-rest evaluation.

    Returns None when there is too little data to evaluate.
    """
    n_owner = len(owner_vectors)
    if n_owner < 4 or len(intruder_vectors) == 0:
        return None

    rng = np.random.default_rng(random_state)
    perm = rng.permutation(n_owner)
    n_train = max(1, int(round(n_owner * 0.7)))
    train_idx, test_idx = perm[:n_train], perm[n_train:]
    if len(test_idx) == 0:
        test_idx = perm[n_train - 1:]
    owner_train = owner_vectors[train_idx]
    owner_test = owner_vectors[test_idx]

    model = IsolationForest(contamination=contamination, random_state=random_state)
    model.fit(owner_train)

    owner_scores = -model.decision_function(owner_test)
    intruder_scores = -model.decision_function(intruder_vectors)

    y_true = np.concatenate([np.zeros(len(owner_scores)), np.ones(len(intruder_scores))])
    y_score = np.concatenate([owner_scores, intruder_scores])
    auc = float(roc_auc_score(y_true, y_score))

    # Working point: threshold that flags 5 % of intruders (95th percentile
    # of the intruder score distribution -> intruder detection rate 5 %).
    threshold = np.quantile(intruder_scores, 0.95)
    fpr_5pct = float(np.mean(owner_scores >= threshold))

    return SubjectResult(
        subject_id="",
        auc=auc,
        fpr_5pct=fpr_5pct,
        n_owner_train=len(owner_train),
        n_owner_test=len(owner_test),
        n_intruder=len(intruder_vectors),
    )


def evaluate_all(vectors_by_subject: dict[str, np.ndarray],
                 contamination: float = 0.05,
                 random_state: int = 42) -> tuple[pd.DataFrame, dict]:
    """Evaluate every subject as owner against all others as intruders.

    Returns (per-subject DataFrame, aggregate metrics dict).
    """
    rows: list[dict] = []
    subjects = sorted(vectors_by_subject)
    for subject in subjects:
        owner = vectors_by_subject[subject]
        intruders = np.vstack([
            vectors_by_subject[s] for s in subjects
            if s != subject and len(vectors_by_subject[s])
        ]) if any(len(vectors_by_subject[s]) for s in subjects if s != subject) else np.empty((0, owner.shape[1]))

        res = evaluate_subject(owner, intruders, contamination, random_state)
        if res is None:
            continue
        res.subject_id = subject
        rows.append({
            "subject_id": res.subject_id,
            "auc": res.auc,
            "fpr_5pct": res.fpr_5pct,
            "n_owner_train": res.n_owner_train,
            "n_owner_test": res.n_owner_test,
            "n_intruder": res.n_intruder,
        })

    df = pd.DataFrame(rows)
    if df.empty:
        return df, {"mean_auc": float("nan"), "std_auc": float("nan"),
                    "fpr_5pct": float("nan"), "n_subjects": 0}
    return df, {
        "mean_auc": float(df["auc"].mean()),
        "std_auc": float(df["auc"].std(ddof=0)),
        "fpr_5pct": float(df["fpr_5pct"].mean()),
        "n_subjects": int(len(df)),
    }
