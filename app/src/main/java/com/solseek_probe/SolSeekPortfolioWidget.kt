package com.solseek_probe

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews

class SolSeekPortfolioWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        for (appWidgetId in appWidgetIds) {
            updateWidgetView(context, appWidgetManager, appWidgetId)
        }
    }

    companion object {
        private const val PREFS = "solseek_widget_prefs"

        fun saveSnapshot(context: Context, headline: String, subline: String) {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putString("headline", headline)
                .putString("subline", subline)
                .apply()
            val mgr = AppWidgetManager.getInstance(context)
            val ids = mgr.getAppWidgetIds(ComponentName(context, SolSeekPortfolioWidget::class.java))
            for (id in ids) updateWidgetView(context, mgr, id)
        }

        private fun updateWidgetView(context: Context, mgr: AppWidgetManager, appWidgetId: Int) {
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val headline = prefs.getString("headline", "SolSeek Pulse · CoinGecko API") ?: "SolSeek Pulse"
            val subline = prefs.getString("subline", "Tap to view live SOL, SKR & Alert triggers") ?: ""
            val intent = Intent(context, MainActivity::class.java)
            val pi = PendingIntent.getActivity(
                context,
                0,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val views = RemoteViews(context.packageName, R.layout.widget_solseek).apply {
                setTextViewText(R.id.widget_title, headline)
                setTextViewText(R.id.widget_body, subline)
                setOnClickPendingIntent(R.id.widget_root, pi)
            }
            mgr.updateAppWidget(appWidgetId, views)
        }
    }
}
