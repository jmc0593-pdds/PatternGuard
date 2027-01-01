package com.patternguard

import android.Manifest
import android.os.Build
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.patternguard.data.CaptureSessionEntity
import com.patternguard.data.FeatureVectorEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ServiceCaptureInstrumentedTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test fun realSensorServicePersistsTwoWindowsAndStops() {
        if (Build.VERSION.SDK_INT >= 33) {
            InstrumentationRegistry.getInstrumentation().uiAutomation.grantRuntimePermission("com.patternguard", Manifest.permission.POST_NOTIFICATIONS)
        }
        val repository = (compose.activity.application as PatternGuardApplication).container.repository
        compose.onNode(isToggleable()).performClick()
        compose.onNodeWithText("Start capture").performClick()
        var session: CaptureSessionEntity? = null
        compose.waitUntil(15_000) {
            session = runBlocking { repository.latestSession.first() }
            session?.state == "RUNNING" && (session!!.accelAvailable || session!!.gyroAvailable)
        }
        val id = session!!.id
        var first: FeatureVectorEntity? = null
        compose.waitUntil(75_000) {
            first = runBlocking { repository.latestVector.first() }
            first?.sessionId == id
        }
        var second: FeatureVectorEntity? = null
        compose.waitUntil(45_000) {
            second = runBlocking { repository.latestVector.first() }
            second?.sessionId == id && second!!.windowStartNanos > first!!.windowStartNanos
        }
        assertEquals(com.patternguard.features.FeatureSchema.VECTOR_LENGTH, second!!.values.size)
        assertTrue(second!!.accelCount > 0 || second!!.gyroCount > 0)
        compose.onNode(hasScrollAction()).performScrollToNode(hasText("Stop capture"))
        compose.onNodeWithText("Stop capture", substring = false).performClick()
        compose.waitUntil(15_000) { runBlocking { repository.latestSession.first() }?.state == "STOPPED" }
        val savedId = second!!.id
        compose.activityRule.scenario.recreate()
        compose.waitUntil(10_000) { runBlocking { repository.latestVector.first() }?.id == savedId }
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText("Stopped", substring = false).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("Stopped", substring = false).assertExists()
    }
}
