package fr.jmd.alertline

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.text.Normalizer
import java.util.Calendar

/** Applications qu'on peut surveiller. Le vide signifie « toutes les applications ». */
object Apps {
    val names = listOf(
        "LINE" to "jp.naver.line.android",
        "WhatsApp" to "com.whatsapp",
        "Messages (SMS)" to "com.google.android.apps.messaging",
        "Messenger" to "com.facebook.orca",
        "Telegram" to "org.telegram.messenger",
        "Gmail" to "com.google.android.gm",
        "Toutes les applications" to ""
    )
    fun indexOf(pkg: String): Int = names.indexOfFirst { it.second == pkg }.let { if (it < 0) 0 else it }
    fun labelOf(pkg: String): String = names.firstOrNull { it.second == pkg }?.first ?: pkg
}

/** Une alerte : quelle application, quel contact/groupe, quand, et le seuil de notifications qui déclenche l'alarme. */
data class Rule(
    val id: Long,
    var name: String,
    var pkg: String,            // paquet de l'application surveillée ("" = toutes)
    var match: String,          // texte cherché dans le titre/texte (expéditeur ou destinataire)
    var threshold: Int,         // alarme quand le nombre de notifications DÉPASSE ce seuil
    var days: Int,              // bit 0 = lundi ... bit 6 = dimanche
    var startMin: Int,
    var endMin: Int,
    var sound: Boolean,         // son (alarme qui boucle)
    var bell: Boolean,          // cloche : notification jaune
    var visual: Boolean,        // écran rouge clignotant
    var enabled: Boolean
) {
    fun isActiveAt(cal: Calendar): Boolean {
        if (!enabled) return false
        val dayBit = (cal.get(Calendar.DAY_OF_WEEK) + 5) % 7
        if (days and (1 shl dayBit) == 0) return false
        val now = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
        return now >= startMin && now < endMin
    }

    fun matchesApp(packageName: String): Boolean = pkg.isEmpty() || pkg == packageName

    fun matchesText(text: String): Boolean =
        match.isNotBlank() && normalize(text).contains(normalize(match))

    fun daysLabel(): String {
        val names = listOf("Lun", "Mar", "Mer", "Jeu", "Ven", "Sam", "Dim")
        return names.filterIndexed { i, _ -> days and (1 shl i) != 0 }.joinToString(" ").ifEmpty { "aucun jour" }
    }

    fun timeLabel(): String = "${fmt(startMin)} - ${fmt(endMin)}"

    private fun fmt(m: Int) = "%02d:%02d".format(m / 60, m % 60)

    fun toJson(): JSONObject = JSONObject()
        .put("id", id).put("name", name).put("pkg", pkg).put("match", match).put("threshold", threshold)
        .put("days", days).put("startMin", startMin).put("endMin", endMin)
        .put("sound", sound).put("bell", bell).put("visual", visual).put("enabled", enabled)

    companion object {
        const val DEFAULT_MONDAY = 0b0000001

        fun fromJson(o: JSONObject) = Rule(
            id = o.getLong("id"), name = o.getString("name"),
            pkg = o.optString("pkg", Apps.names[0].second),
            match = o.getString("match"), threshold = o.getInt("threshold"), days = o.getInt("days"),
            startMin = o.getInt("startMin"), endMin = o.getInt("endMin"),
            sound = o.getBoolean("sound"), bell = o.optBoolean("bell", true),
            visual = o.getBoolean("visual"), enabled = o.getBoolean("enabled")
        )

        fun normalize(s: String): String =
            Normalizer.normalize(s, Normalizer.Form.NFD).replace(Regex("\\p{M}"), "").lowercase()
    }
}

/** Stockage simple (SharedPreferences) des alertes et des compteurs. */
object Store {
    private const val PREFS = "alertline"
    private const val KEY_RULES = "rules"

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun rules(ctx: Context): MutableList<Rule> {
        val raw = prefs(ctx).getString(KEY_RULES, null)
        if (raw == null) {
            val default = listOf(
                Rule(1, "Pétanque", Apps.names[0].second, "pétanque", 20, Rule.DEFAULT_MONDAY, 7 * 60, 15 * 60,
                    sound = true, bell = true, visual = true, enabled = true)
            )
            saveRules(ctx, default)
            return default.toMutableList()
        }
        val arr = JSONArray(raw)
        return MutableList(arr.length()) { Rule.fromJson(arr.getJSONObject(it)) }
    }

    fun saveRules(ctx: Context, list: List<Rule>) {
        val arr = JSONArray()
        list.forEach { arr.put(it.toJson()) }
        prefs(ctx).edit().putString(KEY_RULES, arr.toString()).apply()
    }

    fun nextId(ctx: Context): Long = (rules(ctx).maxOfOrNull { it.id } ?: 0L) + 1

    fun increment(ctx: Context, ruleId: Long, day: String): Int {
        val key = "count_${ruleId}_$day"
        val n = prefs(ctx).getInt(key, 0) + 1
        prefs(ctx).edit().putInt(key, n).apply()
        return n
    }

    fun count(ctx: Context, ruleId: Long, day: String): Int = prefs(ctx).getInt("count_${ruleId}_$day", 0)

    fun markAlerted(ctx: Context, ruleId: Long, day: String): Boolean {
        val key = "alerted_${ruleId}_$day"
        if (prefs(ctx).getBoolean(key, false)) return false
        prefs(ctx).edit().putBoolean(key, true).apply()
        return true
    }

    fun seenKeys(ctx: Context): MutableList<String> =
        prefs(ctx).getString("seen", "")!!.split("\n").filter { it.isNotEmpty() }.toMutableList()

    fun saveSeenKeys(ctx: Context, keys: List<String>) {
        prefs(ctx).edit().putString("seen", keys.takeLast(300).joinToString("\n")).apply()
    }

    fun today(): String {
        val c = Calendar.getInstance()
        return "%04d%02d%02d".format(c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH))
    }
}
