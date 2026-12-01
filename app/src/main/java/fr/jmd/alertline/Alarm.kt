package fr.jmd.alertline

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build

/** Déclenchement de l'alarme : notification plein écran + son + vibration. */
object Alarm {
    private const val CH_SOUND = "alarm_sound"
    private const val CH_SILENT = "alarm_silent"

    fun createChannels(ctx: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = ctx.getSystemService(NotificationManager::class.java)
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
        val alarmUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
        nm.createNotificationChannel(
            NotificationChannel(CH_SOUND, "Alarme (son)", NotificationManager.IMPORTANCE_HIGH).apply {
                setSound(alarmUri, attrs)
                enableVibration(true)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            })
        nm.createNotificationChannel(
            NotificationChannel(CH_SILENT, "Alarme (visuelle)", NotificationManager.IMPORTANCE_HIGH).apply {
                setSound(null, null)
                enableVibration(true)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            })
    }

    /** pkg = l'appli qui a fait sonner l'alarme (utile quand l'alerte surveille « toutes les applis ») */
    fun fire(ctx: Context, rule: Rule, count: Int, pkg: String = rule.app, detail: String = "") {
        createChannels(ctx)
        val intent = Intent(ctx, AlarmActivity::class.java).apply {
            putExtra("name", rule.name)
            putExtra("count", count)
            putExtra("threshold", rule.threshold)
            putExtra("sound", rule.sound)
            putExtra("visual", rule.visual)
            putExtra("ruleId", rule.id)
            putExtra("app", pkg)
            putExtra("detail", detail)
            putExtra("ringtone", rule.ringtone)
            putExtra("vibrate", rule.vibrate)
            putExtra("flash", rule.flash)
            putExtra("ramp", rule.rampVolume)
            putExtra("read", rule.readAloud)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        val pi = PendingIntent.getActivity(
            ctx, rule.id.toInt(), intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

        val channel = if (rule.sound) CH_SOUND else CH_SILENT
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
            Notification.Builder(ctx, channel) else @Suppress("DEPRECATION") Notification.Builder(ctx)
        val notif = builder
            .setSmallIcon(android.R.drawable.ic_dialog_alert)
            .setContentTitle("ALERTE : ${rule.name}")
            .setContentText("$count notifications ${Rule.appLabel(ctx, pkg)} (seuil ${rule.threshold})")
            .setStyle(Notification.BigTextStyle().bigText(detail.ifEmpty { "Touche pour ouvrir l'alarme" }))
            .setCategory(Notification.CATEGORY_ALARM)
            .setPriority(Notification.PRIORITY_MAX)
            .setAutoCancel(true)
            .setFullScreenIntent(pi, true)
            .setContentIntent(pi)
            .build()
        ctx.getSystemService(NotificationManager::class.java)
            .notify(rule.id.toInt(), notif)
        // Lance directement l'écran d'alarme si possible (sinon la notification plein écran suffit)
        // Option : si l'écran est déjà allumé et déverrouillé, la bannière suffit
        val awake = Store.softWhenAwake(ctx) &&
                ctx.getSystemService(android.os.PowerManager::class.java).isInteractive &&
                !ctx.getSystemService(android.app.KeyguardManager::class.java).isKeyguardLocked
        if (!awake) try { ctx.startActivity(intent) } catch (_: Exception) {}
    }

    fun cancel(ctx: Context, ruleId: Long) {
        ctx.getSystemService(NotificationManager::class.java).cancel(ruleId.toInt())
    }
}
