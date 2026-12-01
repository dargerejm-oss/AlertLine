package fr.jmd.alertline

import android.content.Context

/**
 * Comprend une phrase (dictée ou écrite) et en fait une alerte, sans internet ni IA :
 * « préviens-moi quand j'ai un message de Paul sur LINE »,
 * « alarme si plus de 20 messages dans le groupe pétanque le lundi de 6h à 15h »,
 * « mail avec le mot urgent », « appel manqué de Paul ».
 */
object PhraseParser {

    data class Result(
        var app: String = "",
        var match: String = "",
        var scope: String = Rule.SCOPE_PARTOUT,
        var threshold: Int = 1,
        var days: Int = 0b1111111,
        var startMin: Int = 0,
        var endMin: Int = 24 * 60,
        var name: String = "",
        var kind: String = ""        // texte clair : « message », « mail », « appel manqué »…
    )

    private val DAYS = listOf("lundi", "mardi", "mercredi", "jeudi", "vendredi", "samedi", "dimanche")

    // Mots qui finissent le nom d'une personne ou d'un groupe
    private const val STOP = " sur | par | via | dans | le | les | tous | chaque | entre | si | des | plus | au moins | " +
            "quand | avec | a \\d| de \\d| pour | alors | lundi | mardi | mercredi | jeudi | vendredi | samedi | dimanche "

    private fun clean(raw: String): String =
        " " + Rule.normalize(raw)
            .replace('’', ' ').replace('\'', ' ').replace('-', ' ')
            .replace(Regex("[,;!?]"), " ")
            .replace(Regex("\\s+"), " ").trim() + " "

    private fun tidy(name: String): String =
        name.trim().replace(Regex("^(le |la |les |l |mon |ma |mes |un |une )"), "").trim()

    fun parse(raw: String, smsPackage: String = ""): Result {
        val t = clean(raw)
        val r = Result()

        // --- Appli ---
        val missed = t.contains(" manqu")
        r.app = when {
            t.contains(" line ") -> Rule.LINE_PACKAGE
            t.contains(" gmail ") || t.contains(" mail ") || t.contains(" mails ") ||
                    t.contains(" email ") || t.contains(" e mail ") || t.contains(" courriel ") -> Rule.GMAIL_PACKAGE
            t.contains("whatsapp") -> "com.whatsapp"
            Regex(" (sms|texto|textos) ").containsMatchIn(t) -> smsPackage
            else -> ""
        }
        if (missed) r.app = ""   // les appels manqués viennent de l'appli Téléphone, quelle qu'elle soit

        // --- Groupe ou personne ---
        var group = ""
        var person = ""
        Regex(" groupe (.+?)(?=$STOP|\\z)").find(t)?.let { group = tidy(it.groupValues[1]) }
        if (group.isEmpty()) {
            Regex(" (?:de|du|d) (?!\\d)(.+?)(?=$STOP|\\z)").find(t)?.let { person = tidy(it.groupValues[1]) }
        }
        if (group.isEmpty() && person.isEmpty()) {
            Regex(" quand (.+?) (?:m ecrit|ecrit|m envoie|envoie|m appelle|appelle|me contacte)").find(t)
                ?.let { person = tidy(it.groupValues[1]) }
        }
        // Un mot comme « moi » n'est pas un nom
        if (person in listOf("moi", "vous", "toi", "lui", "elle", "quelqu un", "quelqu'un")) person = ""

        // --- Mot-clé (mail ou message contenant un mot) ---
        var word = ""
        Regex(" (?:mot|contient|contenant|avec le mot) (.+?)(?= dans | sur | le | les | si | de \\d|\\z)").find(t)
            ?.let { word = tidy(it.groupValues[1]) }

        // --- Seuil ---
        var thr = 0
        Regex("plus de (\\d+)").find(t)?.let { thr = it.groupValues[1].toInt() + 1 }
        if (thr == 0) Regex("(?:au moins|a partir de|des|apres) (\\d+)").find(t)?.let { thr = it.groupValues[1].toInt() }
        if (thr == 0) Regex("(\\d+) (?:messages?|notifications?|mails?|appels?|sms)").find(t)?.let { thr = it.groupValues[1].toInt() }
        if (thr == 0 && (t.contains("premier") || t.contains("chaque") || t.contains(" un message") || t.contains(" un mail")))
            thr = 1

        // --- Qui / quoi surveiller ---
        when {
            missed -> {
                r.scope = Rule.SCOPE_PARTOUT
                r.match = if (person.isEmpty()) "manqu|missed" else "manqu+$person|missed+$person"
                r.kind = "appel manqué"
                r.threshold = if (thr > 0) thr else 2
                r.name = if (person.isEmpty()) "Appels manqués" else "Appels manqués de ${cap(person)}"
            }
            group.isNotEmpty() -> {
                r.scope = Rule.SCOPE_TITRE
                r.match = group
                r.kind = "message du groupe"
                r.threshold = if (thr > 0) thr else 10
                r.name = "Groupe ${cap(group)}"
            }
            person.isNotEmpty() -> {
                r.scope = Rule.SCOPE_TITRE
                r.match = person
                r.kind = when (r.app) {
                    Rule.GMAIL_PACKAGE -> "mail"
                    else -> "message"
                }
                r.threshold = if (thr > 0) thr else 1
                r.name = cap(person)
            }
            word.isNotEmpty() -> {
                r.scope = Rule.SCOPE_PARTOUT
                r.match = word
                r.kind = "message contenant ce mot"
                r.threshold = if (thr > 0) thr else 1
                r.name = cap(word)
            }
            else -> r.threshold = if (thr > 0) thr else 1
        }

        // --- Jours ---
        var mask = 0
        DAYS.forEachIndexed { i, d -> if (t.contains(" $d ") || t.contains(" ${d}s ")) mask = mask or (1 shl i) }
        if (t.contains("tous les jours") || t.contains("chaque jour")) mask = 0b1111111
        if (t.contains("en semaine")) mask = 0b0011111
        if (t.contains("week end") || t.contains("weekend")) mask = 0b1100000
        if (mask != 0) r.days = mask

        // --- Heures : « de 6h à 15h », « entre 6 heures et 15 heures », « 6h30 » ---
        val hours = Regex("(\\d{1,2}) ?(?:h|heures?|:)(\\d{2})?").findAll(t).toList()
        if (hours.size >= 2) {
            fun minutes(m: MatchResult) = m.groupValues[1].toInt().coerceIn(0, 24) * 60 +
                    (m.groupValues[2].takeIf { it.isNotEmpty() }?.toInt() ?: 0)
            val s = minutes(hours[0]); val e = minutes(hours[1])
            if (e > s) { r.startMin = s; r.endMin = e }
        }
        return r
    }

    private fun cap(s: String) = s.replaceFirstChar { it.uppercase() }

    /** Résumé clair de ce qui a été compris, pour que l'utilisateur vérifie. */
    fun describe(ctx: Context, r: Result): String {
        val lines = mutableListOf<String>()
        lines += "• Appli : " + Rule.appLabel(ctx, r.app)
        lines += if (r.match.isEmpty()) "• Qui ou quoi : ⚠ pas compris — à écrire à l'étape suivante"
        else "• Qui ou quoi : « ${r.match} »" + if (r.kind.isNotEmpty()) " (${r.kind})" else ""
        lines += "• Alarme " + if (r.threshold <= 1) "dès le 1er message" else "dès ${r.threshold} notifications"
        val dummy = Rule(0, r.name, r.match, r.threshold, r.days, r.startMin, r.endMin, true, true, true)
        lines += "• Jours : " + if (r.days == 0b1111111) "tous les jours" else dummy.daysLabel()
        lines += "• Heures : " + if (r.startMin == 0 && r.endMin == 24 * 60) "toute la journée" else dummy.timeLabel()
        return lines.joinToString("\n")
    }
}
