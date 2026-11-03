import numpy as np
import pandas as pd
import pytest

from src import evaluator


def inventory(subjects=("a", "b")):
    return pd.DataFrame([
        {"subject": s, "session": f"{s}_session_{n}",
         "task": ("reading", "writing", "map")[((n - 1) % 6) // 2],
         "context": "sit" if n % 2 else "walk"}
        for s in subjects for n in range(1, 25)
    ])


def synthetic():
    meta, excluded = evaluator.session_partition(inventory())
    assert excluded.empty
    meta = meta.loc[meta.index.repeat(6)].reset_index(drop=True)
    meta["window_start_ms"] = np.tile(np.arange(6) * 10000, 48)
    meta["window_end_ms"] = meta.window_start_ms + 10000
    rng = np.random.default_rng(19)
    X = rng.normal(size=(len(meta), 3)) + (meta.subject == "b").to_numpy()[:, None] * 4
    return X, meta


def test_partition_is_session_disjoint_balanced_and_numeric():
    split, excluded = evaluator.session_partition(inventory().sample(frac=1, random_state=7))
    assert excluded.empty
    for _, group in split.groupby("subject"):
        assert group.partition.value_counts().to_dict() == {"train": 12, "calibration": 6, "test": 6}
        assert group.session.nunique() == 24
        assert group[group.session.str.endswith("_10")].partition.iloc[0] == "train"
        assert group[group.session.str.endswith("_16")].partition.iloc[0] == "calibration"
    for _, group in split.groupby(["subject", "task", "context"]):
        assert group.partition.tolist() == ["train", "train", "calibration", "test"]


def test_incomplete_subject_is_explicitly_excluded():
    data = inventory()
    data = data[~((data.subject == "a") & data.session.str.endswith("_24"))]
    split, excluded = evaluator.session_partition(data)
    assert set(split.subject) == {"b"}
    assert excluded.subject.tolist() == ["a"]


def test_threshold_ties_and_invalid_calibration():
    assert evaluator.calibrate_threshold(np.ones(100), 0.05) == 1
    assert not (np.ones(100) > 1).any()
    with pytest.raises(ValueError):
        evaluator.calibrate_threshold(np.array([]), 0.05)
    with pytest.raises(ValueError):
        evaluator.calibrate_threshold(np.array([np.nan]), 0.05)


def test_test_data_cannot_change_development_or_thresholds():
    X, meta = synthetic()
    first = evaluator.fit_owners(X, meta)
    a = evaluator.score_owners(first, X, meta, "calibration")
    changed = X.copy()
    changed[meta.partition == "test"] = 1e6
    second = evaluator.fit_owners(changed, meta)
    b = evaluator.score_owners(second, changed, meta, "calibration")
    pd.testing.assert_frame_equal(a, b)
    for owner in first:
        assert first[owner].thresholds == second[owner].thresholds
    assert a.auc.mean() > 0.8
    assert a.loc[a.operating_point == "fpr_05", "intruder_tpr"].mean() > 0.5


def test_bootstrap_is_repeatable_and_single_class_auc_explicit():
    lo, hi = evaluator.bootstrap_ci(np.array([0.1, 0.2, 0.5]), 42)
    assert (lo, hi) == evaluator.bootstrap_ci(np.array([0.1, 0.2, 0.5]), 42)
    assert lo <= 0.2 <= hi
    assert evaluator.binary_auc(np.array([0.1]), np.array([])) is None


def test_sequential_diagnostics_keep_undetected_sessions():
    X, meta = synthetic()
    fit = evaluator.fit_owners(X, meta)
    for value in fit.values():
        value.thresholds["fpr_05"] = 1e9
    sessions = evaluator.session_diagnostics(fit, X, meta)
    assert not sessions.alerted.any()
    assert sessions.censored.all()
    assert sessions.first_alert_ms.isna().all()
    assert (sessions.observed_until_ms == 60000).all()


def test_invalid_partition_is_not_silently_reassigned():
    data = inventory()
    data.loc[0, "context"] = ""
    split, excluded = evaluator.session_partition(data)
    assert set(split.subject) == {"b"}
    assert excluded.subject.tolist() == ["a"]
