"""Load the HMOG dataset (zip-of-zips distribution) into the internal schema.

The official download is a single ``hmog_dataset.zip`` containing one
``<SubjectID>.zip`` per subject plus ``data_description.pdf``. Each subject
zip holds ``<SubjectID>/<SubjectID>_session_<1-24>/`` directories with
per-file CSVs. Files are read directly from the archives — nothing needs
to be extracted.

See ``prototype/data_description.md`` for the full column reference.

Mapping highlights:

- ``TouchEvent.csv`` -> RawTouchEvent: ``EventTime`` is boot-relative
  **milliseconds**; ``ActionID`` 0/5->DOWN, 1/6->UP, 2->MOVE;
  ``PointerID`` -> ``pointer_id``.
- ``Accelerometer.csv`` / ``Gyroscope.csv`` -> RawSensorEvent:
  ``EventTime`` is boot-relative **nanoseconds**, converted to ms.
- ``Activity.csv`` -> session metadata (``TaskID``, ``Gesture_scenario``).

All timestamps are rebased so each session starts at t=0 ms and are never
compared across sessions.
"""

from __future__ import annotations

import io
import re
import zipfile
from dataclasses import dataclass
from pathlib import Path

import pandas as pd

# Android MotionEvent masked action codes used across the codebase.
ACTION_DOWN = 0
ACTION_UP = 1
ACTION_MOVE = 2
ACTION_CANCEL = 3

# HMOG ActionID: "0 or 5: DOWN, 1 or 6: UP, 2: MOVE" (data_description).
_HMOG_ACTION_MAP = {0: ACTION_DOWN, 5: ACTION_DOWN,
                    1: ACTION_UP, 6: ACTION_UP,
                    2: ACTION_MOVE, 3: ACTION_CANCEL}

TOUCH_COLUMNS = ["timestamp", "action", "x", "y", "pressure", "size", "pointer_id"]
SENSOR_COLUMNS = ["timestamp", "x", "y", "z"]

NS_PER_MS = 1_000_000

# Bump when the parsing/mapping logic changes so stale cached DataFrames
# are not silently reused.
CACHE_VERSION = 3
SESSIONS_PER_SUBJECT = 24

_SESSION_DIR_RE = re.compile(r"(?P<subject>[^/]+)/(?P<session>[^/]+_session_\d+)/")


@dataclass(frozen=True)
class SessionId:
    """Identifier of one HMOG recording session."""

    subject_id: str
    session_id: str
    task_id: str
    scenario: str = ""  # "sit" | "walk" | "" when unknown


@dataclass
class SessionData:
    """Normalized DataFrames for one session, timestamps in ms from t=0."""

    session: SessionId
    touch: pd.DataFrame
    accel: pd.DataFrame
    gyro: pd.DataFrame


def _rebase(df: pd.DataFrame, origin: float) -> pd.DataFrame:
    """Rebase timestamps so the session's first observation is t=0 ms."""
    if df.empty:
        return df
    df = df.copy()
    df["timestamp"] = df["timestamp"] - origin
    return df


def _empty_touch() -> pd.DataFrame:
    return pd.DataFrame(columns=TOUCH_COLUMNS)


def _empty_sensor() -> pd.DataFrame:
    return pd.DataFrame(columns=SENSOR_COLUMNS)


def _parse_touch_csv(raw: bytes) -> pd.DataFrame:
    """TouchEvent.csv -> RawTouchEvent schema (timestamps in ms)."""
    try:
        df = pd.read_csv(io.BytesIO(raw), header=None,
                         names=["systime", "event_time", "activity_id",
                                "pointer_count", "pointer_id", "action_id",
                                "x", "y", "pressure", "size", "phone_orientation"])
    except pd.errors.EmptyDataError:
        return _empty_touch()
    out = pd.DataFrame()
    out["timestamp"] = pd.to_numeric(df["event_time"], errors="coerce")  # ms
    out["action"] = df["action_id"].map(_HMOG_ACTION_MAP).fillna(-1).astype(int)
    out["x"] = pd.to_numeric(df["x"], errors="coerce")
    out["y"] = pd.to_numeric(df["y"], errors="coerce")
    out["pressure"] = pd.to_numeric(df["pressure"], errors="coerce")
    out["size"] = pd.to_numeric(df["size"], errors="coerce")
    out["pointer_id"] = pd.to_numeric(df["pointer_id"], errors="coerce") \
        .fillna(0).astype(int)
    out = out.dropna(subset=["timestamp", "x", "y"])
    return out[TOUCH_COLUMNS]


def _parse_sensor_csv(raw: bytes) -> pd.DataFrame:
    """Accelerometer.csv / Gyroscope.csv -> RawSensorEvent schema (ns -> ms)."""
    try:
        df = pd.read_csv(io.BytesIO(raw), header=None,
                         names=["systime", "event_time", "activity_id",
                                "x", "y", "z", "phone_orientation"])
    except pd.errors.EmptyDataError:
        return _empty_sensor()
    out = pd.DataFrame()
    out["timestamp"] = pd.to_numeric(df["event_time"], errors="coerce") / NS_PER_MS
    out["x"] = pd.to_numeric(df["x"], errors="coerce")
    out["y"] = pd.to_numeric(df["y"], errors="coerce")
    out["z"] = pd.to_numeric(df["z"], errors="coerce")
    out = out.dropna(subset=["timestamp"])
    return out[SENSOR_COLUMNS]


_SCENARIO_MAP = {1: "sit", 2: "walk"}


def _parse_activity_csv(raw: bytes) -> tuple[str, str]:
    """Return (task_id, scenario) from Activity.csv's first row."""
    try:
        df = pd.read_csv(io.BytesIO(raw), header=None,
                         names=["id", "subject_id", "session_number",
                                "start_time", "end_time",
                                "rel_start", "rel_end",
                                "gesture_scenario", "task_id", "content_id"])
        row = df.iloc[0]
        return str(int(row["task_id"])), _SCENARIO_MAP.get(int(row["gesture_scenario"]), "")
    except Exception:
        return "", ""


def _sessions_from_zf(zf: zipfile.ZipFile) -> list[SessionData]:
    """Yield sessions from one (subject) zip archive."""
    names = [n for n in zf.namelist() if not n.endswith("/")]
    sessions: dict[str, dict[str, str]] = {}
    for name in names:
        m = _SESSION_DIR_RE.match(name)
        if not m:
            continue
        key = f"{m.group('subject')}/{m.group('session')}"
        sessions.setdefault(key, {})[Path(name).name.lower()] = name

    out: list[SessionData] = []
    for key in sorted(sessions, key=lambda k: int(k.rsplit("_", 1)[-1])
                      if k.rsplit("_", 1)[-1].isdigit() else 0):
        files = sessions[key]
        subject, session_name = key.split("/", 1)
        task_id, scenario = "", ""
        if "activity.csv" in files:
            task_id, scenario = _parse_activity_csv(zf.read(files["activity.csv"]))
        out.append(SessionData(
            session=SessionId(subject_id=subject, session_id=session_name,
                              task_id=task_id, scenario=scenario),
            touch=_parse_touch_csv(zf.read(files["touchevent.csv"]))
                if "touchevent.csv" in files else _empty_touch(),
            accel=_parse_sensor_csv(zf.read(files["accelerometer.csv"]))
                if "accelerometer.csv" in files else _empty_sensor(),
            gyro=_parse_sensor_csv(zf.read(files["gyroscope.csv"]))
                if "gyroscope.csv" in files else _empty_sensor(),
        ))
        session = out[-1]
        sources = [session.touch, session.accel, session.gyro]
        starts = [df.timestamp.min() for df in sources if not df.empty]
        if starts:
            origin = min(starts)
            session.touch, session.accel, session.gyro = [_rebase(df, origin) for df in sources]
    return out


def _cache_dir(data_dir: Path) -> Path:
    return Path(data_dir) / "cache" / f"sessions_v{CACHE_VERSION}"


def _subject_cache_path(cache: Path, subject: str, session_name: str) -> Path:
    return cache / subject / f"{session_name}.pkl"


def _save_session(cache: Path, s: SessionData) -> None:
    path = _subject_cache_path(cache, s.session.subject_id, s.session.session_id)
    path.parent.mkdir(parents=True, exist_ok=True)
    pd.to_pickle(
        {"version": CACHE_VERSION, "task_id": s.session.task_id,
         "scenario": s.session.scenario, "touch": s.touch,
         "accel": s.accel, "gyro": s.gyro},
        path)


def _load_cached_subject(cache: Path, subject: str) -> list[SessionData] | None:
    """Return all sessions of a subject from cache, or None on miss.

    A hit requires SESSIONS_PER_SUBJECT pickles stored at the current
    CACHE_VERSION; anything less is treated as a miss.
    """
    subject_dir = cache / subject
    if not subject_dir.is_dir():
        return None
    paths = sorted(subject_dir.glob("*_session_*.pkl"))
    if len(paths) != SESSIONS_PER_SUBJECT:
        return None
    sessions: list[SessionData] = []
    for p in paths:
        d = pd.read_pickle(p)
        if d.get("version") != CACHE_VERSION:
            return None
        session_name = p.stem
        sessions.append(SessionData(
            session=SessionId(subject_id=subject, session_id=session_name,
                              task_id=d["task_id"], scenario=d["scenario"]),
            touch=d["touch"], accel=d["accel"], gyro=d["gyro"]))
    sessions.sort(key=lambda s: int(s.session.session_id.rsplit("_", 1)[-1]))
    return sessions


def _open_inner_zip(outer_path: Path, inner_name: str) -> zipfile.ZipFile:
    """Read a nested zip from the outer archive into memory and open it."""
    with zipfile.ZipFile(outer_path) as outer:
        return zipfile.ZipFile(io.BytesIO(outer.read(inner_name)))


def _iter_subject_zips(data_dir: Path):
    """Yield (subject_hint, ZipFile) for every subject archive found.

    Handles both the single ``hmog_dataset.zip`` (nested zips) and a
    directory of loose ``<SubjectID>.zip`` files.
    """
    """Yield (subject_hint, open_zip) pairs where ``open_zip()`` returns a
    fresh ``ZipFile`` for that subject. The inner zip bytes are only read
    when ``open_zip()`` is called, so cached subjects skip decompression
    entirely."""
    for outer_path in sorted(data_dir.glob("*.zip")):
        with zipfile.ZipFile(outer_path) as outer:
            inner_names = [n for n in outer.namelist()
                           if n.lower().endswith(".zip")]
            if inner_names:
                for inner in sorted(inner_names):
                    yield (
                        Path(inner).stem,
                        lambda inner=inner, outer_path=outer_path:
                            _open_inner_zip(outer_path, inner),
                    )
            else:
                # Loose per-subject zip.
                yield (outer_path.stem,
                       lambda p=outer_path: zipfile.ZipFile(p))


def iter_sessions(data_dir: Path | str = "data/hmog",
                  subjects: list[str] | None = None,
                  use_cache: bool = True) -> list[SessionData]:
    """Load all sessions from the HMOG zip(s) under ``data_dir``.

    ``subjects`` optionally restricts which subject IDs are loaded
    (useful to keep memory bounded during iteration).
    """
    data_dir = Path(data_dir)
    if not data_dir.exists():
        raise FileNotFoundError(
            f"HMOG data directory not found: {data_dir}. "
            "Place hmog_dataset.zip (or per-subject zips) in prototype/data/hmog/."
        )

    sessions = list(iter_sessions_lazy(data_dir, subjects, use_cache))
    if not sessions:
        raise FileNotFoundError(
            f"No HMOG sessions found under {data_dir}. Expected zip(s) "
            "containing <SubjectID>/<SubjectID>_session_N/*.csv."
        )
    return sessions


def iter_sessions_lazy(data_dir: Path | str = "data/hmog",
                       subjects: list[str] | None = None,
                       use_cache: bool = True):
    """Generator version of iter_sessions — preferred for the full dataset
    so only one subject's sessions are in memory at a time.

    Parsed DataFrames are cached as pickles under ``data_dir/cache/<subject>/``;
    a fully cached subject skips zip decompression entirely. Cache files are
    invalidated automatically when CACHE_VERSION changes.
    """
    data_dir = Path(data_dir)
    if not data_dir.exists():
        raise FileNotFoundError(f"HMOG data directory not found: {data_dir}")
    cache = _cache_dir(data_dir)
    wanted = set(subjects) if subjects else None
    for subject_hint, open_zip in _iter_subject_zips(data_dir):
        if wanted and subject_hint not in wanted:
            continue
        if use_cache:
            cached = _load_cached_subject(cache, subject_hint)
            if cached is not None:
                yield from cached
                continue
        with open_zip() as zf:
            for s in _sessions_from_zf(zf):
                if use_cache:
                    _save_session(cache, s)
                yield s


def read_session(subject_id: str, session_id: str,
                 data_dir: Path | str = "data/hmog") -> SessionData:
    """Load one session by identity (raises KeyError if absent)."""
    for s in iter_sessions_lazy(data_dir, subjects=[subject_id]):
        if s.session.session_id == session_id:
            return s
    raise KeyError(f"Session not found: {subject_id}/{session_id}")
