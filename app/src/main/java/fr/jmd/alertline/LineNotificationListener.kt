package fr.jmd.alertline

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import java.util.Calendar

/**
 * Écoute les notifications des applications. Pour chaque alerte active (jour/heure, application)
 * dont le texte apparaît dans le titre ou le corps, incrémente le compteur du jour et déclenche
 * l'alarme dès que le nombre DÉPASSE le seuil.
 */
class LineNotificationListener : NotificationListenerService() {

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (sbn.packageName == packageName) return // ignore nos propres alarmes
        val extras = sbn.notification.extras
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        val big = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString().orEmpty()
        val haystack = "$title $text $big"
        val uniqueKey = "${sbn.key}#${sbn.postTime}"

        val seen = Store.seenKeys(this)
        if (uniqueKey in seen) return
        seen.add(uniqueKey)
        Store.saveSeenKeys(this, seen)

        val sourceLabel = try {
            packageManager.getApplicationLabel(packageManager.getApplicationInfo(sbn.packageName, 0)).toString()
        } catch (_: Exception) { sbn.packageName }

        val now = Calendar.getInstance()
        val day = Store.today()
        for (rule in Store.rules(this)) {
            if (!rule.isActiveAt(now) || !rule.matchesApp(sbn.packageName) || !rule.matchesText(haystack)) continue
            val count = Store.increment(this, rule.id, day)
            if (count > rule.threshold && Store.markAlerted(this, rule.id, day)) {
                Alarm.fire(this, rule, count, sourceLabel, (title + " : " + text).trim(' ', ':').take(140))
            }
        }
    }
}
