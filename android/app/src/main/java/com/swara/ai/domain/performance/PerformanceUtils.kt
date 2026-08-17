package com.swara.ai.domain.performance

import android.content.ComponentCallbacks2
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.PowerManager
import android.util.LruCache
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

// ─────────────────────────────────────────────────────────────────────────────
// Phase 48 — BatteryOptimizer
// ─────────────────────────────────────────────────────────────────────────────

/**
 * Monitors device battery level and power-save state.
 * Consumers can observe [batteryPercent] and [isPowerSaveMode] to
 * throttle background work (e.g. skip wake word processing below 10%).
 */
@Singleton
class BatteryOptimizer @Inject constructor() {

    private val _batteryPercent = MutableStateFlow(100)
    val batteryPercent: StateFlow<Int> = _batteryPercent.asStateFlow()

    private val _isPowerSaveMode = MutableStateFlow(false)
    val isPowerSaveMode: StateFlow<Boolean> = _isPowerSaveMode.asStateFlow()

    fun refresh(context: Context) {
        val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        if (level != -1 && scale > 0) {
            _batteryPercent.value = (level * 100 / scale)
        }

        val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        _isPowerSaveMode.value = pm.isPowerSaveMode
    }

    /** Returns true if Swara should reduce background AI calls due to battery. */
    fun shouldThrottle(): Boolean = batteryPercent.value < 15 || isPowerSaveMode.value
}

// ─────────────────────────────────────────────────────────────────────────────
// Phase 48 — MemoryPressureMonitor
// ─────────────────────────────────────────────────────────────────────────────

/**
 * Implements [ComponentCallbacks2] to receive system-level memory trim signals.
 * Register in [SwaraApplication] via [Context.registerComponentCallbacks].
 *
 * On critical trim levels, emits signals that consumers (caches, in-memory
 * buffers) can observe to free memory proactively.
 */
@Singleton
class MemoryPressureMonitor @Inject constructor() : ComponentCallbacks2 {

    private val _trimLevel = MutableStateFlow(ComponentCallbacks2.TRIM_MEMORY_COMPLETE)
    val trimLevel: StateFlow<Int> = _trimLevel.asStateFlow()

    /** True when the system is under moderate memory pressure. */
    val isUnderPressure: Boolean
        get() = trimLevel.value >= ComponentCallbacks2.TRIM_MEMORY_MODERATE

    override fun onTrimMemory(level: Int) {
        _trimLevel.value = level
    }

    override fun onLowMemory() {
        _trimLevel.value = ComponentCallbacks2.TRIM_MEMORY_COMPLETE
    }

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) { /* no-op */ }
}

// ─────────────────────────────────────────────────────────────────────────────
// Phase 48 — ImageCache
// ─────────────────────────────────────────────────────────────────────────────

/**
 * In-memory LRU bitmap cache for vision results and avatar images.
 * Default max size: 1/8 of available heap.
 *
 * Usage: inject as singleton and use [put]/[get] by URL or resource key.
 */
@Singleton
class ImageCache @Inject constructor() {

    private val maxMemory = Runtime.getRuntime().maxMemory()
    private val cacheSize = (maxMemory / 8).toInt()   // 12.5% of heap

    private val cache = object : LruCache<String, android.graphics.Bitmap>(cacheSize) {
        override fun sizeOf(key: String, bitmap: android.graphics.Bitmap): Int =
            bitmap.byteCount
    }

    fun get(key: String): android.graphics.Bitmap? = cache.get(key)

    fun put(key: String, bitmap: android.graphics.Bitmap) {
        if (get(key) == null) cache.put(key, bitmap)
    }

    fun remove(key: String) = cache.remove(key)

    fun evictAll() = cache.evictAll()

    val size: Int get() = cache.size()
    val hitCount: Int get() = cache.hitCount()
    val missCount: Int get() = cache.missCount()
}
