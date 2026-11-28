package com.patternguard

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.patternguard.capture.MonitoringForegroundService
import com.patternguard.ui.*
import com.patternguard.ui.theme.PatternGuardTheme

private enum class MainTab { STATUS, REVIEW, SETTINGS }
private enum class SubScreen { NONE, ENROLLMENT, DIAGNOSTICS }

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val container = (application as PatternGuardApplication).container
        setContent {
            val model: StatusViewModel = viewModel(factory = viewModelFactory { initializer { StatusViewModel(container) } })
            val session by model.session.collectAsStateWithLifecycle()
            val vector by model.vector.collectAsStateWithLifecycle()
            val count by model.count.collectAsStateWithLifecycle()
            val now by model.now.collectAsStateWithLifecycle()
            val error by model.error.collectAsStateWithLifecycle()
            val enrollment by model.enrollmentState.collectAsStateWithLifecycle()
            val enrolledVectors by model.enrollmentVectorCount.collectAsStateWithLifecycle()
            val enrollmentElapsed by model.enrollmentElapsed.collectAsStateWithLifecycle()
            val enrollmentResult by model.enrollmentResult.collectAsStateWithLifecycle()
            val latestScore by model.latestScore.collectAsStateWithLifecycle()
            val recentScores by model.recentScores.collectAsStateWithLifecycle()
            val recentAlertCount by model.recentAlertCount.collectAsStateWithLifecycle()
            val enrollmentError by model.enrollmentError.collectAsStateWithLifecycle()
            val scoringError by model.scoringError.collectAsStateWithLifecycle()
            val enrollmentBusy by model.enrollmentBusy.collectAsStateWithLifecycle()
            val recoveryReason by model.recoveryReason.collectAsStateWithLifecycle()
            val retrainStatus by model.retrainStatus.collectAsStateWithLifecycle()
            val pendingAnomalies by model.pendingAnomalies.collectAsStateWithLifecycle()
            val pendingAnomalyCount by model.pendingAnomalyCount.collectAsStateWithLifecycle()
            val reviewedAnomalies by model.reviewedAnomalies.collectAsStateWithLifecycle()
            val reviewedAnomalyCount by model.reviewedAnomalyCount.collectAsStateWithLifecycle()
            val retrainError by model.retrainError.collectAsStateWithLifecycle()
            val retrainBusy by model.retrainBusy.collectAsStateWithLifecycle()
            val consent by model.captureConsent.collectAsStateWithLifecycle()
            val stop = {
                startService(Intent(this, MonitoringForegroundService::class.java).setAction(MonitoringForegroundService.ACTION_STOP))
            }
            val start = {
                container.captureError.value = null
                try { startForegroundService(Intent(this, MonitoringForegroundService::class.java)) }
                catch (_: RuntimeException) { container.captureError.value = "Android could not start motion capture. Keep the app visible and try again." }
                Unit
            }
            val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { start() }
            val startCapture = {
                if (Build.VERSION.SDK_INT >= 33) permission.launch(Manifest.permission.POST_NOTIFICATIONS) else start()
            }
            val onConsentChange = { granted: Boolean ->
                model.setCaptureConsent(granted)
                if (!granted) stop()
            }
            var tab by rememberSaveable { mutableStateOf(MainTab.STATUS) }
            var subScreen by rememberSaveable { mutableStateOf(SubScreen.NONE) }
            BackHandler(enabled = subScreen != SubScreen.NONE) { subScreen = SubScreen.NONE }
            PatternGuardTheme {
                Scaffold(
                    bottomBar = {
                        if (subScreen == SubScreen.NONE) NavigationBar {
                            NavigationBarItem(
                                selected = tab == MainTab.STATUS,
                                onClick = { tab = MainTab.STATUS },
                                icon = { Icon(Icons.Filled.Home, contentDescription = null) },
                                label = { Text("Status") },
                            )
                            NavigationBarItem(
                                selected = tab == MainTab.REVIEW,
                                onClick = { tab = MainTab.REVIEW },
                                icon = {
                                    BadgedBox(badge = {
                                        if (pendingAnomalyCount > 0) Badge { Text("$pendingAnomalyCount") }
                                    }) { Icon(Icons.AutoMirrored.Filled.List, contentDescription = null) }
                                },
                                label = { Text("Review") },
                            )
                            NavigationBarItem(
                                selected = tab == MainTab.SETTINGS,
                                onClick = { tab = MainTab.SETTINGS },
                                icon = { Icon(Icons.Filled.Settings, contentDescription = null) },
                                label = { Text("Settings") },
                            )
                        }
                    },
                ) { padding ->
                    androidx.compose.foundation.layout.Box(Modifier.fillMaxSize().padding(padding)) {
                        when {
                            subScreen == SubScreen.ENROLLMENT -> EnrollmentScreen(
                                state = enrollment,
                                vectors = enrolledVectors,
                                elapsedMillis = enrollmentElapsed,
                                result = enrollmentResult,
                                busy = enrollmentBusy,
                                recoveryReason = recoveryReason,
                                startedAtMillis = model.enrollmentStartedAtMillis,
                                onStart = model::startEnrollment,
                                onFinish = model::finishEnrollment,
                                onCancel = model::cancelEnrollment,
                                onRecover = model::recoverBaseline,
                                onReset = model::resetBaseline,
                                onBack = { subScreen = SubScreen.NONE },
                                operationError = enrollmentError,
                            )
                            subScreen == SubScreen.DIAGNOSTICS -> DiagnosticsScreen(
                                session = session,
                                vectorCount = count,
                                vector = vector,
                                sessionError = error,
                                onBack = { subScreen = SubScreen.NONE },
                            )
                            tab == MainTab.STATUS -> StatusScreen(
                                session = session,
                                vectorCount = count,
                                latestScore = latestScore,
                                recentScores = recentScores,
                                recentAlertCount = recentAlertCount,
                                pendingAnomalyCount = pendingAnomalyCount,
                                enrollmentState = enrollment,
                                consent = consent,
                                now = now,
                                nowMillis = System.currentTimeMillis(),
                                captureError = error,
                                scoringError = scoringError,
                                onStartCapture = startCapture,
                                onStopCapture = { stop() },
                                onConsentChange = onConsentChange,
                                onOpenReview = { tab = MainTab.REVIEW },
                                onStartEnrollment = { model.startEnrollment(); subScreen = SubScreen.ENROLLMENT },
                            )
                            tab == MainTab.REVIEW -> ReviewScreen(
                                pending = pendingAnomalies,
                                pendingCount = pendingAnomalyCount,
                                reviewed = reviewedAnomalies,
                                reviewedCount = reviewedAnomalyCount,
                                busy = retrainBusy,
                                onLabel = model::labelAnomaly,
                                onLabelAll = model::labelAllPending,
                            )
                            else -> SettingsScreen(
                                enrollmentState = enrollment,
                                enrollmentResult = enrollmentResult,
                                enrollmentBusy = enrollmentBusy,
                                retrainStatus = retrainStatus,
                                retrainBusy = retrainBusy,
                                retrainError = retrainError,
                                consent = consent,
                                onRecalibrate = { model.startEnrollment(); subScreen = SubScreen.ENROLLMENT },
                                onResetBaseline = model::resetBaseline,
                                onRetrainToggle = model::setRetrainingEnabled,
                                onPolicy = model::setRetrainPolicy,
                                onRetrainNow = model::retrainNow,
                                onConsentChange = onConsentChange,
                                onOpenDiagnostics = { subScreen = SubScreen.DIAGNOSTICS },
                                onOpenEnrollment = { subScreen = SubScreen.ENROLLMENT },
                            )
                        }
                    }
                }
            }
        }
    }
}
