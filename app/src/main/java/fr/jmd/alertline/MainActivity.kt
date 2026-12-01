package fr.jmd.alertline

import android.app.Activity
import android.app.AlertDialog
import android.app.NotificationManager
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.view.Gravity
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.Switch
import java.util.Calendar

class MainActivity : Activity() {

    private lateinit var perms: LinearLayout
    private lateinit var dash: LinearLayout
    private lateinit var list: LinearLayout
    private val h = Handler(Looper.getMainLooper())
    private val tick = object : Runnable {
        override fun run() {
            refresh()
            h.postDelayed(this, 2000)
        }
    }
    private val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
    private val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

    private fun d(v: Int) = Ui.dp(this, v)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Alarm.createChannels(this)
        if (Build.VERSION.SDK_INT >= 33 && !notifOk()) {
            requestPermissions(arrayOf("android.permission.POST_NOTIFICATIONS"), 1)
        }

        val scroll = ScrollView(this).apply { setBackgroundColor(Ui.BG) }
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(col)

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Ui.GREEN)
            setPadding(d(20), d(30), d(20), d(22))
        }
        header.addView(Ui.label(this, "AlertLine", 34f, Color.WHITE, true))
        header.addView(Ui.label(this, "Surveille tes applis et sonne l'alarme", 16f, Color.WHITE))
        col.addView(header)

        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(d(16), d(12), d(16), d(48))
        }
        col.addView(body)

        perms = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        body.addView(perms)
        dash = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        body.addView(dash)

        body.addView(
            Ui.button(this, "🎤  DICTER UNE ALERTE", Ui.BLUE, 20f) { startVoice() },
            LinearLayout.LayoutParams(MATCH, d(68)).apply { topMargin = d(10) }
        )
        body.addView(
            Ui.button(this, "✍  ÉCRIRE UNE PHRASE", Ui.BLUE, 17f) { askPhrase("") },
            LinearLayout.LayoutParams(MATCH, d(56)).apply { topMargin = d(6) }
        )
        body.addView(
            Ui.button(this, "+  AJOUTER UNE ALERTE (à la main)", Ui.GREEN, 18f) {
                startActivity(Intent(this, EditActivity::class.java))
            },
            LinearLayout.LayoutParams(MATCH, d(68)).apply { topMargin = d(10); bottomMargin = d(10) }
        )

        body.addView(
            Ui.button(this, "📱  RÉGLAGES XIAOMI (à faire une fois)", Ui.ORANGE, 16f) {
                startActivity(Intent(this, XiaomiActivity::class.java))
            },
            LinearLayout.LayoutParams(MATCH, d(56)).apply { bottomMargin = d(6) }
        )
        body.addView(
            Ui.button(this, "📊  VUE SEMAINE", Ui.BLUE, 16f) {
                startActivity(Intent(this, WeekActivity::class.java))
            },
            LinearLayout.LayoutParams(MATCH, d(56)).apply { bottomMargin = d(6) }
        )
        body.addView(
            Ui.button(this, "🔔  ALARMES DÉCLENCHÉES", Ui.GRAY, 16f) { showAlarmLog() },
            LinearLayout.LayoutParams(MATCH, d(56)).apply { bottomMargin = d(6) }
        )
        body.addView(
            Ui.button(this, "📜  VOIR LES DERNIÈRES NOTIFICATIONS", Ui.GRAY, 16f) { showHistory() },
            LinearLayout.LayoutParams(MATCH, d(56)).apply { bottomMargin = d(6) }
        )
        body.addView(
            Ui.button(this, "🔎  DIAGNOSTIC (journal)", Ui.GRAY, 16f) { showDiagnostic() },
            LinearLayout.LayoutParams(MATCH, d(56)).apply { bottomMargin = d(6) }
        )
        body.addView(
            Ui.button(this, "🔄  VÉRIFIER LES MISES À JOUR", Ui.GREEN, 16f) { Updater.check(this, manual = true) },
            LinearLayout.LayoutParams(MATCH, d(56)).apply { bottomMargin = d(6) }
        )
        body.addView(
            Ui.button(this, "❓  MODE D'EMPLOI", Ui.BLUE, 16f) {
                startActivity(Intent(this, HelpActivity::class.java))
            },
            LinearLayout.LayoutParams(MATCH, d(56)).apply { bottomMargin = d(6) }
        )

        body.addView(
            Ui.button(this, "⚙  VACANCES, RÉSUMÉ, ACCUEIL…", Ui.GRAY, 16f) { settingsDialog() },
            LinearLayout.LayoutParams(MATCH, d(56)).apply { bottomMargin = d(6) }
        )
        body.addView(
            Ui.button(this, "💾  SAUVEGARDER / RESTAURER MES ALERTES", Ui.GRAY, 16f) { backupDialog() },
            LinearLayout.LayoutParams(MATCH, d(56)).apply { bottomMargin = d(6) }
        )
        body.addView(
            Ui.button(this, quietText(), Ui.GRAY, 16f) { pickQuiet() },
            LinearLayout.LayoutParams(MATCH, d(56)).apply { bottomMargin = d(6) }
        )

        body.addView(Ui.label(this, "Mes alertes", 22f, Ui.BLUE, true))
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        body.addView(list)

        setContentView(scroll)
        // Lancé par le raccourci « Dicter une alerte » (appui long sur l'icône ou bouton d'accueil)
        if (intent?.action == "fr.jmd.alertline.DICTER") h.post { startVoice() }
    }

    override fun onResume() {
        super.onResume()
        val p = getSharedPreferences("alertline_xiaomi", MODE_PRIVATE)
        if (!p.getBoolean("proposed", false) && Build.MANUFACTURER.equals("xiaomi", true)) {
            p.edit().putBoolean("proposed", true).apply()
            AlertDialog.Builder(this).setTitle("Téléphone Xiaomi détecté")
                .setMessage("Cinq réglages à faire une seule fois pour que l'alarme ne soit jamais coupée. On les fait maintenant ?")
                .setPositiveButton("OUI, GUIDEZ-MOI") { _, _ -> startActivity(Intent(this, XiaomiActivity::class.java)) }
                .setNegativeButton("Plus tard", null).show()
        }
        h.post(tick)
        Updater.check(this)   // à chaque retour dans l'appli, au plus une fois par heure
        if (Store.summaryOn(this)) Summary.schedule(this)
        if (Store.birthdayOn(this) && Birthday.hasPermission(this)) Birthday.schedule(this)
    }

    override fun onPause() {
        super.onPause()
        h.removeCallbacks(tick)
    }

    // ---------- Autorisations ----------

    private fun listenerOk() =
        Settings.Secure.getString(contentResolver, "enabled_notification_listeners")
            ?.contains(packageName) == true

    private fun notifOk() =
        Build.VERSION.SDK_INT < 33 ||
                checkSelfPermission("android.permission.POST_NOTIFICATIONS") == PackageManager.PERMISSION_GRANTED

    private fun fullScreenOk() =
        Build.VERSION.SDK_INT < 34 ||
                getSystemService(NotificationManager::class.java).canUseFullScreenIntent()

    private fun batteryOk() =
        getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName)

    private fun openSettings(i: Intent) {
        try {
            startActivity(i)
        } catch (_: Exception) {
            try {
                startActivity(Intent(Settings.ACTION_SETTINGS))
            } catch (_: Exception) {
            }
        }
    }

    private fun refreshPerms() {
        perms.removeAllViews()
        val pkg = Uri.parse("package:$packageName")
        val connected = Store.connectedAt(this) > 0L
        val items = listOf(
            Perm("Accès aux notifications des applis", listenerOk()) {
                openSettings(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            },
            Perm("Service d'écoute démarré par Android", connected) {
                try {
                    android.service.notification.NotificationListenerService.requestRebind(
                        android.content.ComponentName(this, LineNotificationListener::class.java))
                    android.widget.Toast.makeText(this,
                        "Demande envoyée. Reviens dans quelques secondes et rouvre l'écran.",
                        android.widget.Toast.LENGTH_LONG).show()
                } catch (e: Exception) {
                    openSettings(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                }
            },
            Perm("Autoriser les notifications", notifOk()) {
                if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf("android.permission.POST_NOTIFICATIONS"), 1)
            },
            Perm("Alarme plein écran (écran verrouillé)", fullScreenOk()) {
                if (Build.VERSION.SDK_INT >= 34) openSettings(Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, pkg))
            },
            Perm("Ne pas endormir l'appli (batterie)", batteryOk()) {
                openSettings(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, pkg))
            }
        )
        val missing = items.filter { !it.ok }
        if (missing.isEmpty()) {
            val c = Ui.card(this)
            c.addView(Ui.label(this, "✅ Service connecté : AlertLine reçoit les notifications", 17f, Ui.GREEN, true))
            c.addView(Ui.label(this, gmailStatus(), 15f, Ui.TEXT))
            perms.addView(c)
            return
        }
        perms.addView(Ui.label(this, "À faire pour que l'alarme fonctionne :", 18f, Ui.RED, true))
        for ((text, ok, action) in items) {
            if (ok) {
                perms.addView(Ui.label(this, "✅ $text", 15f, Ui.GREEN, true))
            } else {
                perms.addView(
                    Ui.button(this, "❌  $text\nAppuyer ici", Ui.RED, 16f) { action() },
                    LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = d(6); bottomMargin = d(6) }
                )
            }
        }
        if (!listenerOk()) {
            perms.addView(Ui.label(this, "Si l'option est grisée dans les réglages : ouvre les infos de l'appli, " +
                    "appuie sur ⋮ (3 points) puis « Autoriser les paramètres restreints ».", 14f, Ui.GRAY))
            perms.addView(
                Ui.button(this, "Ouvrir les infos de l'appli", Ui.GRAY, 15f) {
                    openSettings(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkg))
                },
                LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = d(4); bottomMargin = d(8) }
            )
        }
    }

    /** Ce que l'application a reçu de Gmail (depuis le journal). */
    private fun gmailStatus(): String {
        val fmt = java.text.SimpleDateFormat("dd/MM HH:mm", java.util.Locale.FRANCE)
        val gmail = Store.rawLog(this).filter { it.optString("p") == Rule.GMAIL_PACKAGE }
        if (gmail.isEmpty()) return "⚠ Aucune notification Gmail reçue pour l'instant. Envoie un mail depuis un autre compte pour tester."
        return "Gmail : dernière notification reçue le ${fmt.format(java.util.Date(gmail.first().optLong("t")))} (${gmail.size} dans le journal)."
    }

    // ---------- Liste des alertes ----------

    /** Bandeau du haut : l'état de TOUTES les alertes, lisible d'un coup d'œil. */
    private fun refreshDash() {
        dash.removeAllViews()
        val rules = Store.rules(this).filter { it.enabled }
        if (rules.isEmpty()) return
        val levels = rules.map { r -> Verify.checks(this, r).maxOf { it.level } }
        val bad = levels.count { it == 2 }
        val warn = levels.count { it == 1 }
        val (text, color) = when {
            Store.paused(this) -> "🏖 Mode vacances : aucune alarme" to Ui.ORANGE
            bad > 0 -> "❌ $bad alerte(s) ne sonneront PAS" to Ui.RED
            warn > 0 -> "⚠ $warn alerte(s) à vérifier" to Ui.ORANGE
            else -> "✅ Tout est prêt : ${rules.size} alerte(s) surveillent" to Ui.GREEN
        }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.rounded(this@MainActivity, color, 18f)
            setPadding(d(16), d(14), d(16), d(14))
        }
        box.addView(Ui.label(this, text, 20f, Color.WHITE, true))
        val today = Store.today()
        for ((i, r) in rules.withIndex()) {
            val icon = when (levels[i]) { 2 -> "❌"; 1 -> "⚠️"; else -> "✅" }
            box.addView(Ui.label(this, "$icon  ${r.name}  —  ${Store.count(this, r.id, today)} / ${r.threshold} aujourd'hui", 15f, Color.WHITE))
        }
        dash.addView(box, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = d(8) })
    }

    private fun refresh() {
        refreshPerms()
        refreshDash()
        list.removeAllViews()
        val today = Store.today()
        val now = Calendar.getInstance()
        val rules = Store.rules(this)
        if (Store.paused(this)) {
            val until = java.text.SimpleDateFormat("dd/MM HH:mm", java.util.Locale.FRANCE).format(java.util.Date(Store.pausedUntil(this)))
            val c = Ui.card(this)
            c.addView(Ui.label(this, "🏖 MODE VACANCES jusqu'au $until : aucune alarme", 18f, Ui.RED, true))
            c.addView(Ui.button(this, "REPRENDRE MAINTENANT", Ui.GREEN, 16f) {
                Store.setPausedUntil(this, 0L); refresh()
            }, LinearLayout.LayoutParams(MATCH, d(52)).apply { topMargin = d(6) })
            list.addView(c)
        }
        if (rules.isEmpty()) {
            list.addView(Ui.label(this, "Aucune alerte. Appuie sur « AJOUTER UNE ALERTE ».", 16f, Ui.GRAY))
            return
        }
        for (rule in rules) {
            val count = Store.count(this, rule.id, today)
            val active = rule.isActiveAt(now)
            val card = Ui.card(this)

            val level = Verify.checks(this, rule).maxOf { it.level }

            // Pastille de vérification (toucher = tableau détaillé) + nom + interrupteur
            val top = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            top.addView(android.widget.TextView(this).apply {
                text = when (level) { 2 -> "❌"; 1 -> "⚠️"; else -> "✅" }
                textSize = 30f
                setPadding(0, 0, d(10), 0)
                setOnClickListener { Verify.show(this@MainActivity, rule) }
            })
            top.addView(Ui.label(this, rule.name, 22f, Ui.TEXT, true), LinearLayout.LayoutParams(0, WRAP, 1f))
            val sw = Switch(this).apply {
                isChecked = rule.enabled
                setOnCheckedChangeListener { _, on ->
                    val all = Store.rules(this@MainActivity)
                    all.firstOrNull { it.id == rule.id }?.enabled = on
                    Store.saveRules(this@MainActivity, all)
                    h.post { refresh() }
                }
            }
            top.addView(sw)
            card.addView(top)

            // Statut
            val (chipText, chipColor) = when {
                !rule.enabled -> "DÉSACTIVÉE" to Ui.GRAY
                level == 2 -> "NE SONNERA PAS — toucher ❌" to Ui.RED
                active -> "● SURVEILLANCE EN COURS" to Ui.GREEN
                else -> "En attente (hors jours / heures)" to Ui.ORANGE
            }
            card.addView(Ui.chip(this, chipText, chipColor),
                LinearLayout.LayoutParams(WRAP, WRAP).apply { topMargin = d(6); bottomMargin = d(8) })

            // Qui : icône de l'appli + « appli · mot »
            val appLine = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            Rule.appIcon(this, rule.app)?.let { icon ->
                appLine.addView(android.widget.ImageView(this).apply { setImageDrawable(icon) },
                    LinearLayout.LayoutParams(d(30), d(30)).apply { rightMargin = d(10) })
            }
            val where = if (rule.scope == Rule.SCOPE_PARTOUT) "" else " (${Rule.scopeLabel(rule.scope)})"
            appLine.addView(Ui.label(this, "${Rule.appLabel(this, rule.app)}$where : « ${rule.match} »", 17f, Ui.TEXT, true),
                LinearLayout.LayoutParams(0, WRAP, 1f))
            card.addView(appLine)

            // Quand et à partir de combien : trois pastilles
            val daysText = if (rule.days == 0b1111111) "Tous les jours" else rule.daysLabel()
            val chips = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            chips.addView(Ui.chip(this, "📅 $daysText", Ui.GRAY),
                LinearLayout.LayoutParams(WRAP, WRAP).apply { rightMargin = d(8) })
            card.addView(chips, LinearLayout.LayoutParams(WRAP, WRAP).apply { topMargin = d(8) })
            val chips2 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            chips2.addView(Ui.chip(this, "🕒 ${if (rule.startMin == 0 && rule.endMin == 24 * 60) "24 h/24" else rule.timeLabel()}", Ui.GRAY),
                LinearLayout.LayoutParams(WRAP, WRAP).apply { rightMargin = d(8) })
            chips2.addView(Ui.chip(this, "🎯 dès ${rule.threshold}", Ui.BLUE), LinearLayout.LayoutParams(WRAP, WRAP))
            card.addView(chips2, LinearLayout.LayoutParams(WRAP, WRAP).apply { topMargin = d(6) })

            // Comment : icônes allumées / éteintes
            val means = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            means.addView(Ui.label(this, "Prévenu par :", 14f, Ui.GRAY), LinearLayout.LayoutParams(WRAP, WRAP).apply { rightMargin = d(10) })
            fun mean(icon: String, on: Boolean) = means.addView(android.widget.TextView(this).apply {
                text = icon; textSize = 24f; alpha = if (on) 1f else 0.18f; setPadding(0, 0, d(12), 0)
            })
            mean("🔊", rule.sound); mean("📳", rule.vibrate); mean("💡", rule.visual)
            mean("🔦", rule.flash); mean("🗣", rule.readAloud)
            card.addView(means, LinearLayout.LayoutParams(WRAP, WRAP).apply { topMargin = d(8); bottomMargin = d(8) })

            // Compteur du jour
            val barColor = when {
                count >= rule.threshold -> Ui.RED
                active -> Ui.BLUE
                else -> Ui.GRAY
            }
            card.addView(Ui.label(this, "Aujourd'hui : $count / ${rule.threshold} notifications" +
                    (if (count >= rule.threshold) "  —  ALARME DÉCLENCHÉE" else ""), 16f, barColor, true))
            val bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
                max = maxOf(rule.threshold, 1)
                progress = minOf(count, rule.threshold)
                progressTintList = ColorStateList.valueOf(barColor)
            }
            card.addView(bar, LinearLayout.LayoutParams(MATCH, d(14)).apply { topMargin = d(4); bottomMargin = d(12) })

            // Détail par appli (aujourd'hui) : icône + nombre ; un clic ignore ou réactive cette appli
            for ((pkg, n) in Store.appCounts(this, rule.id, today).entries.sortedByDescending { it.value }) {
                val muted = pkg in rule.mutedApps
                val line = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(0, d(4), 0, d(4))
                }
                Rule.appIcon(this, pkg)?.let { icon ->
                    line.addView(android.widget.ImageView(this).apply { setImageDrawable(icon) },
                        LinearLayout.LayoutParams(d(32), d(32)).apply { rightMargin = d(10) })
                }
                line.addView(
                    Ui.label(this, Rule.appLabel(this, pkg) + " : $n" + (if (muted) "  (ignorée — toucher pour réactiver)" else "  (toucher pour ignorer)"),
                        16f, if (muted) Ui.GRAY else Ui.TEXT, !muted),
                    LinearLayout.LayoutParams(0, WRAP, 1f)
                )
                line.setOnClickListener { Store.toggleMute(this, rule.id, pkg); h.post { refresh() } }
                card.addView(line)
            }

            // Boutons
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            fun cell(text: String, color: Int, last: Boolean, action: () -> Unit) {
                row.addView(Ui.button(this, text, color, 14f, action),
                    LinearLayout.LayoutParams(0, d(56), 1f).apply { if (!last) rightMargin = d(8) })
            }
            cell("MODIFIER", Ui.BLUE, false) {
                startActivity(Intent(this, EditActivity::class.java).putExtra("id", rule.id))
            }
            cell("TESTER", Ui.ORANGE, false) { Alarm.fire(this, rule, rule.threshold) }
            cell("SUPPRIMER", Ui.RED, true) { confirmDelete(rule) }
            card.addView(row)
            card.addView(Ui.button(this, "✔  VÉRIFIER QUE CETTE ALERTE VA SONNER", Ui.GRAY, 14f) { Verify.show(this, rule) },
                LinearLayout.LayoutParams(MATCH, d(52)).apply { topMargin = d(8) })

            list.addView(card)
        }
    }

    private fun quietText(): String {
        val s = Store.quietStart(this)
        return if (s < 0) "🌙  Silence la nuit : désactivé"
        else "🌙  Silence la nuit : %02d h – %02d h".format(s / 60, Store.quietEnd(this) / 60)
    }

    /** Choix des horaires où l'alarme ne sonne pas (les messages restent comptés). */
    private fun pickQuiet() {
        val opts = listOf(
            "Désactivé" to (-1 to -1),
            "22 h – 7 h" to (1320 to 420),
            "23 h – 7 h" to (1380 to 420),
            "23 h – 8 h" to (1380 to 480),
            "minuit – 6 h" to (0 to 360)
        )
        AlertDialog.Builder(this).setTitle("Pas de sonnerie pendant :")
            .setItems(opts.map { it.first }.toTypedArray()) { _, i ->
                Store.saveQuiet(this, opts[i].second.first, opts[i].second.second)
                recreate()
            }
            .setNegativeButton("Annuler", null).show()
    }

    /** Les dernières notifications comptées, avec leur appli : pour vérifier ce qui a fait sonner l'alarme. */
    private fun showDiagnostic() {
        val fmt = java.text.SimpleDateFormat("dd/MM HH:mm:ss", java.util.Locale.FRANCE)
        val c = Store.connectedAt(this)
        val head = if (c == 0L)
            "Service d'écoute : JAMAIS connecté par Android.\nL'accès aux notifications n'est pas actif (ou bloqué). Les notifications ne peuvent pas arriver."
        else "Service d'écoute : connecté le ${fmt.format(java.util.Date(c))}."
        val raw = Store.rawLog(this)
        val gm = raw.count { it.optString("p") == Rule.GMAIL_PACKAGE }
        val rules = Store.rules(this)
        val body = "\n\nNotifications Gmail reçues (journal) : $gm\n" + if (raw.isEmpty()) "\n\nAucune notification reçue par l'application."
        else "\n\nDernières notifications reçues et ce qu'en a fait chaque alerte :\n\n" + raw.joinToString("\n\n") { o ->
            val at = Calendar.getInstance().apply { timeInMillis = o.optLong("t") }
            val verdicts = rules.joinToString("\n") { r ->
                val why = r.whyNot(o.optString("p"), o.optString("title"), o.optString("text"), at)
                "   ↳ « ${r.name} » : " + (why?.let { "non compté, $it" } ?: "compté ✔")
            }
            "${fmt.format(java.util.Date(o.optLong("t")))} · ${Rule.appLabel(this, o.optString("p"))}\n" +
            "${o.optString("title")} : ${o.optString("text")}\n$verdicts"
        }
        AlertDialog.Builder(this).setTitle("Diagnostic")
            .setMessage(head + body)
            .setPositiveButton("OK", null).show()
    }

    private val REQ_VOICE = 21

    /** Vacances, bannière quand l'écran est allumé, résumé du soir, bouton d'accueil. */
    private fun settingsDialog() {
        val until = Store.pausedUntil(this)
        val items = arrayOf(
            "🏖 Mode vacances : " + if (Store.paused(this)) "EN COURS (toucher pour changer)" else "désactivé",
            "📲 Écran déjà allumé : " + if (Store.softWhenAwake(this)) "bannière seule" else "alarme complète",
            "🌙 Résumé du soir (20 h) : " + if (Store.summaryOn(this)) "activé" else "désactivé",
            "📌 Mettre « Dicter une alerte » sur l'écran d'accueil",
            "🎂 Anniversaires de mes contacts (9 h) : " + if (Store.birthdayOn(this)) "activé" else "désactivé",
            "🎂 Renforcer les anniversaires Facebook : " + if (Store.fbBirthdayOn(this)) "activé" else "désactivé",
            "🎂 Voir les prochains anniversaires"
        )
        AlertDialog.Builder(this).setTitle("Réglages")
            .setItems(items) { _, i ->
                when (i) {
                    0 -> pickVacation()
                    1 -> { Store.setSoftWhenAwake(this, !Store.softWhenAwake(this)); settingsDialog() }
                    2 -> {
                        val on = !Store.summaryOn(this)
                        Store.setSummaryOn(this, on)
                        if (on) Summary.schedule(this) else Summary.cancel(this)
                        settingsDialog()
                    }
                    3 -> pinDictate()
                    4 -> toggleBirthday()
                    5 -> { Store.setFbBirthdayOn(this, !Store.fbBirthdayOn(this)); settingsDialog() }
                    6 -> AlertDialog.Builder(this).setTitle("Prochains anniversaires")
                        .setMessage(Birthday.describeUpcoming(this)).setPositiveButton("OK", null).show()
                }
            }
            .setNegativeButton("Fermer", null).show()
    }

    /** Active ou coupe les anniversaires (demande l'accès aux contacts la première fois). */
    private fun toggleBirthday() {
        if (Store.birthdayOn(this)) {
            Store.setBirthdayOn(this, false); Birthday.cancel(this); settingsDialog(); return
        }
        if (!Birthday.hasPermission(this)) {
            requestPermissions(arrayOf(android.Manifest.permission.READ_CONTACTS), 2)
            return
        }
        enableBirthday()
    }

    private fun enableBirthday() {
        Store.setBirthdayOn(this, true)
        Birthday.schedule(this)
        val n = Birthday.people(this).size
        android.widget.Toast.makeText(this,
            if (n == 0) "Activé, mais aucun anniversaire trouvé dans vos contacts."
            else "Activé : $n anniversaires trouvés dans vos contacts.", android.widget.Toast.LENGTH_LONG).show()
        settingsDialog()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 2) {
            if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) enableBirthday()
            else android.widget.Toast.makeText(this, "Sans l'accès aux contacts, les anniversaires ne peuvent pas être lus.",
                android.widget.Toast.LENGTH_LONG).show()
        }
    }

    private fun pickVacation() {
        val day = 24L * 3600_000L
        val opts = listOf("Désactiver (reprendre)" to 0L, "Jusqu'à demain matin" to -1L,
            "3 jours" to 3 * day, "1 semaine" to 7 * day, "2 semaines" to 14 * day, "1 mois" to 30 * day)
        AlertDialog.Builder(this).setTitle("Pas d'alarme pendant :")
            .setItems(opts.map { it.first }.toTypedArray()) { _, i ->
                val v = opts[i].second
                val t = when {
                    v == 0L -> 0L
                    v < 0L -> Calendar.getInstance().apply {
                        add(Calendar.DAY_OF_YEAR, 1); set(Calendar.HOUR_OF_DAY, 7); set(Calendar.MINUTE, 0)
                    }.timeInMillis
                    else -> System.currentTimeMillis() + v
                }
                Store.setPausedUntil(this, t)
                refresh()
            }
            .setNegativeButton("Annuler", null).show()
    }

    /** Demande à Android de poser un bouton « Dicter une alerte » sur l'écran d'accueil. */
    private fun pinDictate() {
        try {
            val sm = getSystemService(android.content.pm.ShortcutManager::class.java)
            if (!sm.isRequestPinShortcutSupported) {
                android.widget.Toast.makeText(this, "Appuyez longuement sur l'icône AlertLine : « Dicter une alerte »", android.widget.Toast.LENGTH_LONG).show()
                return
            }
            val info = android.content.pm.ShortcutInfo.Builder(this, "dicter_epingle")
                .setShortLabel("Dicter alerte")
                .setIcon(android.graphics.drawable.Icon.createWithResource(this, R.drawable.ic_launcher))
                .setIntent(Intent(this, MainActivity::class.java).setAction("fr.jmd.alertline.DICTER"))
                .build()
            sm.requestPinShortcut(info, null)
        } catch (e: Exception) {
            android.widget.Toast.makeText(this, "Appuyez longuement sur l'icône AlertLine : « Dicter une alerte »", android.widget.Toast.LENGTH_LONG).show()
        }
    }

    /** Dictée : l'écran de reconnaissance vocale de Google s'ouvre, on dit la phrase. */
    private fun startVoice() {
        val i = Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL, android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE, "fr-FR")
            .putExtra(android.speech.RecognizerIntent.EXTRA_PROMPT, "Dites votre alerte…")
        try { startActivityForResult(i, REQ_VOICE) } catch (e: Exception) { askPhrase("") }
    }

    @Suppress("DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_VOICE && resultCode == RESULT_OK) {
            val said = data?.getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS)?.firstOrNull().orEmpty()
            if (said.isNotBlank()) understand(said)
        }
    }

    /** Taper (ou corriger) la phrase, par exemple : « préviens-moi quand j'ai un message de Paul sur LINE ». */
    private fun askPhrase(initial: String) {
        val et = android.widget.EditText(this).apply {
            setText(initial); hint = "ex. mail de Paul, ou 20 messages du groupe pétanque le lundi"
            textSize = 18f; setPadding(d(16), d(12), d(16), d(12))
        }
        AlertDialog.Builder(this).setTitle("Décrivez l'alerte")
            .setView(et)
            .setPositiveButton("COMPRENDRE") { _, _ -> understand(et.text.toString()) }
            .setNegativeButton("Annuler", null).show()
    }

    /** Analyse la phrase, montre ce qui a été compris, puis ouvre l'écran de l'alerte déjà rempli. */
    private fun understand(text: String) {
        val r = PhraseParser.parse(text, Rule.smsPackage(this))
        val msg = "Vous avez dit :\n« $text »\n\nJ'ai compris :\n" + PhraseParser.describe(this, r)
        AlertDialog.Builder(this).setTitle("Alerte comprise")
            .setMessage(msg)
            .setPositiveButton("VOIR ET ENREGISTRER") { _, _ ->
                startActivity(Intent(this, EditActivity::class.java)
                    .putExtra("prefill_match", r.match).putExtra("prefill_app", r.app)
                    .putExtra("prefill_scope", r.scope).putExtra("prefill_threshold", r.threshold)
                    .putExtra("prefill_days", r.days).putExtra("prefill_start", r.startMin)
                    .putExtra("prefill_end", r.endMin).putExtra("prefill_name", r.name))
            }
            .setNeutralButton("Corriger le texte") { _, _ -> askPhrase(text) }
            .setNegativeButton("Redire") { _, _ -> startVoice() }
            .show()
    }

    private fun showAlarmLog() {
        val fmt = java.text.SimpleDateFormat("dd/MM HH:mm", java.util.Locale.FRANCE)
        val log = Store.alarmLog(this)
        AlertDialog.Builder(this).setTitle("Alarmes déclenchées")
            .setMessage(if (log.isEmpty()) "Aucune alarme déclenchée pour l'instant."
            else log.joinToString("\n\n") { o ->
                "${fmt.format(java.util.Date(o.optLong("t")))} · ${o.optString("name")}\n" +
                "${o.optInt("n")} notifications ${Rule.appLabel(this, o.optString("p"))}" +
                (o.optString("d").takeIf { it.isNotEmpty() }?.let { "\n« $it »" } ?: "")
            })
            .setPositiveButton("OK", null).show()
    }

    /** Sauvegarde : envoie toutes les alertes en texte (à garder dans un mail ou un message) ; restauration depuis le presse-papiers. */
    private fun backupDialog() {
        AlertDialog.Builder(this).setTitle("Mes alertes")
            .setItems(arrayOf("Sauvegarder (envoyer par mail ou message)", "Restaurer (depuis le texte copié)")) { _, i ->
                if (i == 0) {
                    val send = Intent(Intent.ACTION_SEND).setType("text/plain")
                        .putExtra(Intent.EXTRA_SUBJECT, "Sauvegarde AlertLine")
                        .putExtra(Intent.EXTRA_TEXT, Store.exportRules(this))
                    startActivity(Intent.createChooser(send, "Envoyer la sauvegarde"))
                } else {
                    val cm = getSystemService(android.content.ClipboardManager::class.java)
                    val txt = cm.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text?.toString().orEmpty()
                    val n = Store.importRules(this, txt)
                    android.widget.Toast.makeText(this,
                        if (n < 0) "Rien à restaurer : copiez d'abord le texte de la sauvegarde (il commence par ALERTLINE:)"
                        else "$n alerte(s) restaurée(s)", android.widget.Toast.LENGTH_LONG).show()
                    refresh()
                }
            }
            .setNegativeButton("Fermer", null).show()
    }

    private fun showHistory() {
        val fmt = java.text.SimpleDateFormat("dd/MM HH:mm", java.util.Locale.FRANCE)
        val hist = Store.history(this)
        if (hist.isEmpty()) {
            AlertDialog.Builder(this).setTitle("Dernières notifications")
                .setMessage("Aucune notification comptée pour l'instant.")
                .setPositiveButton("OK", null).show()
            return
        }
        val labels = hist.map { o ->
            val quand = fmt.format(java.util.Date(o.optLong("t")))
            "$quand · ${Rule.appLabel(this, o.optString("p"))} · ${o.optString("title")}"
        }.toTypedArray()
        // toucher une ligne ouvre la création d'alerte, pré-remplie avec ce nom et cette appli
        AlertDialog.Builder(this).setTitle("Touche une notification pour créer une alerte")
            .setItems(labels) { _, i ->
                val o = hist[i]
                startActivity(Intent(this, EditActivity::class.java)
                    .putExtra("prefill_match", o.optString("title"))
                    .putExtra("prefill_app", o.optString("p"))
                    .putExtra("prefill_scope", Rule.SCOPE_EXACT))
            }
            .setNegativeButton("Fermer", null).show()
    }

    private fun confirmDelete(rule: Rule) {
        AlertDialog.Builder(this).setTitle("Supprimer « ${rule.name} » ?")
            .setPositiveButton("Supprimer") { _, _ ->
                Store.saveRules(this, Store.rules(this).filter { it.id != rule.id })
                refresh()
            }.setNegativeButton("Annuler", null).show()
    }
}

private data class Perm(val text: String, val ok: Boolean, val action: () -> Unit)
