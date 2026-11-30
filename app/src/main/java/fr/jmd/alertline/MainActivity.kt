package fr.jmd.alertline

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.InputType


import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast


class MainActivity : Activity() {

    private lateinit var list: LinearLayout
    private lateinit var status: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Alarm.createChannels(this)
        if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf("android.permission.POST_NOTIFICATIONS"), 1)

        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(32, 32, 32, 32) }
        root.addView(TextView(this).apply { text = "AlertLine"; textSize = 26f; setTypeface(null, android.graphics.Typeface.BOLD) })
        status = TextView(this).apply { textSize = 15f; setPadding(0, 16, 0, 16) }
        root.addView(status)
        root.addView(Button(this).apply {
            text = "Autoriser l'accès aux notifications"
            setOnClickListener { startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
        })
        root.addView(Button(this).apply {
            text = "+ Ajouter une alerte"
            setOnClickListener { editRule(null) }
        })
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val scroll = ScrollView(this).apply { addView(list) }
        root.addView(scroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)
    }

    override fun onResume() {
        super.onResume()
        val granted = Settings.Secure.getString(contentResolver, "enabled_notification_listeners")
            ?.contains(packageName) == true
        status.text = if (granted) "✅ Écoute des notifications LINE active"
        else "⚠ Accès aux notifications non autorisé : les alertes ne se déclencheront pas"
        refresh()
    }

    private fun refresh() {
        list.removeAllViews()
        val today = Store.today()
        for (rule in Store.rules(this)) {
            val count = Store.count(this, rule.id, today)
            val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, 24, 0, 24) }
            box.addView(TextView(this).apply {
                text = "${if (rule.enabled) "●" else "○"} ${rule.name}  —  seuil > ${rule.threshold}"
                textSize = 18f; setTypeface(null, android.graphics.Typeface.BOLD)
            })
            box.addView(TextView(this).apply {
                text = "Jours : ${rule.daysLabel()} · ${rule.timeLabel()} · mot-clé « ${rule.match} »\n" +
                        "Son ${if (rule.sound) "oui" else "non"} · Visuel ${if (rule.visual) "oui" else "non"} · " +
                        "Aujourd'hui : $count notif."
                textSize = 14f
            })
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            row.addView(Button(this).apply { text = "Modifier"; setOnClickListener { editRule(rule) } })
            row.addView(Button(this).apply { text = "Tester"; setOnClickListener { Alarm.fire(this@MainActivity, rule, rule.threshold + 1) } })
            row.addView(Button(this).apply { text = "Supprimer"; setOnClickListener { confirmDelete(rule) } })
            box.addView(row)
            list.addView(box)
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
        val form = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(40, 16, 40, 0) }
        fun field(label: String, value: String, numeric: Boolean = false): EditText {
            form.addView(TextView(this).apply { text = label })
            return EditText(this).apply {
                setText(value)
                if (numeric) inputType = InputType.TYPE_CLASS_NUMBER
                form.addView(this)
            }
        }
        val name = field("Nom de l'alerte", existing?.name ?: "")
        val match = field("Expéditeur / destinataire LINE (nom du contact ou groupe)", existing?.match ?: "")
        val threshold = field("Alarme quand il y a plus de … notifications", (existing?.threshold ?: 20).toString(), true)
        val start = field("Heure de début (HH:MM)", fmt(existing?.startMin ?: 7 * 60))
        val end = field("Heure de fin (HH:MM)", fmt(existing?.endMin ?: 15 * 60))
        form.addView(TextView(this).apply { text = "Jours actifs" })
        val dayNames = listOf("Lun", "Mar", "Mer", "Jeu", "Ven", "Sam", "Dim")
        val dayBoxes = dayNames.mapIndexed { i, d ->
            CheckBox(this).apply {
                text = d
                isChecked = (existing?.days ?: Rule.DEFAULT_MONDAY) and (1 shl i) != 0
                form.addView(this)
            }
        }
        val sound = CheckBox(this).apply { text = "Son (alarme qui boucle)"; isChecked = existing?.sound ?: true; form.addView(this) }
        val visual = CheckBox(this).apply { text = "Alarme visuelle (écran clignotant)"; isChecked = existing?.visual ?: true; form.addView(this) }
        val enabled = CheckBox(this).apply { text = "Alerte activée"; isChecked = existing?.enabled ?: true; form.addView(this) }

        val scroll = ScrollView(this).apply { addView(form) }
        AlertDialog.Builder(this)
            .setTitle(if (existing == null) "Nouvelle alerte" else "Modifier l'alerte")
            .setView(scroll)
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
                    match = match.text.toString().trim(),
                    threshold = th, days = days, startMin = s, endMin = e,
                    sound = sound.isChecked, visual = visual.isChecked, enabled = enabled.isChecked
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
