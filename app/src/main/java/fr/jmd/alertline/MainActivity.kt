package fr.jmd.alertline

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {

    private val BLUE = "#1E88E5"
    private val GREEN = "#43A047"
    private val ORANGE = "#FB8C00"
    private val RED = "#E53935"
    private val YELLOW = "#FFC107"
    private val DARK = "#1A237E"
    private val BG = "#F3F5FA"

    private lateinit var list: LinearLayout
    private lateinit var status: TextView

    private fun dp(v: Int) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).toInt()

    private fun rounded(color: String, radius: Int = 16, strokeColor: String? = null): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(radius).toFloat()
            setColor(Color.parseColor(color))
            if (strokeColor != null) setStroke(dp(1), Color.parseColor(strokeColor))
        }

    private fun colorButton(label: String, color: String, onClick: () -> Unit) = Button(this).apply {
        text = label
        isAllCaps = false
        setTextColor(Color.WHITE)
        textSize = 14f
        typeface = Typeface.DEFAULT_BOLD
        background = rounded(color, 12)
        setOnClickListener { onClick() }
        layoutParams = LinearLayout.LayoutParams(0, dp(44), 1f).apply { setMargins(dp(3), 0, dp(3), 0) }
    }

    /** Pastille colorée : vert = son, jaune = cloche, rouge = écran. Grise quand désactivée. */
    private fun chip(label: String, on: Boolean, onColor: String, textOn: String = "#FFFFFF"): TextView =
        TextView(this).apply {
            text = label
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setPadding(dp(12), dp(6), dp(12), dp(6))
            background = if (on) rounded(onColor, 20) else rounded("#E0E0E0", 20)
            setTextColor(if (on) Color.parseColor(textOn) else Color.parseColor("#757575"))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                .apply { setMargins(0, 0, dp(8), 0) }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Alarm.createChannels(this)
        if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf("android.permission.POST_NOTIFICATIONS"), 1)

        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(Color.parseColor(BG)) }

        // En-tête
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(28), dp(20), dp(20))
            background = rounded(DARK, 0)
        }
        header.addView(TextView(this).apply {
            text = "AlertLine"; textSize = 28f; setTextColor(Color.WHITE); typeface = Typeface.DEFAULT_BOLD
        })
        status = TextView(this).apply {
            textSize = 14f; setTextColor(Color.WHITE); setPadding(0, dp(8), 0, 0)
        }
        header.addView(status)
        root.addView(header)

        val actions = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(12), dp(12), dp(12), dp(4))
        }
        actions.addView(colorButton("Accès notifications", BLUE) {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        })
        actions.addView(colorButton("+ Nouvelle alerte", GREEN) { editRule(null) })
        root.addView(actions)

        val scroll = ScrollView(this)
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(12), dp(8), dp(12), dp(24)) }
        scroll.addView(list)
        root.addView(scroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)
    }

    override fun onResume() {
        super.onResume()
        val granted = Settings.Secure.getString(contentResolver, "enabled_notification_listeners")
            ?.contains(packageName) == true
        status.text = if (granted) "● Surveillance active" else "● Accès aux notifications non autorisé : rien ne se déclenchera"
        status.setTextColor(Color.parseColor(if (granted) "#C8E6C9" else "#FFCDD2"))
        refresh()
    }

    private fun refresh() {
        list.removeAllViews()
        val today = Store.today()
        val rules = Store.rules(this)
        if (rules.isEmpty()) {
            list.addView(TextView(this).apply { text = "Aucune alerte. Appuie sur « + Nouvelle alerte »."; textSize = 16f; setPadding(dp(8), dp(24), dp(8), 0) })
        }
        for (rule in rules) {
            val count = Store.count(this, rule.id, today)
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(16), dp(16), dp(16), dp(16))
                background = rounded(if (rule.enabled) "#FFFFFF" else "#ECEFF1", 20)
                elevation = dp(3).toFloat()
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                    .apply { setMargins(0, dp(6), 0, dp(6)) }
            }
            card.addView(TextView(this).apply {
                text = "${rule.name}"
                textSize = 19f; typeface = Typeface.DEFAULT_BOLD
                setTextColor(Color.parseColor(if (rule.enabled) DARK else "#9E9E9E"))
            })
            card.addView(TextView(this).apply {
                text = "${Apps.labelOf(rule.pkg).ifEmpty { "Toutes les applis" }} · « ${rule.match} » · plus de ${rule.threshold} notif."
                textSize = 14f; setTextColor(Color.parseColor("#455A64")); setPadding(0, dp(4), 0, dp(2))
            })
            card.addView(TextView(this).apply {
                text = "${rule.daysLabel()} · ${rule.timeLabel()}"
                textSize = 14f; setTextColor(Color.parseColor("#455A64"))
            })
            // Compteur du jour
            val bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
                max = rule.threshold.coerceAtLeast(1); progress = count.coerceAtMost(rule.threshold)
                progressTintList = android.content.res.ColorStateList.valueOf(Color.parseColor(
                    if (count > rule.threshold) RED else if (count * 2 >= rule.threshold) ORANGE else GREEN))
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(8)).apply { setMargins(0, dp(10), 0, dp(10)) }
            }
            card.addView(bar)
            card.addView(TextView(this).apply {
                text = "Aujourd'hui : $count notification(s)" + if (count > rule.threshold) "  ⚠ seuil dépassé" else ""
                textSize = 13f; setTextColor(Color.parseColor("#455A64"))
            })
            // Pastilles des 3 alarmes
            val chips = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(10), 0, dp(6)) }
            chips.addView(chip("🔊 Son", rule.sound && rule.enabled, GREEN))
            chips.addView(chip("🔔 Cloche", rule.bell && rule.enabled, YELLOW, "#212121"))
            chips.addView(chip("🟥 Écran", rule.visual && rule.enabled, RED))
            card.addView(chips)
            // Actions
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(6), 0, 0) }
            row.addView(colorButton("Modifier", BLUE) { editRule(rule) })
            row.addView(colorButton("Tester", ORANGE) { Alarm.fire(this@MainActivity, rule, rule.threshold + 1, "test", "notification de test") })
            row.addView(colorButton("Supprimer", RED) { confirmDelete(rule) })
            card.addView(row)
            list.addView(card)
        }
    }

    private fun confirmDelete(rule: Rule) {
        AlertDialog.Builder(this).setTitle("Supprimer « ${rule.name} » ?")
            .setPositiveButton("Supprimer") { _, _ ->
                Store.saveRules(this, Store.rules(this).filter { it.id != rule.id })
                refresh()
            }.setNegativeButton("Annuler", null).show()
    }

    /** Formulaire d'ajout / modification d'une alerte. */
    private fun editRule(existing: Rule?) {
        val form = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(8), dp(20), 0) }
        fun label(t: String) = form.addView(TextView(this).apply { text = t; textSize = 13f; setTextColor(Color.parseColor(DARK)); typeface = Typeface.DEFAULT_BOLD; setPadding(0, dp(10), 0, 0) })
        fun field(value: String, numeric: Boolean = false): EditText = EditText(this).apply {
            setText(value); if (numeric) inputType = InputType.TYPE_CLASS_NUMBER; form.addView(this)
        }

        label("Nom de l'alerte"); val name = field(existing?.name ?: "")
        label("Application surveillée")
        val appSpinner = Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, Apps.names.map { it.first })
            setSelection(Apps.indexOf(existing?.pkg ?: Apps.names[0].second))
            form.addView(this)
        }
        label("Expéditeur ou destinataire (nom du contact, du groupe ou du mot-clé)")
        val match = field(existing?.match ?: "")
        label("Alarme quand il y a plus de … notifications"); val threshold = field((existing?.threshold ?: 20).toString(), true)
        label("Heure de début (HH:MM)"); val start = field(fmt(existing?.startMin ?: 7 * 60))
        label("Heure de fin (HH:MM)"); val end = field(fmt(existing?.endMin ?: 15 * 60))
        label("Jours actifs")
        val dayNames = listOf("Lun", "Mar", "Mer", "Jeu", "Ven", "Sam", "Dim")
        val dayBoxes = dayNames.mapIndexed { i, d ->
            CheckBox(this).apply { text = d; isChecked = (existing?.days ?: Rule.DEFAULT_MONDAY) and (1 shl i) != 0; form.addView(this) }
        }
        label("Alarmes")
        val sound = CheckBox(this).apply { text = "🔊 Son (alarme qui boucle)"; isChecked = existing?.sound ?: true; form.addView(this) }
        val bell = CheckBox(this).apply { text = "🔔 Cloche (notification jaune)"; isChecked = existing?.bell ?: true; form.addView(this) }
        val visual = CheckBox(this).apply { text = "🟥 Écran rouge clignotant"; isChecked = existing?.visual ?: true; form.addView(this) }
        val enabled = CheckBox(this).apply { text = "Alerte activée"; isChecked = existing?.enabled ?: true; form.addView(this) }

        AlertDialog.Builder(this)
            .setTitle(if (existing == null) "Nouvelle alerte" else "Modifier l'alerte")
            .setView(ScrollView(this).apply { addView(form) })
            .setPositiveButton("Enregistrer") { _, _ ->
                val s = parseTime(start.text.toString())
                val e = parseTime(end.text.toString())
                val th = threshold.text.toString().toIntOrNull()
                val days = dayBoxes.foldIndexed(0) { i, acc, cb -> if (cb.isChecked) acc or (1 shl i) else acc }
                if (match.text.isBlank() || s == null || e == null || th == null || days == 0 || e <= s) {
                    Toast.makeText(this, "Champs invalides (mot-clé, heures HH:MM, fin après début, au moins un jour)", Toast.LENGTH_LONG).show()
                    return@setPositiveButton
                }
                val all = Store.rules(this).toMutableList()
                val rule = Rule(
                    id = existing?.id ?: Store.nextId(this),
                    name = name.text.toString().ifBlank { match.text.toString() },
                    pkg = Apps.names[appSpinner.selectedItemPosition].second,
                    match = match.text.toString().trim(),
                    threshold = th, days = days, startMin = s, endMin = e,
                    sound = sound.isChecked, bell = bell.isChecked, visual = visual.isChecked, enabled = enabled.isChecked
                )
                all.removeAll { it.id == rule.id }
                all.add(rule)
                Store.saveRules(this, all)
                refresh()
            }
            .setNegativeButton("Annuler", null)
            .show()
    }

    private fun fmt(m: Int) = "%02d:%02d".format(m / 60, m % 60)

    private fun parseTime(s: String): Int? {
        val p = s.trim().split(":")
        if (p.size != 2) return null
        val h = p[0].toIntOrNull() ?: return null
        val m = p[1].toIntOrNull() ?: return null
        if (h !in 0..23 || m !in 0..59) return null
        return h * 60 + m
    }
}
