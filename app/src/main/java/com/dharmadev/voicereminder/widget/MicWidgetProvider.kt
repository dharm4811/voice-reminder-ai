package com.dharmadev.voicereminder.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.widget.RemoteViews
import com.dharmadev.voicereminder.MainActivity
import com.dharmadev.voicereminder.R

/**
 * Home-screen microphone widget. A plain RemoteViews widget: it never records audio itself, it only opens the
 * app's voice screen, where the user taps to start listening.
 */
class MicWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        val openVoice = PendingIntent.getActivity(
            context,
            0,
            MainActivity.voiceIntent(context),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val views = RemoteViews(context.packageName, R.layout.widget_mic).apply {
            setOnClickPendingIntent(R.id.widget_root, openVoice)
        }
        appWidgetIds.forEach { appWidgetManager.updateAppWidget(it, views) }
    }
}
