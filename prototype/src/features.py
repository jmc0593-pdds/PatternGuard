"""Feature schema: names, order, subsets, and shared statistics helpers.

Mirrors docs/architecture/window_statistics/feature_schema.md and
feature_vector_spec.json. The vector has a fixed length of 29.
"""

from __future__ import annotations

import math
from typing import Sequence

import numpy as np

VECTOR_LENGTH = 29

# Ordered feature names, indices 0-28, matching feature_vector_spec.json.
FEATURE_NAMES: list[str] = [
    "tap_count",              # 0
    "swipe_count",            # 1
    "scroll_count",           # 2
    "tap_mean_duration",      # 3
    "tap_std_duration",       # 4
    "swipe_mean_velocity",    # 5
    "swipe_std_velocity",     # 6
    "swipe_max_velocity",     # 7
    "swipe_mean_distance",    # 8
    "swipe_mean_pressure",    # 9
    "swipe_mean_size",        # 10
    "scroll_mean_velocity",   # 11
    "acc_mean_x",             # 12
    "acc_std_x",              # 13
    "acc_mean_y",             # 14
    "acc_std_y",              # 15
    "acc_mean_z",             # 16
    "acc_std_z",              # 17
    "acc_max_magnitude",      # 18
    "acc_std_magnitude",      # 19
    "gyro_mean_x",            # 20
    "gyro_std_x",             # 21
    "gyro_mean_y",            # 22
    "gyro_std_y",             # 23
    "gyro_mean_z",            # 24
    "gyro_std_z",             # 25
    "gyro_max_magnitude",     # 26
    "gyro_std_magnitude",     # 27
    "gesture_density",        # 28
]

TOUCH_INDICES = list(range(0, 12))
ACCEL_INDICES = list(range(12, 20))
GYRO_INDICES = list(range(20, 28))
HYBRID_INDICES = [28]

# Feature subsets compared by the evaluator. gesture_density is included in
# both subsets: it derives from gestures for touch_only, and motion_only
# keeps it so the two subsets share a comparable anchor dimension.
FEATURE_SETS: dict[str, list[int]] = {
    "full": list(range(VECTOR_LENGTH)),
    "touch_only": TOUCH_INDICES + HYBRID_INDICES,
    "motion_only": ACCEL_INDICES + GYRO_INDICES + HYBRID_INDICES,
    "sensor_only": ACCEL_INDICES + GYRO_INDICES,
}

# Reference-case tolerance from window_statistics/README.md.
TOLERANCE_ABS = 1e-9
TOLERANCE_REL = 1e-7


def pop_mean(values: Sequence[float]) -> float:
    """Population mean; 0.0 when there are no observations."""
    if not values:
        return 0.0
    return sum(values) / len(values)


def pop_std(values: Sequence[float]) -> float:
    """Population standard deviation (divisor N, not N-1).

    Returns 0.0 for N <= 1. Tiny negative variance caused by floating-point
    rounding is clamped to zero.
    """
    n = len(values)
    if n <= 1:
        return 0.0
    mean = sum(values) / n
    var = sum((v - mean) ** 2 for v in values) / n
    if var <= 0.0:
        return 0.0
    return math.sqrt(var)


def magnitude(x: float, y: float, z: float) -> float:
    """Per-sample Euclidean magnitude."""
    return math.sqrt(x * x + y * y + z * z)


def sensor_block_stats(samples: Sequence[tuple[float, float, float]]) -> list[float]:
    """Compute the 8-value sensor block (mean/std per axis + max/std of
    per-sample magnitude) for one sensor type.

    `samples` must already be quality-filtered (finite axes, valid timestamp).
    Returns zeros when there are no valid samples.
    """
    if len(samples) == 0:
        return [0.0] * 8
    values = np.asarray(samples, dtype=np.float64)
    means, stds = values.mean(axis=0), values.std(axis=0, ddof=0)
    magnitudes = np.sqrt(np.square(values).sum(axis=1))
    return [float(v) for v in (means[0], stds[0], means[1], stds[1], means[2], stds[2],
                              magnitudes.max(), magnitudes.std(ddof=0))]


def within_tolerance(actual: float, expected: float) -> bool:
    """abs(actual - expected) <= 1e-9 + 1e-7 * abs(expected)."""
    return abs(actual - expected) <= TOLERANCE_ABS + TOLERANCE_REL * abs(expected)
