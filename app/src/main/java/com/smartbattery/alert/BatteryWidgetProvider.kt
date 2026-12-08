package com.smartbattery.alert

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews

/**
 * Home-screen widget: big battery %, charging status, and the app name.
 * Tapping it opens the app.
 *
 * The widget is updated whenever the app sees a new battery reading
 * (see [updateAll]) and whenever Android asks for an update. It does
 * NOT poll on its own — updatePeriodMillis is 0, so it never wakes
 * the phone just for the widget.
 */
class BatteryWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val info = BatteryManagerHelper.readCurrent(context)
        ids.forEach { id -> updateOne(context, manager, id, info) }
    }

    companion object {
        /** Refreshes every widget instance with the latest reading. No-op when no widget is placed. */
        fun updateAll(context: Context, info: BatteryInfo) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, BatteryWidgetProvider::class.java))
            if (ids.isEmpty()) return
            ids.forEach { id -> updateOne(context, manager, id, info) }
        }

        private fun updateOne(context: Context, manager: AppWidgetManager, id: Int, info: BatteryInfo?) {
            val views = RemoteViews(context.packageName, R.layout.widget_battery)
            val percentText = if (info != null && info.levelPercent >= 0) {
                "${toBengaliDigits(info.levelPercent)}%"
            } else {
                "—"
            }
            views.setTextViewText(R.id.widget_percent, percentText)
            val status = when {
                info == null -> "—"
                info.isFull -> "সম্পূর্ণ"
                info.isCharging -> "চার্জ হচ্ছে"
                else -> "চার্জ কমছে"
            }
            views.setTextViewText(R.id.widget_status, status)
            val intent = Intent(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
            val pending = PendingIntent.getActivity(
                context, 0, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_root, pending)
            manager.updateAppWidget(id, views)
        }
    }
}
