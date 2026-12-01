package fr.jmd.alertline

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.PowerManager
import android.provider.Settings
import java.util.Calendar

/** Test automatique chaque lundi à 10 h : AlertLine vérifie seule qu'elle pourra encore sonner. */
object SelfTest {
    private const val CHANNEL = "selftest"

    private fun pending(ctx: Context): PendingIntent = PendingIntent.getBroadcast(
        ctx, 7201, Intent(ctx, SelfTestReceiver::class.java),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    fun schedule(ctx: Context) {
        val cal = Calendar.getInstance().apply {
            set(Calendar.DAY_OF_WEEK, Calendar.MONDAY)
            set(Calendar.HOUR_OF_DAY, 10); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            if (timeInMillis <= System.currentTimeMillis()) add(Calendar.DAY_OF_YEAR, 7)
        }
        ctx.getSystemService(AlarmManager::class.java)
            .setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, cal.timeInMillis, pending(ctx))
    }

    fun cancel(ctx: Context) { ctx.getSystemService(AlarmManager::class.java).cancel(pending(ctx)) }

    /** Liste des problèmes trouvés (vide = tout va bien). */
    fun problems(ctx: Context): List<String> {
        val p = ArrayList<String>()
        val listeners = Settings.Secure.getString(ctx.contentResolver, "enabled_notification_listeners") ?: ""
        if (!listeners.contains(ctx.packageName)) p.add("L'accès aux notifications est coupé.")
        else if (Store.connectedAt(ctx) == 0L) p.add("Android a arrêté l'écoute des notifications.")
        if (android.os.Build.VERSION.SDK_INT >= 33 &&
            ctx.checkSelfPermission("android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED)
            p.add("Les notifications d'AlertLine sont refusées.")
        if (android.os.Build.VERSION.SDK_INT >= 34 &&
            !ctx.getSystemService(NotificationManager::class.java).canUseFullScreenIntent())
            p.add("L'alarme plein écran n'est plus autorisée.")
        if (!ctx.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(ctx.packageName))
            p.add("L'économie de batterie peut tuer l'appli.")
        if (Store.rules(ctx).none { it.enabled }) p.add("Aucune alerte n'est activée.")
        return p
    }

    /** Lance le test ; prévient seulement s'il y a un problème. Retourne la liste des problèmes. */
    fun run(ctx: Context, notifyIfBad: Boolean): List<String> {
        val p = problems(ctx)
        Store.setLastSelfTest(ctx, System.currentTimeMillis(), p.isEmpty())
        if (p.isNotEmpty() && notifyIfBad) {
            val nm = ctx.getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(NotificationChannel(CHANNEL, "Test automatique", NotificationManager.IMPORTANCE_HIGH))
            val open = PendingIntent.getActivity(ctx, 7202, Intent(ctx, XiaomiActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val text = p.joinToString("\n• ", prefix = "• ")
            nm.notify(7203, android.app.Notification.Builder(ctx, CHANNEL)
                .setSmallIcon(android.R.drawable.ic_dialog_alert)
                .setContentTitle("⚠ AlertLine risque de ne pas sonner")
                .setContentText(p.first())
                .setStyle(android.app.Notification.BigTextStyle().bigText(text + "\n\nToucher pour réparer."))
                .setContentIntent(open).setAutoCancel(true).build())
        }
        return p
    }
}

class SelfTestReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        if (!Store.selfTestOn(ctx)) return
        SelfTest.run(ctx, true)
        SelfTest.schedule(ctx)
    }
}
