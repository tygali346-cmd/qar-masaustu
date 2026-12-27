package com.qarmasaustu.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.graphics.RectF
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import kotlin.math.sqrt

class SnowOverlayService : Service(), SnowStateRepository.Listener, SensorEventListener {

    companion object {
        const val ACTION_START = "com.qarmasaustu.app.ACTION_START"
        const val ACTION_STOP = "com.qarmasaustu.app.ACTION_STOP"
        const val ACTION_TOGGLE_BLIZZARD = "com.qarmasaustu.app.ACTION_TOGGLE_BLIZZARD"
        const val ACTION_TRIGGER_PLOW = "com.qarmasaustu.app.ACTION_TRIGGER_PLOW"

        private const val CHANNEL_ID = "qar_masaustu_channel"
        private const val NOTIFICATION_ID = 4041
    }

    private lateinit var windowManager: WindowManager
    private var snowView: SnowOverlayView? = null
    private var sensorManager: SensorManager? = null
    private var lastShakeMs: Long = 0L

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> snowView?.setPaused(true)
                Intent.ACTION_SCREEN_ON, Intent.ACTION_USER_PRESENT -> snowView?.setPaused(false)
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        SnowStateRepository.loadPrefs(this)
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        sensorManager = getSystemService(SENSOR_SERVICE) as SensorManager
        createNotificationChannel()
        SnowStateRepository.addListener(this)

        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        ContextCompat.registerReceiver(this, screenReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_TOGGLE_BLIZZARD -> {
                SnowStateRepository.isBlizzard = !SnowStateRepository.isBlizzard
                SnowStateRepository.notifyStateChanged()
                updateNotification()
                return START_STICKY
            }
            ACTION_TRIGGER_PLOW -> {
                snowView?.triggerSnowplow()
                return START_STICKY
            }
            else -> {
                if (!Settings.canDrawOverlays(this)) {
                    stopSelf()
                    return START_NOT_STICKY
                }
                startForegroundCompat()
                attachOverlayIfNeeded()
                registerShakeSensor()
                SnowStateRepository.isRunning = true
                SnowStateRepository.notifyStateChanged()
            }
        }
        return START_STICKY
    }

    private fun startForegroundCompat() {
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun attachOverlayIfNeeded() {
        if (snowView != null) return

        val view = SnowOverlayView(this)
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }

        windowManager.addView(view, params)
        snowView = view
        view.updateIconLedges(SnowStateRepository.iconLedges)
        view.updateVisibilityRule()
    }

    private fun registerShakeSensor() {
        val accel = sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        if (accel != null) {
            sensorManager?.registerListener(this, accel, SensorManager.SENSOR_DELAY_UI)
        }
    }

    override fun onSensorChanged(event: SensorEvent?) {
        if (!SnowStateRepository.shakeToClear || event == null) return
        val x = event.values[0] / SensorManager.GRAVITY_EARTH
        val y = event.values[1] / SensorManager.GRAVITY_EARTH
        val z = event.values[2] / SensorManager.GRAVITY_EARTH
        val gForce = sqrt(x * x + y * y + z * z)
        val now = System.currentTimeMillis()
        if (gForce > 2.35f && now - lastShakeMs > 900L) {
            lastShakeMs = now
            snowView?.post { snowView?.triggerShakeDrop() }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    override fun onStateChanged() {
        snowView?.post {
            snowView?.updateVisibilityRule()
            if (!SnowStateRepository.accumulateOnIcons) {
                snowView?.updateIconLedges(emptyList())
            }
        }
        updateNotification()
    }

    override fun onLedgesUpdated(ledges: List<RectF>) {
        snowView?.post {
            snowView?.updateIconLedges(ledges)
            snowView?.updateVisibilityRule()
        }
    }

    override fun onPlowRequested() {
        snowView?.post { snowView?.triggerSnowplow() }
    }

    override fun onShakeClearRequested() {
        snowView?.post { snowView?.triggerShakeDrop() }
    }

    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.notif_channel_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = getString(R.string.notif_channel_desc)
            setShowBadge(false)
        }
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(channel)
    }

    private fun buildNotification(): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val blizzardIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, SnowOverlayService::class.java).apply { action = ACTION_TOGGLE_BLIZZARD },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val plowIntent = PendingIntent.getService(
            this,
            2,
            Intent(this, SnowOverlayService::class.java).apply { action = ACTION_TRIGGER_PLOW },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val stopIntent = PendingIntent.getService(
            this,
            3,
            Intent(this, SnowOverlayService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val modeText = if (SnowStateRepository.isBlizzard) {
            "Çovğun rejimi aktivdir"
        } else {
            "Ekranına qar yağır"
        }

        val blizzardLabel = if (SnowStateRepository.isBlizzard) "Sakit Qar" else "Çovğun"

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_snow_notif)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(modeText)
            .setOngoing(true)
            .setContentIntent(openIntent)
            .addAction(0, blizzardLabel, blizzardIntent)
            .addAction(0, "Qar Kürə", plowIntent)
            .addAction(0, "Dayandır", stopIntent)
            .build()
    }

    private fun updateNotification() {
        if (!SnowStateRepository.isRunning) return
        val nm = getSystemService(NotificationManager::class.java)
        nm.notify(NOTIFICATION_ID, buildNotification())
    }

    override fun onDestroy() {
        SnowStateRepository.removeListener(this)
        SnowStateRepository.isRunning = false
        SnowStateRepository.notifyStateChanged()
        sensorManager?.unregisterListener(this)
        try {
            unregisterReceiver(screenReceiver)
        } catch (_: Exception) {
        }
        snowView?.let {
            try {
                windowManager.removeView(it)
            } catch (_: Exception) {
            }
        }
        snowView = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
