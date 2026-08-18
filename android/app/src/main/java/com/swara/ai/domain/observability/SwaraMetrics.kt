package com.swara.ai.domain.observability

import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.ConcurrentLinkedDeque
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Phase 53 — Swara Metrics (Observability 2.0).
 *
 * In-memory ring-buffer based metrics tracking for real-time observability.
 * Tracks latency, error rates, token usage, and tool failure rates without
 * requiring an external monitoring service.
 *
 * Metrics are exposed as [StateFlow] so any UI or diagnostics screen can
 * observe them in real time.
 *
 * No PII is stored in metrics. All data is aggregate/statistical.
 */
@Singleton
class SwaraMetrics @Inject constructor() {

    companion object {
        private const val TAG = "SwaraMetrics"
        private const val RING_BUFFER_SIZE = 100
    }

    // ── Snapshot exposed to UI ─────────────────────────────────────────────────

    data class MetricsSnapshot(
        val avgTtftMs: Long = 0,            // Time to first token
        val avgSttLatencyMs: Long = 0,       // Speech-to-text latency
        val avgTtsLatencyMs: Long = 0,       // Text-to-speech latency
        val avgTotalResponseMs: Long = 0,    // End-to-end response latency
        val aiErrorRatePct: Float = 0f,      // % of AI requests that errored
        val toolFailureRatePct: Float = 0f,  // % of tool calls that failed
        val totalRequests: Long = 0,
        val totalTokensEstimate: Long = 0,
        val wsReconnects: Int = 0,
        val sessionStartMs: Long = System.currentTimeMillis()
    )

    private val _snapshot = MutableStateFlow(MetricsSnapshot())
    val snapshot: StateFlow<MetricsSnapshot> = _snapshot.asStateFlow()

    // ── Internal ring buffers ──────────────────────────────────────────────────

    private val ttftBuffer = ConcurrentLinkedDeque<Long>()
    private val sttBuffer = ConcurrentLinkedDeque<Long>()
    private val ttsBuffer = ConcurrentLinkedDeque<Long>()
    private val totalResponseBuffer = ConcurrentLinkedDeque<Long>()

    private val totalRequests = AtomicLong(0)
    private val aiErrors = AtomicLong(0)
    private val toolCalls = AtomicLong(0)
    private val toolFailures = AtomicLong(0)
    private val tokensEstimate = AtomicLong(0)
    private var wsReconnects = 0

    // ── Recording functions ────────────────────────────────────────────────────

    fun recordTtft(ms: Long) {
        addToBuffer(ttftBuffer, ms)
        updateSnapshot()
    }

    fun recordSttLatency(ms: Long) {
        addToBuffer(sttBuffer, ms)
        updateSnapshot()
    }

    fun recordTtsLatency(ms: Long) {
        addToBuffer(ttsBuffer, ms)
        updateSnapshot()
    }

    fun recordResponseComplete(totalMs: Long, tokenCount: Int = 0) {
        addToBuffer(totalResponseBuffer, totalMs)
        totalRequests.incrementAndGet()
        tokensEstimate.addAndGet(tokenCount.toLong())
        updateSnapshot()
    }

    fun recordAiError() {
        aiErrors.incrementAndGet()
        totalRequests.incrementAndGet()
        updateSnapshot()
    }

    fun recordToolCall(failed: Boolean) {
        toolCalls.incrementAndGet()
        if (failed) toolFailures.incrementAndGet()
        updateSnapshot()
    }

    fun recordWsReconnect() {
        wsReconnects++
        updateSnapshot()
    }

    fun reset() {
        ttftBuffer.clear()
        sttBuffer.clear()
        ttsBuffer.clear()
        totalResponseBuffer.clear()
        totalRequests.set(0)
        aiErrors.set(0)
        toolCalls.set(0)
        toolFailures.set(0)
        tokensEstimate.set(0)
        wsReconnects = 0
        _snapshot.value = MetricsSnapshot()
        Log.d(TAG, "Metrics reset")
    }

    // ── Private helpers ────────────────────────────────────────────────────────

    private fun addToBuffer(buffer: ConcurrentLinkedDeque<Long>, value: Long) {
        buffer.addLast(value)
        while (buffer.size > RING_BUFFER_SIZE) buffer.pollFirst()
    }

    private fun ConcurrentLinkedDeque<Long>.average(): Long =
        if (isEmpty()) 0L else sumOf { it } / size

    private fun updateSnapshot() {
        val total = totalRequests.get().coerceAtLeast(1)
        val tc = toolCalls.get().coerceAtLeast(1)

        _snapshot.value = MetricsSnapshot(
            avgTtftMs = ttftBuffer.average(),
            avgSttLatencyMs = sttBuffer.average(),
            avgTtsLatencyMs = ttsBuffer.average(),
            avgTotalResponseMs = totalResponseBuffer.average(),
            aiErrorRatePct = (aiErrors.get().toFloat() / total * 100),
            toolFailureRatePct = (toolFailures.get().toFloat() / tc * 100),
            totalRequests = totalRequests.get(),
            totalTokensEstimate = tokensEstimate.get(),
            wsReconnects = wsReconnects,
            sessionStartMs = _snapshot.value.sessionStartMs
        )
    }
}
