package fr.jmd.alertline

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
import android.provider.ContactsContract
import java.util.Calendar

/**
 * Anniversaires : lus dans le carnet d'adresses du téléphone (contacts Google, etc.).
 * Facebook ne donne plus accès aux dates de ses amis : on se contente de renforcer ses notifications d'anniversaire.
 * Aucune carte sur l'écran principal : tout se règle dans « Vacances, résumé, accueil… ».
 */
object Birthday {
    private const val CHANNEL = "birthday"

    data class Person(val name: String, val month: Int, val day: Int, val year: Int)   // year 0 = inconnue

    fun hasPermission(ctx: Context) =
        ctx.checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED

    /** Toutes les personnes du carnet d'adresses qui ont une date d'anniversaire. */
    fun people(ctx: Context): List<Person> {
        if (!hasPermission(ctx)) return emptyList()
        val out = mutableListOf<Person>()
        try {
            val ev = ContactsContract.CommonDataKinds.Event.CONTENT_ITEM_TYPE
            ctx.contentResolver.query(
                ContactsContract.Data.CONTENT_URI,
                arrayOf(ContactsContract.Data.DISPLAY_NAME, ContactsContract.CommonDataKinds.Event.START_DATE),
                "${ContactsContract.Data.MIMETYPE}=? AND ${ContactsContract.CommonDataKinds.Event.TYPE}=?",
                arrayOf(ev, ContactsContract.CommonDataKinds.Event.TYPE_BIRTHDAY.toString()), null
            )?.use { c ->
                while (c.moveToNext()) {
                    val name = c.getString(0) ?: continue
                    val date = c.getString(1) ?: continue
                    parse(name, date)?.let { out.add(it) }
                }
            }
        } catch (_: Exception) {}
        return out.distinctBy { "${it.name}|${it.month}|${it.day}" }
    }

    /** « 1975-03-21 », « --03-21 » ou « 1975-03-21T00:00:00Z ». */
    fun parse(name: String, s: String): Person? {
        val m = Regex("^(?:(\\d{4})-|--)(\\d{2})-(\\d{2})").find(s.trim()) ?: return null
        val month = m.groupValues[2].toIntOrNull() ?: return null
        val day = m.groupValues[3].toIntOrNull() ?: return null
        if (month !in 1..12 || day !in 1..31) return null
        val year = m.groupValues[1].toIntOrNull() ?: 0
        return Person(name, month, day, if (year < 1910) 0 else year)
    }

    private fun ageText(p: Person, cal: Calendar): String =
        if (p.year > 0) " (${cal.get(Calendar.YEAR) - p.year} ans)" else ""

    /** Nombre de jours avant le prochain anniversaire (0 = aujourd'hui). */
    fun daysUntil(p: Person, from: Calendar = Calendar.getInstance()): Int {
        val start = Calendar.getInstance().apply {
            timeInMillis = from.timeInMillis
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }
        for (add in 0..366) {
            val c = (start.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, add) }
            if (c.get(Calendar.MONTH) + 1 == p.month && c.get(Calendar.DAY_OF_MONTH) == p.day) return add
        }
        return 999
    }

    /** Les prochains anniversaires, du plus proche au plus lointain. */
    fun upcoming(ctx: Context, n: Int = 15): List<Pair<Int, Person>> =
        people(ctx).map { daysUntil(it) to it }.sortedBy { it.first }.take(n)

    fun describeUpcoming(ctx: Context): String {
        if (!hasPermission(ctx)) return "L'accès aux contacts n'est pas autorisé."
        val list = upcoming(ctx)
        if (list.isEmpty()) return "Aucun anniversaire trouvé dans votre carnet d'adresses."
        val now = Calendar.getInstance()
        return list.joinToString("\n") { (d, p) ->
            val when_ = when (d) { 0 -> "AUJOURD'HUI"; 1 -> "demain"; else -> "dans $d jours" }
            val at = (now.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, d) }
            "🎂 %02d/%02d · %s%s — %s".format(p.month, p.day, p.name, ageText(p, at), when_)
        }
    }

    private fun channel(ctx: Context): NotificationManager {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Anniversaires", NotificationManager.IMPORTANCE_HIGH))
        return nm
    }

    /** Notification du matin : anniversaires d'aujourd'hui et de demain. */
    fun post(ctx: Context) {
        val now = Calendar.getInstance()
        val all = people(ctx) + Store.personalDates(ctx)
        val today = all.filter { daysUntil(it) == 0 }
        val tomorrow = all.filter { daysUntil(it) == 1 }
        if (today.isEmpty() && tomorrow.isEmpty()) return
        val lines = mutableListOf<String>()
        if (today.isNotEmpty()) lines += "🎂 Aujourd'hui : " + today.joinToString(", ") { it.name + ageText(it, now) }
        if (tomorrow.isNotEmpty()) lines += "Demain : " + tomorrow.joinToString(", ") { it.name }
        val open = PendingIntent.getActivity(ctx, 7102, Intent(ctx, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        channel(ctx).notify(7103, Notification.Builder(ctx, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(if (today.isNotEmpty()) "🎂 Aujourd'hui !" else "À ne pas oublier demain")
            .setContentText(lines.first())
            .setStyle(Notification.BigTextStyle().bigText(lines.joinToString("\n")))
            .setCategory(Notification.CATEGORY_REMINDER)
            .setContentIntent(open).setAutoCancel(true).build())
    }

    /** Renforce une notification d'anniversaire de Facebook. */
    fun notifyFacebook(ctx: Context, title: String, text: String) {
        channel(ctx).notify(("fb" + title + text).hashCode(), Notification.Builder(ctx, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("🎂 Facebook : $title")
            .setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setCategory(Notification.CATEGORY_REMINDER)
            .setAutoCancel(true).build())
    }

    private fun pending(ctx: Context): PendingIntent = PendingIntent.getBroadcast(
        ctx, 7101, Intent(ctx, BirthdayReceiver::class.java),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    /** Programme la prochaine vérification à 9 h. */
    fun schedule(ctx: Context) {
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 9); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            if (timeInMillis <= System.currentTimeMillis()) add(Calendar.DAY_OF_YEAR, 1)
        }
        ctx.getSystemService(AlarmManager::class.java)
            .setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, cal.timeInMillis, pending(ctx))
    }

    fun cancel(ctx: Context) { ctx.getSystemService(AlarmManager::class.java).cancel(pending(ctx)) }
}

class BirthdayReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        if (!Store.birthdayOn(ctx) && Store.personalDates(ctx).isEmpty()) return
        Birthday.post(ctx)
        Birthday.schedule(ctx)
    }
}
