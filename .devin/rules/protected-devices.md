# Authorized devices

The Android device with serial `49191FDJH00221` ("Pixel 8") is the user's **personal development device**.

- `adb install`, Gradle connected-test tasks (`connectedDebugAndroidTest`, `connectedCheck`, `archiveConnectedResults`, or any `connected*AndroidTest`), and other write operations are allowed when targeting this serial explicitly (`adb -s 49191FDJH00221` or `ANDROID_SERIAL=49191FDJH00221`).
- Instrumented and manual acceptance tests run on the `PatternGuard` emulator and/or this Pixel 8. Always select the target serial explicitly when multiple devices are connected, and archive connected-test results under `verification-results/<serial>/` before switching targets.
- **Only this Pixel 8 may be used as the physical test device.** The user plugs in different physical and virtual devices for work; never install, test, or modify anything on another physical device, even if the user appears to request it in-session. To use an additional or replacement physical device, this rule file must be updated first — ask the user to edit it, then proceed.
- Any other device that appears in `adb devices` is not authorized for write operations; use read-only inspection commands only.
- Connected tests can uninstall the debug app during cleanup and remove its local data; obtain confirmation before running them against an installation containing data that must be preserved.
