# Permissions and Manifest

The current manifest declares `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_SPECIAL_USE`, `POST_NOTIFICATIONS`, and `PACKAGE_USAGE_STATS`; optional accelerometer/gyroscope features; the launcher activity; the capture service; and `TouchCaptureAccessibilityService` bound with `BIND_ACCESSIBILITY_SERVICE`. Backup/transfer is disabled. It declares neither network permission nor `RECEIVE_BOOT_COMPLETED`, and no boot receiver is implemented. Notification permission currently supports the capture service notification, not anomaly notifications. The example below retains optional future boot-start design for context and is not a copy of the current manifest. Play-policy notes apply to future distribution, not to internal builds.

## Manifest declarations

```xml
<uses-permission android:name="android.permission.FOREGROUND_SERVICE" />
<uses-permission android:name="android.permission.FOREGROUND_SERVICE_SPECIAL_USE" />
<uses-permission android:name="android.permission.POST_NOTIFICATIONS" />
<uses-permission android:name="android.permission.PACKAGE_USAGE_STATS" tools:ignore="ProtectedPermissions" />
<uses-permission android:name="android.permission.RECEIVE_BOOT_COMPLETED" /> <!-- optional -->

<service
    android:name=".capture.MonitoringForegroundService"
    android:foregroundServiceType="specialUse"
    android:exported="false">
    <property
        android:name="android.app.PROPERTY_SPECIAL_USE_FGS_SUBTYPE"
        android:value="Continuous behavioral-monitoring sensors (accelerometer, gyroscope) for on-device owner-recognition research" />
</service>

<service
    android:name=".capture.TouchCaptureAccessibilityService"
    android:permission="android.permission.BIND_ACCESSIBILITY_SERVICE"
    android:exported="true">
    <intent-filter>
        <action android:name="android.accessibilityservice.AccessibilityService" />
    </intent-filter>
    <meta-data
        android:name="android.accessibilityservice"
        android:resource="@xml/accessibility_service_config" />
</service>

<receiver android:name=".capture.BootReceiver" android:enabled="false" android:exported="false">
    <intent-filter>
        <action android:name="android.intent.action.BOOT_COMPLETED" />
    </intent-filter>
</receiver>
```

## Per-permission justification

| Permission | Why | Request UX |
|---|---|---|
| `FOREGROUND_SERVICE` (+ `_SPECIAL_USE`) | Keep sensor capture and the 30 s extraction loop alive while the screen is off | No runtime prompt; implied by starting monitoring, which is always user-initiated |
| `POST_NOTIFICATIONS` | Capture service notification; anomaly alerts are future work | Runtime request on monitoring start on API 33+ |
| `RECEIVE_BOOT_COMPLETED` | Future optional monitoring restart | Not declared or implemented; no current boot-start setting |
| `BIND_ACCESSIBILITY_SERVICE` | `TouchCaptureAccessibilityService` converts `TYPE_VIEW_CLICKED`/`TYPE_VIEW_SCROLLED` into tap/scroll gesture metadata, and `TYPE_WINDOW_STATE_CHANGED` into fallback foreground-app spans | Manual: user enables the service in Settings → Accessibility; the app surfaces status and a settings deep-link in `SettingsScreen` |
| `PACKAGE_USAGE_STATS` | `UsageStatsSource` reads `ACTIVITY_RESUMED/PAUSED` events to build foreground-app spans for the usage/context features | Manual: user grants access in Settings → Usage access; the app surfaces status and a settings deep-link in `SettingsScreen`. Package names are HMAC-SHA256-keyed (random per-install salt) at the source and never persisted |

Not required in the MVP: `SYSTEM_ALERT_WINDOW`, `QUERY_ALL_PACKAGES`, `SCHEDULE_EXACT_ALARM` (the extraction loop is service-side; periodic WorkManager retraining is not implemented).

## Accessibility service notes

- `accessibility_service_config.xml` requests `typeViewClicked|typeViewScrolled|typeWindowStateChanged` with a 50 ms notification timeout; `canRetrieveWindowContent="false"` — the service never reads UI text or node hierarchies. Window-state events only feed hashed app spans when usage access is missing.
- Accessibility events deliver no pointer coordinates, pressure, contact size, or DOWN/UP boundaries; see `docs/results/accessibility-touch-spike-2026-12-29.md`. Touch exploration mode (`FLAG_REQUEST_TOUCH_EXPLORATION_MODE`) is rejected: it alters system-wide interaction.
- Google Play restricts `AccessibilityService` to apps whose primary purpose is accessibility. PatternGuard targets internal/sideloaded builds, so this is an accepted risk per `capstone-scope.md`; it must be revisited before any store submission.

## Play-policy note

`specialUse` foreground service types require a declared justification in Play Console for distributed builds. The MVP targets internal/sideloaded use; before any store submission, re-review the `foregroundServiceType` choice and document the security purpose, as already flagged in the project risk register (AccessibilityService policy risk is deferred with that feature).
