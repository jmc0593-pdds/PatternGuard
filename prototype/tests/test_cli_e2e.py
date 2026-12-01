"""End-to-end CLI coverage for the session-based validation runner.

Synthetic sessions replace HMOG via monkeypatched ``loader.iter_sessions_lazy``;
the rest of the pipeline (extraction, partition, calibration selection,
contract export, subgroup reports, test scoring) runs unmodified.
"""

import json

import numpy as np
import pandas as pd
import pytest

from src import loader, run

SUBJECTS = ("a", "b")
SESSIONS_PER_SUBJECT = 24
WINDOW_MS = 10_000


def _accel(offset=0.0, scale=0.3, seconds=50):
    """Sensor DataFrame spanning `seconds` at 10 Hz — 4 valid vectors per 10 s window."""
    n = seconds * 10
    t = np.arange(n) * 100.0
    return pd.DataFrame({
        "timestamp": t,
        "x": offset + np.sin(t / 1500.0) * scale,
        "y": np.cos(t / 1700.0) * scale,
        "z": np.sin(t / 1900.0) * scale,
    })


def _sessions(test_scale=0.3):
    """48 synthetic sessions; `test_scale` varies only test-partition data."""
    for subject in SUBJECTS:
        offset = 0.0 if subject == "a" else 40.0
        for n in range(1, SESSIONS_PER_SUBJECT + 1):
            task = ("reading", "writing", "map")[((n - 1) % 6) // 2]
            context = "sit" if n % 2 else "walk"
            # Within each (task, context) block the sessions sort to
            # [train, train, calibration, test]; the test repetition is the
            # 4th, which for this numbering lands on sessions 19–24.
            scale = test_scale if n > 18 else 0.3
            yield loader.SessionData(
                loader.SessionId(subject, f"{subject}_session_{n}", str(n), context),
                pd.DataFrame(columns=["timestamp", "action", "x", "y",
                                      "pressure", "size", "pointer_id"]),
                _accel(offset=offset, scale=scale),
                pd.DataFrame(columns=["timestamp", "x", "y", "z"]),
            )


def _run_main(data_dir, out_dir, test_scale=0.3, monkeypatch=None):
    monkeypatch.setattr(loader, "iter_sessions_lazy",
                        lambda *a, **kw: _sessions(test_scale))
    return run.main([
        "--data-dir", str(data_dir),
        "--out-dir", str(out_dir),
        "--window-sizes", str(WINDOW_MS),
        "--feature-sets", "sensor_only",
        "--no-cache",
    ])


def test_cli_end_to_end_produces_complete_run(tmp_path, monkeypatch):
    data_dir = tmp_path / "data"
    data_dir.mkdir()
    out = tmp_path / "run"

    assert _run_main(data_dir, out, monkeypatch=monkeypatch) == 0

    manifest = json.loads((out / "manifest.json").read_text())
    assert manifest["status"] == "complete"
    assert manifest["n_owners"] == 2

    selection = json.loads((out / "selection.json").read_text())
    assert selection["test_used"] is False
    assert selection["winner"]["window_ms"] == WINDOW_MS
    assert selection["winner"]["feature_set"] == "sensor_only"

    contract = json.loads((out / "model_contract.json").read_text())
    assert contract["model_input"]["vector_length"] == 16
    assert contract["model_input"]["feature_set"] == "sensor_only"
    assert len(contract["thresholds_by_owner"]) == 2

    for name in ("coverage.csv", "session_split.csv", "excluded_sessions.csv",
                 "calibration_comparison.csv", "feature_importance.csv",
                 "test_per_owner.csv", "test_summary.csv", "test_gaps.json",
                 "test_report.md", "test_session_diagnostics.csv",
                 "test_session_summary.csv", "session_coverage_10000.json"):
        path = out / name
        assert path.is_file() and path.stat().st_size > 0, name

    split = pd.read_csv(out / "session_split.csv", dtype={"subject": str})
    assert split.groupby("subject").partition.value_counts().unstack().eq(
        {"train": 12, "calibration": 6, "test": 6}).all().all()

    importance = pd.read_csv(out / "feature_importance.csv")
    assert np.isfinite(importance[["importance_mean", "importance_std"]].to_numpy()).all()

    # Offset subjects produce above-chance scores; exact values are a
    # synthetic artifact, not a model-quality claim.
    test_summary = pd.read_csv(out / "test_summary.csv")
    global_row = test_summary[test_summary.axis == "global"]
    assert (global_row.auc > 0.5).all()


def test_selection_is_deterministic_and_test_data_independent(tmp_path, monkeypatch):
    data_dir = tmp_path / "data"
    data_dir.mkdir()
    out1, out2 = tmp_path / "run1", tmp_path / "run2"

    _run_main(data_dir, out1, test_scale=0.3, monkeypatch=monkeypatch)
    _run_main(data_dir, out2, test_scale=3.0, monkeypatch=monkeypatch)

    sel1 = json.loads((out1 / "selection.json").read_text())["winner"]
    sel2 = json.loads((out2 / "selection.json").read_text())["winner"]
    assert sel1 == sel2

    contract1 = json.loads((out1 / "model_contract.json").read_text())
    contract2 = json.loads((out2 / "model_contract.json").read_text())
    assert contract1["thresholds_by_owner"] == contract2["thresholds_by_owner"]


def test_nonempty_output_directory_is_rejected(tmp_path, monkeypatch):
    data_dir = tmp_path / "data"
    data_dir.mkdir()
    out = tmp_path / "run"
    out.mkdir()
    (out / "stale.txt").write_text("previous output")

    with pytest.raises(SystemExit):
        _run_main(data_dir, out, monkeypatch=monkeypatch)
