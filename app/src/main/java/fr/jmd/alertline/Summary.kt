package fr.jmd.alertline

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import java.util.Calendar

/** Résumé du soir : une notification à 20 h avec les alarmes et les compteurs de la journée. */
object Summary {
    private const val CHANNEL = "summary"

    private fun pending(ctx: Context): PendingIntent = PendingIntent.getBroadcast(
        ctx, 7001, Intent(ctx, SummaryReceiver::class.java),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    /** Programme le prochain résumé (aujourd'hui 20 h, ou demain si c'est passé). */
    fun schedule(ctx: Context) {
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 20); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            if (timeInMillis <= System.currentTimeMillis()) add(Calendar.DAY_OF_YEAR, 1)
        }
        ctx.getSystemService(AlarmManager::class.java)
            .setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, cal.timeInMillis, pending(ctx))
    }

    fun cancel(ctx: Context) {
        ctx.getSystemService(AlarmManager::class.java).cancel(pending(ctx))
    }

    fun post(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Résumé du soir", NotificationManager.IMPORTANCE_DEFAULT))
        val day = Store.today()
        val alarms = Store.alarmLog(ctx).count { Store.dayOf(it.optLong("t")) == day }
        val lines = Store.rules(ctx).map { "${it.name} : ${Store.count(ctx, it.id, day)} notifications" }
        val text = (if (alarms == 0) "Aucune alarme aujourd'hui." else "$alarms alarme(s) aujourd'hui.") +
                (if (lines.isEmpty()) "" else "\n" + lines.joinToString("\n"))
        val open = PendingIntent.getActivity(ctx, 7002, Intent(ctx, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        nm.notify(7003, android.app.Notification.Builder(ctx, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("AlertLine : résumé de la journée")
            .setContentText(text.lineSequence().first())
            .setStyle(android.app.Notification.BigTextStyle().bigText(text))
            .setContentIntent(open).setAutoCancel(true).build())
    }
}

class SummaryReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        if (!Store.summaryOn(ctx)) return
        Summary.post(ctx)
        Summary.schedule(ctx)   // et le suivant, demain
    }
}
