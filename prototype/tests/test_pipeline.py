import json

import numpy as np
import pandas as pd
import pytest

from src import features, run, evaluator
from test_evaluator import synthetic


def test_sensor_only_has_no_touch_anchor():
    assert features.FEATURE_SETS["sensor_only"] == list(range(12, 28))
    assert 28 in features.FEATURE_SETS["motion_only"]


def test_contract_matches_selected_columns():
    spec = run.model_contract(30000, "sensor_only", {}, {"seed": 42})
    assert spec["extraction_schema"]["vector_length"] == 29
    assert spec["model_input"]["vector_length"] == 16
    assert spec["model_input"]["names"] == features.FEATURE_NAMES[12:28]
    assert spec["status"] != "frozen"
    json.dumps(spec, allow_nan=False)


def test_importance_requires_two_classes_and_returns_finite_values():
    X, meta = synthetic()
    fit = evaluator.fit_owners(X, meta)
    result = run.calibration_importance(fit, X, meta, ["a", "b", "c"], 42, repeats=2, max_owners=2)
    assert np.isfinite(result[["importance_mean", "importance_std"]].to_numpy()).all()
    one_subject = meta[meta.subject == "a"].reset_index(drop=True)
    with pytest.raises(ValueError):
        run.calibration_importance({"a": fit["a"]}, X[meta.subject == "a"], one_subject, ["a", "b", "c"], 42)


def test_selection_uses_development_and_deterministic_tie_break():
    rows = pd.DataFrame([
        {"window_ms": 10000, "feature_set": "full", "intruder_tpr": 0.5, "auc": 0.7, "vector_length": 29},
        {"window_ms": 30000, "feature_set": "sensor_only", "intruder_tpr": 0.5, "auc": 0.7, "vector_length": 16},
    ])
    assert run.select_configuration(rows)["feature_set"] == "sensor_only"


def test_cached_vectors_retain_session_identity_and_fingerprint(tmp_path, monkeypatch):
    from src import loader
    session = loader.SessionData(loader.SessionId("a", "a_session_1", "1", "sit"),
        pd.DataFrame(), pd.DataFrame({"timestamp": [0., 10000., 20000.], "x": [1., 1., 1.], "y": [0., 0., 0.], "z": [0., 0., 0.]}),
        pd.DataFrame())
    monkeypatch.setattr(loader, "iter_sessions_lazy", lambda *a, **kw: iter([session]))
    first = run.build_dataset(tmp_path, 10000, subjects=["a"])
    X, meta, inventory, provenance = first
    assert len(X) == 2
    assert meta.session.tolist() == ["a_session_1"] * 2
    assert inventory.n_partial_windows.iloc[0] == 1
    second = run.build_dataset(tmp_path, 10000, subjects=["a"])
    np.testing.assert_array_equal(X, second[0])
    pd.testing.assert_frame_equal(meta, second[1])
    assert provenance == second[3]


def _single_session(data_dir, calls):
    from src import loader
    def factory(*a, **kw):
        calls.append(1)
        return iter([loader.SessionData(
            loader.SessionId("a", "a_session_1", "1", "sit"),
            pd.DataFrame(),
            pd.DataFrame({"timestamp": [0., 10000., 20000.],
                          "x": [1., 1., 1.], "y": [0., 0., 0.], "z": [0., 0., 0.]}),
            pd.DataFrame())])
    return factory


def test_source_change_invalidates_vector_cache(tmp_path, monkeypatch):
    """A changed source archive fingerprint must force re-extraction, not reuse."""
    from src import loader
    archive = tmp_path / "a.zip"
    archive.write_bytes(b"v1")
    calls = []
    monkeypatch.setattr(loader, "iter_sessions_lazy", _single_session(tmp_path, calls))
    run.build_dataset(tmp_path, 10000)
    assert len(calls) == 1
    archive.write_bytes(b"v2-larger")
    run.build_dataset(tmp_path, 10000)
    assert len(calls) == 2


def test_corrupt_cache_metadata_raises_instead_of_silent_reuse(tmp_path, monkeypatch):
    from src import loader
    archive = tmp_path / "a.zip"
    archive.write_bytes(b"v1")
    calls = []
    monkeypatch.setattr(loader, "iter_sessions_lazy", _single_session(tmp_path, calls))
    run.build_dataset(tmp_path, 10000)
    fingerprint = run.dataset_fingerprint(tmp_path, 10000)["fingerprint"]
    cache = tmp_path / "cache" / "vectors_v2" / f"{fingerprint}.npz"
    np.savez_compressed(cache, X=np.zeros((1, 29)),
                        metadata=json.dumps({"provenance": {"forged": True}}))
    with pytest.raises(ValueError, match="provenance"):
        run.build_dataset(tmp_path, 10000)
    np.savez_compressed(cache, X=np.zeros((1, 29)), metadata="not-json{")
    with pytest.raises(Exception):
        run.build_dataset(tmp_path, 10000)
