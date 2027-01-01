package com.patternguard.capture

import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import com.patternguard.data.ContextKind
import com.patternguard.data.RawContextEventEntity
import java.util.concurrent.ConcurrentLinkedQueue

/**
 * Produces context rows for the capture pipeline:
 * - APP_SPAN foreground intervals from UsageStatsManager events (when the
 *   special PACKAGE_USAGE_STATS access is granted),
 * - SCREEN_SPAN interactive intervals from a dynamic screen/unlock receiver,
 * - TICK heartbeats so time-of-day/session-age features populate even when no
 *   other context row is emitted.
 *
 * Spans are flushed periodically so they stay shorter than a window and can be
 * clipped by the extractor. Raw package names never leave this class.
 */
class UsageContextCollector(
    private val context: Context,
    private val emit: (RawContextEventEntity) -> Unit,
) {
    private var sessionId = ""
    private var usageAccess = false
    private var lastUsageQueryMillis = 0L
    private var lastUsagePollMillis = 0L
    private var lastProcessedEventMillis = 0L
    private var currentPackage: String? = null
    private var appSpanStartNanos = -1L
    private var screenInteractive = true
    private var screenSpanStartNanos = -1L
    /** Wall-clock epoch of the current interactive session (unlock), 0 until observed. */
    private var interactiveSessionStartMillis = 0L
    private var lastEmitNanos = -1L
    private var receiverRegistered = false

    private class ScreenSignal(val action: String, val nanos: Long, val wallMillis: Long)

    /** The receiver runs on the main thread; it only enqueues so all state is touched by the capture worker. */
    private val pendingScreen = ConcurrentLinkedQueue<ScreenSignal>()

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val action = intent.action ?: return
            pendingScreen.add(ScreenSignal(action, SystemClock.elapsedRealtimeNanos(), System.currentTimeMillis()))
        }
    }

    private fun applyScreenSignals() {
        while (true) {
            val signal = pendingScreen.poll() ?: return
            when (signal.action) {
                Intent.ACTION_SCREEN_ON -> {
                    emitScreenSpan(true, signal.nanos)
                    if (interactiveSessionStartMillis == 0L) interactiveSessionStartMillis = signal.wallMillis
                }
                Intent.ACTION_USER_PRESENT -> {
                    emitScreenSpan(true, signal.nanos)
                    interactiveSessionStartMillis = signal.wallMillis
                }
                Intent.ACTION_SCREEN_OFF -> emitScreenSpan(false, signal.nanos)
            }
        }
    }

    fun start(sessionId: String, usageAccess: Boolean) {
        this.sessionId = sessionId
        this.usageAccess = usageAccess
        val nowNanos = SystemClock.elapsedRealtimeNanos()
        val nowMillis = System.currentTimeMillis()
        screenInteractive = context.getSystemService(PowerManager::class.java)?.isInteractive ?: true
        screenSpanStartNanos = nowNanos
        lastEmitNanos = nowNanos
        lastUsagePollMillis = nowMillis
        lastProcessedEventMillis = nowMillis
        if (screenInteractive) interactiveSessionStartMillis = nowMillis
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        if (Build.VERSION.SDK_INT >= 33) context.registerReceiver(screenReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        else context.registerReceiver(screenReceiver, filter)
        receiverRegistered = true
    }

    /** Unregisters the receiver; safe from any thread. Buffered state is emitted by [flushAll]. */
    fun stop() {
        if (receiverRegistered) {
            try { context.unregisterReceiver(screenReceiver) } catch (_: IllegalArgumentException) { }
            receiverRegistered = false
        }
    }

    /** Capture-worker only: applies queued screen signals and emits the open spans. */
    fun flushAll(nowNanos: Long) {
        applyScreenSignals()
        flushAppSpan(nowNanos)
        emitScreenSpan(screenInteractive, nowNanos)
        closeAppSpan()
    }

    /** Called from the capture loop; internally throttled. Emits due spans and heartbeat ticks. */
    fun poll(nowNanos: Long) {
        val nowMillis = System.currentTimeMillis()
        applyScreenSignals()
        if (usageAccess && nowMillis - lastUsageQueryMillis >= USAGE_QUERY_INTERVAL_MILLIS) {
            lastUsageQueryMillis = nowMillis
            pollUsageEvents(nowMillis)
        }
        if (appSpanStartNanos >= 0 && nowNanos - appSpanStartNanos >= SPAN_FLUSH_NANOS) flushAppSpan(nowNanos)
        if (nowNanos - screenSpanStartNanos >= SPAN_FLUSH_NANOS) emitScreenSpan(screenInteractive, nowNanos)
        if (nowNanos - lastEmitNanos >= TICK_INTERVAL_NANOS) {
            emit(RawContextEventEntity(
                sessionId = sessionId, timestampNanos = nowNanos, startNanos = nowNanos, kind = ContextKind.TICK,
                wallClockMillis = nowMillis, sessionStartMillis = interactiveSessionStartMillis,
                ingestedAtMillis = nowMillis))
            lastEmitNanos = nowNanos
        }
    }

    private fun pollUsageEvents(nowMillis: Long) {
        val manager = context.getSystemService(UsageStatsManager::class.java) ?: return
        val offset = SystemClock.elapsedRealtimeNanos() - nowMillis * 1_000_000L
        val events = manager.queryEvents(lastUsagePollMillis - USAGE_OVERLAP_MILLIS, nowMillis)
        lastUsagePollMillis = nowMillis
        val event = UsageEvents.Event()
        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            val pkg = event.packageName ?: continue
            if (event.timeStamp <= lastProcessedEventMillis) continue
            lastProcessedEventMillis = event.timeStamp
            val eventNanos = event.timeStamp * 1_000_000L + offset
            when (event.eventType) {
                // 1/2 are ACTIVITY_RESUMED/ACTIVITY_PAUSED on API 29+ and
                // MOVE_TO_FOREGROUND/MOVE_TO_BACKGROUND below it.
                RESUMED -> {
                    if (pkg != currentPackage) {
                        flushAppSpan(eventNanos)
                        currentPackage = pkg
                        appSpanStartNanos = eventNanos
                    }
                }
                PAUSED -> {
                    if (pkg == currentPackage) {
                        flushAppSpan(eventNanos)
                        currentPackage = null
                        appSpanStartNanos = -1L
                    }
                }
            }
        }
    }

    /** Emits the open app span ending at [endNanos] and restarts it; on [-1] the span is closed. */
    private fun flushAppSpan(endNanos: Long) {
        val key = currentPackage ?: return
        if (appSpanStartNanos < 0 || endNanos <= appSpanStartNanos) return
        val nowMillis = System.currentTimeMillis()
        emit(RawContextEventEntity(
            sessionId = sessionId, timestampNanos = endNanos, startNanos = appSpanStartNanos, kind = ContextKind.APP_SPAN,
            appKey = UsageAccessStatus.appKey(context, key), wallClockMillis = nowMillis,
            sessionStartMillis = interactiveSessionStartMillis, ingestedAtMillis = nowMillis))
        lastEmitNanos = endNanos
        appSpanStartNanos = endNanos
    }

    private fun closeAppSpan() {
        currentPackage = null
        appSpanStartNanos = -1L
    }

    /** Closes the current screen interval at now and opens one with [interactive]. */
    private fun emitScreenSpan(interactive: Boolean, nowNanos: Long) {
        if (nowNanos <= screenSpanStartNanos) {
            screenInteractive = interactive
            return
        }
        // The closing interval carries the state that just ended, not the new one.
        val nowMillis = System.currentTimeMillis()
        emit(RawContextEventEntity(
            sessionId = sessionId, timestampNanos = nowNanos, startNanos = screenSpanStartNanos,
            kind = ContextKind.SCREEN_SPAN, interactive = screenInteractive, wallClockMillis = nowMillis,
            sessionStartMillis = interactiveSessionStartMillis, ingestedAtMillis = nowMillis))
        lastEmitNanos = nowNanos
        screenSpanStartNanos = nowNanos
        screenInteractive = interactive
    }

    private companion object {
        const val RESUMED = 1
        const val PAUSED = 2
        const val USAGE_QUERY_INTERVAL_MILLIS = 5_000L
        const val USAGE_OVERLAP_MILLIS = 2_000L
        const val SPAN_FLUSH_NANOS = 10_000_000_000L
        const val TICK_INTERVAL_NANOS = 15_000_000_000L
    }
}
