package com.qarmasaustu.app

import android.content.Context
import android.graphics.RectF
import java.util.concurrent.CopyOnWriteArraySet

object SnowStateRepository {

    private const val PREFS_NAME = "qar_masaustu_prefs"
    private const val KEY_HOME_ONLY = "home_only"
    private const val KEY_SHAKE_CLEAR = "shake_clear"
    private const val KEY_ICON_ACCUM = "icon_accum"
    private const val KEY_INTENSITY = "intensity"
    private const val KEY_FLAKE_SIZE = "flake_size"

    @Volatile var isRunning: Boolean = false
    @Volatile var isBlizzard: Boolean = false
    @Volatile var isOnHomeScreen: Boolean = true
    @Volatile var isAccessibilityConnected: Boolean = false

    @Volatile var homeScreenOnly: Boolean = false
    @Volatile var shakeToClear: Boolean = true
    @Volatile var accumulateOnIcons: Boolean = true
    @Volatile var snowIntensity: Int = 65 // 10..100
    @Volatile var flakeSizePercent: Int = 55 // 20..100

    @Volatile var iconLedges: List<RectF> = emptyList()

    interface Listener {
        fun onStateChanged()
        fun onLedgesUpdated(ledges: List<RectF>) {}
        fun onPlowRequested() {}
        fun onShakeClearRequested() {}
    }

    private val listeners = CopyOnWriteArraySet<Listener>()

    fun loadPrefs(context: Context) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        homeScreenOnly = prefs.getBoolean(KEY_HOME_ONLY, false)
        shakeToClear = prefs.getBoolean(KEY_SHAKE_CLEAR, true)
        accumulateOnIcons = prefs.getBoolean(KEY_ICON_ACCUM, true)
        snowIntensity = prefs.getInt(KEY_INTENSITY, 65)
        flakeSizePercent = prefs.getInt(KEY_FLAKE_SIZE, 55)
    }

    fun savePrefs(context: Context) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_HOME_ONLY, homeScreenOnly)
            .putBoolean(KEY_SHAKE_CLEAR, shakeToClear)
            .putBoolean(KEY_ICON_ACCUM, accumulateOnIcons)
            .putInt(KEY_INTENSITY, snowIntensity)
            .putInt(KEY_FLAKE_SIZE, flakeSizePercent)
            .apply()
        notifyStateChanged()
    }

    fun addListener(listener: Listener) {
        listeners.add(listener)
    }

    fun removeListener(listener: Listener) {
        listeners.remove(listener)
    }

    fun notifyStateChanged() {
        listeners.forEach { it.onStateChanged() }
    }

    fun updateLedges(ledges: List<RectF>, onHome: Boolean) {
        iconLedges = ledges
        isOnHomeScreen = onHome
        listeners.forEach {
            it.onLedgesUpdated(ledges)
            it.onStateChanged()
        }
    }

    fun requestPlow() {
        listeners.forEach { it.onPlowRequested() }
    }

    fun requestShakeClear() {
        listeners.forEach { it.onShakeClearRequested() }
    }
}
