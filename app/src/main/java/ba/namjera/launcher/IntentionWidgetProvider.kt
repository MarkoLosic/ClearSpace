package ba.namjera.launcher

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.os.Build
import android.widget.RemoteViews
import androidx.compose.ui.graphics.toArgb
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class IntentionWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, appWidgetIds: IntArray) {
        val pendingResult = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                updateWidgets(context.applicationContext, manager, appWidgetIds)
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        fun refresh(context: Context) {
            val appContext = context.applicationContext
            val manager = AppWidgetManager.getInstance(appContext)
            val ids = manager.getAppWidgetIds(android.content.ComponentName(appContext, IntentionWidgetProvider::class.java))
            if (ids.isEmpty()) return
            appContext.sendBroadcast(
                Intent(appContext, IntentionWidgetProvider::class.java).apply {
                    action = AppWidgetManager.ACTION_APPWIDGET_UPDATE
                    putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids)
                }
            )
        }

        private suspend fun updateWidgets(context: Context, manager: AppWidgetManager, ids: IntArray) {
            if (ids.isEmpty()) return
            val prefs = PreferencesRepository(context).preferences.first()
            val palette = EarthThemes.firstOrNull { it.id == prefs.theme } ?: EarthThemes.first()
            val systemDark = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
            val dark = when (prefs.appearance) {
                "dark" -> true
                "light" -> false
                else -> systemDark
            }
            val background = if (dark) palette.darkVariant else palette.lightBackground
            val primary = if (dark) palette.darkPrimary else palette.lightPrimary
            val text = if (dark) palette.darkInk else palette.lightInk

            val views = RemoteViews(context.packageName, R.layout.intention_widget).apply {
                setTextViewText(R.id.widget_intention, prefs.intention.trim().ifBlank { context.getString(R.string.widget_empty_intention) })
                setTextColor(R.id.widget_label, primary.toArgb())
                setTextColor(R.id.widget_title, text.toArgb())
                setTextColor(R.id.widget_intention, text.toArgb())
                setTextColor(R.id.widget_action, primary.toArgb())
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    setColorStateList(R.id.widget_root, "setBackgroundTintList", ColorStateList.valueOf(background.toArgb()))
                }
                val openApp = Intent(context, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                }
                val pendingIntent = PendingIntent.getActivity(
                    context,
                    0,
                    openApp,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                setOnClickPendingIntent(R.id.widget_root, pendingIntent)
            }
            manager.updateAppWidget(ids, views)
        }
    }
}
