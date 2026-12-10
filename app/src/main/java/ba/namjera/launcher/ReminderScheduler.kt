package ba.namjera.launcher

import android.Manifest
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.Calendar

internal enum class ReminderType(val action: String, val requestCode: Int, val notificationId: Int) {
    MORNING("ba.namjera.launcher.REMINDER_MORNING", 4101, 4101),
    EVENING("ba.namjera.launcher.REMINDER_EVENING", 4102, 4102)
}

internal object ReminderScheduler {
    fun schedulePauseReturn(context: Context) {
        val appContext = context.applicationContext
        val alarmManager = appContext.getSystemService(AlarmManager::class.java) ?: return
        val intent = PendingIntent.getBroadcast(
            appContext,
            PAUSE_RETURN_REQUEST_CODE,
            Intent(appContext, ReminderAlarmReceiver::class.java).setAction(PAUSE_RETURN_ACTION),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        alarmManager.setAndAllowWhileIdle(
            AlarmManager.RTC_WAKEUP,
            System.currentTimeMillis() + PAUSE_RETURN_DELAY_MILLIS,
            intent
        )
    }

    fun schedule(context: Context, type: ReminderType, enabled: Boolean, hour: Int, minute: Int) {
        val appContext = context.applicationContext
        val alarmManager = appContext.getSystemService(AlarmManager::class.java) ?: return
        val pendingIntent = alarmIntent(appContext, type)
        if (!enabled) {
            alarmManager.cancel(pendingIntent)
            pendingIntent.cancel()
            return
        }

        val firstTrigger = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, hour.coerceIn(0, 23))
            set(Calendar.MINUTE, minute.coerceIn(0, 59))
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            if (timeInMillis <= System.currentTimeMillis()) add(Calendar.DAY_OF_YEAR, 1)
        }.timeInMillis
        alarmManager.setInexactRepeating(
            AlarmManager.RTC_WAKEUP,
            firstTrigger,
            AlarmManager.INTERVAL_DAY,
            pendingIntent
        )
    }

    suspend fun rescheduleFromPreferences(context: Context) {
        val prefs = PreferencesRepository(context.applicationContext).preferences.first()
        schedule(context, ReminderType.MORNING, prefs.morningReminderEnabled, prefs.morningReminderHour, prefs.morningReminderMinute)
        schedule(context, ReminderType.EVENING, prefs.eveningReminderEnabled, prefs.eveningReminderHour, prefs.eveningReminderMinute)
    }

    private fun alarmIntent(context: Context, type: ReminderType): PendingIntent = PendingIntent.getBroadcast(
        context,
        type.requestCode,
        Intent(context, ReminderAlarmReceiver::class.java).setAction(type.action),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    internal const val PAUSE_RETURN_ACTION = "ba.namjera.launcher.PAUSE_RETURN"
    internal const val PAUSE_RETURN_REQUEST_CODE = 4103
    internal const val PAUSE_RETURN_NOTIFICATION_ID = 4103
    private const val PAUSE_RETURN_DELAY_MILLIS = 10 * 60 * 1000L
}

class ReminderAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == ReminderScheduler.PAUSE_RETURN_ACTION) {
            showReminder(context.applicationContext, null)
            return
        }
        val type = ReminderType.values().firstOrNull { it.action == intent.action } ?: return
        val pendingResult = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                showReminder(context.applicationContext, type)
            } finally {
                pendingResult.finish()
            }
        }
    }

    private fun showReminder(context: Context, type: ReminderType?) {
        if (Build.VERSION.SDK_INT >= 33 && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (Build.VERSION.SDK_INT >= 26) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Podsjetnici", NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description = "Dobrovoljni podsjetnici za dnevnu namjeru i večernji osvrt."
                }
            )
        }
        val openApp = PendingIntent.getActivity(
            context,
            type?.requestCode ?: ReminderScheduler.PAUSE_RETURN_REQUEST_CODE,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val title = when (type) {
            ReminderType.MORNING -> "Namjera za danas"
            ReminderType.EVENING -> "Vrijeme za osvrt"
            null -> "Vrijeme je za povratak"
        }
        val message = when (type) {
            ReminderType.MORNING -> "Odvoji trenutak da zapišeš šta ti je važno."
            ReminderType.EVENING -> "Kako je prošao dan? Zapiši kratak osvrt."
            null -> "Prošlo je oko 10 minuta odabranog vremena za aplikaciju. Vrati se onome što ti je važno."
        }
        val notification = Notification.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(title)
            .setContentText(message)
            .setContentIntent(openApp)
            .setAutoCancel(true)
            .setShowWhen(false)
            .build()
        runCatching { manager.notify(type?.notificationId ?: ReminderScheduler.PAUSE_RETURN_NOTIFICATION_ID, notification) }
    }

    companion object {
        private const val CHANNEL_ID = "namjera_reminders"
    }
}

class ReminderBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED && intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val pendingResult = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                ReminderScheduler.rescheduleFromPreferences(context.applicationContext)
            } finally {
                pendingResult.finish()
            }
        }
    }
}
