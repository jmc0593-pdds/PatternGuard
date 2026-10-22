"""Load HMOG dataset files into the internal schema.

HMOG (Hand Movement, Orientation and Grasp) is a public research dataset
(DAT-04). Each file/session maps to a distinct ``session_id`` analogue;
timestamps are normalized to a monotonic millisecond clock per session and
are never compared across files.

Column mapping (HMOG -> internal):

Touch files (``tap_fv*.txt``) carry one row per touch event with an action
code, screen coordinates, and optional pressure/size. We map them to the
``RawTouchEvent`` schema::

    timestamp  <- event timestamp converted to ms, rebased per session
    action     <- 0 = DOWN, 2 = MOVE, 1 = UP, 3 = CANCEL (Android masked codes)
    x, y       <- screen coordinates in px
    pressure   <- reported pressure, NaN when unsupported
    size       <- reported touch size, NaN when unsupported
    pointer_id <- pointer index, 0 when single-touch

Sensor files (``acc*.txt`` / ``gyro*.txt``) carry ``timestamp, x, y, z``.
Units are kept as provided by HMOG (m/s^2 for accel, rad/s for gyro); no
time weighting or interpolation is applied, per the canonical contract.

Assumptions documented for later review:

- HMOG timestamps are milliseconds since an arbitrary per-file epoch; we
  rebase them so each session starts at t=0 ms.
- Files are matched by subject/session/task through their directory layout
  or filename; adjust ``iter_sessions`` if your HMOG dump differs.
"""

from __future__ import annotations

import math
import re
from dataclasses import dataclass
from pathlib import Path

import numpy as np
import pandas as pd

# Android MotionEvent masked action codes used across the codebase.
ACTION_DOWN = 0
ACTION_UP = 1
ACTION_MOVE = 2
ACTION_CANCEL = 3

# HMOG action codes observed in tap/scroll/swipe files.
_HMOG_ACTION_MAP = {
    "ACTION_DOWN": ACTION_DOWN,
    "ACTION_UP": ACTION_UP,
    "ACTION_MOVE": ACTION_MOVE,
    "ACTION_CANCEL": ACTION_CANCEL,
    "down": ACTION_DOWN,
    "up": ACTION_UP,
    "move": ACTION_MOVE,
    "cancel": ACTION_CANCEL,
    0: ACTION_DOWN,
    1: ACTION_UP,
    2: ACTION_MOVE,
    3: ACTION_CANCEL,
}

TOUCH_COLUMNS = ["timestamp", "action", "x", "y", "pressure", "size", "pointer_id"]
SENSOR_COLUMNS = ["timestamp", "x", "y", "z"]


@dataclass(frozen=True)
class SessionId:
    """Identifier of one HMOG recording session."""

    subject_id: str
    session_id: str
    task_id: str


@dataclass
class SessionData:
    """Normalized DataFrames for one session, timestamps in ms from t=0."""

    session: SessionId
    touch: pd.DataFrame
    accel: pd.DataFrame
    gyro: pd.DataFrame


def _rebase(df: pd.DataFrame) -> pd.DataFrame:
    """Rebase timestamps so the session's first observation is t=0 ms."""
    if df.empty:
        return df
    df = df.copy()
    df["timestamp"] = df["timestamp"] - df["timestamp"].min()
    return df


def _to_ms(ts: pd.Series) -> pd.Series:
    """Convert raw HMOG timestamps to float milliseconds.

    HMOG dumps have appeared in both ns and ms; heuristic: values above
    1e12 are treated as nanoseconds.
    """
    ts = ts.astype(float)
    if len(ts) and ts.abs().max() > 1e12:
        return ts / 1e6
    return ts


def load_touch_file(path: Path) -> pd.DataFrame:
    """Read one HMOG touch-event file into the RawTouchEvent schema."""
    df = pd.read_csv(path, header=None)
    df.columns = [f"c{i}" for i in range(df.shape[1])]

    out = pd.DataFrame()
    out["timestamp"] = _to_ms(df["c0"])
    out["action"] = df["c1"].map(_HMOG_ACTION_MAP).fillna(-1).astype(int)
    out["x"] = df["c2"].astype(float) if "c2" in df else np.nan
    out["y"] = df["c3"].astype(float) if "c3" in df else np.nan
    out["pressure"] = df["c4"].astype(float) if "c4" in df else np.nan
    out["size"] = df["c5"].astype(float) if "c5" in df else np.nan
    out["pointer_id"] = df["c6"].astype(int) if "c6" in df else 0
    return _rebase(out[TOUCH_COLUMNS])


def load_sensor_file(path: Path) -> pd.DataFrame:
    """Read one HMOG accelerometer/gyroscope file."""
    df = pd.read_csv(path, header=None)
    df.columns = [f"c{i}" for i in range(df.shape[1])]
    out = pd.DataFrame()
    out["timestamp"] = _to_ms(df["c0"])
    out["x"] = df["c1"].astype(float)
    out["y"] = df["c2"].astype(float)
    out["z"] = df["c3"].astype(float)
    return _rebase(out[SENSOR_COLUMNS])


_SESSION_RE = re.compile(
    r"(?P<subject>[^/\\]+?)[/\\](?P<session>[^/\\]+?)[/\\](?P<file>[^/\\]+\.txt)$"
)


def _find_first(directory: Path, patterns: list[str]) -> Path | None:
    for pattern in patterns:
        matches = sorted(directory.glob(pattern))
        if matches:
            return matches[0]
    return None


def iter_sessions(data_dir: Path) -> list[SessionData]:
    """Discover sessions under ``data_dir`` and load them.

    Expected layout (adapt as needed for your HMOG dump)::

        data/hmog/<subject>/<session-or-task>/<files>.txt

    Touch files are matched by name prefix ``tap``/``touch``; sensor files
    by ``acc``/``accel`` and ``gyro``.
    """
    data_dir = Path(data_dir)
    if not data_dir.exists():
        raise FileNotFoundError(
            f"HMOG data directory not found: {data_dir}. "
            "Download the dataset into prototype/data/hmog/ first."
        )

    sessions: list[SessionData] = []
    for session_dir in sorted(p for p in data_dir.rglob("*") if p.is_dir()):
        touch_path = _find_first(session_dir, ["tap*.txt", "touch*.txt"])
        acc_path = _find_first(session_dir, ["acc*.txt"])
        gyro_path = _find_first(session_dir, ["gyro*.txt"])
        if touch_path is None and acc_path is None and gyro_path is None:
            continue

        m = _SESSION_RE.match(str(session_dir))
        subject = m.group("subject") if m else session_dir.parent.name
        session_name = m.group("session") if m else session_dir.name
        sid = SessionId(
            subject_id=subject,
            session_id=session_name,
            task_id=session_name,
        )
        sessions.append(
            SessionData(
                session=sid,
                touch=load_touch_file(touch_path) if touch_path else pd.DataFrame(columns=TOUCH_COLUMNS),
                accel=load_sensor_file(acc_path) if acc_path else pd.DataFrame(columns=SENSOR_COLUMNS),
                gyro=load_sensor_file(gyro_path) if gyro_path else pd.DataFrame(columns=SENSOR_COLUMNS),
            )
        )

    if not sessions:
        raise FileNotFoundError(
            f"No HMOG session files found under {data_dir}. "
            "Expected <subject>/<session>/{tap,acc,gyro}*.txt."
        )
    return sessions


def read_session(subject_id: str, session_id: str, task_id: str,
                 data_dir: Path | str = "data/hmog") -> SessionData:
    """Load one session by identity (raises KeyError if absent)."""
    data_dir = Path(data_dir)
    session_dir = data_dir / subject_id / session_id
    touch_path = _find_first(session_dir, ["tap*.txt", "touch*.txt"])
    acc_path = _find_first(session_dir, ["acc*.txt"])
    gyro_path = _find_first(session_dir, ["gyro*.txt"])
    if touch_path is None and acc_path is None and gyro_path is None:
        raise KeyError(f"No session files for {subject_id}/{session_id}/{task_id}")
    return SessionData(
        session=SessionId(subject_id, session_id, task_id),
        touch=load_touch_file(touch_path) if touch_path else pd.DataFrame(columns=TOUCH_COLUMNS),
        accel=load_sensor_file(acc_path) if acc_path else pd.DataFrame(columns=SENSOR_COLUMNS),
        gyro=load_sensor_file(gyro_path) if gyro_path else pd.DataFrame(columns=SENSOR_COLUMNS),
    )


def is_finite(x: float) -> bool:
    return math.isfinite(x)
