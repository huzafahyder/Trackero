package com.example.trackerov1

import android.Manifest
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.TimePickerDialog
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.core.content.ContextCompat
import com.example.trackerov1.ui.theme.Trackerov1Theme
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.*

// One checkable item: a task (Gym, University...) or a prayer.
data class CheckItem(
    val name: String,
    val category: String,      // "task" or "prayer"
    val days: Set<Int>,        // 0 = Sunday ... 6 = Saturday
    val checkedDays: Set<Long>,
    val skippedDays: Set<Long> = emptySet(),  // days marked "skip" — neutral, no streak break
    val reminderMinutes: Int? = null,  // daily reminder time, minutes since midnight (null = none)
    val isCounter: Boolean = false,  // count how many times a day, instead of once
    val counts: Map<Long, Int> = emptyMap(),  // day -> count (counter tasks only)
    val unit: String = "times"  // what one count means: times, hours, litres...
)

// A saved place: when you're inside its radius, the app asks to check in.
data class Place(
    val name: String,
    val lat: Double,
    val lng: Double,
    val radius: Int,           // meters
    val task: String,          // task it checks in
    val lastAskedDay: Long = -1
)

// A "day" is a day number (days since 1970) — it changes at midnight
// in your timezone. (Plain millis / 86400000 is UTC, which is 5 hours
// behind Pakistan, so before 5am it still showed yesterday.)
fun todayDay(): Long {
    val offset = TimeZone.getDefault().getOffset(System.currentTimeMillis()).toLong()
    return (System.currentTimeMillis() + offset) / 86400000L
}

// 0 = Sunday, 1 = Monday ... 6 = Saturday. (1 Jan 1970 was a Thursday.)
fun todayWeekday(): Int = ((todayDay() + 4) % 7).toInt()

// Today's date as text, e.g. "Monday, 7 December 2026".
fun todayText(): String =
    SimpleDateFormat("EEEE, d MMMM yyyy", Locale.getDefault()).format(Date())

fun dateText(day: Long): String {
    val millis = day * 86400000L
    return SimpleDateFormat("d MMMM yyyy", Locale.getDefault()).format(Date(millis))
}

// A day number as full text, e.g. "Tuesday, 1 December 2026".
fun fullDateText(day: Long): String {
    val millis = day * 86400000L
    return SimpleDateFormat("EEEE, d MMMM yyyy", Locale.getDefault()).format(Date(millis))
}

// Weekday of a day number: 0 = Sunday ... 6 = Saturday.
fun weekdayOf(day: Long): Int = ((day + 4) % 7).toInt()

fun appliesOn(day: Long, applicableDays: Set<Int>, skippedDays: Set<Long> = emptySet()): Boolean =
    weekdayOf(day) in applicableDays && day !in skippedDays

fun previousApplicableDay(from: Long, applicableDays: Set<Int>, skippedDays: Set<Long> = emptySet()): Long {
    var d = from
    while (!appliesOn(d, applicableDays, skippedDays)) d -= 1
    return d
}

// Streak ending today (or the last day it applies, if today isn't done yet).
// Only counts days the task applies to, so weekends off don't break it.
// Skipped days are neutral — they don't break the streak either.
fun currentStreak(days: Set<Long>, applicableDays: Set<Int>, skippedDays: Set<Long> = emptySet()): Int {
    if (applicableDays.isEmpty()) return 0
    var day = todayDay()
    while (!appliesOn(day, applicableDays, skippedDays)) day -= 1
    if (day !in days) {
        day = previousApplicableDay(day - 1, applicableDays, skippedDays)
    }
    var streak = 0
    while (day >= 0 && day in days) {
        streak++
        day = previousApplicableDay(day - 1, applicableDays, skippedDays)
    }
    return streak
}

// How many days it applies to inside a range (for the completion %).
// Skipped days don't count, so skipping never lowers the %.
fun applicableDaysInRange(item: CheckItem, from: Long, to: Long): Int {
    var count = 0
    var d = from
    while (d <= to) {
        if (weekdayOf(d) in item.days && d !in item.skippedDays) count++
        d++
    }
    return count
}

fun countInRange(days: Set<Long>, from: Long, to: Long): Int =
    days.count { it in from..to }

val ALL_DAYS: Set<Int> = (0..6).toSet()
val DAY_LABELS = arrayOf("Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat")

// The three logo colors, used across the UI.
val LogoRed = Color(0xFFE53935)
val LogoOrange = Color(0xFFFB8C00)
val LogoTeal = Color(0xFF00897B)

// Aesthetic font for the splash screen (font files live in res/font).
val Poppins = FontFamily(
    Font(R.font.poppins_bold, FontWeight.Bold),
    Font(R.font.poppins_medium, FontWeight.Medium)
)

fun hasLocationPermission(context: Context): Boolean {
    return ContextCompat.checkSelfPermission(
        context, Manifest.permission.ACCESS_FINE_LOCATION
    ) == PackageManager.PERMISSION_GRANTED ||
        ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
}

// Best last-known location across GPS + network, or null.
fun bestLastKnownLocation(context: Context): Location? {
    val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
    var best: Location? = null
    for (provider in listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)) {
        try {
            val loc = lm.getLastKnownLocation(provider)
            if (loc != null && (best == null || loc.time > best.time)) best = loc
        } catch (e: SecurityException) {
            // No location permission.
        }
    }
    return best
}

// Gets one location fix. A fresh last-known (under 2 minutes old) is
// used straight away; otherwise it asks GPS + network for a new fix
// and waits up to timeoutMs, falling back to last-known.
// (The old version always trusted last-known, which can be hours old
// in the background — that's why place check-in only worked sometimes.)
// Fully offline — uses the phone's GPS, no internet, no Play Services.
fun getCurrentLocation(
    context: Context,
    timeoutMs: Long = 10000,
    onLocation: (Location?) -> Unit
) {
    val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
    val lastKnown = bestLastKnownLocation(context)
    val freshEnough = lastKnown != null &&
        System.currentTimeMillis() - lastKnown.time < 2 * 60 * 1000L &&
        (!lastKnown.hasAccuracy() || lastKnown.accuracy <= 50f)
    if (freshEnough) {
        onLocation(lastKnown)
        return
    }
    var done = false
    var bestFix: Location? = null
    val handler = Handler(Looper.getMainLooper())
    var listener: LocationListener? = null
    fun finish(loc: Location?) {
        if (done) return
        done = true
        handler.removeCallbacksAndMessages(null)
        val l = listener
        if (l != null) {
            try {
                lm.removeUpdates(l)
            } catch (e: Exception) {
                // Already removed.
            }
        }
        onLocation(loc ?: bestFix ?: lastKnown)
    }
    val locListener = object : LocationListener {
        override fun onLocationChanged(location: Location) {
            // Keep the most accurate fix seen. A fuzzy first fix
            // (often the network provider, hundreds of meters off)
            // used to end the check immediately and could say
            // "at work" from home — now we wait for a fix accurate
            // to 30 m or better, or use the best one at timeout.
            val best = bestFix
            if (best == null ||
                (location.hasAccuracy() && (!best.hasAccuracy() ||
                    location.accuracy < best.accuracy))
            ) {
                bestFix = location
            }
            if (!location.hasAccuracy() || location.accuracy <= 30f) {
                finish(location)
            }
        }

        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
        override fun onProviderEnabled(provider: String) {}
        override fun onProviderDisabled(provider: String) {}
    }
    listener = locListener
    var requested = false
    for (provider in listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)) {
        try {
            if (lm.isProviderEnabled(provider)) {
                lm.requestLocationUpdates(provider, 0L, 0f, locListener, Looper.getMainLooper())
                requested = true
            }
        } catch (e: SecurityException) {
            // No location permission.
        } catch (e: IllegalArgumentException) {
            // Provider doesn't exist on this phone.
        }
    }
    if (!requested) {
        onLocation(lastKnown)
        return
    }
    handler.postDelayed({ finish(null) }, timeoutMs)
}

// True when the location is inside the place's radius.
// A fix whose accuracy is worse than 50 m is too fuzzy to trust —
// it can put you "at work" while you're at home — so it never
// triggers. A small accuracy margin (up to 25 m) still counts so a
// slightly fuzzy indoor fix works, but the margin alone can no
// longer pull a clearly-outside point inside.
// It only ever asks — never checks in silently.
fun isNearPlace(loc: Location, place: Place): Boolean {
    if (loc.hasAccuracy() && loc.accuracy > 50f) return false
    val results = FloatArray(1)
    Location.distanceBetween(loc.latitude, loc.longitude, place.lat, place.lng, results)
    val margin = if (loc.hasAccuracy()) loc.accuracy.coerceAtMost(25f) else 0f
    return results[0] <= place.radius + margin
}

// Pulls coordinates out of a pasted Google Maps link.
// Works with .../@31.76016,72.90175,17z, ?q=31.76,72.90, and !3d31.76!4d72.90.
fun parseCoordsFromLink(link: String): Pair<Double, Double>? {
    // !3dLAT!4dLNG (Google Maps place links — the exact place, not the map center)
    val d3 = Regex("!3d(-?\\d+\\.\\d+)!4d(-?\\d+\\.\\d+)").find(link)
    if (d3 != null) {
        val lat = d3.groupValues[1].toDoubleOrNull()
        val lng = d3.groupValues[2].toDoubleOrNull()
        if (lat != null && lng != null) return lat to lng
    }
    // @LAT,LNG or q=LAT,LNG or a plain LAT,LNG in the link
    val coord = Regex("(-?\\d{1,2}\\.\\d+)\\s*,\\s*(-?\\d{1,3}\\.\\d+)").find(link)
    if (coord != null) {
        val lat = coord.groupValues[1].toDoubleOrNull()
        val lng = coord.groupValues[2].toDoubleOrNull()
        if (lat != null && lng != null && lat in -90.0..90.0 && lng in -180.0..180.0) {
            return lat to lng
        }
    }
    return null
}

// Pulls the place name out of a /place/Name/... link.
fun parseNameFromLink(link: String): String? {
    val m = Regex("/place/([^/@?]+)").find(link) ?: return null
    return try {
        java.net.URLDecoder.decode(m.groupValues[1], "UTF-8")
    } catch (e: Exception) {
        m.groupValues[1].replace("+", " ").replace("%20", " ")
    }
}

// Follows a short link (maps.app.goo.gl) to the full Google Maps link.
// Returns the full link, or null if it can't be reached. Needs internet.
fun expandShortLink(link: String): String? {
    return try {
        val conn = java.net.URL(link).openConnection() as java.net.HttpURLConnection
        conn.instanceFollowRedirects = true
        conn.connectTimeout = 8000
        conn.readTimeout = 8000
        conn.requestMethod = "GET"
        conn.connect()
        val finalUrl = conn.url.toString()
        conn.disconnect()
        finalUrl
    } catch (e: Exception) {
        null
    }
}

// ---- Prayer times (Karachi method: Fajr and Isha at 18 deg) ----
// Standard solar calculation. Returns minutes from midnight (local time).

private fun fixAngle(a: Double): Double {
    var x = a % 360.0
    if (x < 0) x += 360.0
    return x
}

private fun fixHour(a: Double): Double {
    var x = a % 24.0
    if (x < 0) x += 24.0
    return x
}

private fun sinDeg(d: Double) = sin(Math.toRadians(d))
private fun cosDeg(d: Double) = cos(Math.toRadians(d))
private fun tanDeg(d: Double) = tan(Math.toRadians(d))
private fun asinDeg(x: Double) = Math.toDegrees(asin(x.coerceIn(-1.0, 1.0)))
private fun acosDeg(x: Double) = Math.toDegrees(acos(x.coerceIn(-1.0, 1.0)))
private fun atan2Deg(y: Double, x: Double) = Math.toDegrees(atan2(y, x))
private fun acotDeg(x: Double) = Math.toDegrees(atan(1.0 / x))

private fun julianDay(year: Int, month: Int, day: Int): Double {
    var y = year
    var m = month
    if (m <= 2) {
        y -= 1
        m += 12
    }
    val a = y / 100
    val b = 2 - a + a / 4
    return floor(365.25 * (y + 4716)) + floor(30.6001 * (m + 1)) + day + b - 1524.5
}

// Sun position: declination (deg) and equation of time (hours).
private fun sunPosition(jd: Double): Pair<Double, Double> {
    val d = jd - 2451545.0
    val g = fixAngle(357.529 + 0.98560028 * d)
    val q = fixAngle(280.459 + 0.98564736 * d)
    val l = fixAngle(q + 1.915 * sinDeg(g) + 0.020 * sinDeg(2 * g))
    val e = 23.439 - 0.00000036 * d
    val decl = asinDeg(sinDeg(e) * sinDeg(l))
    var ra = atan2Deg(cosDeg(e) * sinDeg(l), cosDeg(l)) / 15.0
    ra = fixHour(ra)
    val eqTime = q / 15.0 - ra
    return decl to eqTime
}

private fun midDay(jd: Double): Double {
    val eqTime = sunPosition(jd).second
    return fixHour(12.0 - eqTime)
}

// Time when the sun is at the given angle. Morning = Fajr/Sunrise.
private fun sunAngleTime(angle: Double, jd: Double, lat: Double, morning: Boolean): Double {
    val decl = sunPosition(jd).first
    val noon = midDay(jd)
    val t = (1.0 / 15.0) * acosDeg(
        (-sinDeg(angle) - sinDeg(decl) * sinDeg(lat)) /
            (cosDeg(decl) * cosDeg(lat))
    )
    return noon + if (morning) -t else t
}

private fun asrTime(jd: Double, lat: Double, factor: Double = 1.0): Double {
    val decl = sunPosition(jd).first
    val angle = -acotDeg(factor + tanDeg(abs(lat - decl)))
    return sunAngleTime(angle, jd, lat, morning = false)
}

// Prayer times for a date and place. Returns minutes from midnight.
fun prayerTimesMinutes(year: Int, month: Int, day: Int, lat: Double, lng: Double, tzHours: Double): Map<String, Int> {
    val jd = julianDay(year, month, day)
    val adjust = tzHours - lng / 15.0
    fun toMinutes(hours: Double): Int {
        val h = fixHour(hours + adjust)
        return (h * 60.0).toInt()
    }
    return mapOf(
        "Fajr" to toMinutes(sunAngleTime(18.0, jd, lat, morning = true)),
        "Zuhur" to toMinutes(midDay(jd)),
        "Asr" to toMinutes(asrTime(jd, lat)),
        "Maghrib" to toMinutes(sunAngleTime(0.833, jd, lat, morning = false)),
        "Isha" to toMinutes(sunAngleTime(18.0, jd, lat, morning = false))
    )
}

// Prayer times for the date in the given calendar.
fun prayerTimesFor(cal: Calendar, lat: Double, lng: Double): Map<String, Int> {
    val tzHours = TimeZone.getDefault().getOffset(cal.timeInMillis) / 3600000.0
    return prayerTimesMinutes(
        cal.get(Calendar.YEAR), cal.get(Calendar.MONTH) + 1, cal.get(Calendar.DAY_OF_MONTH),
        lat, lng, tzHours
    )
}

// Minutes from midnight as "5:24 AM".
fun formatMinutes(minutes: Int): String {
    val h24 = minutes / 60
    val m = minutes % 60
    val amPm = if (h24 < 12) "AM" else "PM"
    val h12 = when (h24 % 12) {
        0 -> 12
        else -> h24 % 12
    }
    return "$h12:${m.toString().padStart(2, '0')} $amPm"
}

// ---- Prayer alarms and notifications (fully offline) ----

fun prayerAlarmIntent(context: Context, prayer: String): PendingIntent {
    val intent = Intent(context, PrayerAlarmReceiver::class.java).apply {
        putExtra("prayer", prayer)
    }
    return PendingIntent.getBroadcast(
        context, prayer.hashCode(), intent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )
}

fun triggerMillis(cal: Calendar, minutes: Int): Long {
    return Calendar.getInstance().apply {
        set(Calendar.YEAR, cal.get(Calendar.YEAR))
        set(Calendar.MONTH, cal.get(Calendar.MONTH))
        set(Calendar.DAY_OF_MONTH, cal.get(Calendar.DAY_OF_MONTH))
        set(Calendar.HOUR_OF_DAY, minutes / 60)
        set(Calendar.MINUTE, minutes % 60)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis
}

// Your own adjustment to a prayer's notification time, in minutes
// (negative = earlier, positive = later). 0 = the calculated time.
fun prayerOffsetMinutes(context: Context, prayer: String): Int {
    return context.getSharedPreferences("trackero", Context.MODE_PRIVATE)
        .getInt("prayer_offset_$prayer", 0)
}

fun setPrayerOffsetMinutes(context: Context, prayer: String, minutes: Int) {
    context.getSharedPreferences("trackero", Context.MODE_PRIVATE)
        .edit().putInt("prayer_offset_$prayer", minutes.coerceIn(-120, 120)).apply()
}

// Schedules the next occurrence of each prayer (today if still to come,
// otherwise tomorrow). Safe to call again: it replaces the old alarms.
fun schedulePrayerAlarms(context: Context) {
    val prefs = context.getSharedPreferences("trackero", Context.MODE_PRIVATE)
    if (!prefs.getBoolean("prayer_reminders", false)) return
    val lat = prefs.getFloat("prayer_lat", 32.0836f).toDouble()
    val lng = prefs.getFloat("prayer_lng", 72.6711f).toDouble()
    val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
    val now = System.currentTimeMillis()
    val today = Calendar.getInstance()
    val tomorrow = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, 1) }
    val timesToday = prayerTimesFor(today, lat, lng)
    val timesTomorrow = prayerTimesFor(tomorrow, lat, lng)
    val exactAllowed = Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
        am.canScheduleExactAlarms()
    for (name in listOf("Fajr", "Zuhur", "Asr", "Maghrib", "Isha")) {
        val minutesToday = timesToday[name] ?: continue
        val minutesTomorrow = timesTomorrow[name] ?: continue
        val offsetMs = prayerOffsetMinutes(context, name) * 60000L
        var trigger = triggerMillis(today, minutesToday) + offsetMs
        if (trigger <= now) trigger = triggerMillis(tomorrow, minutesTomorrow) + offsetMs
        val pi = prayerAlarmIntent(context, name)
        if (exactAllowed) {
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, pi)
        } else {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, pi)
        }
    }
}

fun cancelPrayerAlarms(context: Context) {
    val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
    for (name in listOf("Fajr", "Zuhur", "Asr", "Maghrib", "Isha")) {
        am.cancel(prayerAlarmIntent(context, name))
    }
}

// ---- Per-habit reminders: one daily reminder time per task. ----

// Fires at a task's reminder time, shows the notification, and
// schedules tomorrow's. Also reschedules everything after a reboot.
class TaskReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
            scheduleAllTaskReminders(context)
            // NOTE: do NOT start the step service here. Android 12+ forbids
            // starting a foreground service from a background receiver and
            // crashes the app. It restarts when the user opens the app.
            return
        }
        val name = intent.getStringExtra("task_name") ?: return
        showTaskReminderNotification(context, name)
        // Schedule tomorrow's.
        val prefs = context.getSharedPreferences("trackero", Context.MODE_PRIVATE)
        val v2 = prefs.getString("items_v2", null) ?: return
        val item = v2.split(";;").mapNotNull { part ->
            val p = part.split("|")
            if (p.size >= 6 && p[0] == name) p[5].toIntOrNull() else null
        }.firstOrNull() ?: return
        scheduleTaskReminder(context, name, item)
    }
}

fun taskReminderIntent(context: Context, taskName: String): PendingIntent {
    val intent = Intent(context, TaskReminderReceiver::class.java).apply {
        putExtra("task_name", taskName)
    }
    return PendingIntent.getBroadcast(
        context, taskName.hashCode(), intent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )
}

// Schedules the next occurrence of a task's daily reminder
// (today if still to come, otherwise tomorrow).
fun scheduleTaskReminder(context: Context, taskName: String, minutes: Int) {
    val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
    val now = System.currentTimeMillis()
    val today = Calendar.getInstance()
    val tomorrow = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, 1) }
    var trigger = triggerMillis(today, minutes)
    if (trigger <= now) trigger = triggerMillis(tomorrow, minutes)
    val pi = taskReminderIntent(context, taskName)
    val exactAllowed = Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
        am.canScheduleExactAlarms()
    if (exactAllowed) {
        am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, pi)
    } else {
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, pi)
    }
}

fun cancelTaskReminder(context: Context, taskName: String) {
    val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
    am.cancel(taskReminderIntent(context, taskName))
}

// Schedules every task that has a reminder time. Called when a
// reminder is set and after a reboot.
fun scheduleAllTaskReminders(context: Context) {
    val prefs = context.getSharedPreferences("trackero", Context.MODE_PRIVATE)
    val v2 = prefs.getString("items_v2", null) ?: return
    if (v2.isBlank()) return
    v2.split(";;").forEach { part ->
        val p = part.split("|")
        if (p.size >= 6) {
            val minutes = p[5].toIntOrNull()
            if (minutes != null) scheduleTaskReminder(context, p[0], minutes)
        }
    }
}

fun showTaskReminderNotification(context: Context, taskName: String) {
    val channelId = "task_reminders"
    val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        val channel = NotificationChannel(channelId, "Habit reminders", NotificationManager.IMPORTANCE_DEFAULT)
        nm.createNotificationChannel(channel)
    }
    val openIntent = Intent(context, MainActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
    }
    val pi = PendingIntent.getActivity(
        context, 0, openIntent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )
    val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        Notification.Builder(context, channelId)
    } else {
        @Suppress("DEPRECATION")
        Notification.Builder(context)
    }
    builder.setContentTitle("Time for $taskName")
        .setContentText("Tap to check in.")
        .setSmallIcon(android.R.drawable.ic_dialog_info)
        .setContentIntent(pi)
        .setAutoCancel(true)
    nm.notify(taskName.hashCode(), builder.build())
}

fun showPrayerNotification(context: Context, prayer: String) {
    val channelId = "prayer_reminders"
    val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        val channel = NotificationChannel(channelId, "Prayer reminders", NotificationManager.IMPORTANCE_DEFAULT)
        nm.createNotificationChannel(channel)
    }
    val openIntent = Intent(context, MainActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
    }
    val pi = PendingIntent.getActivity(
        context, 0, openIntent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )
    val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        Notification.Builder(context, channelId)
    } else {
        @Suppress("DEPRECATION")
        Notification.Builder(context)
    }
    val notification = builder
        .setSmallIcon(android.R.drawable.ic_dialog_info)
        .setContentTitle("It's time for $prayer")
        .setContentText("Tap to open Trackero and check in.")
        .setContentIntent(pi)
        .setAutoCancel(true)
        .build()
    nm.notify(prayer.hashCode(), notification)
}

class PrayerAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        // After a reboot, set the alarms again.
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
            schedulePrayerAlarms(context)
            return
        }
        val prayer = intent.getStringExtra("prayer") ?: return
        showPrayerNotification(context, prayer)
        // Schedule the next occurrence of this prayer.
        schedulePrayerAlarms(context)
    }
}

// ---- Background place check-in (fully offline, no Play Services) ----

// Places are saved as: name|lat|lng|radius|task|lastAskedDay ;; ...
fun loadPlaces(context: Context): List<Place> {
    val text = context.getSharedPreferences("trackero", Context.MODE_PRIVATE)
        .getString("places", "") ?: ""
    if (text.isBlank()) return emptyList()
    return text.split(";;").mapNotNull { part ->
        val p = part.split("|")
        if (p.size == 6) {
            val lat = p[1].toDoubleOrNull()
            val lng = p[2].toDoubleOrNull()
            val radius = p[3].toIntOrNull()
            val lastAsked = p[5].toLongOrNull()
            if (lat != null && lng != null && radius != null && lastAsked != null) {
                Place(p[0], lat, lng, radius, p[4], lastAsked)
            } else null
        } else null
    }
}

fun hasBackgroundLocationPermission(context: Context): Boolean {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_BACKGROUND_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
    } else {
        true
    }
}

// True when the phone lets Trackero run in the background (not battery
// optimized). Without this, the phone holds prayer and place
// notifications until you open the app.
fun isBatteryOptimizationIgnored(context: Context): Boolean {
    val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
    return pm.isIgnoringBatteryOptimizations(context.packageName)
}

// True when the app may use exact alarms (Android 12+). Exact alarms are
// what make prayer and place notifications fire on time in the background.
fun canScheduleExactAlarms(context: Context): Boolean {
    val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
    return Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am.canScheduleExactAlarms()
}

// Schedules one background place check 15 minutes from now, using an
// exact alarm when allowed so it actually fires while the app is closed.
fun scheduleNextBackgroundCheck(context: Context) {
    val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
    val intent = Intent(context, LocationCheckReceiver::class.java)
    val pi = PendingIntent.getBroadcast(
        context, 0, intent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )
    val trigger = System.currentTimeMillis() + AlarmManager.INTERVAL_FIFTEEN_MINUTES
    if (canScheduleExactAlarms(context)) {
        am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, pi)
    } else {
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, pi)
    }
}

// Turns the background check on or off. Checks about every 15 minutes.
// Each check schedules the next one, so it keeps going while the app
// is closed. (The old inexact repeating alarm was held back by the
// phone until the app opened — that's why notifications only popped
// when you opened it.)
fun setBackgroundCheck(context: Context, enabled: Boolean) {
    val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
    val intent = Intent(context, LocationCheckReceiver::class.java)
    val pi = PendingIntent.getBroadcast(
        context, 0, intent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )
    if (enabled) {
        scheduleNextBackgroundCheck(context)
        registerProximityAlerts(context)
    } else {
        am.cancel(pi)
        removeProximityAlerts(context)
    }
}

// ---- Proximity alerts: the phone itself watches each saved place ----
// The 15-minute alarm chain can be held back by the phone, which is
// why the "you're near work" prompt often only appeared when the app
// was opened. A proximity alert is managed by Android itself and
// fires the moment you enter a place's radius, app closed or not.
// The alarm chain stays as a backup. Fully offline, no Play Services.

fun proximityIntent(context: Context, placeName: String): PendingIntent {
    val intent = Intent(context, ProximityReceiver::class.java).apply {
        action = "com.example.trackerov1.PROXIMITY"
        putExtra("place", placeName)
    }
    // FLAG_MUTABLE is required on Android 12+ so the system can add
    // its "entering" extra to the intent it delivers.
    val mutableFlag = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        PendingIntent.FLAG_MUTABLE
    } else {
        0
    }
    val flags = PendingIntent.FLAG_UPDATE_CURRENT or mutableFlag
    return PendingIntent.getBroadcast(context, placeName.hashCode(), intent, flags)
}

// (Re)registers one proximity alert per saved place. Safe to call
// any time: old alerts are removed first. Does nothing when the
// background check is off or background location isn't allowed.
fun registerProximityAlerts(context: Context) {
    removeProximityAlerts(context)
    val prefs = context.getSharedPreferences("trackero", Context.MODE_PRIVATE)
    if (!prefs.getBoolean("bg_check", false)) return
    if (!hasLocationPermission(context) || !hasBackgroundLocationPermission(context)) return
    val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
    val names = mutableSetOf<String>()
    for (place in loadPlaces(context)) {
        try {
            lm.addProximityAlert(
                place.lat, place.lng, place.radius.toFloat(), -1L,
                proximityIntent(context, place.name)
            )
            names.add(place.name)
        } catch (e: SecurityException) {
            // Location permission was taken away — skip quietly.
        } catch (e: IllegalArgumentException) {
            // Bad coordinates — skip this place.
        }
    }
    prefs.edit().putStringSet("proximity_places", names).apply()
}

// Removes every proximity alert we registered earlier.
fun removeProximityAlerts(context: Context) {
    val prefs = context.getSharedPreferences("trackero", Context.MODE_PRIVATE)
    val names = prefs.getStringSet("proximity_places", emptySet()) ?: emptySet()
    if (names.isEmpty()) return
    val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
    for (name in names) {
        try {
            lm.removeProximityAlert(proximityIntent(context, name))
        } catch (e: SecurityException) {
            // No permission — nothing we can remove.
        }
    }
    prefs.edit().putStringSet("proximity_places", emptySet()).apply()
}

// Fires when Android thinks you entered a saved place. The alert
// alone can be fuzzy, so it verifies with a fresh, accurate fix
// before notifying — and still only asks, never checks in silently.
class ProximityReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val entering = intent.getBooleanExtra(
            LocationManager.KEY_PROXIMITY_ENTERING, false
        )
        if (!entering) return
        val prefs = context.getSharedPreferences("trackero", Context.MODE_PRIVATE)
        if (!prefs.getBoolean("bg_check", false)) return
        val name = intent.getStringExtra("place") ?: return
        val place = loadPlaces(context).firstOrNull { it.name == name } ?: return
        val today = todayDay()
        if (place.lastAskedDay == today) return
        val notified = prefs.getStringSet("notified_places", emptySet())
            ?.toMutableSet() ?: mutableSetOf()
        val key = "${place.name}|$today"
        if (key in notified) return
        val pending = goAsync()
        getCurrentLocation(context, timeoutMs = 8000) { loc ->
            try {
                if (loc != null &&
                    System.currentTimeMillis() - loc.time < 10 * 60 * 1000L &&
                    isNearPlace(loc, place)
                ) {
                    showNearPlaceNotification(context, place)
                    notified.add(key)
                    prefs.edit().putStringSet("notified_places", notified).apply()
                }
            } finally {
                pending.finish()
            }
        }
    }
}

fun showNearPlaceNotification(context: Context, place: Place) {
    val channelId = "place_alerts"
    val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        val channel = NotificationChannel(channelId, "Place check-ins", NotificationManager.IMPORTANCE_DEFAULT)
        nm.createNotificationChannel(channel)
    }
    val openIntent = Intent(context, MainActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
    }
    val pi = PendingIntent.getActivity(
        context, 0, openIntent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )
    val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        Notification.Builder(context, channelId)
    } else {
        @Suppress("DEPRECATION")
        Notification.Builder(context)
    }
    val notification = builder
        .setSmallIcon(android.R.drawable.ic_dialog_map)
        .setContentTitle("You're near ${place.name}")
        .setContentText("Tap to check in to ${place.task}.")
        .setContentIntent(pi)
        .setAutoCancel(true)
        .build()
    nm.notify(place.name.hashCode(), notification)
}

class LocationCheckReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val prefs = context.getSharedPreferences("trackero", Context.MODE_PRIVATE)
        // After a reboot, start the background check again if it was on.
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
            if (prefs.getBoolean("bg_check", false)) {
                // Restarts the alarm chain and re-registers the
                // proximity alerts (Android forgets them on reboot).
                setBackgroundCheck(context, true)
            }
            return
        }
        if (!prefs.getBoolean("bg_check", false)) return
        // Schedule the next check first, so the background check keeps
        // going even if there are no places or no location right now.
        scheduleNextBackgroundCheck(context)
        val places = loadPlaces(context)
        if (places.isEmpty()) return
        // Fresh fix, not just last-known: last-known can be hours old
        // in the background, which is why this only worked sometimes.
        // goAsync keeps the process alive while the fix comes in.
        val pending = goAsync()
        getCurrentLocation(context, timeoutMs = 8000) { loc ->
            try {
                // Ignore a stale fix: it doesn't say where you are now.
                if (loc != null &&
                    System.currentTimeMillis() - loc.time < 10 * 60 * 1000L
                ) {
                    val today = todayDay()
                    // Only notify once per place per day.
                    val notified = prefs.getStringSet("notified_places", emptySet())
                        ?.toMutableSet() ?: mutableSetOf()
                    for (place in places) {
                        if (place.lastAskedDay == today) continue
                        val key = "${place.name}|$today"
                        if (key in notified) continue
                        if (isNearPlace(loc, place)) {
                            showNearPlaceNotification(context, place)
                            notified.add(key)
                            prefs.edit().putStringSet("notified_places", notified).apply()
                            break
                        }
                    }
                }
            } finally {
                pending.finish()
            }
        }
    }
}

// ---- Automatic steps (phone's step counter, same sensor Samsung Health reads) ----

fun hasActivityRecognitionPermission(context: Context): Boolean {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACTIVITY_RECOGNITION
        ) == PackageManager.PERMISSION_GRANTED
    } else {
        true
    }
}

// ---- Step-service watchdog ----
// Samsung (and Android itself) sometimes kills the step foreground
// service in the background, and then steps silently stop counting.
// This exact-alarm chain checks every 30 minutes and restarts the
// service if it should be on. Each check schedules the next one,
// like the prayer and place-check chains.

fun scheduleStepWatchdog(context: Context, delayMinutes: Long = 30) {
    val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
    val intent = Intent(context, StepWatchdogReceiver::class.java)
    val pi = PendingIntent.getBroadcast(
        context, 2001, intent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )
    val trigger = System.currentTimeMillis() + delayMinutes * 60 * 1000L
    try {
        if (canScheduleExactAlarms(context)) {
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, pi)
        } else {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, pi)
        }
    } catch (e: SecurityException) {
        // Exact alarms not allowed — the inexact fallback above is
        // only reached when canScheduleExactAlarms said yes, so this
        // is just belt and braces. Never crash over an alarm.
        try {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, pi)
        } catch (e2: Exception) {
            // Give up quietly; opening the app re-arms everything.
        }
    }
}

class StepWatchdogReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val prefs = context.getSharedPreferences("trackero", Context.MODE_PRIVATE)
        // Only keep the service alive if the user turned all-day
        // counting on (the service marks itself on when it starts).
        if (!prefs.getBoolean("step_service_on", false)) return
        if (!hasActivityRecognitionPermission(context)) return
        // BOOT_COMPLETED is one of Android's exemptions that allows
        // starting a foreground service from the background, and
        // StepCounterService.start already swallows any failure —
        // so this can never crash the app, worst case counting
        // resumes when the app is next opened.
        StepCounterService.start(context)
        scheduleStepWatchdog(context)
    }
}

// Turns a step-counter reading (total steps since boot) into today's count.
// Returns null only if something is wrong. Handles a new day and reboots.
fun sensorStepsToday(context: Context, sensorValue: Float, today: Long): Int {
    val prefs = context.getSharedPreferences("trackero", Context.MODE_PRIVATE)
    var baseline = prefs.getFloat("step_baseline", -1f)
    var baselineDay = prefs.getLong("step_baseline_day", -1L)
    if (baseline < 0 || baselineDay != today) {
        // New day (or first run): today's count starts from this reading.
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
        // Phone rebooted: the counter restarted. Start fresh from here.
        baseline = sensorValue
        todaySteps = 0
        prefs.edit()
            .putFloat("step_baseline", baseline)
            .putLong("step_baseline_day", baselineDay)
            .apply()
    }
    return todaySteps
}

// ---- Backup & restore: everything Trackero knows, in one JSON file. ----
// Fully offline: the file goes wherever you choose (Downloads, Drive...).
// It holds tasks + prayers with every check-in, steps, moods, places,
// prayer location + offsets, and the reminder toggles. It does NOT hold
// the step sensor's live baseline or today's "already asked" list —
// those rebuild themselves on first use.

fun buildBackupJson(context: Context): String {
    val prefs = context.getSharedPreferences("trackero", Context.MODE_PRIVATE)
    val offsets = JSONObject()
    for (name in listOf("Fajr", "Zuhur", "Asr", "Maghrib", "Isha")) {
        offsets.put(name, prefs.getInt("prayer_offset_$name", 0))
    }
    return JSONObject().apply {
        put("app", "Trackero")
        put("version", 1)
        put("items", prefs.getString("items_v2", "") ?: "")
        put("steps", prefs.getString("steps", "") ?: "")
        put("moods", prefs.getString("moods", "") ?: "")
        put("places", prefs.getString("places", "") ?: "")
        put("prayer_lat", prefs.getFloat("prayer_lat", 32.0836f).toDouble())
        put("prayer_lng", prefs.getFloat("prayer_lng", 72.6711f).toDouble())
        put("prayer_reminders", prefs.getBoolean("prayer_reminders", false))
        put("prayers_enabled", prefs.getBoolean("prayers_enabled", true))
        put("prayer_offsets", offsets)
        put("bg_check", prefs.getBoolean("bg_check", false))
    }.toString()
}

// Writes the backup into the file the user picked. False = it failed.
fun writeBackupFile(context: Context, uri: Uri, json: String): Boolean {
    return try {
        context.contentResolver.openOutputStream(uri)?.use { out ->
            out.write(json.toByteArray(Charsets.UTF_8))
        } != null
    } catch (e: Exception) {
        false
    }
}

// Reads a backup file the user picked. Null = it couldn't be read.
fun readBackupFile(context: Context, uri: Uri): String? {
    return try {
        context.contentResolver.openInputStream(uri)?.use { input ->
            input.readBytes().toString(Charsets.UTF_8)
        }
    } catch (e: Exception) {
        null
    }
}

// Restores a backup file into the app's storage.
// False = not a Trackero backup, nothing was changed.
fun restoreBackupJson(context: Context, jsonText: String): Boolean {
    return try {
        val root = JSONObject(jsonText)
        if (root.optString("app") != "Trackero") return false
        val offsets = root.optJSONObject("prayer_offsets")
        val editor = context.getSharedPreferences("trackero", Context.MODE_PRIVATE).edit()
        editor.putString("items_v2", root.optString("items", ""))
        editor.putString("steps", root.optString("steps", ""))
        editor.putString("moods", root.optString("moods", ""))
        editor.putString("places", root.optString("places", ""))
        editor.putFloat("prayer_lat", root.optDouble("prayer_lat", 32.0836).toFloat())
        editor.putFloat("prayer_lng", root.optDouble("prayer_lng", 72.6711).toFloat())
        editor.putBoolean("prayer_reminders", root.optBoolean("prayer_reminders", false))
        editor.putBoolean("prayers_enabled", root.optBoolean("prayers_enabled", true))
        editor.putBoolean("bg_check", root.optBoolean("bg_check", false))
        if (offsets != null) {
            for (name in listOf("Fajr", "Zuhur", "Asr", "Maghrib", "Isha")) {
                editor.putInt("prayer_offset_$name", offsets.optInt(name, 0))
            }
        }
        editor.apply()
        true
    } catch (e: Exception) {
        false
    }
}

// Suggested file name, e.g. trackero-backup-2026-12-09.json.
fun backupFileName(): String {
    val date = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date())
    return "trackero-backup-$date.json"
}

class MainActivity : ComponentActivity() {

    // Items are saved on the phone as one line of text:
    // name|category|days|checkedDays ;; name|category|days|checkedDays ...
    private fun saveItems(context: Context, items: List<CheckItem>) {
        val text = items.joinToString(";;") { item ->
            val days = item.days.sorted().joinToString(",")
            val checked = item.checkedDays.sorted().joinToString(",")
            val skipped = item.skippedDays.sorted().joinToString(",")
            val reminder = item.reminderMinutes?.toString() ?: ""
            val counter = if (item.isCounter) "1" else "0"
            val counts = item.counts.entries.sortedBy { it.key }
                .joinToString(",") { "${it.key}:${it.value}" }
            val unit = item.unit.replace("|", " ").replace(";;", " ")
                .trim().ifBlank { "times" }
            "${item.name}|${item.category}|$days|$checked|$skipped|$reminder|$counter|$counts|$unit"
        }
        context.getSharedPreferences("trackero", Context.MODE_PRIVATE)
            .edit().putString("items_v2", text).apply()
    }

    private fun loadItems(context: Context): List<CheckItem> {
        val prefs = context.getSharedPreferences("trackero", Context.MODE_PRIVATE)
        val v2 = prefs.getString("items_v2", null)
        if (v2 != null) {
            if (v2.isBlank()) return emptyList()
            return v2.split(";;").mapNotNull { part ->
                val p = part.split("|")
                if (p.size == 4) {
                    // Old format (no skipped days, no reminder).
                    val days = p[2].split(",").mapNotNull { it.toIntOrNull() }.toSet()
                    val checked = p[3].split(",").mapNotNull { it.toLongOrNull() }.toSet()
                    CheckItem(p[0], p[1], days, checked)
                } else if (p.size == 5) {
                    // No reminder yet.
                    val days = p[2].split(",").mapNotNull { it.toIntOrNull() }.toSet()
                    val checked = p[3].split(",").mapNotNull { it.toLongOrNull() }.toSet()
                    val skipped = p[4].split(",").mapNotNull { it.toLongOrNull() }.toSet()
                    CheckItem(p[0], p[1], days, checked, skipped)
                } else if (p.size == 6) {
                    val days = p[2].split(",").mapNotNull { it.toIntOrNull() }.toSet()
                    val checked = p[3].split(",").mapNotNull { it.toLongOrNull() }.toSet()
                    val skipped = p[4].split(",").mapNotNull { it.toLongOrNull() }.toSet()
                    val reminder = p[5].toIntOrNull()
                    CheckItem(p[0], p[1], days, checked, skipped, reminder)
                } else if (p.size >= 7) {
                    // Counter tasks: 7th part is 1/0, 8th part is day:count pairs.
                    val days = p[2].split(",").mapNotNull { it.toIntOrNull() }.toSet()
                    val checked = p[3].split(",").mapNotNull { it.toLongOrNull() }.toSet()
                    val skipped = p[4].split(",").mapNotNull { it.toLongOrNull() }.toSet()
                    val reminder = p[5].toIntOrNull()
                    val isCounter = p[6] == "1"
                    val counts = if (p.size >= 8) {
                        p[7].split(",").mapNotNull { pair ->
                            val kv = pair.split(":")
                            if (kv.size == 2) {
                                val d = kv[0].toLongOrNull()
                                val c = kv[1].toIntOrNull()
                                if (d != null && c != null) d to c else null
                            } else null
                        }.toMap()
                    } else emptyMap()
                    val unit = if (p.size >= 9 && p[8].isNotBlank()) p[8] else "times"
                    CheckItem(p[0], p[1], days, checked, skipped, reminder, isCounter, counts, unit)
                } else null
            }
        }
        // Move over from Stage 1 (name|category|checkedDays, every day).
        val old = prefs.getString("items", "") ?: ""
        if (old.isBlank()) return defaultItems()
        val migrated = old.split(";;").mapNotNull { part ->
            val p = part.split("|")
            if (p.size == 3) {
                val checked = p[2].split(",").mapNotNull { it.toLongOrNull() }.toSet()
                CheckItem(p[0], p[1], ALL_DAYS, checked)
            } else null
        }
        saveItems(context, migrated)
        prefs.edit().remove("items").apply()
        return migrated
    }

    // The starting list: your 3 tasks and the 5 prayers.
    private fun defaultItems(): List<CheckItem> = listOf(
        CheckItem("Gym", "task", ALL_DAYS, emptySet()),
        CheckItem("University", "task", setOf(1, 2, 3, 4, 5), emptySet()),
        CheckItem("Work", "task", setOf(1, 2, 3, 4, 5), emptySet()),
        CheckItem("Fajr", "prayer", ALL_DAYS, emptySet()),
        CheckItem("Zuhur", "prayer", ALL_DAYS, emptySet()),
        CheckItem("Asr", "prayer", ALL_DAYS, emptySet()),
        CheckItem("Maghrib", "prayer", ALL_DAYS, emptySet()),
        CheckItem("Isha", "prayer", ALL_DAYS, emptySet())
    )

    // Steps per day are saved as: day:count ; day:count ...
    private fun saveSteps(context: Context, steps: Map<Long, Int>) {
        val text = steps.entries.joinToString(";") { "${it.key}:${it.value}" }
        context.getSharedPreferences("trackero", Context.MODE_PRIVATE)
            .edit().putString("steps", text).apply()
    }

    private fun loadSteps(context: Context): Map<Long, Int> {
        val text = context.getSharedPreferences("trackero", Context.MODE_PRIVATE)
            .getString("steps", "") ?: ""
        if (text.isBlank()) return emptyMap()
        return text.split(";").mapNotNull { part ->
            val p = part.split(":")
            if (p.size == 2) {
                val day = p[0].toLongOrNull()
                val count = p[1].toIntOrNull()
                if (day != null && count != null) day to count else null
            } else null
        }.toMap()
    }

    // Moods are saved as: day:mood;day:mood (mood is 1-5)
    private fun saveMoods(context: Context, moods: Map<Long, Int>) {
        val text = moods.entries.joinToString(";") { "${it.key}:${it.value}" }
        context.getSharedPreferences("trackero", Context.MODE_PRIVATE)
            .edit().putString("moods", text).apply()
    }

    private fun loadMoods(context: Context): Map<Long, Int> {
        val text = context.getSharedPreferences("trackero", Context.MODE_PRIVATE)
            .getString("moods", "") ?: ""
        if (text.isBlank()) return emptyMap()
        return text.split(";").mapNotNull { part ->
            val p = part.split(":")
            if (p.size == 2) {
                val day = p[0].toLongOrNull()
                val mood = p[1].toIntOrNull()
                if (day != null && mood != null) day to mood else null
            } else null
        }.toMap()
    }

    // Places are saved as: name|lat|lng|radius|task|lastAskedDay ;; ...
    private fun savePlaces(context: Context, places: List<Place>) {
        val text = places.joinToString(";;") {
            "${it.name}|${it.lat}|${it.lng}|${it.radius}|${it.task}|${it.lastAskedDay}"
        }
        context.getSharedPreferences("trackero", Context.MODE_PRIVATE)
            .edit().putString("places", text).apply()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Self-heal the automation every time the app opens: if the
        // phone killed the background-check alarm chain, restart it,
        // and re-arm prayer + task-reminder alarms. (A dead chain is
        // why automation sometimes stopped until the app was opened.)
        val bootPrefs = getSharedPreferences("trackero", Context.MODE_PRIVATE)
        if (bootPrefs.getBoolean("bg_check", false)) setBackgroundCheck(this, true)
        schedulePrayerAlarms(this)
        scheduleAllTaskReminders(this)
        // Same self-heal for all-day steps: if counting was on,
        // make sure the service and its watchdog are alive.
        if (bootPrefs.getBoolean("step_service_on", false) &&
            hasActivityRecognitionPermission(this)
        ) {
            StepCounterService.start(this)
            scheduleStepWatchdog(this)
        }
        setContent {
            // Dark UI, always on.
            Trackerov1Theme(darkTheme = true) {
                val context = LocalContext.current
                val items = remember {
                    mutableStateListOf<CheckItem>().apply { addAll(loadItems(this@MainActivity)) }
                }
                val stepsByDay = remember {
                    mutableStateMapOf<Long, Int>().apply { putAll(loadSteps(this@MainActivity)) }
                }
                val places = remember {
                    mutableStateListOf<Place>().apply { addAll(loadPlaces(this@MainActivity)) }
                }
                val today = todayDay()
                // The day shown on the Today tab. Starts on today; the
                // arrows let you go back to view or edit a past day.
                var selectedDay by remember { mutableStateOf(today) }
                val persistItems = {
                    saveItems(this@MainActivity, items)
                    TrackeroWidgetProvider.refreshAll(this@MainActivity)
                }
                val persistSteps = { saveSteps(this@MainActivity, stepsByDay) }
                val moodByDay = remember {
                    mutableStateMapOf<Long, Int>().apply { putAll(loadMoods(this@MainActivity)) }
                }
                val persistMoods = { saveMoods(this@MainActivity, moodByDay) }
                val setMood: (Int) -> Unit = { mood ->
                    if (moodByDay[selectedDay] == mood) {
                        moodByDay.remove(selectedDay)
                    } else {
                        moodByDay[selectedDay] = mood
                    }
                    persistMoods()
                }
                val persistPlaces = {
                    savePlaces(this@MainActivity, places)
                    // Places changed — refresh the proximity alerts
                    // so they watch the new list (no-op if the
                    // background check is off).
                    registerProximityAlerts(this@MainActivity)
                }

                var nearbyPlace by remember { mutableStateOf<Place?>(null) }
                var locationStatus by remember { mutableStateOf("") }

                // Automatic steps from the phone's step counter
                // (the same sensor Samsung Health reads). Only listens
                // while the app is open, so it costs almost no battery.
                val stepSensorManager = remember { context.getSystemService(Context.SENSOR_SERVICE) as SensorManager }
                val stepSensor = remember { stepSensorManager.getDefaultSensor(Sensor.TYPE_STEP_COUNTER) }
                var autoStepsGranted by remember { mutableStateOf(hasActivityRecognitionPermission(context)) }
                val activityLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestPermission()
                ) { granted ->
                    autoStepsGranted = granted
                    if (granted) StepCounterService.start(context)
                }
                val autoStepsOn = autoStepsGranted && stepSensor != null
                // All-day counting: keep the step service running so steps
                // count even with the app closed. Starts on app open too.
                LaunchedEffect(autoStepsOn) {
                    if (autoStepsOn) StepCounterService.start(context)
                }
                DisposableEffect(stepSensor, autoStepsGranted) {
                    var listener: SensorEventListener? = null
                    if (stepSensor != null && autoStepsGranted) {
                        listener = object : SensorEventListener {
                            override fun onSensorChanged(event: SensorEvent) {
                                val todaySteps = sensorStepsToday(context, event.values[0], today)
                                val stored = stepsByDay[today] ?: 0
                                if (todaySteps > stored) {
                                    stepsByDay[today] = todaySteps
                                    persistSteps()
                                }
                            }

                            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
                        }
                        stepSensorManager.registerListener(listener, stepSensor, SensorManager.SENSOR_DELAY_NORMAL)
                    }
                    onDispose {
                        if (listener != null) stepSensorManager.unregisterListener(listener)
                    }
                }

                // Prayer reminders (times calculated for your location).
                val trackeroPrefs = context.getSharedPreferences("trackero", Context.MODE_PRIVATE)
                var prayerRemindersOn by remember { mutableStateOf(trackeroPrefs.getBoolean("prayer_reminders", false)) }
                // Show or hide the whole Prayers section (and prayer reminders).
                var prayersEnabled by remember { mutableStateOf(trackeroPrefs.getBoolean("prayers_enabled", true)) }
                val togglePrayersEnabled: (Boolean) -> Unit = { on ->
                    prayersEnabled = on
                    trackeroPrefs.edit().putBoolean("prayers_enabled", on).apply()
                }
                var prayerLat by remember { mutableStateOf(trackeroPrefs.getFloat("prayer_lat", 32.0836f).toDouble()) }
                var prayerLng by remember { mutableStateOf(trackeroPrefs.getFloat("prayer_lng", 72.6711f).toDouble()) }
                val notificationLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestPermission()
                ) { granted ->
                    if (granted) schedulePrayerAlarms(context)
                }
                val togglePrayerReminders: (Boolean) -> Unit = { on ->
                    prayerRemindersOn = on
                    trackeroPrefs.edit().putBoolean("prayer_reminders", on).apply()
                    if (on) {
                        val needsPermission = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                        if (needsPermission) {
                            notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            schedulePrayerAlarms(context)
                        }
                    } else {
                        cancelPrayerAlarms(context)
                    }
                }
                // Your own adjustment to each prayer's notification time,
                // in minutes. Changing one saves it and reschedules the
                // alarms right away.
                val prayerOffsets = remember {
                    mutableStateMapOf<String, Int>().apply {
                        listOf("Fajr", "Zuhur", "Asr", "Maghrib", "Isha").forEach { name ->
                            put(name, prayerOffsetMinutes(context, name))
                        }
                    }
                }
                val setPrayerOffset: (String, Int) -> Unit = { name, minutes ->
                    val clamped = minutes.coerceIn(-120, 120)
                    prayerOffsets[name] = clamped
                    setPrayerOffsetMinutes(context, name, clamped)
                    if (prayerRemindersOn) schedulePrayerAlarms(context)
                }
                // Backup & restore: one JSON file with everything, saved
                // wherever you choose. No account, no cloud — the file
                // is yours. Restore reloads the whole screen and
                // reschedules prayer + task reminders.
                var backupMessage by remember { mutableStateOf("") }
                val exportBackupLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.CreateDocument("application/json")
                ) { uri ->
                    if (uri == null) return@rememberLauncherForActivityResult
                    backupMessage = if (writeBackupFile(context, uri, buildBackupJson(context))) {
                        "Backup saved ✓"
                    } else {
                        "Couldn't save the backup — try again"
                    }
                }
                val importBackupLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.GetContent()
                ) { uri ->
                    if (uri == null) return@rememberLauncherForActivityResult
                    val text = readBackupFile(context, uri)
                    if (text == null) {
                        backupMessage = "Couldn't read that file"
                        return@rememberLauncherForActivityResult
                    }
                    // Drop the old tasks' reminders first, so a restored
                    // backup can't leave an alarm for a task that's gone.
                    items.filter { it.reminderMinutes != null }.forEach {
                        cancelTaskReminder(context, it.name)
                    }
                    if (!restoreBackupJson(context, text)) {
                        backupMessage = "That's not a Trackero backup file"
                        return@rememberLauncherForActivityResult
                    }
                    // Reload everything on screen from the restored data.
                    items.clear()
                    items.addAll(loadItems(this@MainActivity))
                    stepsByDay.clear()
                    stepsByDay.putAll(loadSteps(this@MainActivity))
                    moodByDay.clear()
                    moodByDay.putAll(loadMoods(this@MainActivity))
                    places.clear()
                    places.addAll(loadPlaces(this@MainActivity))
                    prayerRemindersOn = trackeroPrefs.getBoolean("prayer_reminders", false)
                    prayerLat = trackeroPrefs.getFloat("prayer_lat", 32.0836f).toDouble()
                    prayerLng = trackeroPrefs.getFloat("prayer_lng", 72.6711f).toDouble()
                    listOf("Fajr", "Zuhur", "Asr", "Maghrib", "Isha").forEach { name ->
                        prayerOffsets[name] = prayerOffsetMinutes(context, name)
                    }
                    selectedDay = today
                    if (prayerRemindersOn) schedulePrayerAlarms(context) else cancelPrayerAlarms(context)
                    scheduleAllTaskReminders(context)
                    // Restored places / bg_check setting: re-arm the
                    // background chain and proximity alerts to match.
                    if (trackeroPrefs.getBoolean("bg_check", false)) {
                        setBackgroundCheck(context, true)
                    } else {
                        setBackgroundCheck(context, false)
                    }
                    TrackeroWidgetProvider.refreshAll(context)
                    backupMessage = "Backup restored ✓"
                }
                // Make sure the alarms are set whenever the app opens.
                LaunchedEffect(Unit) {
                    if (prayerRemindersOn) schedulePrayerAlarms(context)
                    scheduleAllTaskReminders(context)
                }

                fun fetchAndSavePrayerLocation() {
                    getCurrentLocation(context) { loc ->
                        if (loc != null) {
                            prayerLat = loc.latitude
                            prayerLng = loc.longitude
                            trackeroPrefs.edit()
                                .putFloat("prayer_lat", loc.latitude.toFloat())
                                .putFloat("prayer_lng", loc.longitude.toFloat())
                                .apply()
                            if (prayerRemindersOn) schedulePrayerAlarms(context)
                        }
                    }
                }
                val prayerLocationLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestMultiplePermissions()
                ) { result ->
                    val granted = result[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
                        result[Manifest.permission.ACCESS_COARSE_LOCATION] == true
                    if (granted) fetchAndSavePrayerLocation()
                }
                val useMyLocationForPrayers: () -> Unit = {
                    if (hasLocationPermission(context)) {
                        fetchAndSavePrayerLocation()
                    } else {
                        prayerLocationLauncher.launch(
                            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
                        )
                    }
                }
                val prayerTimes = remember(today, prayerLat, prayerLng) {
                    prayerTimesFor(Calendar.getInstance(), prayerLat, prayerLng)
                }
                val prayerLocationText = "%.2f, %.2f".format(Locale.US, prayerLat, prayerLng)

                // Tap a circle to check it for today, tap again to undo.
                val toggle: (CheckItem) -> Unit = { item ->
                    val i = items.indexOf(item)
                    if (i >= 0) {
                        if (selectedDay in item.skippedDays) {
                            // Tapping a skipped day un-skips it.
                            items[i] = item.copy(skippedDays = item.skippedDays - selectedDay)
                        } else {
                            val wasChecked = selectedDay in item.checkedDays
                            items[i] = if (wasChecked) {
                                item.copy(checkedDays = item.checkedDays - selectedDay)
                            } else {
                                item.copy(checkedDays = item.checkedDays + selectedDay)
                            }
                        }
                        persistItems()
                    }
                }
                // Set how many times a counter task was done on the viewed day.
                // Count > 0 also marks the day checked (streaks / completion),
                // and un-skips it. Count back to 0 un-checks it.
                val setCount: (CheckItem, Int) -> Unit = { item, count ->
                    val i = items.indexOf(item)
                    if (i >= 0) {
                        val newCount = count.coerceAtLeast(0)
                        val newCounts = if (newCount == 0) item.counts - selectedDay
                        else item.counts + (selectedDay to newCount)
                        val newChecked = if (newCount > 0) item.checkedDays + selectedDay
                        else item.checkedDays - selectedDay
                        val newSkipped = if (newCount > 0) item.skippedDays - selectedDay
                        else item.skippedDays
                        items[i] = item.copy(counts = newCounts, checkedDays = newChecked, skippedDays = newSkipped)
                        persistItems()
                    }
                }
                // Mark the viewed day as skipped for this task (sick / away).
                // A skipped day is neutral: it never breaks the streak and
                // never lowers the completion %. Calling it again un-skips it.
                val skipTask: (CheckItem) -> Unit = { item ->
                    val i = items.indexOf(item)
                    if (i >= 0) {
                        items[i] = if (selectedDay in item.skippedDays) {
                            item.copy(skippedDays = item.skippedDays - selectedDay)
                        } else {
                            item.copy(
                                skippedDays = item.skippedDays + selectedDay,
                                checkedDays = item.checkedDays - selectedDay
                            )
                        }
                        persistItems()
                    }
                }
                val addTask: (String, Set<Int>) -> Unit = { name, days ->
                    items.add(CheckItem(name, "task", days, emptySet()))
                    persistItems()
                }
                val deleteTask: (CheckItem) -> Unit = { item ->
                    items.remove(item)
                    cancelTaskReminder(context, item.name)
                    persistItems()
                }
                val editTask: (CheckItem, String, Set<Int>, Boolean, String) -> Unit = { old, name, days, isCounter, unit ->
                    val i = items.indexOf(old)
                    if (i >= 0) {
                        // If the name changed, move the reminder to the new name.
                        if (name != old.name && old.reminderMinutes != null) {
                            cancelTaskReminder(context, old.name)
                            scheduleTaskReminder(context, name, old.reminderMinutes)
                        }
                        items[i] = old.copy(
                            name = name, days = days,
                            isCounter = isCounter, unit = unit.ifBlank { "times" }
                        )
                        persistItems()
                    }
                }
                // Set or clear a task's daily reminder time (minutes since
                // midnight, or null to turn it off). Schedules the alarm.
                val setReminder: (CheckItem, Int?) -> Unit = { item, minutes ->
                    val i = items.indexOf(item)
                    if (i >= 0) {
                        items[i] = item.copy(reminderMinutes = minutes)
                        persistItems()
                        if (minutes != null) {
                            scheduleTaskReminder(context, item.name, minutes)
                        } else {
                            cancelTaskReminder(context, item.name)
                        }
                    }
                }
                val setSteps: (Int) -> Unit = { count ->
                    stepsByDay[selectedDay] = count
                    persistSteps()
                }

                // Checks if you're near a saved place and asks about it.
                val runLocationCheck: () -> Unit = {
                    if (places.isEmpty()) {
                        locationStatus = "No places saved yet — add one below."
                    } else if (!hasLocationPermission(context)) {
                        locationStatus = "Location permission needed — tap Check now to allow it."
                    } else {
                        locationStatus = "Checking your location..."
                        getCurrentLocation(context) { loc ->
                            if (loc == null ||
                                System.currentTimeMillis() - loc.time >= 10 * 60 * 1000L
                            ) {
                                // No fix, or only a stale one — a stale
                                // fix says where you were, not where
                                // you are, and caused false "near work".
                                locationStatus = "Couldn't get your location. Turn on GPS and try again."
                            } else {
                                var found: Place? = null
                                for (place in places) {
                                    if (place.lastAskedDay == today) continue
                                    if (isNearPlace(loc, place)) {
                                        found = place
                                        break
                                    }
                                }
                                if (found != null) {
                                    nearbyPlace = found
                                    locationStatus = "You're near ${found.name}."
                                } else {
                                    locationStatus = "No saved place nearby."
                                }
                            }
                        }
                    }
                }

                var showSplash by remember { mutableStateOf(true) }
                LaunchedEffect(Unit) {
                    delay(1800)
                    showSplash = false
                }
                // Auto-check when the app opens (only if permission is already allowed).
                LaunchedEffect(showSplash) {
                    if (!showSplash) {
                        runLocationCheck()
                    }
                }
                Box(Modifier.fillMaxSize()) {
                    Crossfade(targetState = showSplash) { splash ->
                        if (splash) {
                            SplashScreen()
                        } else {
                            MainScreen(
                                items = items,
                                stepsByDay = stepsByDay,
                                places = places,
                                today = today,
                                selectedDay = selectedDay,
                                onPrevDay = { selectedDay -= 1 },
                                onNextDay = { if (selectedDay < today) selectedDay += 1 },
                                onGoToday = { selectedDay = today },
                                locationStatus = locationStatus,
                                onToggle = toggle,
                                onAddTask = addTask,
                                onDeleteTask = deleteTask,
                                onEditTask = editTask,
                                onSkipTask = skipTask,
                                onSetReminder = setReminder,
                                onSetSteps = setSteps,
                                autoStepsOn = autoStepsOn,
                                onEnableAutoSteps = {
                                    activityLauncher.launch(Manifest.permission.ACTIVITY_RECOGNITION)
                                },
                                prayerTimes = prayerTimes,
                                prayerRemindersOn = prayerRemindersOn,
                                onTogglePrayerReminders = togglePrayerReminders,
                                prayersEnabled = prayersEnabled,
                                onTogglePrayersEnabled = togglePrayersEnabled,
                                onSetCount = setCount,
                                prayerOffsets = prayerOffsets,
                                onSetPrayerOffset = setPrayerOffset,
                                prayerLocationText = prayerLocationText,
                                onUseMyLocationForPrayers = useMyLocationForPrayers,
                                moodByDay = moodByDay,
                                onSetMood = setMood,
                                onCheckNow = runLocationCheck,
                                onAddPlace = { place ->
                                    places.add(place)
                                    persistPlaces()
                                },
                                onEditPlace = { old, updated ->
                                    val i = places.indexOf(old)
                                    if (i >= 0) {
                                        places[i] = updated
                                        persistPlaces()
                                    }
                                },
                                onDeletePlace = { place ->
                                    places.remove(place)
                                    persistPlaces()
                                },
                                backupMessage = backupMessage,
                                onBackup = { exportBackupLauncher.launch(backupFileName()) },
                                onRestore = { importBackupLauncher.launch("application/json") }
                            )
                        }
                    }
                    val nearby = nearbyPlace
                    if (nearby != null) {
                        NearbyAskDialog(
                            place = nearby,
                            onYes = {
                                val item = items.firstOrNull { it.name == nearby.task }
                                if (item != null && today !in item.checkedDays) {
                                    val i = items.indexOf(item)
                                    items[i] = item.copy(checkedDays = item.checkedDays + today)
                                    persistItems()
                                }
                                val pi = places.indexOf(nearby)
                                if (pi >= 0) {
                                    places[pi] = nearby.copy(lastAskedDay = today)
                                    persistPlaces()
                                }
                                nearbyPlace = null
                            },
                            onNo = {
                                // False trigger logged: won't ask again today.
                                val pi = places.indexOf(nearby)
                                if (pi >= 0) {
                                    places[pi] = nearby.copy(lastAskedDay = today)
                                    persistPlaces()
                                }
                                nearbyPlace = null
                            }
                        )
                    }
                }
            }
        }
    }
}

// Opening screen: logo, name, and the credit at the bottom.
@Composable
fun SplashScreen() {
    var appeared by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { appeared = true }
    val splashScale by animateFloatAsState(if (appeared) 1f else 0.85f)
    val splashAlpha by animateFloatAsState(if (appeared) 1f else 0f)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF121212))
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(Modifier.weight(1f))
        // Same logo as the app icon, so both match.
        Icon(
            painter = painterResource(R.drawable.ic_launcher_foreground),
            contentDescription = "Trackero logo",
            tint = Color.Unspecified,
            modifier = Modifier
                .size(160.dp)
                .graphicsLayer {
                    scaleX = splashScale
                    scaleY = splashScale
                    alpha = splashAlpha
                }
        )
        Spacer(Modifier.height(24.dp))
        Text(
            "Trackero",
            style = MaterialTheme.typography.headlineLarge,
            color = Color.White,
            fontFamily = Poppins,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.graphicsLayer { alpha = splashAlpha }
        )
        Spacer(Modifier.height(4.dp))
        Text(
            "Track your daily life",
            style = MaterialTheme.typography.bodyLarge,
            color = Color.White.copy(alpha = 0.7f),
            fontFamily = Poppins,
            fontWeight = FontWeight.Medium
        )
        Spacer(Modifier.weight(1f))
        Text(
            "Built by HuzafaHyder",
            style = MaterialTheme.typography.bodyMedium,
            color = Color.White.copy(alpha = 0.6f)
        )
    }
}

// The 4 tabs: Today, Stats, Places, Contact. Swipe left/right to move between them.
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MainScreen(
    items: SnapshotStateList<CheckItem>,
    stepsByDay: SnapshotStateMap<Long, Int>,
    places: SnapshotStateList<Place>,
    today: Long,
    selectedDay: Long,
    onPrevDay: () -> Unit,
    onNextDay: () -> Unit,
    onGoToday: () -> Unit,
    locationStatus: String,
    onToggle: (CheckItem) -> Unit,
    onAddTask: (String, Set<Int>) -> Unit,
    onDeleteTask: (CheckItem) -> Unit,
    onEditTask: (CheckItem, String, Set<Int>, Boolean, String) -> Unit,
    onSkipTask: (CheckItem) -> Unit,
    onSetReminder: (CheckItem, Int?) -> Unit,
    onSetSteps: (Int) -> Unit,
    autoStepsOn: Boolean,
    onEnableAutoSteps: () -> Unit,
    prayerTimes: Map<String, Int>,
    prayerRemindersOn: Boolean,
    onTogglePrayerReminders: (Boolean) -> Unit,
    prayersEnabled: Boolean,
    onTogglePrayersEnabled: (Boolean) -> Unit,
    onSetCount: (CheckItem, Int) -> Unit,
    prayerOffsets: Map<String, Int>,
    onSetPrayerOffset: (String, Int) -> Unit,
    prayerLocationText: String,
    onUseMyLocationForPrayers: () -> Unit,
    moodByDay: Map<Long, Int>,
    onSetMood: (Int) -> Unit,
    onCheckNow: () -> Unit,
    onAddPlace: (Place) -> Unit,
    onEditPlace: (Place, Place) -> Unit,
    onDeletePlace: (Place) -> Unit,
    backupMessage: String,
    onBackup: () -> Unit,
    onRestore: () -> Unit
) {
    val tabs = listOf("Today", "Stats", "Places", "Contact")
    val pagerState = rememberPagerState(pageCount = { tabs.size })
    val scope = rememberCoroutineScope()

    Scaffold(
        topBar = {
            TabRow(
                modifier = Modifier.statusBarsPadding(),
                selectedTabIndex = pagerState.currentPage,
                indicator = { tabPositions ->
                    TabRowDefaults.Indicator(
                        Modifier.tabIndicatorOffset(tabPositions[pagerState.currentPage]),
                        color = LogoTeal
                    )
                }
            ) {
                tabs.forEachIndexed { index, title ->
                    Tab(
                        selected = pagerState.currentPage == index,
                        onClick = { scope.launch { pagerState.animateScrollToPage(index) } },
                        text = { Text(title) }
                    )
                }
            }
        }
    ) { padding ->
        HorizontalPager(
            state = pagerState,
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) { page ->
            when (page) {
                0 -> TodayPage(
                    items = items,
                    stepsByDay = stepsByDay,
                    today = today,
                    selectedDay = selectedDay,
                    onPrevDay = onPrevDay,
                    onNextDay = onNextDay,
                    onGoToday = onGoToday,
                    onToggle = onToggle,
                    onAddTask = onAddTask,
                    onDeleteTask = onDeleteTask,
                    onEditTask = onEditTask,
                    onSkipTask = onSkipTask,
                    onSetReminder = onSetReminder,
                    onSetSteps = onSetSteps,
                    autoStepsOn = autoStepsOn,
                    onEnableAutoSteps = onEnableAutoSteps,
                    prayerTimes = prayerTimes,
                    prayerRemindersOn = prayerRemindersOn,
                    onTogglePrayerReminders = onTogglePrayerReminders,
                    prayersEnabled = prayersEnabled,
                    onTogglePrayersEnabled = onTogglePrayersEnabled,
                    onSetCount = onSetCount,
                    prayerOffsets = prayerOffsets,
                    onSetPrayerOffset = onSetPrayerOffset,
                    prayerLocationText = prayerLocationText,
                    onUseMyLocationForPrayers = onUseMyLocationForPrayers,
                    moodByDay = moodByDay,
                    onSetMood = onSetMood
                )
                1 -> StatsPage(items = items, stepsByDay = stepsByDay, moodByDay = moodByDay)
                2 -> PlacesPage(
                    places = places,
                    taskNames = items.filter { it.category == "task" }.map { it.name },
                    locationStatus = locationStatus,
                    onCheckNow = onCheckNow,
                    onAddPlace = onAddPlace,
                    onEditPlace = onEditPlace,
                    onDeletePlace = onDeletePlace
                )
                else -> ContactPage(
                    backupMessage = backupMessage,
                    onBackup = onBackup,
                    onRestore = onRestore
                )
            }
        }
    }
}

// Section heading with a colored bar on the left.
@Composable
fun SectionTitle(title: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .width(6.dp)
                .height(22.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(color)
        )
        Spacer(Modifier.width(8.dp))
        Text(title, style = MaterialTheme.typography.titleLarge)
    }
}

@Composable
fun TodayPage(
    items: List<CheckItem>,
    stepsByDay: Map<Long, Int>,
    today: Long,
    selectedDay: Long,
    onPrevDay: () -> Unit,
    onNextDay: () -> Unit,
    onGoToday: () -> Unit,
    onToggle: (CheckItem) -> Unit,
    onAddTask: (String, Set<Int>) -> Unit,
    onDeleteTask: (CheckItem) -> Unit,
    onEditTask: (CheckItem, String, Set<Int>, Boolean, String) -> Unit,
    onSkipTask: (CheckItem) -> Unit,
    onSetReminder: (CheckItem, Int?) -> Unit,
    onSetCount: (CheckItem, Int) -> Unit,
    onSetSteps: (Int) -> Unit,
    autoStepsOn: Boolean,
    onEnableAutoSteps: () -> Unit,
    prayerTimes: Map<String, Int>,
    prayerRemindersOn: Boolean,
    onTogglePrayerReminders: (Boolean) -> Unit,
    prayersEnabled: Boolean,
    onTogglePrayersEnabled: (Boolean) -> Unit,
    prayerOffsets: Map<String, Int>,
    onSetPrayerOffset: (String, Int) -> Unit,
    prayerLocationText: String,
    onUseMyLocationForPrayers: () -> Unit,
    moodByDay: Map<Long, Int>,
    onSetMood: (Int) -> Unit
) {
    val isToday = selectedDay == today
    val weekday = weekdayOf(selectedDay)
    val tasks = items.filter { it.category == "task" && weekday in it.days }
    val prayers = items.filter { it.category == "prayer" }
    val stepsToday = stepsByDay[selectedDay] ?: 0

    var showAddDialog by remember { mutableStateOf(false) }
    var showStepInput by remember { mutableStateOf(false) }
    var stepInput by remember { mutableStateOf("") }
    var taskToDelete by remember { mutableStateOf<CheckItem?>(null) }
    var taskToEdit by remember { mutableStateOf<CheckItem?>(null) }
    // Refresh these when coming back from Settings.
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var batteryIgnored by remember { mutableStateOf(isBatteryOptimizationIgnored(context)) }
    var exactAllowed by remember { mutableStateOf(canScheduleExactAlarms(context)) }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                batteryIgnored = isBatteryOptimizationIgnored(context)
                exactAllowed = canScheduleExactAlarms(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
    ) {
        // Go back to any past day to see or edit what you did.
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = onPrevDay) {
                Text("‹", style = MaterialTheme.typography.headlineMedium)
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    fullDateText(selectedDay),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (!isToday) {
                    TextButton(onClick = onGoToday) {
                        Text("Back to today")
                    }
                }
            }
            TextButton(
                onClick = onNextDay,
                enabled = !isToday
            ) {
                Text("›", style = MaterialTheme.typography.headlineMedium)
            }
        }

        Spacer(Modifier.height(20.dp))
        // How much of this day is done (tasks + prayers for the day).
        // Skipped items don't count — they're neutral, not a miss.
        val dayItems = (tasks + prayers).filter { selectedDay !in it.skippedDays }
        val dayDone = dayItems.count { selectedDay in it.checkedDays }
        val dayTotal = dayItems.size
        val dayPct = if (dayTotal == 0) 0 else dayDone * 100 / dayTotal
        if (dayTotal > 0) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    if (isToday) "Today's progress" else "That day's progress",
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    "$dayDone of $dayTotal · $dayPct%",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = LogoTeal
                )
            }
            Spacer(Modifier.height(8.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(10.dp)
                    .clip(RoundedCornerShape(5.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(if (dayTotal == 0) 0f else dayDone / dayTotal.toFloat())
                        .height(10.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(LogoTeal)
                )
            }
            Spacer(Modifier.height(20.dp))
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            SectionTitle("Check-ins", LogoOrange)
            TextButton(onClick = { showAddDialog = true }) { Text("+ Add task") }
        }
        Spacer(Modifier.height(8.dp))
        if (tasks.isEmpty()) {
            Text(
                if (isToday) "No tasks for today — tap + Add task."
                else "No tasks for this day.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        tasks.forEach { task ->
            if (task.isCounter) {
                // Counter task: tap to count one more, "−" to take one back.
                val count = task.counts[selectedDay] ?: 0
                CounterRow(
                    name = task.name,
                    streak = currentStreak(task.checkedDays, task.days, task.skippedDays),
                    count = count,
                    unit = effectiveUnit(task),
                    color = LogoOrange,
                    onIncrement = { onSetCount(task, count + 1) },
                    onLongPress = { taskToEdit = task },
                    skipped = selectedDay in task.skippedDays
                )
            } else {
                BubbleRow(
                    name = task.name,
                    streak = currentStreak(task.checkedDays, task.days, task.skippedDays),
                    checked = selectedDay in task.checkedDays,
                    color = LogoOrange,
                    beamColor = Color(0xFFFFEB3B),
                    onToggle = { onToggle(task) },
                    onLongPress = { taskToEdit = task },
                    skipped = selectedDay in task.skippedDays
                )
            }
            Spacer(Modifier.height(8.dp))
        }


        Spacer(Modifier.height(16.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            SectionTitle("Prayers", LogoTeal)
            Switch(
                checked = prayersEnabled,
                onCheckedChange = onTogglePrayersEnabled
            )
        }
        Spacer(Modifier.height(8.dp))
        if (prayersEnabled) {
            prayers.forEach { prayer ->
                BubbleRow(
                    name = prayer.name,
                    streak = currentStreak(prayer.checkedDays, prayer.days, prayer.skippedDays),
                    checked = selectedDay in prayer.checkedDays,
                    color = LogoTeal,
                    beamColor = Color(0xFF4CAF50),
                    onToggle = { onToggle(prayer) },
                    onLongPress = null
                )
                Spacer(Modifier.height(8.dp))
            }
        }

        Spacer(Modifier.height(16.dp))
        SectionTitle("How's your mood?", LogoOrange)
        Spacer(Modifier.height(8.dp))
        Text(
            if (isToday) "Tap a face to log how today feels."
            else "Tap a face to log how that day felt.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            MoodFaces.forEachIndexed { index, face ->
                val mood = index + 1
                val selected = moodByDay[selectedDay] == mood
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .clip(RoundedCornerShape(16.dp))
                        .background(
                            if (selected) MoodColors[index].copy(alpha = 0.25f)
                            else Color.Transparent
                        )
                        .clickable { onSetMood(mood) }
                        .padding(8.dp)
                ) {
                    Text(face, fontSize = if (selected) 44.sp else 36.sp)
                    Text(
                        MoodLabels[index],
                        style = MaterialTheme.typography.bodySmall,
                        color = if (selected) MaterialTheme.colorScheme.onSurface
                            else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        Text(
            "Your week",
            style = MaterialTheme.typography.titleMedium
        )
        Spacer(Modifier.height(8.dp))
        MoodGraph(moodByDay = moodByDay, today = selectedDay)

        Spacer(Modifier.height(16.dp))
        SectionTitle("Steps", LogoRed)
        Spacer(Modifier.height(8.dp))
        Text("$stepsToday of 10,000 steps", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(8.dp))
        // Progress bar toward the 10,000 goal.
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(10.dp)
                .clip(RoundedCornerShape(5.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth((stepsToday / 10000f).coerceIn(0f, 1f))
                    .height(10.dp)
                    .clip(RoundedCornerShape(5.dp))
                    .background(LogoRed)
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(
            if (stepsToday >= 10000) "Goal reached — nice work."
            else "${10000 - stepsToday} steps to go.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(12.dp))
        // Automatic counting only runs for today.
        if (isToday) {
            if (autoStepsOn) {
                Text(
                    "Counting automatically all day, even with the app closed.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Button(onClick = onEnableAutoSteps) { Text("Count my steps automatically") }
                Spacer(Modifier.height(4.dp))
                Text(
                    "Uses the phone's step counter — no internet, no extra app.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.height(12.dp))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = { onSetSteps(10000) },
                colors = ButtonDefaults.buttonColors(containerColor = LogoRed)
            ) { Text("Yes — goal done") }
            TextButton(onClick = { showStepInput = !showStepInput }) {
                Text("Enter my count")
            }
        }
        if (showStepInput) {
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = stepInput,
                    onValueChange = { stepInput = it.filter { c -> c.isDigit() } },
                    label = { Text("Steps for this day") },
                    modifier = Modifier.weight(1f),
                    singleLine = true
                )
                Spacer(Modifier.width(8.dp))
                Button(onClick = {
                    onSetSteps(stepInput.toIntOrNull() ?: 0)
                    stepInput = ""
                    showStepInput = false
                }) { Text("Save") }
            }
        }


        Spacer(Modifier.height(16.dp))
        if (prayersEnabled) {
            SectionTitle("Prayer reminders", LogoTeal)
            Spacer(Modifier.height(8.dp))
            Text(
                "Get a notification at each prayer time. Times are calculated for your location (Karachi method, Fajr and Isha at 18°).",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(8.dp))
            prayerTimes.forEach { (name, minutes) ->
                val offset = prayerOffsets[name] ?: 0
                val notifyMinutes = ((minutes + offset) % 1440 + 1440) % 1440
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(name, style = MaterialTheme.typography.titleMedium)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton(
                            onClick = { onSetPrayerOffset(name, offset - 5) },
                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp)
                        ) { Text("−", style = MaterialTheme.typography.titleLarge) }
                        Text(
                            formatMinutes(notifyMinutes),
                            style = MaterialTheme.typography.titleMedium,
                            color = if (offset == 0) MaterialTheme.colorScheme.onSurface else LogoTeal
                        )
                        TextButton(
                            onClick = { onSetPrayerOffset(name, offset + 5) },
                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp)
                        ) { Text("+", style = MaterialTheme.typography.titleLarge) }
                    }
                }
                if (offset != 0) {
                    Text(
                        "Calculated ${formatMinutes(minutes)} · ${if (offset > 0) "+$offset" else "$offset"} min",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.height(4.dp))
            }
            Spacer(Modifier.height(4.dp))
            Text(
                "Tap − or + to move a prayer's notification by 5 minutes (up to 2 hours either way).",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            // If notifications only pop when you open the app, these two are
            // the cause. One tap each opens the right Settings page.
            if (!batteryIgnored) {
                Spacer(Modifier.height(12.dp))
                Text(
                    "Battery optimization is on — the phone holds prayer notifications until you open the app.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                Button(onClick = {
                    val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                        data = Uri.parse("package:${context.packageName}")
                    }
                    context.startActivity(intent)
                }) { Text("Allow background work") }
            }
            if (!exactAllowed) {
                Spacer(Modifier.height(12.dp))
                Text(
                    "Exact alarms are off — prayer notifications can't fire on time in the background.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                Button(onClick = {
                    val intent = Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
                        data = Uri.parse("package:${context.packageName}")
                    }
                    context.startActivity(intent)
                }) { Text("Allow exact alarms") }
            }
            Spacer(Modifier.height(8.dp))
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Remind me at prayer time",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f)
                )
                Switch(
                    checked = prayerRemindersOn,
                    onCheckedChange = onTogglePrayerReminders
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(
                "Location: $prayerLocationText",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            TextButton(onClick = onUseMyLocationForPrayers) {
                Text("Use my location")
            }
        }

    }

    if (showAddDialog) {
        AddTaskDialog(
            onDismiss = { showAddDialog = false },
            onAdd = { name, days ->
                onAddTask(name, days)
                showAddDialog = false
            }
        )
    }

    val itemToDelete = taskToDelete
    if (itemToDelete != null) {
        DeleteConfirmDialog(
            title = "Delete this task?",
            message = "Do you want to delete \"${itemToDelete.name}\"?",
            onConfirm = {
                onDeleteTask(itemToDelete)
                taskToDelete = null
            },
            onDismiss = { taskToDelete = null }
        )
    }

    val itemToEdit = taskToEdit
    if (itemToEdit != null) {
        EditTaskDialog(
            item = itemToEdit,
            isSkipped = selectedDay in itemToEdit.skippedDays,
            currentCount = itemToEdit.counts[selectedDay] ?: 0,
            onDismiss = { taskToEdit = null },
            onSave = { name, days, isCounter, unit ->
                onEditTask(itemToEdit, name, days, isCounter, unit)
                taskToEdit = null
            },
            onDelete = {
                taskToDelete = itemToEdit
                taskToEdit = null
            },
            onSkip = {
                onSkipTask(itemToEdit)
                taskToEdit = null
            },
            onSetReminder = { minutes ->
                onSetReminder(itemToEdit, minutes)
            },
            onSetCount = { newCount ->
                onSetCount(itemToEdit, newCount)
            }
        )
    }
}

// One check-in in a rounded "bubble" row.
// Tap it to check in. Hold it to delete (asks Yes / No first).
@Composable
fun BubbleRow(
    name: String,
    streak: Int,
    checked: Boolean,
    color: Color,
    beamColor: Color,
    onToggle: () -> Unit,
    onLongPress: (() -> Unit)?,
    skipped: Boolean = false
) {
    // Little pop when the circle gets checked.
    val pop by animateFloatAsState(targetValue = if (checked) 1.15f else 1f)
    // Beam that sweeps left to right and fades when checked.
    val beamOffset = remember { Animatable(0f) }
    val beamAlpha = remember { Animatable(0f) }
    LaunchedEffect(checked) {
        if (checked) {
            beamOffset.snapTo(-0.45f)
            beamAlpha.snapTo(0.9f)
            launch { beamOffset.animateTo(1f, tween(600)) }
            beamAlpha.animateTo(0f, tween(800))
        } else {
            beamOffset.snapTo(0f)
            beamAlpha.snapTo(0f)
        }
    }
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(
                onClick = onToggle,
                onLongClick = onLongPress
            ),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant
        )
    ) {
        Box(Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .graphicsLayer {
                            scaleX = pop
                            scaleY = pop
                        }
                        .clip(CircleShape)
                        .background(
                            if (checked) color
                            else MaterialTheme.colorScheme.surface
                        )
                        .border(2.dp, color, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    if (checked) {
                        Text(
                            "✓",
                            color = Color.White,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    } else if (skipped) {
                        Text(
                            "–",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(name, style = MaterialTheme.typography.titleMedium)
                    Text(
                        if (skipped) "Skipped today — tap to un-skip"
                        else "$streak-day streak",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            // The beam, sweeping over the row.
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .clip(RoundedCornerShape(20.dp))
                    .graphicsLayer {
                        translationX = beamOffset.value * size.width
                        alpha = beamAlpha.value
                    }
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(0.45f)
                        .background(
                            Brush.horizontalGradient(
                                colors = listOf(
                                    beamColor.copy(alpha = 0f),
                                    beamColor,
                                    beamColor.copy(alpha = 0f)
                                )
                            )
                        )
                )
            }
        }
    }
}


// The unit a counter shows. Sleep always counts hours: any counter
// with "sleep" in its name shows hours, unless a custom unit was set.
fun effectiveUnit(item: CheckItem): String =
    if (item.unit == "times" && item.name.contains("sleep", ignoreCase = true)) {
        "hours"
    } else {
        item.unit
    }

// "1 hour", "8 hours", "1 time", "3 times" — drops the trailing s for one.
fun unitForCount(unit: String, count: Int): String =
    if (count == 1 && unit.endsWith("s")) unit.dropLast(1) else unit

// A check-in that counts how many times a day, instead of once.
// Big count badge, tap the row (or +) to count one more, "−" to take
// one back, hold to edit. The badge pops and a beam sweeps on each tap.
@Composable
fun CounterRow(
    name: String,
    streak: Int,
    count: Int,
    unit: String,
    color: Color,
    onIncrement: () -> Unit,
    onLongPress: (() -> Unit)?,
    skipped: Boolean = false
) {
    // Beam + pop when the count goes up.
    var prevCount by remember { mutableStateOf(count) }
    var firstRun by remember { mutableStateOf(true) }
    val beamOffset = remember { Animatable(0f) }
    val beamAlpha = remember { Animatable(0f) }
    val countScale = remember { Animatable(1f) }
    LaunchedEffect(count) {
        if (!firstRun) {
            if (count > prevCount) {
                beamOffset.snapTo(-0.45f)
                beamAlpha.snapTo(0.9f)
                launch { beamOffset.animateTo(1f, tween(600)) }
                beamAlpha.animateTo(0f, tween(800))
            }
            countScale.snapTo(1.3f)
            countScale.animateTo(1f, tween(250))
        }
        firstRun = false
        prevCount = count
    }
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(
                onClick = onIncrement,
                onLongClick = onLongPress
            ),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant
        )
    ) {
        Box(Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Big count badge.
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .graphicsLayer {
                            scaleX = countScale.value
                            scaleY = countScale.value
                        }
                        .clip(CircleShape)
                        .background(
                            if (count > 0) color
                            else MaterialTheme.colorScheme.surface
                        )
                        .border(2.dp, color, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        if (skipped) "–" else "$count",
                        color = if (count > 0) Color.White
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(name, style = MaterialTheme.typography.titleMedium)
                    Text(
                        when {
                            skipped -> "Skipped today — tap to un-skip"
                            count == 0 -> "$streak-day streak · not yet today"
                            else -> "$streak-day streak · $count ${unitForCount(unit, count)} today"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                // Just a + button: tap it (or the row) to count one more.
                // To take one back, hold the row to edit and use − there.
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(color)
                        .clickable { onIncrement() },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "+",
                        color = Color.White,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            // The beam, sweeping over the row when the count goes up.
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .clip(RoundedCornerShape(20.dp))
                    .graphicsLayer {
                        translationX = beamOffset.value * size.width
                        alpha = beamAlpha.value
                    }
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(0.45f)
                        .background(
                            Brush.horizontalGradient(
                                colors = listOf(
                                    Color(0xFFFFEB3B).copy(alpha = 0f),
                                    Color(0xFFFFEB3B),
                                    Color(0xFFFFEB3B).copy(alpha = 0f)
                                )
                            )
                        )
                )
            }
        }
    }
}


// Popup for adding a task, with a scale + fade entrance animation.
@Composable
fun AddTaskDialog(onDismiss: () -> Unit, onAdd: (String, Set<Int>) -> Unit) {
    var name by remember { mutableStateOf("") }
    var selectedDays by remember { mutableStateOf(ALL_DAYS) }

    Dialog(onDismissRequest = onDismiss) {
        AnimatedVisibility(
            visible = true,
            enter = fadeIn() + scaleIn(initialScale = 0.85f),
            exit = fadeOut() + scaleOut(targetScale = 0.85f)
        ) {
            Card(shape = RoundedCornerShape(24.dp)) {
                Column(Modifier.padding(20.dp)) {
                    Text("Add a task", style = MaterialTheme.typography.titleLarge)
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Task name") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )
                    Spacer(Modifier.height(12.dp))
                    Text("Days", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        (0..3).forEach { d ->
                            DayChip(
                                label = DAY_LABELS[d],
                                selected = d in selectedDays,
                                onClick = {
                                    selectedDays = if (d in selectedDays) selectedDays - d
                                    else selectedDays + d
                                }
                            )
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        (4..6).forEach { d ->
                            DayChip(
                                label = DAY_LABELS[d],
                                selected = d in selectedDays,
                                onClick = {
                                    selectedDays = if (d in selectedDays) selectedDays - d
                                    else selectedDays + d
                                }
                            )
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        TextButton(onClick = onDismiss) { Text("Cancel") }
                        Spacer(Modifier.width(8.dp))
                        Button(
                            onClick = { if (name.isNotBlank()) onAdd(name.trim(), selectedDays) },
                            enabled = name.isNotBlank(),
                            colors = ButtonDefaults.buttonColors(containerColor = LogoOrange)
                        ) { Text("Add") }
                    }
                }
            }
        }
    }
}

// Popup for editing a task: rename it and pick which days it applies to.
@Composable
fun EditTaskDialog(
    item: CheckItem,
    isSkipped: Boolean,
    currentCount: Int,
    onDismiss: () -> Unit,
    onSave: (String, Set<Int>, Boolean, String) -> Unit,
    onDelete: () -> Unit,
    onSkip: () -> Unit,
    onSetReminder: (Int?) -> Unit,
    onSetCount: (Int) -> Unit
) {
    var name by remember { mutableStateOf(item.name) }
    var selectedDays by remember { mutableStateOf(item.days) }
    var isCounter by remember { mutableStateOf(item.isCounter) }
    var unit by remember { mutableStateOf(effectiveUnit(item)) }
    var count by remember { mutableStateOf(currentCount) }
    val context = LocalContext.current

    Dialog(onDismissRequest = onDismiss) {
        AnimatedVisibility(
            visible = true,
            enter = fadeIn() + scaleIn(initialScale = 0.85f),
            exit = fadeOut() + scaleOut(targetScale = 0.85f)
        ) {
            Card(shape = RoundedCornerShape(24.dp)) {
                Column(Modifier.padding(20.dp)) {
                    Text("Edit task", style = MaterialTheme.typography.titleLarge)
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Task name") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )
                    Spacer(Modifier.height(12.dp))
                    Text("Days", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        (0..3).forEach { d ->
                            DayChip(
                                label = DAY_LABELS[d],
                                selected = d in selectedDays,
                                onClick = {
                                    selectedDays = if (d in selectedDays) selectedDays - d
                                    else selectedDays + d
                                }
                            )
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        (4..6).forEach { d ->
                            DayChip(
                                label = DAY_LABELS[d],
                                selected = d in selectedDays,
                                onClick = {
                                    selectedDays = if (d in selectedDays) selectedDays - d
                                    else selectedDays + d
                                }
                            )
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                    // Counter: count how many times a day, instead of once.
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Counter", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "Count how many times a day, instead of once.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = isCounter,
                            onCheckedChange = { isCounter = it }
                        )
                    }
                    // Unit: what one count means (times, hours, litres...).
                    // Sleep counts hours, water counts litres, and so on.
                    if (isCounter) {
                        Spacer(Modifier.height(12.dp))
                        OutlinedTextField(
                            value = unit,
                            onValueChange = { unit = it },
                            label = { Text("Unit (e.g. times, hours, litres)") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true
                        )
                    }
                    Spacer(Modifier.height(16.dp))
                    // Count for today (counter tasks only). − lives here:
                    // hold the row to edit, then take the count back.
                    if (item.isCounter) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Count today", style = MaterialTheme.typography.titleMedium)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                TextButton(
                                    onClick = {
                                        val next = (count - 1).coerceAtLeast(0)
                                        count = next
                                        onSetCount(next)
                                    },
                                    enabled = count > 0,
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                                ) { Text("−", style = MaterialTheme.typography.titleLarge) }
                                Text(
                                    "$count",
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = LogoOrange
                                )
                                TextButton(
                                    onClick = {
                                        val next = count + 1
                                        count = next
                                        onSetCount(next)
                                    },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                                ) { Text("+", style = MaterialTheme.typography.titleLarge) }
                            }
                        }
                        Spacer(Modifier.height(16.dp))
                    }
                    // Daily reminder for this task.
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Reminder", style = MaterialTheme.typography.titleMedium)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TextButton(onClick = {
                                val initial = item.reminderMinutes ?: 480
                                TimePickerDialog(
                                    context,
                                    { _, hour, minute -> onSetReminder(hour * 60 + minute) },
                                    initial / 60, initial % 60, false
                                ).show()
                            }) {
                                Text(
                                    if (item.reminderMinutes != null) formatMinutes(item.reminderMinutes)
                                    else "Set time"
                                )
                            }
                            if (item.reminderMinutes != null) {
                                TextButton(onClick = { onSetReminder(null) }) { Text("Clear") }
                            }
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                    // Two rows so nothing gets squeezed off the edge.
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TextButton(
                                onClick = onDelete,
                                colors = ButtonDefaults.textButtonColors(contentColor = LogoRed)
                            ) { Text("Delete") }
                            TextButton(onClick = onSkip) {
                                Text(if (isSkipped) "Unskip this day" else "Skip this day")
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TextButton(onClick = onDismiss) { Text("Cancel") }
                            Spacer(Modifier.width(8.dp))
                            Button(
                                onClick = {
                                    if (name.isNotBlank() && selectedDays.isNotEmpty()) {
                                        onSave(
                                            name.trim(), selectedDays, isCounter,
                                            unit.trim().ifBlank { "times" }
                                        )
                                    }
                                },
                                enabled = name.isNotBlank() && selectedDays.isNotEmpty(),
                                colors = ButtonDefaults.buttonColors(containerColor = LogoOrange)
                            ) { Text("Save") }
                        }
                    }
                }
            }
        }
    }
}

// Confirmation popup (delete a task, remove a place...).
@Composable
fun DeleteConfirmDialog(title: String, message: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    Dialog(onDismissRequest = onDismiss) {
        AnimatedVisibility(
            visible = true,
            enter = fadeIn() + scaleIn(initialScale = 0.85f),
            exit = fadeOut() + scaleOut(targetScale = 0.85f)
        ) {
            Card(shape = RoundedCornerShape(24.dp)) {
                Column(Modifier.padding(20.dp)) {
                    Text(title, style = MaterialTheme.typography.titleLarge)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(16.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        TextButton(onClick = onDismiss) { Text("No") }
                        Spacer(Modifier.width(8.dp))
                        Button(
                            onClick = onConfirm,
                            colors = ButtonDefaults.buttonColors(containerColor = LogoRed)
                        ) { Text("Yes") }
                    }
                }
            }
        }
    }
}

@Composable
fun DayChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(16.dp))
            .background(
                if (selected) LogoOrange
                else MaterialTheme.colorScheme.surfaceVariant
            )
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            color = if (selected) Color.White
            else MaterialTheme.colorScheme.onSurface,
            style = MaterialTheme.typography.bodyMedium
        )
    }
}

// Second tab: graphs and numbers.
// Short date for the Stats range label, e.g. "25 Dec".
fun statsDateText(day: Long): String {
    val offset = TimeZone.getDefault().getOffset(System.currentTimeMillis()).toLong()
    val millis = day * 86400000L - offset
    return SimpleDateFormat("d MMM", Locale.getDefault()).format(Date(millis))
}

@Composable
fun StatsPage(
    items: List<CheckItem>,
    stepsByDay: Map<Long, Int>,
    moodByDay: Map<Long, Int>
) {
    var range by remember { mutableStateOf("Week") }
    // How many periods back we're looking (0 = current week/month).
    var offset by remember { mutableStateOf(0) }
    val today = todayDay()
    val periodDays = if (range == "Week") 7 else 28
    val end = today - offset.toLong() * periodDays
    val from = end - (periodDays - 1)
    val daysBack = periodDays - 1
    val rangeText = when {
        offset == 0 && range == "Week" -> "in the last 7 days"
        offset == 0 -> "in the last 4 weeks"
        else -> "from ${statsDateText(from)} to ${statsDateText(end)}"
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
    ) {
        // Week / Month switch. Switching jumps back to now.
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Week", "Month").forEach { r ->
                DayChip(
                    label = r,
                    selected = r == range,
                    onClick = { range = r; offset = 0 }
                )
            }
        }

        Spacer(Modifier.height(8.dp))
        // Period navigation: ‹ goes further back, › comes forward
        // again and is disabled on the current period.
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = { offset += 1 }) {
                Text("‹", fontSize = 22.sp)
            }
            Text(
                "${statsDateText(from)} – ${statsDateText(end)}",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f),
                textAlign = TextAlign.Center
            )
            TextButton(onClick = { if (offset > 0) offset -= 1 }, enabled = offset > 0) {
                Text("›", fontSize = 22.sp)
            }
        }
        if (offset > 0) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center
            ) {
                TextButton(onClick = { offset = 0 }) {
                    Text("Back to now")
                }
            }
        }

        Spacer(Modifier.height(16.dp))
        SectionTitle("Check-ins", LogoTeal)
        Spacer(Modifier.height(8.dp))
        if (range == "Week") {
            WeekBars(items, end)
        } else {
            MonthBars(items, end)
        }

        Spacer(Modifier.height(20.dp))
        SectionTitle("Completion", LogoOrange)
        Spacer(Modifier.height(8.dp))
        // Overall completion ring for this range.
        val totalDone = items.sumOf { countInRange(it.checkedDays, from, end) }
        val totalApplicable = items.sumOf { applicableDaysInRange(it, from, end) }
        val overallPct = if (totalApplicable == 0) 0 else totalDone * 100 / totalApplicable
        val overallProgress = if (totalApplicable == 0) 0f else totalDone / totalApplicable.toFloat()
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier.size(96.dp),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    drawArc(
                        color = Color.White.copy(alpha = 0.12f),
                        startAngle = -90f,
                        sweepAngle = 360f,
                        useCenter = false,
                        style = Stroke(width = 28f, cap = StrokeCap.Round)
                    )
                    drawArc(
                        color = LogoTeal,
                        startAngle = -90f,
                        sweepAngle = 360f * overallProgress,
                        useCenter = false,
                        style = Stroke(width = 28f, cap = StrokeCap.Round)
                    )
                }
                Text(
                    "$overallPct%",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
            }
            Spacer(Modifier.width(16.dp))
            Column {
                Text(
                    "$totalDone of $totalApplicable check-ins",
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    rangeText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Spacer(Modifier.height(16.dp))
        items.forEach { item ->
            val done = countInRange(item.checkedDays, from, end)
            val total = applicableDaysInRange(item, from, end)
            CompletionRow(item.name, done, total)
            Spacer(Modifier.height(10.dp))
        }

        Spacer(Modifier.height(20.dp))
        SectionTitle("Steps", LogoRed)
        Spacer(Modifier.height(8.dp))
        if (range == "Week") {
            WeekStepsBars(stepsByDay, end)
        } else {
            MonthStepsBars(stepsByDay, end)
        }
        Spacer(Modifier.height(8.dp))
        val totalSteps = (from..end).sumOf { stepsByDay[it] ?: 0 }
        val avgSteps = totalSteps / (daysBack + 1)
        Text(
            "$totalSteps steps $rangeText · $avgSteps per day",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        // Mood for the viewed period, so old weeks are visible too.
        Spacer(Modifier.height(20.dp))
        SectionTitle("Mood", LogoOrange)
        Spacer(Modifier.height(8.dp))
        if (range == "Week") {
            MoodGraph(moodByDay = moodByDay, today = end, highlightDay = today)
        } else {
            MonthMoodBars(moodByDay, end)
        }
        Spacer(Modifier.height(8.dp))
        val moodsInRange = (from..end).mapNotNull { moodByDay[it] }
        Text(
            if (moodsInRange.isEmpty()) {
                "No mood logged $rangeText"
            } else {
                val avgMood = moodsInRange.average()
                val avgFace = MoodFaces[avgMood.toInt().coerceIn(1, 5) - 1]
                "Average mood $rangeText: $avgFace (${"%.1f".format(avgMood)} of 5)"
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        // Counter tasks: a graph per task, showing how many times a day.
        val counterItems = items.filter { it.isCounter }
        if (counterItems.isNotEmpty()) {
            Spacer(Modifier.height(20.dp))
            SectionTitle("Counters", LogoOrange)
            Spacer(Modifier.height(8.dp))
            counterItems.forEach { item ->
                Text(item.name, style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                if (range == "Week") {
                    WeekCounterBars(item, end)
                } else {
                    MonthCounterBars(item, end)
                }
                Spacer(Modifier.height(8.dp))
                val totalCount = (from..end).sumOf { item.counts[it] ?: 0 }
                val avgCount = totalCount / (daysBack + 1)
                Text(
                    "$totalCount ${effectiveUnit(item)} $rangeText · $avgCount ${effectiveUnit(item)} per day",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

// 7 bars, one per day for the last 7 days, showing steps.
// Scale: the 10,000-step goal, or the best day if higher.
@Composable
fun WeekStepsBars(stepsByDay: Map<Long, Int>, endDay: Long) {
    val days = (6 downTo 0).map { endDay - it }
    val counts = days.map { stepsByDay[it] ?: 0 }
    val best = counts.maxOrNull() ?: 0
    Bars(counts, days.map { DAY_LABELS[((it + 4) % 7).toInt()] }, maxOf(10000, best), LogoRed)
}

// 4 bars, one per week for the last 4 weeks, showing total steps.
// Scale: 7 days x 10,000 goal, or the best week if higher.
@Composable
fun MonthStepsBars(stepsByDay: Map<Long, Int>, endDay: Long) {
    val counts = (3 downTo 0).map { w ->
        val end = endDay - 7L * w
        val start = end - 6
        (start..end).sumOf { stepsByDay[it] ?: 0 }
    }
    val best = counts.maxOrNull() ?: 0
    Bars(counts, listOf("W1", "W2", "W3", "W4"), maxOf(70000, best), LogoRed)
}

// 7 bars, one per day for the last 7 days, showing a counter task's count.
// Scale: the best day in the range.
@Composable
fun WeekCounterBars(item: CheckItem, endDay: Long) {
    val days = (6 downTo 0).map { endDay - it }
    val counts = days.map { item.counts[it] ?: 0 }
    val best = counts.maxOrNull() ?: 0
    Bars(counts, days.map { DAY_LABELS[((it + 4) % 7).toInt()] }, maxOf(1, best), LogoOrange)
}

// 4 bars, one per week for the last 4 weeks, showing a counter task's total.
// Scale: the best week in the range.
@Composable
fun MonthCounterBars(item: CheckItem, endDay: Long) {
    val counts = (3 downTo 0).map { w ->
        val end = endDay - 7L * w
        val start = end - 6
        (start..end).sumOf { item.counts[it] ?: 0 }
    }
    val best = counts.maxOrNull() ?: 0
    Bars(counts, listOf("W1", "W2", "W3", "W4"), maxOf(1, best), LogoOrange)
}

// 7 bars, one per day for the last 7 days.
// Moods: 1 = Awful, 2 = Bad, 3 = Okay, 4 = Good, 5 = Great.
val MoodFaces = listOf("😖", "😞", "😐", "🙂", "😄")
val MoodLabels = listOf("Awful", "Bad", "Okay", "Good", "Great")
val MoodColors = listOf(
    Color(0xFFE53935),
    Color(0xFFFB8C00),
    Color(0xFFFDD835),
    Color(0xFF81C784),
    Color(0xFF00897B)
)

// 7-day mood graph: one bar per day, height and colour by mood.
@Composable
fun MoodGraph(moodByDay: Map<Long, Int>, today: Long, highlightDay: Long = today) {
    val days = (6 downTo 0).map { today - it }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Bottom
    ) {
        days.forEach { day ->
            val mood = moodByDay[day]
            val isToday = day == highlightDay
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    if (mood != null) MoodFaces[mood - 1] else "–",
                    fontSize = 20.sp
                )
                Spacer(Modifier.height(4.dp))
                Box(
                    modifier = Modifier
                        .width(28.dp)
                        .height(
                            if (mood != null) (90.dp * mood / 5f)
                                .coerceAtLeast(14.dp)
                            else 6.dp
                        )
                        .clip(RoundedCornerShape(8.dp))
                        .background(
                            if (mood != null) MoodColors[mood - 1]
                            else Color.White.copy(alpha = 0.15f)
                        )
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    DAY_LABELS[((day + 4) % 7).toInt()],
                    style = MaterialTheme.typography.bodySmall,
                    color = if (isToday) LogoOrange
                        else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
fun WeekBars(items: List<CheckItem>, endDay: Long) {
    val days = (6 downTo 0).map { endDay - it }
    val counts = days.map { d -> items.count { d in it.checkedDays } }
    Bars(counts, days.map { DAY_LABELS[((it + 4) % 7).toInt()] }, items.size)
}

// 4 bars, one per week for the last 4 weeks.
@Composable
fun MonthBars(items: List<CheckItem>, endDay: Long) {
    val counts = (3 downTo 0).map { w ->
        val end = endDay - 7L * w
        val start = end - 6
        items.sumOf { countInRange(it.checkedDays, start, end) }
    }
    Bars(counts, listOf("W1", "W2", "W3", "W4"), items.size * 7)
}

// 4 bars, one per week, showing the average mood that week (1–5),
// with the matching face above each bar. A week with no mood
// logged shows a small grey stub and "–".
@Composable
fun MonthMoodBars(moodByDay: Map<Long, Int>, endDay: Long) {
    val weeks = (3 downTo 0).map { w ->
        val end = endDay - 7L * w
        val start = end - 6
        (start..end).mapNotNull { moodByDay[it] }
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Bottom
    ) {
        weeks.forEachIndexed { i, moods ->
            val avg = if (moods.isEmpty()) null else moods.average()
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    if (avg != null) {
                        MoodFaces[avg.toInt().coerceIn(1, 5) - 1]
                    } else "–",
                    fontSize = 20.sp
                )
                Spacer(Modifier.height(4.dp))
                Box(
                    modifier = Modifier
                        .width(28.dp)
                        .height(
                            if (avg != null) (90.dp * avg.toFloat() / 5f)
                                .coerceAtLeast(14.dp)
                            else 6.dp
                        )
                        .clip(RoundedCornerShape(8.dp))
                        .background(
                            if (avg != null) {
                                MoodColors[avg.toInt().coerceIn(1, 5) - 1]
                            } else {
                                Color.White.copy(alpha = 0.15f)
                            }
                        )
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    "W${i + 1}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
fun Bars(counts: List<Int>, labels: List<String>, maxPerBar: Int, color: Color = LogoTeal) {
    val max = maxOf(1, maxPerBar)
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.Bottom
    ) {
        counts.forEachIndexed { i, count ->
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier.height(90.dp),
                    contentAlignment = Alignment.BottomCenter
                ) {
                    val barHeight = (count.toFloat() / max * 80).dp
                        .coerceAtLeast(if (count > 0) 10.dp else 4.dp)
                    Box(
                        modifier = Modifier
                            .width(26.dp)
                            .height(barHeight)
                            .clip(RoundedCornerShape(6.dp))
                            .background(color)
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(labels[i], style = MaterialTheme.typography.labelSmall)
                Text(
                    "$count",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
fun CompletionRow(name: String, done: Int, total: Int) {
    val pct = if (total == 0) 0 else done * 100 / total
    val fraction = if (total == 0) 0f else done / total.toFloat()
    // Colour by how complete it is: red under half, orange up to 80%,
    // teal above that.
    val barColor = when {
        pct >= 80 -> LogoTeal
        pct >= 50 -> LogoOrange
        else -> LogoRed
    }
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(name, style = MaterialTheme.typography.titleMedium)
            Text(
                "$pct%",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = barColor
            )
        }
        Spacer(Modifier.height(6.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(14.dp)
                .clip(RoundedCornerShape(7.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(fraction)
                    .height(14.dp)
                    .clip(RoundedCornerShape(7.dp))
                    .background(barColor)
            )
        }
        Spacer(Modifier.height(2.dp))
        Text(
            "$done of $total days",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

// Third tab: saved places for auto check-in.
@Composable
fun PlacesPage(
    places: SnapshotStateList<Place>,
    taskNames: List<String>,
    locationStatus: String,
    onCheckNow: () -> Unit,
    onAddPlace: (Place) -> Unit,
    onEditPlace: (Place, Place) -> Unit,
    onDeletePlace: (Place) -> Unit
) {
    val context = LocalContext.current
    var nameText by remember { mutableStateOf("") }
    var radiusText by remember { mutableStateOf("25") }
    var latText by remember { mutableStateOf("") }
    var lngText by remember { mutableStateOf("") }
    var selectedTask by remember { mutableStateOf(taskNames.firstOrNull() ?: "") }
    var pendingAction by remember { mutableStateOf("") }
    var placeToDelete by remember { mutableStateOf<Place?>(null) }
    var placeToEdit by remember { mutableStateOf<Place?>(null) }
    var linkText by remember { mutableStateOf("") }
    var linkMessage by remember { mutableStateOf("") }
    var fillingLink by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    var bgCheckOn by remember {
        mutableStateOf(
            context.getSharedPreferences("trackero", Context.MODE_PRIVATE)
                .getBoolean("bg_check", false)
        )
    }
    var bgStatus by remember { mutableStateOf("") }
    // Refresh these when coming back from Settings, so the prompts
    // disappear once the user allows them.
    val lifecycleOwner = LocalLifecycleOwner.current
    var batteryIgnored by remember { mutableStateOf(isBatteryOptimizationIgnored(context)) }
    var exactAllowed by remember { mutableStateOf(canScheduleExactAlarms(context)) }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                batteryIgnored = isBatteryOptimizationIgnored(context)
                exactAllowed = canScheduleExactAlarms(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val bgLocationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            setBackgroundCheck(context, true)
            bgStatus = "Background check is on (about every 15 min)."
        } else {
            bgCheckOn = false
            context.getSharedPreferences("trackero", Context.MODE_PRIVATE)
                .edit().putBoolean("bg_check", false).apply()
            bgStatus = "Background location not allowed. To turn it on, allow location 'all the time' in Settings."
        }
    }

    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        val granted = result[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            result[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (granted) {
            if (pendingAction == "fill") {
                getCurrentLocation(context) { loc ->
                    if (loc != null) {
                        latText = loc.latitude.toString()
                        lngText = loc.longitude.toString()
                    }
                }
            } else if (pendingAction == "check") {
                onCheckNow()
            } else if (pendingAction == "bg") {
                if (!hasBackgroundLocationPermission(context)) {
                    bgLocationLauncher.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
                } else {
                    setBackgroundCheck(context, true)
                    bgStatus = "Background check is on (about every 15 min)."
                }
            }
        }
        pendingAction = ""
    }

    fun setBgCheck(on: Boolean) {
        bgCheckOn = on
        context.getSharedPreferences("trackero", Context.MODE_PRIVATE)
            .edit().putBoolean("bg_check", on).apply()
        if (!on) {
            setBackgroundCheck(context, false)
            bgStatus = "Background check is off."
            return
        }
        if (!hasLocationPermission(context)) {
            pendingAction = "bg"
            launcher.launch(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                )
            )
            return
        }
        if (!hasBackgroundLocationPermission(context)) {
            bgLocationLauncher.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
            return
        }
        setBackgroundCheck(context, true)
        bgStatus = "Background check is on (about every 15 min)."
    }

    fun ensurePermission(action: String) {
        if (hasLocationPermission(context)) {
            if (action == "fill") {
                getCurrentLocation(context) { loc ->
                    if (loc != null) {
                        latText = loc.latitude.toString()
                        lngText = loc.longitude.toString()
                    }
                }
            } else {
                onCheckNow()
            }
        } else {
            pendingAction = action
            launcher.launch(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                )
            )
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
    ) {
        Text(
            "Save places like Gym or University. When you're nearby, the app asks if you want to check in. Fully offline — GPS only, no internet.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(16.dp))
        Button(onClick = { ensurePermission("check") }) { Text("Check now") }
        if (locationStatus.isNotBlank()) {
            Spacer(Modifier.height(8.dp))
            Text(
                locationStatus,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.height(16.dp))
        SectionTitle("Background check-in", LogoTeal)
        Spacer(Modifier.height(8.dp))
        Text(
            "Checks your location about every 15 minutes, even when the app is closed, and notifies you when you're near a place.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "Check in the background",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f)
            )
            Switch(
                checked = bgCheckOn,
                onCheckedChange = { on -> setBgCheck(on) }
            )
        }
        if (bgStatus.isNotBlank()) {
            Spacer(Modifier.height(8.dp))
            Text(
                bgStatus,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        // If the phone is holding notifications until the app opens, these
        // two are the cause. One tap each opens the right Settings page.
        if (!batteryIgnored) {
            Spacer(Modifier.height(12.dp))
            Text(
                "Battery optimization is on — the phone holds prayer and place notifications until you open the app.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(8.dp))
            Button(onClick = {
                val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                    data = Uri.parse("package:${context.packageName}")
                }
                context.startActivity(intent)
            }) { Text("Allow background work") }
        }
        if (!exactAllowed) {
            Spacer(Modifier.height(12.dp))
            Text(
                "Exact alarms are off — prayer and place notifications can't fire on time in the background.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(8.dp))
            Button(onClick = {
                val intent = Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
                    data = Uri.parse("package:${context.packageName}")
                }
                context.startActivity(intent)
            }) { Text("Allow exact alarms") }
        }
        Spacer(Modifier.height(16.dp))
        SectionTitle("Add a place", LogoTeal)
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = linkText,
            onValueChange = { linkText = it },
            label = { Text("Paste a Google Maps link") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true
        )
        Spacer(Modifier.height(8.dp))
        Button(
            onClick = {
                fillingLink = true
                linkMessage = ""
                scope.launch {
                    var finalLink = linkText.trim()
                    if ("goo.gl" in finalLink) {
                        val expanded = withContext(Dispatchers.IO) {
                            expandShortLink(finalLink)
                        }
                        if (expanded != null) finalLink = expanded
                    }
                    val coords = parseCoordsFromLink(finalLink)
                    if (coords != null) {
                        latText = coords.first.toString()
                        lngText = coords.second.toString()
                        val placeName = parseNameFromLink(finalLink)
                        if (placeName != null && nameText.isBlank()) {
                            nameText = placeName
                        }
                        linkMessage = "Location filled in."
                    } else {
                        linkMessage = "Couldn't find coordinates in that link. Try the full link, or tap Use my location."
                    }
                    fillingLink = false
                }
            },
            enabled = linkText.isNotBlank() && !fillingLink
        ) { Text(if (fillingLink) "Filling..." else "Fill from link") }
        if (linkMessage.isNotBlank()) {
            Spacer(Modifier.height(8.dp))
            Text(
                linkMessage,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = nameText,
            onValueChange = { nameText = it },
            label = { Text("Place name (e.g. University)") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true
        )
        Spacer(Modifier.height(8.dp))
        Row {
            OutlinedTextField(
                value = latText,
                onValueChange = { latText = it },
                label = { Text("Latitude") },
                modifier = Modifier.weight(1f),
                singleLine = true
            )
            Spacer(Modifier.width(8.dp))
            OutlinedTextField(
                value = lngText,
                onValueChange = { lngText = it },
                label = { Text("Longitude") },
                modifier = Modifier.weight(1f),
                singleLine = true
            )
        }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = radiusText,
                onValueChange = { radiusText = it.filter { c -> c.isDigit() } },
                label = { Text("Radius (m)") },
                modifier = Modifier.weight(1f),
                singleLine = true
            )
            Spacer(Modifier.width(8.dp))
            TextButton(onClick = { ensurePermission("fill") }) {
                Text("Use my location")
            }
        }
        Spacer(Modifier.height(8.dp))
        Text("Check in to:", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            taskNames.forEach { t ->
                DayChip(
                    label = t,
                    selected = t == selectedTask,
                    onClick = { selectedTask = t }
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        Button(
            onClick = {
                val lat = latText.toDoubleOrNull()
                val lng = lngText.toDoubleOrNull()
                val radius = radiusText.toIntOrNull() ?: 25
                if (nameText.isNotBlank() && lat != null && lng != null && selectedTask.isNotBlank()) {
                    onAddPlace(Place(nameText.trim(), lat, lng, radius, selectedTask))
                    nameText = ""
                    latText = ""
                    lngText = ""
                    radiusText = "25"
                }
            },
            enabled = nameText.isNotBlank() &&
                latText.toDoubleOrNull() != null &&
                lngText.toDoubleOrNull() != null &&
                selectedTask.isNotBlank()
        ) { Text("Save place") }
        Spacer(Modifier.height(16.dp))
        SectionTitle("Saved places", LogoOrange)
        Spacer(Modifier.height(8.dp))
        if (places.isEmpty()) {
            Text(
                "No places saved yet.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        places.forEach { place ->
            PlaceRow(
                place = place,
                onLongPress = { placeToEdit = place }
            )
            Spacer(Modifier.height(8.dp))
        }
    }

    val itemToEdit = placeToEdit
    if (itemToEdit != null) {
        EditPlaceDialog(
            place = itemToEdit,
            taskNames = taskNames,
            onDismiss = { placeToEdit = null },
            onSave = { updated ->
                onEditPlace(itemToEdit, updated)
                placeToEdit = null
            },
            onDelete = {
                placeToDelete = itemToEdit
                placeToEdit = null
            }
        )
    }

    val itemToDelete = placeToDelete
    if (itemToDelete != null) {
        DeleteConfirmDialog(
            title = "Remove this place?",
            message = "Do you want to remove \"${itemToDelete.name}\"?",
            onConfirm = {
                onDeletePlace(itemToDelete)
                placeToDelete = null
            },
            onDismiss = { placeToDelete = null }
        )
    }
}

@Composable
fun PlaceRow(place: Place, onLongPress: () -> Unit) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = {}, onLongClick = onLongPress),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant
        )
    ) {
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            Text(place.name, style = MaterialTheme.typography.titleMedium)
            Text(
                "Checks in: ${place.task} · ${place.radius} m",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                "${place.lat}, ${place.lng}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (place.lastAskedDay >= 0) {
                Text(
                    "Last asked: ${dateText(place.lastAskedDay)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(
                "Hold to edit",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

// Edit a saved place: name, coordinates, radius, linked task.
// Hold a saved place to open this. Remove lives inside, like tasks.
@Composable
fun EditPlaceDialog(
    place: Place,
    taskNames: List<String>,
    onDismiss: () -> Unit,
    onSave: (Place) -> Unit,
    onDelete: () -> Unit
) {
    val context = LocalContext.current
    var nameText by remember { mutableStateOf(place.name) }
    var latText by remember { mutableStateOf(place.lat.toString()) }
    var lngText by remember { mutableStateOf(place.lng.toString()) }
    var radiusText by remember { mutableStateOf(place.radius.toString()) }
    var selectedTask by remember { mutableStateOf(place.task) }
    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        val granted = result[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            result[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (granted) {
            getCurrentLocation(context) { loc ->
                if (loc != null) {
                    latText = loc.latitude.toString()
                    lngText = loc.longitude.toString()
                }
            }
        }
    }
    Dialog(onDismissRequest = onDismiss) {
        AnimatedVisibility(
            visible = true,
            enter = fadeIn() + scaleIn(initialScale = 0.85f),
            exit = fadeOut() + scaleOut(targetScale = 0.85f)
        ) {
            Card(shape = RoundedCornerShape(24.dp)) {
                Column(Modifier.padding(20.dp)) {
                    Text("Edit place", style = MaterialTheme.typography.titleLarge)
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        value = nameText,
                        onValueChange = { nameText = it },
                        label = { Text("Place name") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )
                    Spacer(Modifier.height(8.dp))
                    Row {
                        OutlinedTextField(
                            value = latText,
                            onValueChange = { latText = it },
                            label = { Text("Latitude") },
                            modifier = Modifier.weight(1f),
                            singleLine = true
                        )
                        Spacer(Modifier.width(8.dp))
                        OutlinedTextField(
                            value = lngText,
                            onValueChange = { lngText = it },
                            label = { Text("Longitude") },
                            modifier = Modifier.weight(1f),
                            singleLine = true
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = radiusText,
                            onValueChange = { radiusText = it.filter { c -> c.isDigit() } },
                            label = { Text("Radius (m)") },
                            modifier = Modifier.weight(1f),
                            singleLine = true
                        )
                        Spacer(Modifier.width(8.dp))
                        TextButton(onClick = {
                            if (hasLocationPermission(context)) {
                                getCurrentLocation(context) { loc ->
                                    if (loc != null) {
                                        latText = loc.latitude.toString()
                                        lngText = loc.longitude.toString()
                                    }
                                }
                            } else {
                                launcher.launch(
                                    arrayOf(
                                        Manifest.permission.ACCESS_FINE_LOCATION,
                                        Manifest.permission.ACCESS_COARSE_LOCATION
                                    )
                                )
                            }
                        }) {
                            Text("Use my location")
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Text("Check in to:", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        taskNames.forEach { t ->
                            DayChip(
                                label = t,
                                selected = t == selectedTask,
                                onClick = { selectedTask = t }
                            )
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TextButton(
                                onClick = onDelete,
                                colors = ButtonDefaults.textButtonColors(contentColor = LogoRed)
                            ) { Text("Remove") }
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TextButton(onClick = onDismiss) { Text("Cancel") }
                            Spacer(Modifier.width(8.dp))
                            Button(
                                onClick = {
                                    val lat = latText.toDoubleOrNull()
                                    val lng = lngText.toDoubleOrNull()
                                    val radius = radiusText.toIntOrNull() ?: place.radius
                                    if (nameText.isNotBlank() && lat != null &&
                                        lng != null && selectedTask.isNotBlank()
                                    ) {
                                        onSave(
                                            place.copy(
                                                name = nameText.trim(),
                                                lat = lat,
                                                lng = lng,
                                                radius = radius,
                                                task = selectedTask
                                            )
                                        )
                                    }
                                },
                                enabled = nameText.isNotBlank() &&
                                    latText.toDoubleOrNull() != null &&
                                    lngText.toDoubleOrNull() != null &&
                                    selectedTask.isNotBlank(),
                                colors = ButtonDefaults.buttonColors(containerColor = LogoTeal)
                            ) { Text("Save") }
                        }
                    }
                }
            }
        }
    }
}

// "You're near University — check in?" Yes checks the task, No logs it.
@Composable
fun NearbyAskDialog(place: Place, onYes: () -> Unit, onNo: () -> Unit) {
    Dialog(onDismissRequest = onNo) {
        AnimatedVisibility(
            visible = true,
            enter = fadeIn() + scaleIn(initialScale = 0.85f),
            exit = fadeOut() + scaleOut(targetScale = 0.85f)
        ) {
            Card(shape = RoundedCornerShape(24.dp)) {
                Column(Modifier.padding(20.dp)) {
                    Text(
                        "You're near ${place.name}",
                        style = MaterialTheme.typography.titleLarge
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Check in to ${place.task}?",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(16.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        TextButton(onClick = onNo) { Text("No") }
                        Spacer(Modifier.width(8.dp))
                        Button(
                            onClick = onYes,
                            colors = ButtonDefaults.buttonColors(containerColor = LogoTeal)
                        ) { Text("Yes") }
                    }
                }
            }
        }
    }
}

// Fourth tab: how to reach you.
@Composable
fun ContactPage(
    backupMessage: String,
    onBackup: () -> Unit,
    onRestore: () -> Unit
) {
    val context = LocalContext.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
    ) {
        Text("Contact us", style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(8.dp))
        Text(
            "Questions, ideas or feedback — reach out any time.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(16.dp))
        ContactRow(
            icon = {
                Icon(
                    painter = painterResource(R.drawable.ic_instagram),
                    contentDescription = "Instagram",
                    tint = Color.Unspecified,
                    modifier = Modifier.size(32.dp)
                )
            },
            title = "Instagram",
            handle = "@huzafahyder",
            onClick = { openUrl(context, "https://instagram.com/huzafahyder") }
        )
        Spacer(Modifier.height(8.dp))
        ContactRow(
            icon = { LinkedInIcon(Modifier.size(32.dp)) },
            title = "LinkedIn",
            handle = "@huzafahyder",
            onClick = { openUrl(context, "https://www.linkedin.com/in/huzafa-hyder") }
        )
        Spacer(Modifier.height(8.dp))
        ContactRow(
            icon = {
                Icon(
                    painter = painterResource(R.drawable.ic_gmail),
                    contentDescription = "Gmail",
                    tint = Color.Unspecified,
                    modifier = Modifier.size(32.dp)
                )
            },
            title = "Gmail",
            handle = "xhuzafahyder@gmail.com",
            onClick = { sendEmail(context, "xhuzafahyder@gmail.com") }
        )
        Spacer(Modifier.height(24.dp))
        Text("Backup & restore", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(8.dp))
        Text(
            "Everything in one file — tasks, prayers, steps, moods and places. Saved on your phone, no account, no cloud.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(12.dp))
        Row(modifier = Modifier.fillMaxWidth()) {
            Button(
                onClick = onBackup,
                modifier = Modifier.weight(1f)
            ) { Text("Back up") }
            Spacer(Modifier.width(8.dp))
            Button(
                onClick = onRestore,
                modifier = Modifier.weight(1f)
            ) { Text("Restore") }
        }
        if (backupMessage.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Text(
                backupMessage,
                style = MaterialTheme.typography.bodyMedium,
                color = LogoTeal
            )
        }
        Spacer(Modifier.height(24.dp))
        Text(
            "Version 1.0.8",
            modifier = Modifier.fillMaxWidth(),
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

// LinkedIn's "in" logo: blue rounded square with white "in".
@Composable
fun LinkedInIcon(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(Color(0xFF0A66C2)),
        contentAlignment = Alignment.Center
    ) {
        Text(
            "in",
            color = Color.White,
            fontWeight = FontWeight.Bold,
            fontSize = 20.sp
        )
    }
}

@Composable
fun ContactRow(
    icon: @Composable () -> Unit,
    title: String,
    handle: String,
    onClick: () -> Unit
) {
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            icon()
            Spacer(Modifier.width(16.dp))
            Column {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(
                    handle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

fun openUrl(context: Context, url: String) {
    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
}

fun sendEmail(context: Context, address: String) {
    context.startActivity(Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:$address")))
}
