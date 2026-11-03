import io
import zipfile

import numpy as np

from src import loader


def test_session_uses_one_origin_for_all_signals():
    buffer = io.BytesIO()
    with zipfile.ZipFile(buffer, "w") as z:
        prefix = "100/100_session_1/"
        z.writestr(prefix + "TouchEvent.csv", "0,1200,0,1,0,0,1,1,0.3,0.4,0\n0,1300,0,1,0,1,1,1,0.3,0.4,0\n")
        z.writestr(prefix + "Accelerometer.csv", "0,1000000000,0,1,2,3,0\n")
        z.writestr(prefix + "Gyroscope.csv", "0,1100000000,0,1,2,3,0\n")
    with zipfile.ZipFile(buffer) as z:
        session = loader._sessions_from_zf(z)[0]
    np.testing.assert_array_equal(session.touch.timestamp, [200, 300])
    assert session.accel.timestamp.iloc[0] == 0
    assert session.gyro.timestamp.iloc[0] == 100


def test_empty_sources_do_not_change_origin():
    buffer = io.BytesIO()
    with zipfile.ZipFile(buffer, "w") as z:
        z.writestr("100/100_session_1/Accelerometer.csv", "0,1000000000,0,1,2,3,0\n")
    with zipfile.ZipFile(buffer) as z:
        session = loader._sessions_from_zf(z)[0]
    assert session.touch.empty and session.gyro.empty
    assert session.accel.timestamp.iloc[0] == 0
