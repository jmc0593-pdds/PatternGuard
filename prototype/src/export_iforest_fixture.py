"""Export a trained scikit-learn IsolationForest as a JSON parity fixture.

The Kotlin port in ``kotlinAlgorithm/lib`` restores a forest from an
``ArtifactNode`` structure and scores with ``2^(-E(h)/c(n))``. This script
trains sklearn forests on deterministic data, exports their tree structure in
the ``baseline.json`` node shape used by ``ModelArtifact.nodeToJson``, and
records sklearn-derived expected values (per-tree path lengths and anomaly
scores) so the Kotlin test can assert numerical parity.

Usage (from ``prototype/`` with the project venv active)::

    python -m src.export_iforest_fixture

Output: ``kotlinAlgorithm/lib/src/test/resources/iforest_sklearn_fixture.json``
"""

from __future__ import annotations

import json
import sys
from pathlib import Path

import numpy as np
import sklearn
from sklearn.ensemble import IsolationForest

OUTPUT = (Path(__file__).resolve().parents[2] /
          "kotlinAlgorithm/lib/src/test/resources/iforest_sklearn_fixture.json")

TOLERANCE = 1e-9  # cross-check slack for our own traversal vs sklearn


def average_path_length(n: int) -> float:
    """scikit-learn's _average_path_length with np.euler_gamma."""
    if n <= 1:
        return 0.0
    if n == 2:
        return 1.0
    return float(2.0 * (np.log(n - 1) + np.euler_gamma) - 2.0 * (n - 1) / n)


def export_node(tree, node: int) -> dict:
    """Mirror ModelArtifact.nodeToJson: Internal{feature,split,size,left,right}
    or Leaf{leafSize}. sklearn children_left/right == -1 marks a leaf."""
    left = tree.children_left[node]
    right = tree.children_right[node]
    size = int(tree.n_node_samples[node])
    if left == -1:
        return {"leafSize": size}
    return {
        "feature": int(tree.feature[node]),
        "split": float(tree.threshold[node]),
        "size": size,
        "left": export_node(tree, left),
        "right": export_node(tree, right),
    }


def tree_path_length(node: dict, probe: np.ndarray) -> float:
    """Depth plus leaf-size correction c(n) for one exported node, using the
    Kotlin routing rule (x[f] < split -> left). Fixture probes are asserted to
    never equal a split, so the sklearn (<=) vs Kotlin (<) edge cannot fire."""
    depth = 0
    while "leafSize" not in node:
        node = node["left"] if probe[node["feature"]] < node["split"] else node["right"]
        depth += 1
    return depth + average_path_length(node["leafSize"])


def build_case(name: str, dims: int, rows: int, seed: int,
               n_estimators: int, max_samples: int, probes: np.ndarray) -> dict:
    rng = np.random.default_rng(seed)
    train = rng.normal(loc=0.0, scale=1.0, size=(rows, dims))
    train[: rows // 4] += 0.2  # slight asymmetry so splits vary per feature

    model = IsolationForest(
        n_estimators=n_estimators, max_samples=max_samples,
        random_state=seed, contamination=0.05,
    ).fit(train)

    effective = min(max_samples, rows)
    normalizer = average_path_length(effective)

    trees = [export_node(est.tree_, 0) for est in model.estimators_]

    # No probe may land exactly on a split (Kotlin routes <, sklearn <=).
    internals = [(n["feature"], n["split"]) for t in trees for n in _internals(t)]
    for f, s in internals:
        if np.any(probes[:, f] == s):
            raise AssertionError(f"probe equals split {s} on feature {f}")

    per_tree = np.array([[tree_path_length(t, p) for t in trees] for p in probes])
    mean_lengths = per_tree.mean(axis=1)
    expected_scores = 2.0 ** (-mean_lengths / normalizer)

    # Cross-check our own traversal against sklearn itself.
    sklearn_scores = -model.score_samples(probes)
    err = np.abs(expected_scores - sklearn_scores)
    if err.max() > TOLERANCE + 1e-7 * np.abs(sklearn_scores).max():
        raise AssertionError(
            f"{name}: traversal/score mismatch vs sklearn, max err {err.max():.3e}")

    return {
        "name": name,
        "seed": seed,
        "config": {
            "numberOfTrees": n_estimators,
            "subsampleSize": effective,
            "maxDepth": int(np.ceil(np.log2(effective))),
            "randomSeed": seed,
        },
        "dimensions": dims,
        "normalizer": normalizer,
        "trees": trees,
        "probes": probes.tolist(),
        "expectedPerTreePathLengths": per_tree.tolist(),
        "expectedMeanPathLengths": mean_lengths.tolist(),
        "expectedScores": expected_scores.tolist(),
    }


def _internals(node: dict):
    if "leafSize" in node:
        return
    yield node
    yield from _internals(node["left"])
    yield from _internals(node["right"])


def main() -> None:
    rng = np.random.default_rng(7)

    small_probes = np.array([
        [0.0, 0.0, 0.0],           # inlier
        [5.0, -5.0, 5.0],          # outlier
        [-3.0, 2.5, 0.25],         # boundary-ish
        [0.9, -0.7, 1.3],          # near mean
        [-0.2, 0.15, -0.35],
        rng.normal(0.0, 1.0, 3),
    ])

    prod_probes = np.vstack([
        np.zeros((1, 17)),
        np.full((1, 17), 4.0),     # extreme outlier
        rng.normal(0.0, 1.0, (6, 17)),
    ])

    cases = [
        build_case("small_3d", dims=3, rows=40, seed=11,
                   n_estimators=8, max_samples=32, probes=small_probes),
        build_case("production_17d", dims=17, rows=300, seed=23,
                   n_estimators=100, max_samples=256, probes=prod_probes),
    ]

    max_n = max(c["config"]["subsampleSize"] for c in cases)
    fixture = {
        "purpose": "sklearn-derived parity fixture for the Kotlin IsolationForest port",
        "generator": "prototype/src/export_iforest_fixture.py",
        "sklearnVersion": sklearn.__version__,
        "numpyVersion": np.__version__,
        "scoreConvention": "2^(-E(h)/c(n)), higher = more anomalous; equals -score_samples",
        "routingNote": "Kotlin routes x[f] < split to left; sklearn routes <=. "
                       "No probe equals a split, so the edge cannot fire.",
        "averagePathLengthTable": {
            str(n): average_path_length(n) for n in range(1, max_n + 1)},
        "cases": cases,
    }

    OUTPUT.parent.mkdir(parents=True, exist_ok=True)
    OUTPUT.write_text(json.dumps(fixture, indent=1) + "\n", encoding="utf-8")
    print(f"wrote {OUTPUT} "
          f"({sum(len(c['trees']) for c in cases)} trees, "
          f"sklearn {sklearn.__version__})")


if __name__ == "__main__":
    sys.exit(main())
