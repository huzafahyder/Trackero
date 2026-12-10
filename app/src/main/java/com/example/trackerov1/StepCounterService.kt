package com.example.trackerov1

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.os.IBinder
import java.util.TimeZone

// Counts your steps all day, even when the app is closed.
// Runs as a foreground service (Android requires a small persistent
// notification for that). Uses the phone's hardware step counter —
// the same sensor Samsung Health reads — so it works offline on any
// Android phone and costs almost no battery.
class StepCounterService : Service(), SensorEventListener {

    companion object {
        const val ACTION_START = "com.example.trackerov1.START_STEPS"
        const val ACTION_STOP = "com.example.trackerov1.STOP_STEPS"
        private const val NOTIFICATION_ID = 1001
        private const val CHANNEL_ID = "step_counter"

        // Same local-timezone day number as the app's todayDay().
        fun todayDay(): Long {
            val offset = TimeZone.getDefault().getOffset(System.currentTimeMillis()).toLong()
            return (System.currentTimeMillis() + offset) / 86400000L
        }

        fun start(context: Context) {
            // Never let a service-start failure crash the app (Android 12+
            // blocks foreground-service starts from the background).
            try {
                val intent = Intent(context, StepCounterService::class.java).apply {
                    action = ACTION_START
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            } catch (e: Exception) {
                // Service could not start (e.g. background restriction).
                // In-app counting still works while the app is open.
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context, StepCounterService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }

        fun isRunning(context: Context): Boolean {
            return context.getSharedPreferences("trackero", Context.MODE_PRIVATE)
                .getBoolean("step_service_on", false)
        }
    }

    private var sensorManager: SensorManager? = null
    private var stepSensor: Sensor? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                // User turned it off: mark it off so it doesn't restart on boot.
                getSharedPreferences("trackero", Context.MODE_PRIVATE)
                    .edit().putBoolean("step_service_on", false).apply()
                stopSelf()
                return START_NOT_STICKY
            }
        }
        // Mark it on, so it restarts after a reboot.
        getSharedPreferences("trackero", Context.MODE_PRIVATE)
            .edit().putBoolean("step_service_on", true).apply()
        try {
            startForeground(NOTIFICATION_ID, buildNotification(0))
        } catch (e: Exception) {
            // Could not go foreground (e.g. background restriction).
            stopSelf()
            return START_NOT_STICKY
        }
        sensorManager = getSystemService(Context.SENSOR_SERVICE) as SensorManager
        stepSensor = sensorManager?.getDefaultSensor(Sensor.TYPE_STEP_COUNTER)
        if (stepSensor != null) {
            sensorManager?.registerListener(
                this, stepSensor, SensorManager.SENSOR_DELAY_NORMAL
            )
        } else {
            // No step sensor on this phone — nothing to count.
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    override fun onDestroy() {
        sensorManager?.unregisterListener(this)
        super.onDestroy()
    }

    override fun onSensorChanged(event: SensorEvent) {
        if (event.sensor.type != Sensor.TYPE_STEP_COUNTER) return
        val today = todayDay()
        val todaySteps = sensorStepsToday(event.values[0], today)
        saveSteps(today, todaySteps)
        // Keep the notification's count fresh.
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(NOTIFICATION_ID, buildNotification(todaySteps))
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}

    // Same baseline logic as the app: the sensor counts since boot, so
    // we store the reading at the start of the day and subtract it.
    private fun sensorStepsToday(sensorValue: Float, today: Long): Int {
        val prefs = getSharedPreferences("trackero", Context.MODE_PRIVATE)
        var baseline = prefs.getFloat("step_baseline", -1f)
        var baselineDay = prefs.getLong("step_baseline_day", -1L)
        if (baseline < 0 || baselineDay != today) {
            baseline = sensorValue
            baselineDay = today
            prefs.edit()
                .putFloat("step_baseline", baseline)
                .putLong("step_baseline_day", baselineDay)
                .apply()
            return 0
        }
        var todaySteps = (sensorValue - baseline).toInt()
        if (todaySteps < 0) {
            // Phone rebooted: the counter restarted. Start fresh.
            baseline = sensorValue
            todaySteps = 0
            prefs.edit()
                .putFloat("step_baseline", baseline)
                .putLong("step_baseline_day", baselineDay)
                .apply()
        }
        return todaySteps
    }

    // Saves today's count in the same "day:count;..." format the app uses.
    // Only ever raises the stored count (a manual entry stays if higher).
    private fun saveSteps(today: Long, count: Int) {
        val prefs = getSharedPreferences("trackero", Context.MODE_PRIVATE)
        val text = prefs.getString("steps", "") ?: ""
        val map = mutableMapOf<Long, Int>()
        if (text.isNotBlank()) {
            text.split(";").forEach { part ->
                val p = part.split(":")
                if (p.size == 2) {
                    val day = p[0].toLongOrNull()
                    val c = p[1].toIntOrNull()
                    if (day != null && c != null) map[day] = c
                }
            }
        }
        val stored = map[today] ?: 0
        if (count > stored) {
            map[today] = count
            val out = map.entries.joinToString(";") { "${it.key}:${it.value}" }
            prefs.edit().putString("steps", out).apply()
        }
    }

    private fun buildNotification(todaySteps: Int): Notification {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID, "Step counting", NotificationManager.IMPORTANCE_LOW
            )
            nm.createNotificationChannel(channel)
        }
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pi = PendingIntent.getActivity(
            this, 0, openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
        return builder
            .setContentTitle("Trackero is counting your steps")
            .setContentText("$todaySteps steps today")
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentIntent(pi)
            .setOngoing(true)
            .build()
    }
}
