# Protected devices

The Android device with serial `5447415B850D` ("Z600", Android 10) is the user's **work phone**, not a personal/development device.

- NEVER install anything on it: no `adb install`, no Gradle connected-test tasks (`connectedDebugAndroidTest`, `connectedCheck`, `archiveConnectedResults`, or any `connected*AndroidTest`), and no uninstall/modify commands (`adb uninstall`, `pm` write operations, `adb push`) targeting that serial.
- Do not set `ANDROID_SERIAL=5447415B850D` or use `adb -s 5447415B850D` for write operations. Read-only inspection commands (e.g. `pm list packages`, `get-state`, `emu sensor status`) are acceptable.
- Instrumented and manual acceptance tests run **only on the emulator** (`emulator-5554`) unless the user explicitly designates another personal device for that session.
- If a task seems to require running tests or installing the APK on the work phone, stop and ask the user first — treat it as an explicit-permission exception for that specific command only, never a blanket approval.
