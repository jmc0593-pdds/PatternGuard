package com.patternguard.capture

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import com.patternguard.PatternGuardApplication
import com.patternguard.data.ContextKind
import com.patternguard.data.RawContextEventEntity
import com.patternguard.data.RawGestureEventEntity
import com.patternguard.features.GestureType
import kotlin.math.hypot

/**
 * Converts system-wide accessibility events into gesture metadata for the
 * capture pipeline. Delivers TAP (from view clicks) and SCROLL (from view
 * scroll deltas in px). Accessibility events carry no pointer coordinates,
 * pressure, or size; those features remain not observed.
 *
 * Only forwards while an active capture session exists. Collects metadata
 * only — never reads UI text or node hierarchies.
 */
class TouchCaptureAccessibilityService : AccessibilityService() {

    /** Last scroll eventTime (uptime ms) per source package+class, for dt estimation. */
    private val lastScrollAt = mutableMapOf<String, Long>()
    private var observedSessionId: String? = null
    /** uptime→elapsedRealtime offset, captured once per bind to avoid per-event jitter. */
    private var clockOffsetNanos = 0L
    /** Fallback app-foreground tracking, used only when UsageStats access is missing. */
    private var fallbackPackage: String? = null
    private var fallbackSpanStartNanos = -1L
    private var lastFallbackEmitNanos = -1L

    override fun onServiceConnected() {
        clockOffsetNanos = SystemClock.elapsedRealtimeNanos() - SystemClock.uptimeMillis() * 1_000_000L
        super.onServiceConnected()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        val sessionId = PatternGuardApplication.currentSessionId ?: return
        if (sessionId != observedSessionId) {
            observedSessionId = sessionId
            lastScrollAt.clear()
            fallbackPackage = null
            fallbackSpanStartNanos = -1L
            lastFallbackEmitNanos = -1L
        }
        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED && !PatternGuardApplication.usageStatsActive) {
            trackFallbackApp(event, sessionId)
            return
        }
        if (!PatternGuardApplication.usageStatsActive && fallbackPackage != null) {
            val now = eventTimeNanos(event)
            if (now - lastFallbackEmitNanos >= FALLBACK_FLUSH_NANOS) {
                flushFallbackSpan(now, sessionId)
                fallbackSpanStartNanos = now
                lastFallbackEmitNanos = now
            }
        }
        when (event.eventType) {
            AccessibilityEvent.TYPE_VIEW_CLICKED -> {
                val end = eventTimeNanos(event)
                forward(
                    RawGestureEventEntity(
                        sessionId = sessionId, timestampNanos = end,
                        startNanos = end - TAP_DURATION_NANOS, type = GestureType.TAP.name,
                        durationMs = TAP_DURATION_MS, distancePx = 0.0, velocityPxMs = 0.0,
                        ingestedAtMillis = System.currentTimeMillis(),
                    )
                )
            }
            AccessibilityEvent.TYPE_VIEW_SCROLLED -> {
                if (android.os.Build.VERSION.SDK_INT < 28) return
                // Views that don't publish scroll deltas report -1; count the
                // scroll anyway with unknown distance/velocity. A real distance
                // exists when either axis reports a non-negative value.
                val deltaX = event.scrollDeltaX.toDouble()
                val deltaY = event.scrollDeltaY.toDouble()
                // -1 marks "not observed" (matches the platform's convention and
                // stays persistable in a NOT NULL REAL column).
                val distanceKnown = deltaX >= 0 || deltaY >= 0
                val distance = if (distanceKnown) hypot(maxOf(deltaX, 0.0), maxOf(deltaY, 0.0)) else -1.0
                val end = eventTimeNanos(event)
                val key = "${event.packageName}/${event.className}"
                val previous = lastScrollAt.put(key, event.eventTime)
                val rawDt = previous?.let { event.eventTime - it } ?: FALLBACK_SCROLL_DT_MS
                val dt = rawDt.coerceIn(MIN_SCROLL_DT_MS, MAX_SCROLL_DT_MS)
                // Gaps longer than MAX_SCROLL_DT_MS make the velocity estimate
                // unreliable; mark it not observed instead of clamping.
                val velocity = if (distanceKnown && rawDt <= MAX_SCROLL_DT_MS) distance / dt else -1.0
                forward(
                    RawGestureEventEntity(
                        sessionId = sessionId, timestampNanos = end,
                        startNanos = end - dt * 1_000_000L, type = GestureType.SCROLL.name,
                        durationMs = dt.toDouble(), distancePx = distance,
                        velocityPxMs = velocity,
                        ingestedAtMillis = System.currentTimeMillis(),
                    )
                )
            }
        }
    }

    /**
     * Fallback foreground-app tracking driven by window-state events. Emits
     * hashed APP_SPAN rows only while UsageStats access is missing; a span is
     * flushed on app changes and throttled on long stays so spans remain
     * shorter than a window. Flushes from other event types keep span ends
     * fresh without emitting duplicates.
     */
    private fun trackFallbackApp(event: AccessibilityEvent, sessionId: String) {
        val pkg = event.packageName?.toString() ?: return
        if (pkg == "com.android.systemui" || pkg == currentImePackage()) return
        val end = eventTimeNanos(event)
        if (pkg == fallbackPackage) return
        flushFallbackSpan(end, sessionId)
        fallbackPackage = pkg
        fallbackSpanStartNanos = end
        lastFallbackEmitNanos = end
    }

    private fun currentImePackage(): String? =
        android.provider.Settings.Secure.getString(contentResolver, android.provider.Settings.Secure.DEFAULT_INPUT_METHOD)
            ?.substringBefore('/')

    private fun flushFallbackSpan(end: Long, sessionId: String) {
        val pkg = fallbackPackage ?: return
        if (fallbackSpanStartNanos < 0 || end <= fallbackSpanStartNanos) return
        val nowMillis = System.currentTimeMillis()
        forwardContext(
            RawContextEventEntity(
                sessionId = sessionId, timestampNanos = end, startNanos = fallbackSpanStartNanos,
                kind = ContextKind.APP_SPAN, appKey = UsageAccessStatus.appKey(this, pkg), wallClockMillis = nowMillis,
                ingestedAtMillis = nowMillis)
        )
    }

    private fun forwardContext(entity: RawContextEventEntity) {
        if (PatternGuardApplication.contextEvents.trySend(entity).isFailure) {
            PatternGuardApplication.contextDropped.incrementAndGet()
        }
    }

    private fun forward(entity: RawGestureEventEntity) {
        if (PatternGuardApplication.touchGestures.trySend(entity).isFailure) {
            PatternGuardApplication.touchDropped.incrementAndGet()
        }
    }

    /** AccessibilityEvent.eventTime is uptime millis; capture uses elapsedRealtime nanos. */
    private fun eventTimeNanos(event: AccessibilityEvent): Long =
        event.eventTime * 1_000_000L + clockOffsetNanos

    override fun onInterrupt() = Unit

    override fun onUnbind(intent: Intent?): Boolean {
        lastScrollAt.clear()
        return super.onUnbind(intent)
    }

    private companion object {
        /** Placeholder tap duration; accessibility events have no DOWN/UP boundary. */
        const val TAP_DURATION_MS = 1.0
        const val TAP_DURATION_NANOS = 1_000_000L
        const val FALLBACK_SCROLL_DT_MS = 50L
        /** One frame: same-timestamp batched events should not inflate velocity. */
        const val MIN_SCROLL_DT_MS = 16L
        const val MAX_SCROLL_DT_MS = 500L
        /** Keep fallback app spans shorter than a window during long stays. */
        const val FALLBACK_FLUSH_NANOS = 10_000_000_000L
    }
}
