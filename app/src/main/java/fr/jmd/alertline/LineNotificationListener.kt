package fr.jmd.alertline

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import java.util.Calendar

/**
 * Écoute les notifications de LINE et de Gmail. Pour chaque règle active (jour/heure) de la
 * même appli dont le nom apparaît dans le titre ou le texte, incrémente le compteur du jour et
 * déclenche l'alarme dès que le nombre ATTEINT le seuil.
 */
class LineNotificationListener : NotificationListenerService() {

    override fun onListenerConnected() {
        super.onListenerConnected()
        Store.markConnected(this)
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        Store.markDisconnected(this)
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (sbn.packageName == packageName) return   // pas les notifications d'AlertLine elles-mêmes
        val extras = sbn.notification.extras
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        val big = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString().orEmpty()
        val detail0 = listOf(title, text).filter { it.isNotBlank() }.joinToString(" : ").take(160)
        if (Store.paused(this)) {   // mode vacances : on ne compte rien, sauf les VIP
            vipCheck(sbn, title, detail0)
            return
        }
        Store.addRaw(this, sbn.packageName, title, "$text $big")
        // Anniversaire annoncé par Facebook : on le renforce par une notification bien visible
        if (sbn.packageName.startsWith("com.facebook") && Store.fbBirthdayOn(this)) {
            val n = Rule.normalize("$title $text")
            if (n.contains("anniversaire") || n.contains("birthday")) Birthday.notifyFacebook(this, title, text)
        }
        val uniqueKey = "${sbn.key}#${sbn.postTime}"

        val seen = Store.seenKeys(this)
        if (uniqueKey in seen) return
        seen.add(uniqueKey)
        Store.saveSeenKeys(this, seen)

        vipCheck(sbn, title, detail0, alreadySeen = true)
        val now = Calendar.getInstance()
        val day = Store.today()
        val pkg = sbn.packageName
        val detail = listOf(title, text).filter { it.isNotBlank() }.joinToString(" : ").take(160)
        for (rule in Store.rules(this)) {
            if ((rule.app.isNotEmpty() && rule.app != pkg) || pkg in rule.mutedApps) continue
            if (!rule.wouldCount(pkg, title, "$text $big", now)) continue
            val count = Store.increment(this, rule.id, day)
            Store.incrementApp(this, rule.id, day, pkg)
            Store.addHistory(this, pkg, title, text)
            // pendant les horaires silencieux : on compte, mais on ne sonne pas
            if (rule.reachesThreshold(count) && !Store.inQuietHours(this) && Store.alarmAllowed(this, rule.id)) {
                Store.resetRepeat(this, rule.id)
                Store.addAlarmLog(this, rule.name, count, pkg, detail)
                Alarm.photo = Alarm.photoFor(this, sbn.notification, title)
                Alarm.fire(this, rule, count, pkg, detail)
            }
        }
    }

    /** Un VIP écrit : l'alarme sonne toujours (vacances, nuit, horaires ignorés). */
    private fun vipCheck(sbn: StatusBarNotification, title: String, detail: String, alreadySeen: Boolean = false) {
        val vip = Store.matchVip(this, title) ?: return
        if (!alreadySeen) {
            val key = "${sbn.key}#${sbn.postTime}"
            val seen = Store.seenKeys(this)
            if (key in seen) return
            seen.add(key); Store.saveSeenKeys(this, seen)
        }
        val rule = Rule(VIP_ID, "⭐ $vip", vip, 1, 127, 0, 1439, true, true, true)
        Store.addAlarmLog(this, rule.name, 1, sbn.packageName, detail)
        Alarm.photo = Alarm.photoFor(this, sbn.notification, title)
        Alarm.fire(this, rule, 1, sbn.packageName, detail)
    }

    companion object { const val VIP_ID = 9_000_001L }
}
