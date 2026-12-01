package fr.jmd.alertline

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build

/** Déclenchement de l'alarme : écran rouge, son, cloche jaune (notification) et vibration. */
object Alarm {
    private const val CH_SOUND = "alarm_sound"
    private const val CH_SILENT = "alarm_silent"

    fun createChannels(ctx: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = ctx.getSystemService(NotificationManager::class.java)
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
        nm.createNotificationChannel(
            NotificationChannel(CH_SOUND, "Alarme (son)", NotificationManager.IMPORTANCE_HIGH).apply {
                setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM), attrs)
                enableVibration(true)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            })
        nm.createNotificationChannel(
            NotificationChannel(CH_SILENT, "Alarme (sans son)", NotificationManager.IMPORTANCE_HIGH).apply {
                setSound(null, null)
                enableVibration(true)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            })
    }

    fun fire(ctx: Context, rule: Rule, count: Int, sourceLabel: String, detail: String) {
        createChannels(ctx)
        val intent = Intent(ctx, AlarmActivity::class.java).apply {
            putExtra("name", rule.name)
            putExtra("count", count)
            putExtra("threshold", rule.threshold)
            putExtra("sound", rule.sound)
            putExtra("visual", rule.visual)
            putExtra("ruleId", rule.id)
            putExtra("source", sourceLabel)
            putExtra("detail", detail)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        // L'écran d'alarme s'ouvre si le son ou l'écran rouge est activé
        if (rule.sound || rule.visual) {
            val pi = PendingIntent.getActivity(
                ctx, rule.id.toInt(), intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            try { ctx.startActivity(intent) } catch (_: Exception) {}
            if (rule.bell) notify(ctx, rule, count, pi, rule.sound, sourceLabel, detail)
        } else if (rule.bell) {
            val pi = PendingIntent.getActivity(
                ctx, rule.id.toInt(), intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            notify(ctx, rule, count, pi, false, sourceLabel, detail)
        }
    }

    private fun notify(ctx: Context, rule: Rule, count: Int, pi: PendingIntent, withSound: Boolean, sourceLabel: String, detail: String) {
        val channel = if (withSound) CH_SOUND else CH_SILENT
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
            Notification.Builder(ctx, channel) else @Suppress("DEPRECATION") Notification.Builder(ctx)
        val notif = builder
            .setSmallIcon(android.R.drawable.ic_dialog_alert)
            .setColor(Color.parseColor("#FFC107"))          // cloche jaune
            .setContentTitle("ALERTE : ${rule.name}")
            .setContentText("$sourceLabel · $detail")
            .setCategory(Notification.CATEGORY_ALARM)
            .setPriority(Notification.PRIORITY_MAX)
            .setAutoCancel(true)
            .setFullScreenIntent(pi, true)
            .setContentIntent(pi)
            .build()
        ctx.getSystemService(NotificationManager::class.java).notify(rule.id.toInt(), notif)
    }

    fun cancel(ctx: Context, ruleId: Long) {
        ctx.getSystemService(NotificationManager::class.java).cancel(ruleId.toInt())
    }
}
