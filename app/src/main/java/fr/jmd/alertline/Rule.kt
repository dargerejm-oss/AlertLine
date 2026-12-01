package fr.jmd.alertline

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.text.Normalizer
import java.util.Calendar

/** Une alerte : quel contact/groupe LINE surveiller, quand, et combien de notifications déclenchent l'alarme. */
data class Rule(
    val id: Long,
    var name: String,
    var match: String,          // texte cherché dans le titre/texte de la notification LINE (expéditeur ou destinataire)
    var threshold: Int,         // alarme dès que le nombre de notifications ATTEINT ce seuil
    var days: Int,              // bitmask : bit 0 = lundi ... bit 6 = dimanche
    var startMin: Int,          // minutes depuis minuit
    var endMin: Int,
    var sound: Boolean,
    var visual: Boolean,
    var enabled: Boolean,
    var app: String = "",            // appli surveillée (nom du paquet Android) ; vide = toutes les applis
    var mutedApps: List<String> = emptyList(),  // applis ignorées pour cette alerte (sans la supprimer)
    var scope: String = SCOPE_PARTOUT,          // où chercher le mot : partout, titre, titre exact ou mention
    var ringtone: String = "",                  // son de l'alarme choisi ; vide = son d'alarme par défaut
    var vibrate: Boolean = true,                // vibration
    var flash: Boolean = false,                 // lampe torche qui clignote
    var rampVolume: Boolean = true,             // le volume monte doucement
    var readAloud: Boolean = true               // lit le message à voix haute
) {
    /**
     * Le mot-clé est-il dans cette notification ?
     *  - partout : titre ou texte (défaut)
     *  - titre : le nom de l'expéditeur ou du groupe contient le mot
     *  - exact : le nom est exactement le mot (conversation privée avec cette personne)
     *  - mention : le texte contient « @mot » (quelqu'un te cite dans un groupe)
     */
    fun matchesNotif(title: String, text: String): Boolean {
        if (match.isBlank()) return false
        // « a|b » = l'un OU l'autre ; « a+b » = les DEUX mots (ex. manqu+paul|missed+paul)
        return normalize(match).split("|").any { alt ->
            val parts = alt.split("+").map { it.trim() }.filter { it.isNotEmpty() }
            parts.isNotEmpty() && parts.all { partMatches(it, title, text) }
        }
    }

    private fun partMatches(m: String, title: String, text: String): Boolean = when (scope) {
        SCOPE_TITRE -> normalize(title).contains(m)
        SCOPE_EXACT -> normalize(title).trim() == m
        SCOPE_MENTION -> normalize(text).contains("@$m")
        else -> normalize("$title $text").contains(m)
    }

    /** Cette notification compte-t-elle pour cette alerte ? (bonne appli, pas ignorée, bon jour/heure, bon mot) */
    fun wouldCount(pkg: String, title: String, text: String, now: Calendar): Boolean {
        if (app.isNotEmpty() && app != pkg) return false
        if (pkg in mutedApps) return false
        return isActiveAt(now) && matchesNotif(title, text)
    }

    /** L'alarme se déclenche-t-elle avec ce nombre de notifications ? (à partir du seuil, inclus) */
    fun reachesThreshold(count: Int): Boolean = count >= threshold

    fun isActiveAt(cal: Calendar): Boolean {
        if (!enabled) return false
        val dayBit = (cal.get(Calendar.DAY_OF_WEEK) + 5) % 7 // Calendar: dimanche=1 -> bit 6
        if (days and (1 shl dayBit) == 0) return false
        val now = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
        return now >= startMin && now < endMin
    }

    /** Pourquoi cette notification n'a PAS compté pour cette alerte (null = elle compte). */
    fun whyNot(pkg: String, title: String, text: String, at: Calendar): String? = when {
        !enabled -> "l'alerte est désactivée"
        app.isNotEmpty() && app != pkg -> "ce n'est pas l'appli surveillée"
        pkg in mutedApps -> "cette appli est ignorée pour l'alerte"
        !isActiveAt(at) -> "hors des jours ou des heures de surveillance"
        !matchesNotif(title, text) -> "le mot « $match » n'apparaît pas (${scopeLabel(scope)})"
        else -> null
    }

    fun matches(text: String): Boolean =
        match.isNotBlank() && normalize(text).contains(normalize(match))

    fun daysLabel(): String {
        val names = listOf("Lun", "Mar", "Mer", "Jeu", "Ven", "Sam", "Dim")
        return names.filterIndexed { i, _ -> days and (1 shl i) != 0 }.joinToString(" ")
            .ifEmpty { "aucun jour" }
    }

    fun timeLabel(): String = "${fmt(startMin)} - ${fmt(endMin)}"

    private fun fmt(m: Int) = "%02d:%02d".format(m / 60, m % 60)

    fun toJson(): JSONObject = JSONObject()
        .put("id", id).put("name", name).put("match", match).put("threshold", threshold)
        .put("days", days).put("startMin", startMin).put("endMin", endMin)
        .put("sound", sound).put("visual", visual).put("enabled", enabled).put("app", app)
        .put("muted", JSONArray(mutedApps))
        .put("scope", scope)
        .put("ringtone", ringtone)
        .put("vibrate", vibrate).put("flash", flash).put("ramp", rampVolume).put("read", readAloud)

    companion object {
        const val DEFAULT_MONDAY = 0b0000001
        const val LINE_PACKAGE = "jp.naver.line.android"
        const val GMAIL_PACKAGE = "com.google.android.gm"

        fun fromJson(o: JSONObject) = Rule(
            id = o.getLong("id"), name = o.getString("name"), match = o.getString("match"),
            threshold = o.getInt("threshold"), days = o.getInt("days"),
            startMin = o.getInt("startMin"), endMin = o.getInt("endMin"),
            sound = o.getBoolean("sound"), visual = o.getBoolean("visual"), enabled = o.getBoolean("enabled"),
            app = o.optString("app", LINE_PACKAGE),   // anciennes alertes : LINE
            mutedApps = o.optJSONArray("muted")?.let { a -> List(a.length()) { a.getString(it) } } ?: emptyList(),
            scope = o.optString("scope", SCOPE_PARTOUT),
            ringtone = o.optString("ringtone", ""),
            vibrate = o.optBoolean("vibrate", true),
            flash = o.optBoolean("flash", false),
            rampVolume = o.optBoolean("ramp", true),
            readAloud = o.optBoolean("read", true)
        )

        const val SCOPE_PARTOUT = "partout"
        const val SCOPE_TITRE = "titre"
        const val SCOPE_EXACT = "exact"
        const val SCOPE_MENTION = "mention"

        fun scopeLabel(scope: String): String = when (scope) {
            SCOPE_TITRE -> "expéditeur ou groupe contient"
            SCOPE_EXACT -> "conversation privée avec"
            SCOPE_MENTION -> "mention de"
            else -> "partout"
        }

        /** Icône d'une appli installée (ou null si elle n'est plus là). */
        fun appIcon(ctx: Context, pkg: String): android.graphics.drawable.Drawable? =
            try { ctx.packageManager.getApplicationIcon(pkg) } catch (e: Exception) { null }

        /** Nom affiché d'une appli surveillée (vide = toutes les applis). */
        fun appLabel(ctx: Context, pkg: String): String {
            if (pkg.isEmpty()) return "toutes les applis"
            return try {
                val pm = ctx.packageManager
                pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
            } catch (e: Exception) { pkg }
        }

        /** Appli de SMS installée sur le téléphone (vide si aucune trouvée). */
        fun smsPackage(ctx: Context): String =
            listOf("com.google.android.apps.messaging", "com.android.mms", "com.samsung.android.messaging")
                .firstOrNull { try { ctx.packageManager.getPackageInfo(it, 0); true } catch (e: Exception) { false } } ?: ""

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
                Rule(1, "Pétanque", "pétanque", 10, Rule.DEFAULT_MONDAY, 6 * 60, 15 * 60,
                    sound = true, visual = true, enabled = true)
            )
            saveRules(ctx, default)
            return default.toMutableList()
        }
        val arr = JSONArray(raw)
        val list = MutableList(arr.length()) { Rule.fromJson(arr.getJSONObject(it)) }
        // Ancienne alerte par défaut jamais modifiée (seuil 20, 7h-15h) : passe au réglage voulu (10, 6h-15h)
        if (list.size == 1 && list[0].id == 1L && list[0].name == "Pétanque" &&
            list[0].threshold == 20 && list[0].startMin == 7 * 60 && list[0].endMin == 15 * 60) {
            list[0].threshold = 10
            list[0].startMin = 6 * 60
            saveRules(ctx, list)
        }
        return list
    }

    fun saveRules(ctx: Context, list: List<Rule>) {
        val arr = JSONArray()
        list.forEach { arr.put(it.toJson()) }
        prefs(ctx).edit().putString(KEY_RULES, arr.toString()).apply()
    }

    fun nextId(ctx: Context): Long = (rules(ctx).maxOfOrNull { it.id } ?: 0L) + 1

    /** Incrémente le compteur du jour pour une règle et renvoie la nouvelle valeur. */
    fun increment(ctx: Context, ruleId: Long, day: String): Int {
        val key = "count_${ruleId}_$day"
        val n = prefs(ctx).getInt(key, 0) + 1
        prefs(ctx).edit().putInt(key, n).apply()
        return n
    }

    fun count(ctx: Context, ruleId: Long, day: String): Int =
        prefs(ctx).getInt("count_${ruleId}_$day", 0)

    /** Vrai si l'alarme a déjà été déclenchée aujourd'hui pour cette règle (évite les répétitions). */
    fun markAlerted(ctx: Context, ruleId: Long, day: String): Boolean {
        val key = "alerted_${ruleId}_$day"
        if (prefs(ctx).getBoolean(key, false)) return false
        prefs(ctx).edit().putBoolean(key, true).apply()
        return true
    }

    /** Clés déjà comptées, pour ne pas compter deux fois la même notification. */
    fun seenKeys(ctx: Context): MutableList<String> =
        prefs(ctx).getString("seen", "")!!.split("\n").filter { it.isNotEmpty() }.toMutableList()

    fun saveSeenKeys(ctx: Context, keys: List<String>) {
        prefs(ctx).edit().putString("seen", keys.takeLast(300).joinToString("\n")).apply()
    }

    /** Horaires silencieux : pas de sonnerie entre start et end (minutes). start < 0 = désactivé. */
    fun quietStart(ctx: Context): Int = prefs(ctx).getInt("quiet_start", -1)
    fun quietEnd(ctx: Context): Int = prefs(ctx).getInt("quiet_end", -1)

    fun saveQuiet(ctx: Context, start: Int, end: Int) {
        prefs(ctx).edit().putInt("quiet_start", start).putInt("quiet_end", end).apply()
    }

    fun inQuietHours(ctx: Context): Boolean {
        val s = quietStart(ctx)
        val e = quietEnd(ctx)
        if (s < 0 || e < 0) return false
        val c = Calendar.getInstance()
        val m = c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE)
        return if (s < e) m in s until e else (m >= s || m < e)   // la nuit passe minuit
    }

    /** Délai minimum entre deux sonneries d'une même alerte : une sonnerie à chaque message, sans rafale. */
    const val DELAI_ALARME_MS = 60_000L

    /** Vrai si l'alarme peut sonner maintenant pour cette alerte (délai écoulé depuis la dernière). */
    fun alarmAllowed(ctx: Context, ruleId: Long): Boolean {
        val key = "last_alarm_$ruleId"
        val now = System.currentTimeMillis()
        if (now - prefs(ctx).getLong(key, 0L) < DELAI_ALARME_MS) return false
        prefs(ctx).edit().putLong(key, now).apply()
        return true
    }

    /** Compteur par appli, pour une alerte et un jour. */
    fun incrementApp(ctx: Context, ruleId: Long, day: String, pkg: String) {
        val key = "pc_${ruleId}_${day}_$pkg"
        prefs(ctx).edit().putInt(key, prefs(ctx).getInt(key, 0) + 1).apply()
    }

    /** Nombre de notifications par appli, pour une alerte et un jour. */
    fun appCounts(ctx: Context, ruleId: Long, day: String): Map<String, Int> {
        val prefix = "pc_${ruleId}_${day}_"
        return prefs(ctx).all.mapNotNull { e ->
            if (e.key.startsWith(prefix) && e.value is Int) e.key.removePrefix(prefix) to (e.value as Int) else null
        }.toMap()
    }

    /** Diagnostic : Android a-t-il connecté le service d'écoute ? (0 = jamais) */
    fun markConnected(ctx: Context) {
        prefs(ctx).edit().putLong("listener_connected", System.currentTimeMillis()).apply()
    }
    fun connectedAt(ctx: Context): Long = prefs(ctx).getLong("listener_connected", 0L)
    fun markDisconnected(ctx: Context) {
        prefs(ctx).edit().putLong("listener_connected", 0L).apply()
    }

    /** Diagnostic : chaque notification reçue, même sans correspondance (40 dernières). */
    fun addRaw(ctx: Context, pkg: String, title: String, text: String) {
        val arr = JSONArray(prefs(ctx).getString("raw", "[]") ?: "[]")
        val out = JSONArray()
        out.put(JSONObject().put("t", System.currentTimeMillis()).put("p", pkg)
            .put("title", title.take(80)).put("text", text.take(120)))
        for (i in 0 until minOf(arr.length(), 39)) out.put(arr.getJSONObject(i))
        prefs(ctx).edit().putString("raw", out.toString()).apply()
    }
    fun rawLog(ctx: Context): List<JSONObject> {
        val arr = JSONArray(prefs(ctx).getString("raw", "[]") ?: "[]")
        return List(arr.length()) { arr.getJSONObject(it) }
    }

    /** Historique des 60 dernières notifications comptées. */
    fun addHistory(ctx: Context, pkg: String, title: String, text: String) {
        val arr = JSONArray(prefs(ctx).getString("history", "[]") ?: "[]")
        val out = JSONArray()
        out.put(JSONObject().put("t", System.currentTimeMillis()).put("p", pkg)
            .put("title", title.take(80)).put("text", text.take(120)))
        for (i in 0 until minOf(arr.length(), 59)) out.put(arr.getJSONObject(i))
        prefs(ctx).edit().putString("history", out.toString()).apply()
    }

    fun history(ctx: Context): List<JSONObject> {
        val arr = JSONArray(prefs(ctx).getString("history", "[]") ?: "[]")
        return List(arr.length()) { arr.getJSONObject(it) }
    }

    /** Nombre de sonneries de répétition déjà programmées pour une alerte (pour s'arrêter seule). */
    fun bumpRepeat(ctx: Context, ruleId: Long): Int {
        val key = "repeat_$ruleId"
        val n = prefs(ctx).getInt(key, 0) + 1
        prefs(ctx).edit().putInt(key, n).apply()
        return n
    }
    fun resetRepeat(ctx: Context, ruleId: Long) { prefs(ctx).edit().putInt("repeat_$ruleId", 0).apply() }

    /** Historique des 40 dernières alarmes déclenchées. */
    fun addAlarmLog(ctx: Context, name: String, count: Int, pkg: String, detail: String) {
        val arr = JSONArray(prefs(ctx).getString("alarms", "[]") ?: "[]")
        val out = JSONArray()
        out.put(JSONObject().put("t", System.currentTimeMillis()).put("name", name)
            .put("n", count).put("p", pkg).put("d", detail.take(100)))
        for (i in 0 until minOf(arr.length(), 39)) out.put(arr.getJSONObject(i))
        prefs(ctx).edit().putString("alarms", out.toString()).apply()
    }
    fun alarmLog(ctx: Context): List<JSONObject> {
        val arr = JSONArray(prefs(ctx).getString("alarms", "[]") ?: "[]")
        return List(arr.length()) { arr.getJSONObject(it) }
    }

    /** Sauvegarde : toutes les alertes en un seul texte, et restauration depuis ce texte. */
    fun exportRules(ctx: Context): String {
        val arr = JSONArray()
        rules(ctx).forEach { arr.put(it.toJson()) }
        return "ALERTLINE:" + arr.toString()
    }
    fun importRules(ctx: Context, text: String): Int {
        val t = text.trim()
        if (!t.startsWith("ALERTLINE:")) return -1
        return try {
            val arr = JSONArray(t.removePrefix("ALERTLINE:"))
            val list = List(arr.length()) { Rule.fromJson(arr.getJSONObject(it)) }
            saveRules(ctx, list)
            list.size
        } catch (e: Exception) { -1 }
    }

    /** Mode vacances : aucune alerte ne compte ni ne sonne jusqu'à cette date (0 = pas de pause). */
    fun pausedUntil(ctx: Context): Long = prefs(ctx).getLong("paused_until", 0L)
    fun setPausedUntil(ctx: Context, t: Long) { prefs(ctx).edit().putLong("paused_until", t).apply() }
    fun paused(ctx: Context): Boolean = pausedUntil(ctx) > System.currentTimeMillis()

    /** Écran déjà allumé et déverrouillé : bannière seule au lieu de l'alarme plein écran. */
    fun softWhenAwake(ctx: Context): Boolean = prefs(ctx).getBoolean("soft_awake", false)
    fun setSoftWhenAwake(ctx: Context, on: Boolean) { prefs(ctx).edit().putBoolean("soft_awake", on).apply() }

    /** Résumé du soir à 20 h. */
    fun summaryOn(ctx: Context): Boolean = prefs(ctx).getBoolean("summary_on", false)
    fun setSummaryOn(ctx: Context, on: Boolean) { prefs(ctx).edit().putBoolean("summary_on", on).apply() }

    /** Anniversaires du carnet d'adresses (notification à 9 h) et renfort des notifications Facebook. */
    fun birthdayOn(ctx: Context): Boolean = prefs(ctx).getBoolean("birthday_on", false)
    fun setBirthdayOn(ctx: Context, on: Boolean) { prefs(ctx).edit().putBoolean("birthday_on", on).apply() }
    fun fbBirthdayOn(ctx: Context): Boolean = prefs(ctx).getBoolean("fb_birthday_on", false)
    fun setFbBirthdayOn(ctx: Context, on: Boolean) { prefs(ctx).edit().putBoolean("fb_birthday_on", on).apply() }

    /** Dates personnelles saisies à la main (mariage, assurance…) : rappel à 9 h le jour même et la veille. */
    fun personalDates(ctx: Context): List<Birthday.Person> {
        val arr = JSONArray(prefs(ctx).getString("pdates", "[]") ?: "[]")
        return List(arr.length()) {
            val o = arr.getJSONObject(it)
            Birthday.Person(o.getString("l"), o.getInt("m"), o.getInt("d"), o.optInt("y", 0))
        }
    }
    fun savePersonalDates(ctx: Context, list: List<Birthday.Person>) {
        val arr = JSONArray()
        list.forEach { arr.put(JSONObject().put("l", it.name).put("m", it.month).put("d", it.day).put("y", it.year)) }
        prefs(ctx).edit().putString("pdates", arr.toString()).apply()
    }

    /** Contacts VIP : leur message sonne toujours, même en vacances, la nuit ou hors horaires. */
    fun vips(ctx: Context): List<String> {
        val arr = JSONArray(prefs(ctx).getString("vips", "[]") ?: "[]")
        return List(arr.length()) { arr.getString(it) }
    }
    fun saveVips(ctx: Context, list: List<String>) {
        prefs(ctx).edit().putString("vips", JSONArray(list).toString()).apply()
    }
    fun matchVip(ctx: Context, title: String): String? {
        val t = Rule.normalize(title)
        if (t.isBlank()) return null
        return vips(ctx).firstOrNull { Rule.normalize(it).let { v -> v.isNotBlank() && t.contains(v) } }
    }

    /** Test automatique du lundi (activé par défaut). */
    fun selfTestOn(ctx: Context): Boolean = prefs(ctx).getBoolean("selftest_on", true)
    fun setSelfTestOn(ctx: Context, on: Boolean) { prefs(ctx).edit().putBoolean("selftest_on", on).apply() }
    fun setLastSelfTest(ctx: Context, t: Long, ok: Boolean) {
        prefs(ctx).edit().putLong("selftest_t", t).putBoolean("selftest_ok", ok).apply()
    }
    fun lastSelfTest(ctx: Context): Pair<Long, Boolean> = Pair(prefs(ctx).getLong("selftest_t", 0L), prefs(ctx).getBoolean("selftest_ok", true))

    fun dayOf(t: Long): String {
        val c = Calendar.getInstance().apply { timeInMillis = t }
        return "%04d%02d%02d".format(c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH))
    }

    /** Ignore une appli pour une alerte, ou la remet dans la surveillance. */
    fun toggleMute(ctx: Context, ruleId: Long, pkg: String) {
        val all = rules(ctx)
        all.firstOrNull { it.id == ruleId }?.let { r ->
            r.mutedApps = if (pkg in r.mutedApps) r.mutedApps - pkg else r.mutedApps + pkg
        }
        saveRules(ctx, all)
    }

    fun today(): String {
        val c = Calendar.getInstance()
        return "%04d%02d%02d".format(c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH))
    }
}
