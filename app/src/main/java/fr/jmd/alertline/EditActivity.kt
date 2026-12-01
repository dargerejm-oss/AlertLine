package fr.jmd.alertline

import android.app.Activity
import android.app.TimePickerDialog
import android.graphics.Color
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

/** Écran guidé pour créer / modifier une alerte, en 5 étapes avec de gros boutons. */
class EditActivity : Activity() {

    private var existing: Rule? = null
    private var threshold = 10
    private var days = Rule.DEFAULT_MONDAY
    private var startMin = 6 * 60
    private var endMin = 15 * 60
    private var app = Rule.LINE_PACKAGE
    private var scope = Rule.SCOPE_PARTOUT
    private var ringtone = ""
    private lateinit var btnRingtone: Button
    private val appChips = mutableListOf<TextView>()
    private val scopeChips = mutableListOf<TextView>()

    companion object {
        private const val SUGGESTED_WORD = "ALARME"
        private const val OTHER = "*autre*"
        private const val REQ_RINGTONE = 7
        // "" = toutes les applis ; les autres = paquets Android des applis courantes
        private val APP_CHOICES = listOf("", Rule.LINE_PACKAGE, Rule.GMAIL_PACKAGE, "com.whatsapp", OTHER)
        private val APP_NAMES = listOf("Toutes", "LINE", "Gmail", "WhatsApp", "Autre…")
    }

    private lateinit var etMatch: EditText
    private lateinit var etName: EditText
    private lateinit var tvThreshold: TextView
    private lateinit var btnStart: Button
    private lateinit var btnEnd: Button
    private val chips = mutableListOf<TextView>()

    private val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
    private val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT
    private fun d(v: Int) = Ui.dp(this, v)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)

        val id = intent.getLongExtra("id", -1L)
        existing = Store.rules(this).firstOrNull { it.id == id }
        existing?.let {
            threshold = it.threshold; days = it.days; startMin = it.startMin; endMin = it.endMin
            app = it.app
            scope = it.scope
            ringtone = it.ringtone
        }
        // Création depuis l'historique : on pré-remplit le nom, l'appli et la recherche exacte
        if (existing == null) {
            intent.getStringExtra("prefill_app")?.let { app = it }
            intent.getStringExtra("prefill_scope")?.let { scope = it }
            if (intent.hasExtra("prefill_threshold")) threshold = intent.getIntExtra("prefill_threshold", threshold)
            if (intent.hasExtra("prefill_days")) days = intent.getIntExtra("prefill_days", days)
            if (intent.hasExtra("prefill_start")) startMin = intent.getIntExtra("prefill_start", startMin)
            if (intent.hasExtra("prefill_end")) endMin = intent.getIntExtra("prefill_end", endMin)
        }

        val scroll = ScrollView(this).apply { setBackgroundColor(Ui.BG) }
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(col)

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Ui.BLUE)
            setPadding(d(20), d(26), d(20), d(18))
        }
        header.addView(Ui.label(this, if (existing == null) "Nouvelle alerte" else "Modifier l'alerte", 28f, Color.WHITE, true))
        col.addView(header)

        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(d(16), d(8), d(16), d(48))
        }
        col.addView(body)

        fun title(t: String) = body.addView(
            Ui.label(this, t, 19f, Ui.BLUE, true),
            LinearLayout.LayoutParams(WRAP, WRAP).apply { topMargin = d(18) }
        )

        fun field(hint: String, value: String): EditText = EditText(this).apply {
            this.hint = hint
            setText(value)
            textSize = 20f
            setSingleLine()
            inputType = InputType.TYPE_CLASS_TEXT
            setTextColor(Ui.TEXT)
            background = Ui.rounded(this@EditActivity, Color.WHITE, 12f)
            setPadding(d(14), d(14), d(14), d(14))
        }

        // 0. Modèles : un appui remplit tout
        title("Modèle tout prêt (facultatif)")
        val tplRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        fun tpl(text: String, color: Int, last: Boolean, action: () -> Unit) {
            tplRow.addView(Ui.button(this, text, color, 14f, action),
                LinearLayout.LayoutParams(0, d(64), 1f).apply { if (!last) rightMargin = d(6) })
        }
        tpl("💬 Groupe\nLINE", Ui.GREEN, false) {
            applyTemplate(Rule.LINE_PACKAGE, Rule.SCOPE_TITRE, "", 10)
            toast("Écrivez le nom du groupe LINE à l'étape 1, puis le nombre de messages (étape 2).")
        }
        tpl("✉ Mail avec\nun mot-clé", Ui.BLUE, false) {
            applyTemplate(Rule.GMAIL_PACKAGE, Rule.SCOPE_PARTOUT, SUGGESTED_WORD, 1)
            toast("Alarme dès qu'un mail contient « $SUGGESTED_WORD ». Pensez à envoyer les consignes (en bas).")
        }
        tpl("👤 Un contact\nprécis", Ui.ORANGE, true) {
            applyTemplate("", Rule.SCOPE_EXACT, "", 1)
            toast("Écrivez le nom exact du contact à l'étape 1.")
        }
        body.addView(tplRow)
        val tplRow2 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        tplRow2.addView(Ui.button(this, "📞 Appel manqué\nrépété", Ui.RED, 14f) {
            applyTemplate("", Rule.SCOPE_PARTOUT, "manqu|missed", 2)
            toast("Sonne dès 2 appels manqués. Pour une seule personne, écrivez : manqu+paul|missed+paul")
        }, LinearLayout.LayoutParams(0, d(64), 1f).apply { rightMargin = d(6) })
        tplRow2.addView(Ui.button(this, "💬 SMS d'un\nnuméro", Ui.GRAY, 14f) {
            applyTemplate(Rule.smsPackage(this), Rule.SCOPE_TITRE, "", 1)
            toast("Écrivez le nom ou touchez « Choisir parmi les notifications reçues » pour prendre le numéro.")
        }, LinearLayout.LayoutParams(0, d(64), 1f))
        body.addView(tplRow2, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = d(6) })

        // 1. Qui surveiller
        title("1. Quelle appli surveiller ?")
        val appRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        for ((i, pkg) in APP_CHOICES.withIndex()) {
            val chip = TextView(this).apply {
                text = APP_NAMES[i]
                textSize = 15f
                gravity = Gravity.CENTER
                setTypeface(null, android.graphics.Typeface.BOLD)
                setOnClickListener { if (pkg == OTHER) pickApp() else { app = pkg; styleApps() } }
            }
            appChips.add(chip)
            appRow.addView(chip, LinearLayout.LayoutParams(0, d(58), 1f).apply { setMargins(d(2), d(6), d(2), 0) })
        }
        body.addView(appRow)
        styleApps()
        body.addView(Ui.label(this, "Nom du contact, du groupe ou de l'expéditeur (comme dans l'appli)", 14f, Ui.GRAY))
        etMatch = field("ex. pétanque, ou le nom de l'expéditeur",
            existing?.match ?: intent.getStringExtra("prefill_match") ?: "")
        body.addView(etMatch, LinearLayout.LayoutParams(MATCH, WRAP))
        body.addView(
            Ui.button(this, "👆  CHOISIR PARMI LES NOTIFICATIONS REÇUES", Ui.BLUE, 15f) { pickFromNotifications() },
            LinearLayout.LayoutParams(MATCH, d(52)).apply { topMargin = d(8) })
        body.addView(
            Ui.button(this, "Utiliser le mot suggéré : $SUGGESTED_WORD", Ui.GRAY, 15f) { etMatch.setText(SUGGESTED_WORD) },
            LinearLayout.LayoutParams(MATCH, d(48)).apply { topMargin = d(6) })
        // Options avancées : repliées par défaut pour garder l'écran simple
        val adv = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; visibility = android.view.View.GONE }
        val advToggle = Ui.button(this, "▼  Options avancées (où chercher le mot)", Ui.GRAY, 16f) {}
        advToggle.setOnClickListener {
            val open = adv.visibility != android.view.View.VISIBLE
            adv.visibility = if (open) android.view.View.VISIBLE else android.view.View.GONE
            advToggle.text = if (open) "▲  Masquer les options avancées" else "▼  Options avancées (où chercher le mot)"
        }
        body.addView(advToggle, LinearLayout.LayoutParams(MATCH, d(52)).apply { topMargin = d(10) })
        adv.addView(Ui.label(this, "Où chercher ce mot ?", 14f, Ui.GRAY))
        val scopeNames = listOf("Partout", "Nom de l'expéditeur ou du groupe", "Conversation privée (nom exact)", "Quelqu'un me cite (@)")
        val scopeValues = listOf(Rule.SCOPE_PARTOUT, Rule.SCOPE_TITRE, Rule.SCOPE_EXACT, Rule.SCOPE_MENTION)
        for (i in scopeValues.indices) {
            val chip = TextView(this).apply {
                text = scopeNames[i]
                textSize = 16f
                gravity = Gravity.CENTER
                setTypeface(null, android.graphics.Typeface.BOLD)
                setPadding(d(10), d(12), d(10), d(12))
                setOnClickListener { scope = scopeValues[i]; styleScopes() }
            }
            scopeChips.add(chip)
            adv.addView(chip, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = d(4) })
        }
        styleScopes()
        body.addView(adv)
        body.addView(Ui.label(this, "Nom de l'alerte (facultatif)", 14f, Ui.GRAY))
        etName = field("ex. Pétanque du lundi", existing?.name ?: intent.getStringExtra("prefill_name") ?: "")
        body.addView(etName, LinearLayout.LayoutParams(MATCH, WRAP))

        // 2. Seuil
        title("2. Alarme à partir de combien de notifications ?")
        tvThreshold = TextView(this).apply {
            textSize = 40f
            setTextColor(Ui.TEXT)
            setTypeface(null, android.graphics.Typeface.BOLD)
            gravity = Gravity.CENTER
        }
        body.addView(tvThreshold, LinearLayout.LayoutParams(MATCH, WRAP))
        val stepRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        fun step(text: String, delta: Int, color: Int, last: Boolean) {
            stepRow.addView(
                Ui.button(this, text, color, 22f) {
                    threshold = (threshold + delta).coerceIn(1, 999)
                    showThreshold()
                },
                LinearLayout.LayoutParams(0, d(62), 1f).apply { if (!last) rightMargin = d(8) }
            )
        }
        step("−5", -5, Ui.GRAY, false)
        step("−1", -1, Ui.GRAY, false)
        step("+1", 1, Ui.GREEN, false)
        step("+5", 5, Ui.GREEN, true)
        body.addView(stepRow)
        body.addView(
            Ui.button(this, "⚡  DÈS LE 1er MESSAGE (seuil 1)", Ui.ORANGE, 16f) { threshold = 1; showThreshold() },
            LinearLayout.LayoutParams(MATCH, d(52)).apply { topMargin = d(6) }
        )
        showThreshold()

        // 3. Jours
        title("3. Quels jours ?")
        val dayRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val names = listOf("Lun", "Mar", "Mer", "Jeu", "Ven", "Sam", "Dim")
        for ((i, n) in names.withIndex()) {
            val chip = TextView(this).apply {
                text = n
                textSize = 15f
                gravity = Gravity.CENTER
                setTypeface(null, android.graphics.Typeface.BOLD)
                setOnClickListener {
                    days = days xor (1 shl i)
                    styleDays()
                }
            }
            chips.add(chip)
            dayRow.addView(chip, LinearLayout.LayoutParams(0, d(54), 1f).apply { setMargins(d(2), 0, d(2), 0) })
        }
        body.addView(dayRow)
        styleDays()

        // 4. Heures
        title("4. De quelle heure à quelle heure ?")
        val timeRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        btnStart = Ui.button(this, "", Ui.BLUE, 20f) {
            pickTime(startMin) { startMin = it; showTimes() }
        }
        btnEnd = Ui.button(this, "", Ui.BLUE, 20f) {
            pickTime(endMin) { endMin = it; showTimes() }
        }
        timeRow.addView(btnStart, LinearLayout.LayoutParams(0, d(76), 1f).apply { rightMargin = d(8) })
        timeRow.addView(btnEnd, LinearLayout.LayoutParams(0, d(76), 1f))
        body.addView(timeRow)
        showTimes()

        // 5. Prévenir comment
        title("5. Comment être prévenu ?")
        val sound = Switch(this).apply {
            text = "Son (alarme qui boucle)"; textSize = 18f; isChecked = existing?.sound ?: true
            setPadding(0, d(10), 0, d(10))
        }
        val visual = Switch(this).apply {
            text = "Écran rouge qui clignote"; textSize = 18f; isChecked = existing?.visual ?: true
            setPadding(0, d(10), 0, d(10))
        }
        val enabled = Switch(this).apply {
            text = "Alerte activée"; textSize = 18f; isChecked = existing?.enabled ?: true
            setPadding(0, d(10), 0, d(10))
        }
        // Son de cette alerte
        btnRingtone = Ui.button(this, sonLabel(), Ui.BLUE, 16f) { pickRingtone() }
        body.addView(btnRingtone, LinearLayout.LayoutParams(MATCH, d(56)).apply { topMargin = d(8) })
        val readSw = Switch(this).apply {
            text = "Lire le message à voix haute"; textSize = 18f; isChecked = existing?.readAloud ?: true
            setPadding(0, d(10), 0, d(10))
        }
        val vibrate = Switch(this).apply {
            text = "Vibration"; textSize = 18f; isChecked = existing?.vibrate ?: true
            setPadding(0, d(10), 0, d(10))
        }
        val flash = Switch(this).apply {
            text = "Flash de la lampe (clignote)"; textSize = 18f; isChecked = existing?.flash ?: false
            setPadding(0, d(10), 0, d(10))
        }
        val ramp = Switch(this).apply {
            text = "Le volume monte doucement"; textSize = 18f; isChecked = existing?.rampVolume ?: true
            setPadding(0, d(10), 0, d(10))
        }
        // Profils : un appui règle toutes les cases
        body.addView(Ui.label(this, "Profil rapide :", 14f, Ui.GRAY))
        val profRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        fun prof(text: String, color: Int, last: Boolean, s: Boolean, r: Boolean, v: Boolean, e: Boolean, f: Boolean, rd: Boolean) {
            profRow.addView(Ui.button(this, text, color, 15f) {
                sound.isChecked = s; ramp.isChecked = r; vibrate.isChecked = v
                visual.isChecked = e; flash.isChecked = f; readSw.isChecked = rd
            }, LinearLayout.LayoutParams(0, d(56), 1f).apply { if (!last) rightMargin = d(6) })
        }
        prof("🤫 Discret", Ui.GRAY, false, false, false, true, false, false, false)
        prof("🔊 Fort", Ui.RED, false, true, true, true, true, true, true)
        prof("🌙 Nuit", Ui.BLUE, true, false, false, true, true, true, false)
        body.addView(profRow)
        body.addView(sound)
        body.addView(readSw)
        body.addView(ramp)
        body.addView(vibrate)
        body.addView(visual)
        body.addView(flash)
        body.addView(enabled)

        // Pour que les autres sachent comment déclencher l'alarme
        title("6. Dire aux autres comment faire")
        body.addView(Ui.label(this, "Un message tout prêt à leur envoyer : quel mot écrire, où, et combien de fois.", 14f, Ui.GRAY))
        body.addView(
            Ui.button(this, "📨  ENVOYER LES CONSIGNES", Ui.BLUE, 17f) { shareInstructions() },
            LinearLayout.LayoutParams(MATCH, d(60)).apply { topMargin = d(6) })
        body.addView(
            Ui.button(this, "✉  ENVOYER UN MAIL DE TEST", Ui.ORANGE, 17f) { sendTestMail() },
            LinearLayout.LayoutParams(MATCH, d(60)).apply { topMargin = d(8) })

        // Boutons
        body.addView(
            Ui.button(this, "ENREGISTRER", Ui.GREEN, 22f) {
                save(sound.isChecked, visual.isChecked, enabled.isChecked, vibrate.isChecked, flash.isChecked, ramp.isChecked, readSw.isChecked)
            },
            LinearLayout.LayoutParams(MATCH, d(72)).apply { topMargin = d(24) }
        )
        body.addView(
            Ui.button(this, "ANNULER", Ui.GRAY, 18f) { finish() },
            LinearLayout.LayoutParams(MATCH, d(60)).apply { topMargin = d(10) }
        )

        setContentView(scroll)
    }

    /** Remplit l'écran avec un modèle (appli, où chercher, mot, seuil) ; jours et heures : toujours, 24 h/24. */
    private fun applyTemplate(pkg: String, sc: String, word: String, thr: Int) {
        app = pkg; scope = sc; threshold = thr
        days = 0b1111111; startMin = 0; endMin = 24 * 60
        etMatch.setText(word)
        styleApps(); styleScopes(); styleDays(); showTimes(); showThreshold()
    }

    /** Liste des dernières notifications reçues : on touche celle qu'on veut surveiller. */
    private fun pickFromNotifications() {
        val raw = Store.rawLog(this).filter { it.optString("title").isNotBlank() && it.optString("p") != packageName }
        if (raw.isEmpty()) {
            toast("Aucune notification reçue pour l'instant. Demandez à quelqu'un de vous écrire, puis revenez ici.")
            return
        }
        val fmt = java.text.SimpleDateFormat("dd/MM HH:mm", java.util.Locale.FRANCE)
        val labels = raw.map { o ->
            "${fmt.format(java.util.Date(o.optLong("t")))} · ${Rule.appLabel(this, o.optString("p"))}\n" +
                    "${o.optString("title")} : ${o.optString("text").take(50)}"
        }.toTypedArray()
        android.app.AlertDialog.Builder(this).setTitle("Touchez la notification à surveiller")
            .setItems(labels) { _, i ->
                val o = raw[i]
                app = o.optString("p"); scope = Rule.SCOPE_TITRE
                etMatch.setText(o.optString("title"))
                styleApps(); styleScopes()
                toast("Alerte réglée sur « ${o.optString("title")} » (nom de l'expéditeur ou du groupe).")
            }
            .setNegativeButton("Annuler", null).show()
    }

    /** Texte clair pour les autres : que faire pour déclencher l'alarme. */
    private fun instructionsText(): String {
        val word = etMatch.text.toString().trim().ifEmpty { SUGGESTED_WORD }
        val appName = if (app.isEmpty()) "une appli" else Rule.appLabel(this, app)
        val many = if (threshold <= 1) "un seul message suffit" else "il faut $threshold messages"
        return when {
            app == Rule.GMAIL_PACKAGE ->
                "Pour déclencher mon alarme : envoyez-moi un mail avec le mot « $word » dans l'objet ($many)."
            scope == Rule.SCOPE_MENTION ->
                "Pour déclencher mon alarme : écrivez @$word dans votre message sur $appName ($many)."
            else ->
                "Pour déclencher mon alarme : écrivez-moi sur $appName en mentionnant « $word » ($many)."
        }
    }

    private fun shareInstructions() {
        val send = android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain")
            .putExtra(android.content.Intent.EXTRA_TEXT, instructionsText())
        startActivity(android.content.Intent.createChooser(send, "Envoyer les consignes"))
    }

    /** Ouvre un mail déjà écrit avec le bon objet : il reste à mettre votre adresse et envoyer. */
    private fun sendTestMail() {
        val word = etMatch.text.toString().trim().ifEmpty { SUGGESTED_WORD }
        val i = android.content.Intent(android.content.Intent.ACTION_SENDTO, android.net.Uri.parse("mailto:"))
            .putExtra(android.content.Intent.EXTRA_SUBJECT, word)
            .putExtra(android.content.Intent.EXTRA_TEXT, "Test AlertLine")
        try { startActivity(i) } catch (_: Exception) { toast("Aucune appli mail trouvée") }
        toast("Mettez votre propre adresse comme destinataire, puis envoyez. Envoyez-le depuis une AUTRE adresse si possible.")
    }

    private fun showThreshold() {
        tvThreshold.text = "$threshold notifications"
    }

    private fun sonLabel(): String =
        "🎵  Son : " + if (ringtone.isEmpty()) "par défaut" else "personnalisé (toucher pour changer)"

    /** Ouvre le choix de sonnerie du téléphone (la réponse arrive dans onActivityResult). */
    private fun pickRingtone() {
        val i = android.content.Intent(android.media.RingtoneManager.ACTION_RINGTONE_PICKER).apply {
            putExtra(android.media.RingtoneManager.EXTRA_RINGTONE_TYPE, android.media.RingtoneManager.TYPE_ALARM)
            putExtra(android.media.RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
            putExtra(android.media.RingtoneManager.EXTRA_RINGTONE_TITLE, "Son de l'alerte")
            if (ringtone.isNotEmpty()) putExtra(android.media.RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, android.net.Uri.parse(ringtone))
        }
        startActivityForResult(i, REQ_RINGTONE)
    }

    @Suppress("DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: android.content.Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_RINGTONE && resultCode == RESULT_OK) {
            val uri = data?.getParcelableExtra<android.net.Uri>(android.media.RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
            ringtone = uri?.toString() ?: ""   // vide = « par défaut » choisi
            btnRingtone.text = sonLabel()
        }
    }

    private fun styleScopes() {
        val values = listOf(Rule.SCOPE_PARTOUT, Rule.SCOPE_TITRE, Rule.SCOPE_EXACT, Rule.SCOPE_MENTION)
        for ((i, chip) in scopeChips.withIndex()) {
            val on = scope == values[i]
            chip.setTextColor(if (on) Color.WHITE else Ui.TEXT)
            chip.background = Ui.rounded(this, if (on) Ui.GREEN else Ui.LIGHT, 12f)
        }
    }

    private fun styleApps() {
        for ((i, chip) in appChips.withIndex()) {
            val pkg = APP_CHOICES[i]
            val on = if (pkg == OTHER) app.isNotEmpty() && app !in APP_CHOICES else app == pkg
            chip.setTextColor(if (on) Color.WHITE else Ui.TEXT)
            chip.background = Ui.rounded(this, if (on) Ui.BLUE else Ui.LIGHT, 12f)
        }
    }

    /** Liste de toutes les applis installées : on choisit celle qu'on veut surveiller. */
    private fun pickApp() {
        val pm = packageManager
        val launch = android.content.Intent(android.content.Intent.ACTION_MAIN)
            .addCategory(android.content.Intent.CATEGORY_LAUNCHER)
        val apps = pm.queryIntentActivities(launch, 0)
            .map { it.activityInfo.packageName to it.loadLabel(pm).toString() }
            .distinctBy { it.first }
            .sortedBy { it.second.lowercase() }
        android.app.AlertDialog.Builder(this)
            .setTitle("Quelle appli surveiller ?")
            .setItems(apps.map { it.second }.toTypedArray()) { _, i ->
                app = apps[i].first
                if (appChips.isNotEmpty()) styleApps()
                // l'appli choisie n'est pas dans les raccourcis : on l'affiche dans le bouton « Autre »
                appChips.last().text = apps[i].second.take(12)
            }
            .setNegativeButton("Annuler", null)
            .show()
    }

    private fun styleDays() {
        for ((i, chip) in chips.withIndex()) {
            val on = (days and (1 shl i)) != 0
            chip.setTextColor(if (on) Color.WHITE else Ui.TEXT)
            chip.background = Ui.rounded(this, if (on) Ui.GREEN else Ui.LIGHT, 12f)
        }
    }

    private fun fmt(m: Int) = "%02d:%02d".format(m / 60, m % 60)

    private fun showTimes() {
        btnStart.text = "DÉBUT\n${fmt(startMin)}"
        btnEnd.text = "FIN\n${fmt(endMin)}"
    }

    private fun pickTime(current: Int, onPicked: (Int) -> Unit) {
        TimePickerDialog(
            this,
            TimePickerDialog.OnTimeSetListener { _, hh, mm -> onPicked(hh * 60 + mm) },
            current / 60, current % 60, true
        ).show()
    }

    private fun save(sound: Boolean, visual: Boolean, enabled: Boolean, vibrate: Boolean, flash: Boolean, ramp: Boolean, readAloud: Boolean) {
        val match = etMatch.text.toString().trim()
        when {
            match.isEmpty() -> return toast("Écris le nom du contact, du groupe ou de l'expéditeur (étape 1)")
            days == 0 -> return toast("Choisis au moins un jour (étape 3)")
            endMin <= startMin -> return toast("L'heure de fin doit être après l'heure de début (étape 4)")
        }
        val all = Store.rules(this).toMutableList()
        val rule = Rule(
            id = existing?.id ?: Store.nextId(this),
            name = etName.text.toString().trim().ifBlank { match },
            match = match,
            threshold = threshold, days = days, startMin = startMin, endMin = endMin,
            sound = sound, visual = visual, enabled = enabled, app = app,
            mutedApps = existing?.mutedApps ?: emptyList(), scope = scope, ringtone = ringtone,
            vibrate = vibrate, flash = flash, rampVolume = ramp, readAloud = readAloud
        )
        all.removeAll { it.id == rule.id }
        all.add(rule)
        Store.saveRules(this, all)
        Verify.show(this, rule) { finish() }   // vérification : l'alarme va-t-elle vraiment sonner ?
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()
}
