"""Reference cases from docs/architecture/window_statistics/README.md.

These deterministic fixtures must pass before any HMOG evaluation.
Tolerance: abs(actual - expected) <= 1e-9 + 1e-7 * abs(expected).
"""

from __future__ import annotations

import math
import sys
from pathlib import Path

import numpy as np
import pandas as pd
import pytest

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))

from src.aggregator import build_vectors  # noqa: E402
from src.features import (  # noqa: E402
    pop_mean, pop_std, sensor_block_stats, within_tolerance,
)
from src.gesture_detector import GESTURE_COLUMNS  # noqa: E402

EMPTY_TOUCH = pd.DataFrame(
    columns=["timestamp", "action", "x", "y", "pressure", "size", "pointer_id"])
EMPTY_SENSOR = pd.DataFrame(columns=["timestamp", "x", "y", "z"])
EMPTY_GESTURES = pd.DataFrame(columns=GESTURE_COLUMNS)


def sensor_df(samples: list[tuple[float, float, float, float]]) -> pd.DataFrame:
    """samples: list of (timestamp_ms, x, y, z)."""
    return pd.DataFrame(samples, columns=["timestamp", "x", "y", "z"])


def gesture_row(start_ms, end_ms, gtype, sx=0.0, sy=0.0, ex=0.0, ey=0.0,
                distance=0.0, pressure=np.nan, size=np.nan) -> dict:
    duration = end_ms - start_ms
    return {
        "start_timestamp": float(start_ms),
        "end_timestamp": float(end_ms),
        "type": gtype,
        "duration_ms": float(duration),
        "distance_px": float(distance),
        "velocity_px_ms": distance / duration if duration > 0 else 0.0,
        "mean_pressure": pressure,
        "mean_size": size,
        "start_x": sx, "start_y": sy, "end_x": ex, "end_y": ey,
    }


def gestures_df(rows: list[dict]) -> pd.DataFrame:
    return pd.DataFrame(rows, columns=GESTURE_COLUMNS)


# --- Scalar statistics -------------------------------------------------------

def test_scalars_1_2_3():
    assert within_tolerance(pop_mean([1, 2, 3]), 2.0)
    assert within_tolerance(pop_std([1, 2, 3]), math.sqrt(2 / 3))


def test_single_scalar():
    assert pop_mean([7]) == 7.0
    assert pop_std([7]) == 0.0


def test_sensor_magnitude_per_sample():
    # Samples (3,4,0) and (0,0,0): magnitudes 5 and 0 -> max 5, std 2.5.
    stats = sensor_block_stats([(3.0, 4.0, 0.0), (0.0, 0.0, 0.0)])
    assert within_tolerance(stats[6], 5.0)   # max magnitude
    assert within_tolerance(stats[7], 2.5)   # std magnitude


def test_tap_durations_100_200():
    g = gestures_df([
        gesture_row(1000, 1100, "TAP"),
        gesture_row(2000, 2200, "TAP"),
    ])
    res = build_vectors(EMPTY_TOUCH, EMPTY_SENSOR, EMPTY_SENSOR, g,
                        window_size_ms=15_000)
    assert res.X.shape == (1, 29)
    assert res.X[0, 0] == 2.0                       # tap_count
    assert within_tolerance(res.X[0, 3], 150.0)     # tap_mean_duration
    assert within_tolerance(res.X[0, 4], 50.0)      # tap_std_duration


def test_pressure_mean_per_gesture_not_pooled():
    # Two swipes: pressure samples [0.2,0.2,0.2] -> gesture mean 0.2, and
    # [0.8] -> gesture mean 0.8. Window mean must be 0.5, not 0.35.
    g = gestures_df([
        gesture_row(1000, 1500, "SWIPE", distance=100.0, pressure=0.2, size=0.4),
        gesture_row(2000, 2500, "SWIPE", distance=100.0, pressure=0.8, size=0.6),
    ])
    res = build_vectors(EMPTY_TOUCH, EMPTY_SENSOR, EMPTY_SENSOR, g,
                        window_size_ms=15_000)
    assert within_tolerance(res.X[0, 9], 0.5)       # swipe_mean_pressure


def test_gesture_density():
    g = gestures_df([
        gesture_row(1000, 1100, "TAP"),
        gesture_row(2000, 2100, "TAP"),
        gesture_row(3000, 3200, "SWIPE", distance=100.0),
    ])
    res = build_vectors(EMPTY_TOUCH, EMPTY_SENSOR, EMPTY_SENSOR, g,
                        window_size_ms=15_000)
    assert res.X[0, 0] == 2.0 and res.X[0, 1] == 1.0 and res.X[0, 2] == 0.0
    assert within_tolerance(res.X[0, 28], 3 / 15)


# --- Window boundary rules ---------------------------------------------------

def test_sensor_at_window_boundaries():
    # Sample exactly at start included; sample exactly at end goes to next.
    acc = sensor_df([(0.0, 1.0, 0.0, 0.0), (15_000.0, 10.0, 0.0, 0.0),
                     (16_000.0, 10.0, 0.0, 0.0)])
    res = build_vectors(EMPTY_TOUCH, acc, EMPTY_SENSOR, EMPTY_GESTURES,
                        window_size_ms=15_000)
    assert res.X.shape[0] == 2
    assert within_tolerance(res.X[0, 12], 1.0)   # window [0,15): only (1,0,0)
    assert within_tolerance(res.X[1, 12], 10.0)  # window [15,30)


def test_crossing_gesture_assigned_by_end():
    # Gesture 14s-16s belongs to window [15,30), never to [0,15).
    g = gestures_df([gesture_row(14_000, 16_000, "SWIPE", distance=100.0)])
    acc = sensor_df([(29_000.0, 0.0, 0.0, 1.0)])  # keep second window alive
    res = build_vectors(EMPTY_TOUCH, acc, EMPTY_SENSOR, g,
                        window_size_ms=15_000)
    assert res.X.shape[0] == 1
    assert res.meta[0].window_start_ms == 15_000
    assert res.X[0, 1] == 1.0  # swipe_count in window [15,30)


def test_gesture_ending_exactly_at_boundary():
    g = gestures_df([gesture_row(14_000, 15_000, "TAP")])
    acc = sensor_df([(29_000.0, 0.0, 0.0, 1.0)])
    res = build_vectors(EMPTY_TOUCH, acc, EMPTY_SENSOR, g,
                        window_size_ms=15_000)
    assert res.X.shape[0] == 1
    assert res.meta[0].window_start_ms == 15_000
    assert res.X[0, 0] == 1.0


# --- Quality rules ------------------------------------------------------------

def test_no_observations_no_vector():
    res = build_vectors(EMPTY_TOUCH, EMPTY_SENSOR, EMPTY_SENSOR, EMPTY_GESTURES,
                        window_size_ms=15_000)
    assert res.X.shape == (0, 29)


def test_accel_only_window():
    acc = sensor_df([(1000.0, 3.0, 4.0, 0.0)])
    res = build_vectors(EMPTY_TOUCH, acc, EMPTY_SENSOR, EMPTY_GESTURES,
                        window_size_ms=15_000)
    assert res.X.shape[0] == 1
    assert res.meta[0].source_labels == ["accel"]
    assert np.all(res.X[0, :12] == 0.0)          # touch features zero
    assert np.all(res.X[0, 20:28] == 0.0)        # gyro features zero
    assert res.X[0, 28] == 0.0                   # gesture_density


def test_nan_sensor_sample_rejected():
    acc = sensor_df([(1000.0, np.nan, 1.0, 2.0), (2000.0, 1.0, 2.0, 3.0)])
    res = build_vectors(EMPTY_TOUCH, acc, EMPTY_SENSOR, EMPTY_GESTURES,
                        window_size_ms=15_000)
    assert res.X.shape[0] == 1
    assert res.X[0, 13] == 0.0   # acc_std_x: single valid sample -> 0
    assert res.meta[0].rejected_counts["accel_samples"] == 1


def test_swipe_without_pressure_still_counted():
    g = gestures_df([gesture_row(1000, 1200, "SWIPE", distance=100.0)])
    res = build_vectors(EMPTY_TOUCH, EMPTY_SENSOR, EMPTY_SENSOR, g,
                        window_size_ms=15_000)
    assert res.X[0, 1] == 1.0            # swipe counted
    assert res.X[0, 9] == 0.0            # pressure mean = 0 (absent)


def test_zero_duration_gesture_excluded():
    g = gestures_df([gesture_row(1000, 1000, "TAP")])
    acc = sensor_df([(1000.0, 1.0, 0.0, 0.0)])
    res = build_vectors(EMPTY_TOUCH, acc, EMPTY_SENSOR, g,
                        window_size_ms=15_000)
    assert res.X[0, 0] == 0.0  # not counted


# --- Complete 29-value fixture ------------------------------------------------

def test_complete_29_value_fixture():
    # Window [0,15): tap 1.0-1.1s; swipe 2.0-2.1s (0,0)->(30,40) dist=50,
    # vel=0.5, pressure mean 0.3, size mean 0.5; acc (3,4,0); gyro (0,0,2).
    g = gestures_df([
        gesture_row(1000, 1100, "TAP"),
        gesture_row(2000, 2100, "SWIPE", sx=0, sy=0, ex=30, ey=40,
                    distance=50.0, pressure=0.3, size=0.5),
    ])
    acc = sensor_df([(5000.0, 3.0, 4.0, 0.0)])
    gyro = sensor_df([(5000.0, 0.0, 0.0, 2.0)])

    res = build_vectors(EMPTY_TOUCH, acc, gyro, g, window_size_ms=15_000)
    assert res.X.shape == (1, 29)

    # NOTE: the README fixture lists gyro indices 24-27 as [0,2,0,2], but a
    # single gyro sample (0,0,2) must give mean_z=2, std_z=0, max_mag=2,
    # std_mag=0 per the same contract (std=0 with N=1). The schema-consistent
    # vector is used here; the doc typo should be corrected upstream.
    expected = [1, 1, 0, 100, 0, 0.5, 0, 0.5, 50, 0.3, 0.5, 0,
                3, 0, 4, 0, 0, 0, 5, 0,
                0, 0, 0, 0, 2, 0, 2, 0,
                2 / 15]
    for i, (actual, exp) in enumerate(zip(res.X[0], expected)):
        assert within_tolerance(actual, exp), f"index {i}: {actual} != {exp}"

    assert res.meta[0].source_labels == ["touch", "accel", "gyro"]


def test_reprocessing_is_deterministic():
    g = gestures_df([gesture_row(1000, 1100, "TAP")])
    acc = sensor_df([(1000.0, 1.0, 2.0, 3.0)])
    r1 = build_vectors(EMPTY_TOUCH, acc, EMPTY_SENSOR, g, window_size_ms=15_000)
    r2 = build_vectors(EMPTY_TOUCH, acc, EMPTY_SENSOR, g, window_size_ms=15_000)
    np.testing.assert_array_equal(r1.X, r2.X)


def test_sessions_never_combined():
    # Same timestamps under different sessions must be processed separately.
    g1 = gestures_df([gesture_row(1000, 1100, "TAP")])
    g2 = gestures_df([gesture_row(1000, 1100, "TAP"),
                      gesture_row(2000, 2100, "TAP")])
    r1 = build_vectors(EMPTY_TOUCH, EMPTY_SENSOR, EMPTY_SENSOR, g1,
                       window_size_ms=15_000)
    r2 = build_vectors(EMPTY_TOUCH, EMPTY_SENSOR, EMPTY_SENSOR, g2,
                       window_size_ms=15_000)
    assert r1.X[0, 0] == 1.0
    assert r2.X[0, 0] == 2.0  # not pooled across sessions
