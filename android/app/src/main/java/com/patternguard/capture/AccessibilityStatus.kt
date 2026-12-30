package com.patternguard.capture

import android.content.ComponentName
import android.content.Context
import android.provider.Settings

object AccessibilityStatus {
    private val component = ComponentName(
        "com.patternguard", TouchCaptureAccessibilityService::class.java.name
    ).flattenToString()

    fun isEnabled(context: Context): Boolean {
        val enabled = Settings.Secure.getString(
            context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false
        return enabled.split(':').any { it.equals(component, ignoreCase = true) }
    }
}
