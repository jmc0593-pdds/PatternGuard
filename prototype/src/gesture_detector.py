"""Gesture detector: segment raw touch events into GestureEvent rows.

Mirrors the Android detector contract in
docs/architecture/feature_extractor/data_model.md. Classification
thresholds are configurable so they can be tuned across subjects.
"""

from __future__ import annotations

import math
from dataclasses import dataclass, field

import numpy as np
import pandas as pd

from .loader import ACTION_CANCEL, ACTION_DOWN, ACTION_MOVE, ACTION_UP

GESTURE_COLUMNS = [
    "start_timestamp", "end_timestamp", "type", "duration_ms",
    "distance_px", "velocity_px_ms", "mean_pressure", "mean_size",
    "start_x", "start_y", "end_x", "end_y",
]

GESTURE_TYPES = ("TAP", "SWIPE", "SCROLL")


@dataclass
class GestureThresholds:
    """Configurable classification heuristics.

    TAP:    short duration and small displacement.
    SWIPE:  quick straight movement (high displacement velocity).
    SCROLL: remaining valid movement — longer/continuous, lower velocity.
    """

    tap_max_duration_ms: float = 200.0
    tap_max_distance_px: float = 20.0
    swipe_min_velocity_px_ms: float = 2.0
    # Straightness: displacement / path length must be >= this for SWIPE.
    swipe_min_straightness: float = 0.7


@dataclass
class DetectionResult:
    gestures: pd.DataFrame
    rejected: dict[str, int] = field(default_factory=dict)


def _path_length(points: list[tuple[float, float]]) -> float:
    total = 0.0
    for (x0, y0), (x1, y1) in zip(points, points[1:]):
        total += math.hypot(x1 - x0, y1 - y0)
    return total


def _classify(duration_ms: float, distance_px: float, velocity: float,
              straightness: float, th: GestureThresholds) -> str | None:
    if duration_ms <= 0:
        return None
    if duration_ms < th.tap_max_duration_ms and distance_px < th.tap_max_distance_px:
        return "TAP"
    if velocity > th.swipe_min_velocity_px_ms and straightness >= th.swipe_min_straightness:
        return "SWIPE"
    if distance_px >= th.tap_max_distance_px:
        return "SCROLL"
    return None  # unclassified


def detect(touch_df: pd.DataFrame,
           thresholds: GestureThresholds | None = None) -> DetectionResult:
    """Detect gestures from a RawTouchEvent-schema DataFrame.

    Events are grouped by ``pointer_id``; a gesture runs from ACTION_DOWN to
    the matching ACTION_UP. Canceled, incomplete, unclassified, or
    nonpositive-duration candidates are rejected and counted.
    """
    th = thresholds or GestureThresholds()
    rejected: dict[str, int] = {
        "canceled": 0, "incomplete": 0, "unclassified": 0,
        "nonpositive_duration": 0, "invalid_geometry": 0,
    }
    gestures: list[dict] = []

    if touch_df.empty:
        return DetectionResult(pd.DataFrame(columns=GESTURE_COLUMNS), rejected)

    df = touch_df.sort_values("timestamp")
    active: dict[int, list[pd.Series]] = {}

    def flush(events: list[pd.Series], canceled: bool) -> None:
        if not events:
            return
        if canceled:
            rejected["canceled"] += 1
            return
        last = events[-1]
        if int(last["action"]) not in (ACTION_UP,):
            rejected["incomplete"] += 1
            return

        start, end = events[0], last
        duration = float(end["timestamp"] - start["timestamp"])
        if duration <= 0:
            rejected["nonpositive_duration"] += 1
            return

        sx, sy = float(start["x"]), float(start["y"])
        ex, ey = float(end["x"]), float(end["y"])
        if not all(map(math.isfinite, (sx, sy, ex, ey))):
            rejected["invalid_geometry"] += 1
            return

        distance = math.hypot(ex - sx, ey - sy)
        velocity = distance / duration
        pts = [(float(e["x"]), float(e["y"])) for e in events
               if math.isfinite(e["x"]) and math.isfinite(e["y"])]
        path = _path_length(pts)
        straightness = distance / path if path > 0 else 1.0

        pressures = [float(e["pressure"]) for e in events
                     if "pressure" in e and math.isfinite(e["pressure"])
                     and float(e["pressure"]) >= 0]
        sizes = [float(e["size"]) for e in events
                 if "size" in e and math.isfinite(e["size"])
                 and float(e["size"]) >= 0]

        gtype = _classify(duration, distance, velocity, straightness, th)
        if gtype is None:
            if duration <= 0:
                rejected["nonpositive_duration"] += 1
            else:
                rejected["unclassified"] += 1
            return

        gestures.append({
            "start_timestamp": float(start["timestamp"]),
            "end_timestamp": float(end["timestamp"]),
            "type": gtype,
            "duration_ms": duration,
            "distance_px": distance,
            "velocity_px_ms": velocity,
            "mean_pressure": float(np.mean(pressures)) if pressures else np.nan,
            "mean_size": float(np.mean(sizes)) if sizes else np.nan,
            "start_x": sx, "start_y": sy, "end_x": ex, "end_y": ey,
        })

    for _, row in df.iterrows():
        pid = int(row["pointer_id"]) if "pointer_id" in row else 0
        action = int(row["action"])
        if action == ACTION_DOWN:
            flush(active.pop(pid, []), canceled=True)
            active[pid] = [row]
        elif action == ACTION_MOVE:
            if pid in active:
                active[pid].append(row)
        elif action == ACTION_UP:
            active.setdefault(pid, []).append(row)
            flush(active.pop(pid), canceled=False)
        elif action == ACTION_CANCEL:
            flush(active.pop(pid, []), canceled=True)

    for events in active.values():
        flush(events, canceled=False)

    return DetectionResult(pd.DataFrame(gestures, columns=GESTURE_COLUMNS), rejected)
