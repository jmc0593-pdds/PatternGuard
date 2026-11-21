package com.patternguard

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.patternguard.enrollment.EnrollmentManager
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class EnrollmentUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun resetRequiresExplicitConfirmationAndCanBeDismissed() {
        var resets = 0
        compose.setContent {
            MaterialTheme {
                EnrollmentSection(EnrollmentManager.State.ACTIVE, 300, EnrollmentManager.MIN_DURATION_MILLIS,
                    null, false, {}, {}, {}, { resets++ })
            }
        }
        compose.onNodeWithText("Reset baseline").performClick()
        compose.runOnIdle { assertEquals(0, resets) }
        compose.onNodeWithText("Keep data").performClick()
        compose.runOnIdle { assertEquals(0, resets) }
        compose.onNodeWithText("Reset baseline").performClick()
        compose.onNodeWithText("Delete baseline and data").performClick()
        compose.runOnIdle { assertEquals(1, resets) }
    }

    @Test fun recoveryRequiresConfirmationAndCanBeDismissed() {
        var recoveries = 0
        compose.setContent {
            MaterialTheme {
                EnrollmentSection(EnrollmentManager.State.RECOVERY_REQUIRED, 300, EnrollmentManager.MIN_DURATION_MILLIS,
                    null, false, {}, {}, {}, {}, startedAtMillis = 1_794_700_331_826L,
                    onRecover = { recoveries++ })
            }
        }
        compose.onNodeWithText("Recover baseline").performClick()
        compose.runOnIdle { assertEquals(0, recoveries) }
        compose.onNodeWithText("Not now").performClick()
        compose.runOnIdle { assertEquals(0, recoveries) }
        compose.onNodeWithText("Recover baseline").performClick()
        compose.onNodeWithText("Recover using stored data").performClick()
        compose.runOnIdle { assertEquals(1, recoveries) }
        compose.onNodeWithText("Start enrollment").assertDoesNotExist()
        compose.onNodeWithText("Reset baseline").assertDoesNotExist()
    }

    @Test fun recoveryWithoutAnOriginalStartCannotRun() {
        compose.setContent {
            MaterialTheme {
                EnrollmentSection(EnrollmentManager.State.RECOVERY_REQUIRED, 300, 0,
                    null, false, {}, {}, {}, {})
            }
        }
        compose.onNodeWithText("Recover baseline").assertIsNotEnabled()
    }

    @Test fun checkingDoesNotExposeModelActions() {
        compose.setContent {
            MaterialTheme {
                EnrollmentSection(EnrollmentManager.State.CHECKING, 300, 0,
                    null, false, {}, {}, {}, {})
            }
        }
        compose.onNodeWithText("Recover baseline").assertDoesNotExist()
        compose.onNodeWithText("Start enrollment").assertDoesNotExist()
        compose.onNodeWithText("Recalibrate").assertDoesNotExist()
    }

    @Test fun busyEnrollmentCannotSubmitOrCancelAgain() {
        compose.setContent {
            MaterialTheme {
                EnrollmentSection(EnrollmentManager.State.ENROLLING, 300, EnrollmentManager.MIN_DURATION_MILLIS,
                    null, true, {}, {}, {}, {})
            }
        }
        compose.onNodeWithText("Finish enrollment").assertIsNotEnabled()
        compose.onNodeWithText("Cancel").assertIsNotEnabled()
    }
}
