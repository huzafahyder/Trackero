package com.example.trackerov1

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.RemoteViews
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

// Home-screen widget: today's tasks, one tap to check in.
// Shows as many of today's tasks as fit the widget's current size
// (up to 8 when stretched tall). Tapping a row toggles it.
// Fully offline — reads and writes the same saved data as the app.
class TrackeroWidgetProvider : AppWidgetProvider() {

    companion object {
        const val ACTION_TOGGLE_TASK = "com.example.trackerov1.TOGGLE_TASK"
        const val EXTRA_TASK_NAME = "task_name"
        private const val MAX_ROWS = 8

        // Same local-timezone day number as the app's todayDay().
        fun todayDay(): Long {
            val offset = TimeZone.getDefault().getOffset(System.currentTimeMillis()).toLong()
            return (System.currentTimeMillis() + offset) / 86400000L
        }

        fun weekdayOf(day: Long): Int = ((day + 4) % 7).toInt()

        // One saved item, parsed from the app's "items_v2" format:
        // name|category|days|checkedDays|skippedDays|reminder|counter|counts
        data class WidgetItem(
            val name: String,
            val category: String,
            val days: Set<Int>,
            val checkedDays: Set<Long>,
            val skippedDays: Set<Long>,
            val reminderMinutes: Int? = null,
            val isCounter: Boolean = false,
            val counts: Map<Long, Int> = emptyMap()
        )

        fun loadItems(context: Context): List<WidgetItem> {
            val prefs = context.getSharedPreferences("trackero", Context.MODE_PRIVATE)
            val v2 = prefs.getString("items_v2", null) ?: return emptyList()
            if (v2.isBlank()) return emptyList()
            return v2.split(";;").mapNotNull { part ->
                val p = part.split("|")
                if (p.size == 4) {
                    val days = p[2].split(",").mapNotNull { it.toIntOrNull() }.toSet()
                    val checked = p[3].split(",").mapNotNull { it.toLongOrNull() }.toSet()
                    WidgetItem(p[0], p[1], days, checked, emptySet())
                } else if (p.size == 5) {
                    val days = p[2].split(",").mapNotNull { it.toIntOrNull() }.toSet()
                    val checked = p[3].split(",").mapNotNull { it.toLongOrNull() }.toSet()
                    val skipped = p[4].split(",").mapNotNull { it.toLongOrNull() }.toSet()
                    WidgetItem(p[0], p[1], days, checked, skipped)
                } else if (p.size >= 6) {
                    val days = p[2].split(",").mapNotNull { it.toIntOrNull() }.toSet()
                    val checked = p[3].split(",").mapNotNull { it.toLongOrNull() }.toSet()
                    val skipped = p[4].split(",").mapNotNull { it.toLongOrNull() }.toSet()
                    val reminder = p[5].toIntOrNull()
                    val isCounter = p.size >= 7 && p[6] == "1"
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
                    WidgetItem(p[0], p[1], days, checked, skipped, reminder, isCounter, counts)
                } else null
            }
        }

        fun saveItems(context: Context, items: List<WidgetItem>) {
            val text = items.joinToString(";;") { item ->
                val days = item.days.sorted().joinToString(",")
                val checked = item.checkedDays.sorted().joinToString(",")
                val skipped = item.skippedDays.sorted().joinToString(",")
                val reminder = item.reminderMinutes?.toString() ?: ""
                val counter = if (item.isCounter) "1" else "0"
                val counts = item.counts.entries.sortedBy { it.key }
                    .joinToString(",") { "${it.key}:${it.value}" }
                "${item.name}|${item.category}|$days|$checked|$skipped|$reminder|$counter|$counts"
            }
            context.getSharedPreferences("trackero", Context.MODE_PRIVATE)
                .edit().putString("items_v2", text).apply()
        }

        // Refresh every Trackero widget on the home screen.
        fun refreshAll(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(
                ComponentName(context, TrackeroWidgetProvider::class.java)
            )
            if (ids.isNotEmpty()) {
                val intent = Intent(context, TrackeroWidgetProvider::class.java).apply {
                    action = AppWidgetManager.ACTION_APPWIDGET_UPDATE
                    putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids)
                }
                context.sendBroadcast(intent)
            }
        }
    }

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        for (id in appWidgetIds) {
            appWidgetManager.updateAppWidget(id, buildViews(context, id))
        }
    }

    // Called when the user drags the widget bigger or smaller:
    // redraw it so the row count matches the new size.
    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle
    ) {
        super.onAppWidgetOptionsChanged(context, appWidgetManager, appWidgetId, newOptions)
        appWidgetManager.updateAppWidget(appWidgetId, buildViews(context, appWidgetId))
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION_TOGGLE_TASK) {
            val name = intent.getStringExtra(EXTRA_TASK_NAME) ?: return
            val today = todayDay()
            val items = loadItems(context).toMutableList()
            val i = items.indexOfFirst { it.name == name }
            if (i >= 0) {
                val item = items[i]
                items[i] = if (today in item.skippedDays) {
                    item.copy(skippedDays = item.skippedDays - today)
                } else if (item.isCounter) {
                    // Counter task: tapping counts one more.
                    val newCount = (item.counts[today] ?: 0) + 1
                    item.copy(
                        counts = item.counts + (today to newCount),
                        checkedDays = item.checkedDays + today
                    )
                } else if (today in item.checkedDays) {
                    item.copy(checkedDays = item.checkedDays - today)
                } else {
                    item.copy(checkedDays = item.checkedDays + today)
                }
                saveItems(context, items)
                refreshAll(context)
            }
        }
    }

    private fun buildViews(context: Context, appWidgetId: Int): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_trackero)
        val today = todayDay()
        val weekday = weekdayOf(today)
        val items = loadItems(context)
        val tasks = items.filter { it.category == "task" && weekday in it.days }
        val done = tasks.count { today in it.checkedDays && today !in it.skippedDays }
        val total = tasks.count { today !in it.skippedDays }

        // Header: date + progress. Tapping it opens the app.
        val dateText = SimpleDateFormat("EEEE, d MMMM", Locale.getDefault())
            .format(Date(today * 86400000L))
        views.setTextViewText(R.id.widget_date, dateText)
        views.setTextViewText(R.id.widget_progress, "$done/$total")
        val openIntent = Intent(context, MainActivity::class.java)
        views.setOnClickPendingIntent(
            R.id.widget_header,
            PendingIntent.getActivity(
                context, 0, openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        )

        // Up to 5 task rows.
        // How many task rows fit the widget's current height:
        // the header takes ~70dp, each row ~36dp.
        val options = AppWidgetManager.getInstance(context).getAppWidgetOptions(appWidgetId)
        val heightDp = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 180)
        val rowsThatFit = ((heightDp - 70) / 36).coerceIn(1, MAX_ROWS)
        val maxRows = minOf(rowsThatFit, tasks.size, MAX_ROWS)

        val rowIds = listOf(
            R.id.widget_task_row_0 to (R.id.widget_task_circle_0 to R.id.widget_task_name_0),
            R.id.widget_task_row_1 to (R.id.widget_task_circle_1 to R.id.widget_task_name_1),
            R.id.widget_task_row_2 to (R.id.widget_task_circle_2 to R.id.widget_task_name_2),
            R.id.widget_task_row_3 to (R.id.widget_task_circle_3 to R.id.widget_task_name_3),
            R.id.widget_task_row_4 to (R.id.widget_task_circle_4 to R.id.widget_task_name_4),
            R.id.widget_task_row_5 to (R.id.widget_task_circle_5 to R.id.widget_task_name_5),
            R.id.widget_task_row_6 to (R.id.widget_task_circle_6 to R.id.widget_task_name_6),
            R.id.widget_task_row_7 to (R.id.widget_task_circle_7 to R.id.widget_task_name_7)
        )
        tasks.take(maxRows).forEachIndexed { index, task ->
            val (rowId, circleAndName) = rowIds[index]
            val (circleId, nameId) = circleAndName
            views.setViewVisibility(rowId, View.VISIBLE)
            views.setTextViewText(nameId, task.name)
            val count = task.counts[today] ?: 0
            val circle = when {
                today in task.skippedDays -> "–"
                task.isCounter && count > 0 -> "$count"
                today in task.checkedDays -> "✓"
                else -> "○"
            }
            views.setTextViewText(circleId, circle)
            // Tapping the row toggles this task.
            val toggleIntent = Intent(context, TrackeroWidgetProvider::class.java).apply {
                action = ACTION_TOGGLE_TASK
                putExtra(EXTRA_TASK_NAME, task.name)
            }
            views.setOnClickPendingIntent(
                rowId,
                PendingIntent.getBroadcast(
                    context, index, toggleIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            )
        }
        // Hide unused rows.
        for (index in tasks.size.coerceAtMost(maxRows) until MAX_ROWS) {
            views.setViewVisibility(rowIds[index].first, View.GONE)
        }
        return views
    }
}
