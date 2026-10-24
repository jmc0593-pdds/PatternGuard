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


def main(argv: list[str] | None = None) -> int:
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


if __name__ == "__main__":
    raise SystemExit(main())
