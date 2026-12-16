package com.example.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.example.MainActivity
import com.example.R
import com.example.SystemControlTools

class MaxAssistantWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        for (appWidgetId in appWidgetIds) {
            updateWidgetView(context, appWidgetManager, appWidgetId)
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        when (intent.action) {
            ACTION_WIDGET_TORCH -> {
                val prefs = context.getSharedPreferences(WIDGET_PREFS, Context.MODE_PRIVATE)
                val nextOn = !prefs.getBoolean(KEY_TORCH_ON, false)
                prefs.edit().putBoolean(KEY_TORCH_ON, nextOn).apply()
                SystemControlTools.controlFlashlight(context, nextOn)
                refreshAllWidgets(context)
            }
        }
    }

    companion object {
        const val ACTION_WIDGET_WAKE = "com.example.widget.ACTION_WIDGET_WAKE"
        const val ACTION_WIDGET_TORCH = "com.example.widget.ACTION_WIDGET_TORCH"
        const val ACTION_WIDGET_CAMERA = "com.example.widget.ACTION_WIDGET_CAMERA"
        private const val WIDGET_PREFS = "max_widget_prefs"
        private const val KEY_TORCH_ON = "torch_on"

        fun refreshAllWidgets(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, MaxAssistantWidgetProvider::class.java))
            for (id in ids) {
                updateWidgetView(context, manager, id)
            }
        }

        private fun updateWidgetView(context: Context, manager: AppWidgetManager, widgetId: Int) {
            val views = RemoteViews(context.packageName, R.layout.widget_max_assistant)
            val isTorchOn = context.getSharedPreferences(WIDGET_PREFS, Context.MODE_PRIVATE)
                .getBoolean(KEY_TORCH_ON, false)

            views.setTextViewText(
                R.id.widget_torch_button,
                if (isTorchOn) "Torch ON" else "Torch"
            )

            val wakeIntent = Intent(context, MainActivity::class.java).apply {
                putExtra(MainActivity.EXTRA_START_LISTENING, true)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            }
            val wakePending = PendingIntent.getActivity(
                context, 201, wakeIntent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            views.setOnClickPendingIntent(R.id.widget_wake_button, wakePending)

            val torchIntent = Intent(context, MaxAssistantWidgetProvider::class.java).apply {
                action = ACTION_WIDGET_TORCH
            }
            val torchPending = PendingIntent.getBroadcast(
                context, 202, torchIntent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            views.setOnClickPendingIntent(R.id.widget_torch_button, torchPending)

            val cameraIntent = Intent(context, MainActivity::class.java).apply {
                putExtra(MainActivity.EXTRA_OPEN_LIVE_CAMERA, true)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            }
            val cameraPending = PendingIntent.getActivity(
                context, 203, cameraIntent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            views.setOnClickPendingIntent(R.id.widget_camera_button, cameraPending)

            manager.updateAppWidget(widgetId, views)
        }
    }
}
