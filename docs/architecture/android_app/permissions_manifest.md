# Permissions and Manifest

The current manifest declares `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_SPECIAL_USE`, and `POST_NOTIFICATIONS`; optional accelerometer/gyroscope features; the launcher activity; and the capture service. Backup/transfer is disabled. It declares neither network permission nor `RECEIVE_BOOT_COMPLETED`, and no boot receiver is implemented. Notification permission currently supports the capture service notification, not anomaly notifications. The example below retains optional future boot-start design for context and is not a copy of the current manifest. Play-policy notes apply to future distribution, not to internal builds.

## Manifest declarations

```xml
<uses-permission android:name="android.permission.FOREGROUND_SERVICE" />
<uses-permission android:name="android.permission.FOREGROUND_SERVICE_SPECIAL_USE" />
<uses-permission android:name="android.permission.POST_NOTIFICATIONS" />
<uses-permission android:name="android.permission.RECEIVE_BOOT_COMPLETED" /> <!-- optional -->

<service
    android:name=".capture.MonitoringForegroundService"
    android:foregroundServiceType="specialUse"
    android:exported="false">
    <property
        android:name="android.app.PROPERTY_SPECIAL_USE_FGS_SUBTYPE"
        android:value="Continuous behavioral-monitoring sensors (accelerometer, gyroscope) for on-device owner-recognition research" />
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

Not required in the MVP: `PACKAGE_USAGE_STATS`, `BIND_ACCESSIBILITY_SERVICE`, `SYSTEM_ALERT_WINDOW`, `QUERY_ALL_PACKAGES`, `SCHEDULE_EXACT_ALARM` (the extraction loop is service-side; periodic WorkManager retraining is not implemented).

## Play-policy note

`specialUse` foreground service types require a declared justification in Play Console for distributed builds. The MVP targets internal/sideloaded use; before any store submission, re-review the `foregroundServiceType` choice and document the security purpose, as already flagged in the project risk register (AccessibilityService policy risk is deferred with that feature).
