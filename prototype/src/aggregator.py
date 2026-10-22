"""Window aggregation: build FeatureVector rows from raw events.

Implements the canonical contract in docs/architecture/window_statistics/:

- Fixed, non-overlapping half-open windows ``[start, end)`` on the
  session's monotonic millisecond clock.
- A gesture belongs to the window containing its ``end_timestamp``.
- Sensor samples contribute by their own timestamp.
- Population standard deviation, equal weight per gesture, per-sample
  magnitudes, integer counts; ``gesture_density`` is the only
  duration-normalized value.
- A window with no usable observations emits no vector.
"""

from __future__ import annotations

import math
from dataclasses import dataclass

import numpy as np
import pandas as pd

from .features import VECTOR_LENGTH, pop_mean, pop_std, sensor_block_stats


@dataclass
class WindowMeta:
    """Quality/diagnostic metadata kept outside the vector."""

    window_start_ms: float
    window_end_ms: float
    source_labels: list[str]
    gesture_counts: dict[str, int]
    sensor_sample_counts: dict[str, int]
    rejected_counts: dict[str, int]


@dataclass
class BuildResult:
    X: np.ndarray          # shape (n_windows, 29)
    meta: list[WindowMeta]


def _valid_sensor_samples(df: pd.DataFrame, start: float, end: float
                          ) -> tuple[list[tuple[float, float, float]], int]:
    """Return (valid samples in [start,end), rejected_count)."""
    if df.empty:
        return [], 0
    valid: list[tuple[float, float, float]] = []
    rejected = 0
    window = df[(df["timestamp"] >= start) & (df["timestamp"] < end)]
    for row in window.itertuples(index=False):
        x, y, z = float(row.x), float(row.y), float(row.z)
        if math.isfinite(x) and math.isfinite(y) and math.isfinite(z):
            valid.append((x, y, z))
        else:
            rejected += 1
    return valid, rejected


def _gestures_in_window(gesture_df: pd.DataFrame, start: float, end: float
                        ) -> pd.DataFrame:
    if gesture_df.empty:
        return gesture_df
    mask = (gesture_df["end_timestamp"] >= start) & (gesture_df["end_timestamp"] < end)
    g = gesture_df[mask]
    # Quality policy: completed, classified, positive duration, finite endpoints.
    ok = (
        g["type"].isin(["TAP", "SWIPE", "SCROLL"])
        & (g["duration_ms"] > 0)
        & np.isfinite(g["start_x"]) & np.isfinite(g["start_y"])
        & np.isfinite(g["end_x"]) & np.isfinite(g["end_y"])
    )
    return g[ok]


def _touch_block(g: pd.DataFrame, window_duration_s: float) -> tuple[list[float], dict[str, int]]:
    """Compute the 12 gesture-derived features plus gesture_density."""
    taps = g[g["type"] == "TAP"]
    swipes = g[g["type"] == "SWIPE"]
    scrolls = g[g["type"] == "SCROLL"]

    tap_durations = taps["duration_ms"].tolist()
    swipe_vel = swipes["velocity_px_ms"].tolist()
    swipe_dist = swipes["distance_px"].tolist()
    scroll_vel = scrolls["velocity_px_ms"].tolist()

    # Pressure/size: mean within each gesture first (already done by the
    # detector), then mean across gestures. Gestures without a valid value
    # are omitted from that attribute's mean only.
    pressures = [float(v) for v in swipes["mean_pressure"] if math.isfinite(v)]
    sizes = [float(v) for v in swipes["mean_size"] if math.isfinite(v)]

    features = [
        float(len(taps)),
        float(len(swipes)),
        float(len(scrolls)),
        pop_mean(tap_durations),
        pop_std(tap_durations),
        pop_mean(swipe_vel),
        pop_std(swipe_vel),
        max(swipe_vel) if swipe_vel else 0.0,
        pop_mean(swipe_dist),
        pop_mean(pressures),
        pop_mean(sizes),
        pop_mean(scroll_vel),
    ]
    density = (len(taps) + len(swipes) + len(scrolls)) / window_duration_s
    return features, {"TAP": len(taps), "SWIPE": len(swipes), "SCROLL": len(scrolls)}, density


def build_vectors(touch_df: pd.DataFrame,
                  accel_df: pd.DataFrame,
                  gyro_df: pd.DataFrame,
                  gesture_df: pd.DataFrame,
                  window_size_ms: float = 15_000,
                  step_ms: float | None = None) -> BuildResult:
    """Build feature vectors for one session.

    Returns ``BuildResult`` with ``X`` of shape ``(n_windows, 29)`` and
    per-window metadata. Windows are aligned to multiples of
    ``window_size_ms`` starting at the first observation's epoch floor;
    only complete windows are emitted.
    """
    step = window_size_ms if step_ms is None else step_ms
    window_s = window_size_ms / 1000.0

    # Determine the session extent from all sources.
    extents = []
    for df, col in ((accel_df, "timestamp"), (gyro_df, "timestamp")):
        if not df.empty:
            extents.append((df[col].min(), df[col].max()))
    if not gesture_df.empty:
        extents.append((gesture_df["start_timestamp"].min(),
                        gesture_df["end_timestamp"].max()))
    if not extents:
        return BuildResult(np.empty((0, VECTOR_LENGTH)), [])

    t_min = min(e[0] for e in extents)
    t_max = max(e[1] for e in extents)
    first_start = math.floor(t_min / window_size_ms) * window_size_ms

    vectors: list[list[float]] = []
    metas: list[WindowMeta] = []

    start = first_start
    while start < t_max + 1e-9:
        end = start + window_size_ms

        g = _gestures_in_window(gesture_df, start, end)
        acc_samples, acc_rej = _valid_sensor_samples(accel_df, start, end)
        gyro_samples, gyro_rej = _valid_sensor_samples(gyro_df, start, end)

        has_touch = len(g) > 0
        has_acc = len(acc_samples) > 0
        has_gyro = len(gyro_samples) > 0
        if not (has_touch or has_acc or has_gyro):
            start += step
            continue

        touch_feats, counts, density = _touch_block(g, window_s)
        acc_feats = sensor_block_stats(acc_samples)
        gyro_feats = sensor_block_stats(gyro_samples)

        vector = touch_feats + acc_feats + gyro_feats + [density]
        assert len(vector) == VECTOR_LENGTH
        if not all(math.isfinite(v) for v in vector):
            raise ValueError(f"Non-finite feature in window [{start},{end})")

        source_labels = []
        if has_touch:
            source_labels.append("touch")
        if has_acc:
            source_labels.append("accel")
        if has_gyro:
            source_labels.append("gyro")

        vectors.append(vector)
        metas.append(WindowMeta(
            window_start_ms=start,
            window_end_ms=end,
            source_labels=source_labels,
            gesture_counts=counts,
            sensor_sample_counts={"accel": len(acc_samples), "gyro": len(gyro_samples)},
            rejected_counts={"accel_samples": acc_rej, "gyro_samples": gyro_rej},
        ))
        start += step

    return BuildResult(np.asarray(vectors, dtype=float), metas)
