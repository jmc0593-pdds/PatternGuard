"""End-to-end prototype runner.

Usage (from prototype/):

    python -m src.run --data-dir data/hmog --out-dir output

Pipeline: load HMOG -> detect gestures -> aggregate windows -> evaluate
Isolation Forest for each (window_size, feature_set) configuration ->
write window_comparison.csv, feature_importance.csv, frozen_schema.json.
"""

from __future__ import annotations

import argparse
import json
import shutil
import sys
from pathlib import Path

import numpy as np
import pandas as pd

from . import aggregator, evaluator, features, gesture_detector, loader

SPEC_PATH = Path(__file__).resolve().parents[1] / ".." / "docs" / "architecture" / \
    "window_statistics" / "feature_vector_spec.json"


def build_subject_vectors(sessions, window_size_ms: int
                          ) -> dict[str, np.ndarray]:
    """Aggregate full 29-column window vectors grouped by subject.

    Feature subsets are applied later as column slices — the vector itself
    is identical for every feature set. ``sessions`` may be any iterable of
    ``SessionData`` (lazy loading keeps only one subject's raw data in
    memory at a time).
    """
    per_subject: dict[str, list[np.ndarray]] = {}
    for s in sessions:
        det = gesture_detector.detect(s.touch)
        res = aggregator.build_vectors(
            s.touch, s.accel, s.gyro, det.gestures,
            window_size_ms=window_size_ms,
        )
        if res.X.size == 0:
            continue
        per_subject.setdefault(s.session.subject_id, []).append(res.X)
    return {k: np.vstack(v) for k, v in per_subject.items()}


def _legacy_main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description="PatternGuard prototype runner")
    parser.add_argument("--data-dir", type=Path, default=Path("data/hmog"))
    parser.add_argument("--out-dir", type=Path, default=Path("output"))
    parser.add_argument("--window-sizes", type=int, nargs="+",
                        default=[10_000, 15_000, 30_000])
    parser.add_argument("--feature-sets", nargs="+",
                        default=list(features.FEATURE_SETS.keys()),
                        choices=list(features.FEATURE_SETS.keys()))
    parser.add_argument("--contamination", type=float, default=0.05)
    parser.add_argument("--random-state", type=int, default=42)
    parser.add_argument("--subjects", nargs="+", default=None,
                        help="restrict to these subject IDs (zip file stems)")
    parser.add_argument("--no-cache", action="store_true",
                        help="skip the parsed-DataFrame pickle cache")
    args = parser.parse_args(argv)

    args.out_dir.mkdir(parents=True, exist_ok=True)
    rows = []
    best = None
    for window_ms in args.window_sizes:
        try:
            full_vectors = build_subject_vectors(
                loader.iter_sessions_lazy(args.data_dir, args.subjects,
                                          use_cache=not args.no_cache),
                window_ms)
        except FileNotFoundError as exc:
            print(f"error: {exc}", file=sys.stderr)
            return 2
        if not full_vectors:
            print("error: no feature vectors produced — check data layout",
                  file=sys.stderr)
            return 2
        print(f"[window={window_ms}ms] {len(full_vectors)} subjects, "
              f"{sum(len(v) for v in full_vectors.values())} vectors")

        for fset in args.feature_sets:
            idx = features.FEATURE_SETS[fset]
            by_subject = {s: X[:, idx] for s, X in full_vectors.items()}
            per_subject, agg = evaluator.evaluate_all(
                by_subject, contamination=args.contamination,
                random_state=args.random_state)
            vpm = 60_000 / window_ms
            row = {
                "window_ms": window_ms,
                "feature_set": fset,
                "mean_auc": agg["mean_auc"],
                "std_auc": agg["std_auc"],
                "fpr_5pct": agg["fpr_5pct"],
                "vector_length": len(idx),
                "vectors_per_minute": vpm,
                "n_subjects": agg["n_subjects"],
            }
            rows.append(row)
            print(f"window={window_ms:>6}ms set={fset:<12} "
                  f"AUC={row['mean_auc']:.3f}±{row['std_auc']:.3f} "
                  f"FPR5={row['fpr_5pct']:.3f} subjects={row['n_subjects']}")

            per_subject.to_csv(
                args.out_dir / f"per_subject_{window_ms}_{fset}.csv", index=False)

            # Decision criteria: max AUC, FPR <= 5 %, then prefer simpler.
            score = (row["fpr_5pct"] <= 0.05, row["mean_auc"], -row["vector_length"])
            if best is None or score > best[0]:
                best = (score, row, by_subject, idx)

    comparison = pd.DataFrame(rows)
    comparison.to_csv(args.out_dir / "window_comparison.csv", index=False)

    if best is not None:
        _, row, by_subject, idx = best
        # Permutation importance on the winning owner's model.
        from sklearn.ensemble import IsolationForest
        from sklearn.inspection import permutation_importance

        owner = max(by_subject.values(), key=len)
        model = IsolationForest(contamination=args.contamination,
                                random_state=args.random_state).fit(owner)
        names = [features.FEATURE_NAMES[i] for i in idx]
        try:
            import warnings
            with warnings.catch_warnings():
                warnings.simplefilter("ignore")
                imp = permutation_importance(
                    model, owner, np.zeros(len(owner)),
                    scoring="roc_auc", random_state=args.random_state)
            order = np.argsort(-imp.importances_mean)
            pd.DataFrame({
                "feature": [names[i] for i in order],
                "importance": imp.importances_mean[order],
            }).to_csv(args.out_dir / "feature_importance.csv", index=False)
        except Exception as exc:  # importance is best-effort
            print(f"warning: feature importance skipped ({exc})")

        # Freeze schema.
        spec = json.loads(SPEC_PATH.read_text(encoding="utf-8"))
        spec["status"] = "frozen"
        spec["window"]["duration_ms"] = row["window_ms"]
        spec["window"]["step_ms"] = row["window_ms"]
        spec["frozen_from_prototype"] = {
            "feature_set": row["feature_set"],
            "mean_auc": row["mean_auc"],
            "fpr_5pct": row["fpr_5pct"],
        }
        (args.out_dir / "frozen_schema.json").write_text(
            json.dumps(spec, indent=2), encoding="utf-8")
        print(f"Wrote outputs to {args.out_dir}")
    return 0


def task_name(task_id: str) -> str:
    try:
        n = int(task_id)
        return ("reading", "writing", "map")[((n - 1) % 6) // 2] if 1 <= n <= 24 else ""
    except (ValueError, TypeError):
        return ""


def dataset_fingerprint(data_dir: Path, window_ms: int, subjects=None) -> dict:
    import hashlib
    from dataclasses import asdict

    sources = [{"name": p.name, "size": p.stat().st_size, "mtime_ns": p.stat().st_mtime_ns}
               for p in sorted(data_dir.glob("*.zip"))]
    code = {name: hashlib.sha256(Path(__file__).with_name(name + ".py").read_bytes()).hexdigest()
            for name in ("loader", "aggregator", "features", "gesture_detector")}
    config = {"protocol": evaluator.PROTOCOL_VERSION, "loader_version": loader.CACHE_VERSION,
              "extractor_version": 2, "code": code, "window_ms": window_ms,
              "subjects": sorted(subjects) if subjects else None, "sources": sources,
              "feature_names": features.FEATURE_NAMES,
              "gestures": asdict(gesture_detector.GestureThresholds()),
              "complete_windows_only": True}
    config["fingerprint"] = hashlib.sha256(json.dumps(config, sort_keys=True).encode()).hexdigest()
    return config


def build_dataset(data_dir: Path, window_ms: int, subjects=None, use_cache=True):
    provenance = dataset_fingerprint(data_dir, window_ms, subjects)
    path = data_dir / "cache" / "vectors_v2" / f"{provenance['fingerprint']}.npz"
    if use_cache and path.exists():
        with np.load(path, allow_pickle=False) as z:
            metadata = json.loads(str(z["metadata"]))
            if metadata["provenance"] != provenance:
                raise ValueError("Vector cache provenance mismatch")
            return (z["X"].copy(), pd.DataFrame(metadata["windows"]),
                    pd.DataFrame(metadata["sessions"]), provenance)
    arrays, windows, sessions = [], [], []
    for s in loader.iter_sessions_lazy(data_dir, subjects, use_cache=use_cache):
        det = gesture_detector.detect(s.touch)
        result = aggregator.build_vectors(s.touch, s.accel, s.gyro, det.gestures,
                                          window_size_ms=window_ms)
        ends = [df.timestamp.max() for df in (s.touch, s.accel, s.gyro) if not df.empty]
        end_ms = float(max(ends)) if ends else 0.0
        base = {"subject": s.session.subject_id, "session": s.session.session_id,
                "task": task_name(s.session.task_id), "context": s.session.scenario}
        valid = [i for i, m in enumerate(result.meta) if m.window_end_ms <= end_ms]
        sessions.append({**base, "observed_end_ms": end_ms, "n_vectors": len(valid),
                         "n_partial_windows": len(result.meta) - len(valid),
                         "gesture_rejections": det.rejected})
        if valid:
            arrays.append(result.X[valid])
        for i in valid:
            m = result.meta[i]
            windows.append({**base, "window_start_ms": m.window_start_ms,
                "window_end_ms": m.window_end_ms, "sources": ",".join(m.source_labels),
                "accel_samples": m.sensor_sample_counts["accel"],
                "gyro_samples": m.sensor_sample_counts["gyro"]})
        if len(sessions) % 24 == 0:
            print(f"extract window={window_ms} sessions={len(sessions)} vectors={len(windows)}", flush=True)
    if not arrays:
        raise ValueError("No complete feature windows available")
    X, meta, inventory = np.vstack(arrays), pd.DataFrame(windows), pd.DataFrame(sessions)
    if use_cache:
        path.parent.mkdir(parents=True, exist_ok=True)
        metadata = {"provenance": provenance, "windows": windows, "sessions": sessions}
        np.savez_compressed(path, X=X, metadata=json.dumps(metadata, allow_nan=False))
    return X, meta, inventory, provenance


def select_configuration(rows: pd.DataFrame) -> dict:
    if rows.empty or not np.isfinite(rows[["intruder_tpr", "auc"]].to_numpy()).all():
        raise ValueError("Selection requires finite development metrics")
    return rows.sort_values(["intruder_tpr", "auc", "vector_length", "window_ms", "feature_set"],
                            ascending=[False, False, True, False, True]).iloc[0].to_dict()


def model_contract(window_ms: int, feature_set: str, thresholds: dict, provenance: dict) -> dict:
    spec = json.loads(SPEC_PATH.read_text(encoding="utf-8"))
    spec["window"]["duration_ms"] = spec["window"]["step_ms"] = window_ms
    spec["status"] = "candidate"
    idx = features.FEATURE_SETS[feature_set]
    names = [features.FEATURE_NAMES[i] for i in idx]
    if len(names) != len(idx) or len(set(idx)) != len(idx):
        raise ValueError("Invalid model input schema")
    return {"status": "experimentally_evaluated_candidate", "protocol": evaluator.PROTOCOL_VERSION,
            "window_ms": window_ms, "extraction_schema": spec,
            "model_input": {"feature_set": feature_set, "vector_length": len(idx),
                            "original_indices": idx, "names": names,
                            "includes_touch_density": 28 in idx},
            "thresholds_by_owner": thresholds, "alert_rule": "negative_decision_function > threshold",
            "calibration": "owner-only held-out sessions; higher quantile; strict greater-than",
            "provenance": provenance, "approved_for_production": False}


def calibration_importance(fitted, X, meta, names, seed=42, repeats=3,
                           max_owners=10, max_per_class=500):
    from sklearn.metrics import roc_auc_score

    if repeats < 2 or max_owners < 1 or max_per_class < 1:
        raise ValueError("Importance requires at least two repeats and a positive sampling budget")
    if len(names) != X.shape[1]:
        raise ValueError("Importance feature names must match model columns")
    rng = np.random.default_rng(seed)
    selected = sorted(fitted)
    if len(selected) > max_owners:
        selected = sorted(rng.choice(selected, max_owners, replace=False))
    values = []
    for owner in selected:
        own = meta.subject.eq(owner).to_numpy() & meta.partition.eq("calibration").to_numpy()
        other = meta.subject.ne(owner).to_numpy() & meta.partition.eq("calibration").to_numpy()
        a, b = np.flatnonzero(own), np.flatnonzero(other)
        if not len(a) or not len(b):
            raise ValueError("Importance requires owner and intruder calibration samples")
        a = rng.choice(a, min(len(a), max_per_class), replace=False)
        b = rng.choice(b, min(len(b), max_per_class), replace=False)
        sample, y = X[np.r_[a, b]].copy(), np.r_[np.zeros(len(a)), np.ones(len(b))]
        model = fitted[owner].model
        baseline = roc_auc_score(y, -model.decision_function(sample))
        per_owner = []
        for j in range(len(names)):
            drops = []
            for _ in range(repeats):
                permuted = sample.copy()
                permuted[:, j] = rng.permutation(permuted[:, j])
                drops.append(baseline - roc_auc_score(y, -model.decision_function(permuted)))
            per_owner.append(drops)
        values.append(per_owner)
    if not values or not np.isfinite(values).all():
        raise ValueError("Importance computation returned unavailable/nonfinite results")
    values = np.array(values)
    result = pd.DataFrame({"feature": names, "importance_mean": values.mean(axis=(0, 2)),
                          "importance_std": values.transpose(1, 0, 2).reshape(len(names), -1).std(axis=1),
                          "n_owners": len(selected), "repeats": repeats,
                          "max_per_class_per_owner": max_per_class,
                          "sampled_owners": ",".join(selected)})
    return result.sort_values("importance_mean", ascending=False).reset_index(drop=True)


def write_json(path: Path, data):
    path.write_text(json.dumps(data, indent=2, allow_nan=False), encoding="utf-8")


def main(argv=None) -> int:
    import platform
    from datetime import datetime, timezone
    import sklearn
    from . import subgroup_eval

    ap = argparse.ArgumentParser(description="Session-disjoint HMOG validation")
    ap.add_argument("--data-dir", type=Path, default=Path("data/hmog"))
    ap.add_argument("--out-dir", type=Path)
    ap.add_argument("--window-sizes", type=int, nargs="+", default=[10000, 15000, 30000])
    ap.add_argument("--feature-sets", nargs="+", default=list(features.FEATURE_SETS), choices=list(features.FEATURE_SETS))
    ap.add_argument("--subjects", nargs="+")
    ap.add_argument("--no-cache", action="store_true")
    ap.add_argument("--contamination", type=float, default=0.05)
    ap.add_argument("--random-state", type=int, default=42)
    ap.add_argument("--oracle-mitigations", action="store_true")
    ap.add_argument("--importance-owners", type=int, default=10)
    ap.add_argument("--importance-repeats", type=int, default=3)
    args = ap.parse_args(argv)
    if any(w <= 0 for w in args.window_sizes) or not 0 < args.contamination < 0.5:
        ap.error("Window durations must be positive and contamination between 0 and 0.5")
    run_id = datetime.now(timezone.utc).strftime("%Y%m%dT%H%M%S%fZ")
    out = args.out_dir or Path("output") / f"validation_v2_{run_id}"
    if out.exists() and any(out.iterdir()):
        ap.error("Output directory must be new or empty; historical results are never overwritten")
    out.mkdir(parents=True, exist_ok=True)
    manifest = {"run_id": run_id, "status": "extracting", "protocol": evaluator.PROTOCOL_VERSION,
                "versions": {"python": platform.python_version(), "numpy": np.__version__,
                             "pandas": pd.__version__, "sklearn": sklearn.__version__},
                "parameters": {k: str(v) if isinstance(v, Path) else v for k, v in vars(args).items()},
                "operating_points": evaluator.OPERATING_POINTS,
                "selection": "calibration TPR at owner FPR target 5%; ties: AUC, fewer dimensions, longer window, name",
                "limitations": ["No temporal/day generalization claim", "HMOG acceleration excludes gravity unlike Android",
                    "Bootstrap owners share intruder sets; intervals approximate", "No production acceptance targets agreed",
                    "Target calibration FPR is not a guarantee of test FPR", "motion_only includes gesture_density"],
                "importance": {"partition": "calibration", "seed": args.random_state,
                    "max_owners": args.importance_owners, "repeats": args.importance_repeats, "max_per_class": 500}}
    write_json(out / "manifest.json", manifest)
    datasets = {w: build_dataset(args.data_dir, w, args.subjects, not args.no_cache)
                for w in sorted(set(args.window_sizes))}
    first = datasets[min(datasets)][2]
    split, excluded = evaluator.session_partition(first[["subject", "session", "task", "context"]])
    cohort = set(split.subject)
    coverage = []
    for window, (X, meta, inventory, provenance) in datasets.items():
        inventory.to_json(out / f"session_coverage_{window}.json", orient="records", indent=2)
        merged = meta.merge(split[["subject", "session", "partition"]], on=["subject", "session"], how="left", validate="many_to_one")
        if len(merged) != len(X):
            raise ValueError("Session merge changed vector order/length")
        for subject in sorted(set(meta.subject) | set(split.subject)):
            group = merged[merged.subject == subject]
            counts = group.partition.value_counts()
            represented = group.session.nunique()
            valid = represented == 24 and counts.get("train", 0) >= 20 and counts.get("calibration", 0) >= 20 and counts.get("test", 0) >= 1
            coverage.append({"window_ms": window, "subject": subject, "n_sessions_with_vectors": represented,
                             "train": int(counts.get("train", 0)), "calibration": int(counts.get("calibration", 0)),
                             "test": int(counts.get("test", 0)), "eligible": bool(valid)})
            if not valid:
                cohort.discard(subject)
        datasets[window] = X, merged, inventory, provenance
    pd.DataFrame(coverage).to_csv(out / "coverage.csv", index=False)
    excluded.to_csv(out / "excluded_sessions.csv", index=False)
    if len(cohort) < 2:
        raise ValueError("At least two subjects with full session coverage across all windows are required")
    split = split[split.subject.isin(cohort)].reset_index(drop=True)
    split.to_csv(out / "session_split.csv", index=False)
    manifest.update(status="calibrating", n_owners=len(cohort),
                    excluded_subjects=sorted(set(first.subject) - cohort),
                    datasets={str(w): d[3] for w, d in datasets.items()})
    write_json(out / "manifest.json", manifest)
    rows = []
    best = None
    for window, (X, meta, _, provenance) in datasets.items():
        mask = meta.subject.isin(cohort).to_numpy()
        X, meta = X[mask], meta.loc[mask].reset_index(drop=True)
        datasets[window] = X, meta, datasets[window][2], provenance
        for feature_set in args.feature_sets:
            idx = features.FEATURE_SETS[feature_set]
            selected = X[:, idx]
            fitted = evaluator.fit_owners(selected, meta, args.contamination, args.random_state)
            per_owner = evaluator.score_owners(fitted, selected, meta, "calibration")
            per_owner.to_csv(out / f"calibration_per_owner_{window}_{feature_set}.csv", index=False)
            summary = evaluator.summarize_scores(per_owner, args.random_state)
            summary.to_csv(out / f"calibration_summary_{window}_{feature_set}.csv", index=False)
            global_row = summary[(summary.axis == "global") & (summary.operating_point == "fpr_05")].iloc[0].to_dict()
            row = {**global_row, "window_ms": window, "feature_set": feature_set,
                   "vector_length": len(idx), "nominal_vectors_per_minute": 60000 / window,
                   "includes_touch_density": 28 in idx}
            rows.append(row)
            winner = select_configuration(pd.DataFrame(rows))
            if winner["window_ms"] == window and winner["feature_set"] == feature_set:
                best = fitted
            pd.DataFrame(rows).to_csv(out / "calibration_comparison.csv", index=False)
            print(f"calibration {window} {feature_set} AUC={row['auc']:.4f} FPR={row['owner_fpr']:.4f} TPR={row['intruder_tpr']:.4f}", flush=True)
    winner = select_configuration(pd.DataFrame(rows))
    write_json(out / "selection.json", {"partition": "calibration", "winner": winner, "test_used": False})
    window, feature_set = int(winner["window_ms"]), winner["feature_set"]
    X, meta, _, provenance = datasets[window]
    idx = features.FEATURE_SETS[feature_set]
    X = X[:, idx]
    thresholds = {owner: value.thresholds for owner, value in best.items()}
    write_json(out / "model_contract.json", model_contract(window, feature_set, thresholds, provenance))
    importance = calibration_importance(best, X, meta, [features.FEATURE_NAMES[i] for i in idx],
                                        args.random_state, args.importance_repeats, args.importance_owners)
    importance.to_csv(out / "feature_importance.csv", index=False)
    manifest["status"] = "testing_frozen_selection"
    write_json(out / "manifest.json", manifest)
    mitigations = ("none", "task", "context") if args.oracle_mitigations else ("none",)
    test = evaluator.score_owners(best, X, meta, "test", mitigations)
    subgroup_eval.write_reports(test, out, args.random_state)
    sessions = evaluator.session_diagnostics(best, X, meta)
    sessions.to_csv(out / "test_session_diagnostics.csv", index=False)
    session_summary = sessions.groupby(["owner", "role"], as_index=False).agg(
        n_sessions=("session", "size"), n_alerted=("alerted", "sum"),
        alerted_share=("alerted", "mean"), n_censored=("censored", "sum"))
    session_summary.to_csv(out / "test_session_summary.csv", index=False)
    manifest.update(status="complete", winner={"window_ms": window, "feature_set": feature_set},
                    test_unique_windows=int(meta.partition.eq("test").sum()),
                    subgroup_point="fpr_05", production_approved=False)
    write_json(out / "manifest.json", manifest)
    print(f"Complete: {out}", flush=True)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
