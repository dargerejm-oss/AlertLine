package fr.jmd.alertline

import android.app.Activity
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

/** Vue semaine : une grille « alerte × 7 derniers jours » avec le nombre de notifications et les alarmes. */
class WeekActivity : Activity() {

    private val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
    private val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT
    private fun d(v: Int) = Ui.dp(this, v)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val scroll = ScrollView(this).apply { setBackgroundColor(Ui.BG) }
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(col)

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Ui.BLUE)
            setPadding(d(20), d(26), d(20), d(18))
        }
        header.addView(Ui.label(this, "Ma semaine", 28f, Color.WHITE, true))
        header.addView(Ui.label(this, "Les 7 derniers jours, alerte par alerte", 16f, Color.WHITE))
        col.addView(header)

        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(d(12), d(12), d(12), d(40))
        }
        col.addView(body)

        // Les 7 derniers jours, du plus ancien à aujourd'hui
        val days = (6 downTo 0).map { back ->
            Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -back) }
        }
        val keys = days.map { Store.dayOf(it.timeInMillis) }
        val fmt = SimpleDateFormat("EEE\nd", Locale.FRANCE)

        val rules = Store.rules(this)
        if (rules.isEmpty()) {
            body.addView(Ui.label(this, "Aucune alerte pour l'instant.", 17f, Ui.GRAY))
        }

        val log = Store.alarmLog(this)
        var totalNotifs = 0
        var totalAlarms = 0

        for (r in rules) {
            val card = Ui.card(this)
            card.addView(Ui.label(this, r.name, 20f, Ui.TEXT, true))
            card.addView(Ui.label(this, "${Rule.appLabel(this, r.app)} · « ${r.match} » · seuil ${r.threshold}", 14f, Ui.GRAY))

            // Ligne des jours
            val head = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            for ((i, c) in days.withIndex()) {
                head.addView(TextView(this).apply {
                    text = fmt.format(c.time).replaceFirstChar { it.uppercase() }
                    textSize = 13f; gravity = Gravity.CENTER
                    setTextColor(if (i == days.lastIndex) Ui.BLUE else Ui.GRAY)
                    setTypeface(null, android.graphics.Typeface.BOLD)
                }, LinearLayout.LayoutParams(0, WRAP, 1f))
            }
            card.addView(head, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = d(8) })

            // Ligne des cases : nombre de notifications, 🔔 si l'alarme a sonné ce jour-là
            val cells = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            for (k in keys) {
                val n = Store.count(this, r.id, k)
                val rang = log.any { it.optString("name") == r.name && Store.dayOf(it.optLong("t")) == k }
                totalNotifs += n
                if (rang) totalAlarms++
                val (bg, fg) = when {
                    rang || (n >= r.threshold && n > 0) -> Ui.RED to Color.WHITE
                    n > 0 -> Ui.BLUE to Color.WHITE
                    else -> Ui.LIGHT to Ui.GRAY
                }
                cells.addView(TextView(this).apply {
                    text = if (n == 0 && !rang) "·" else "$n" + if (rang) "\n🔔" else ""
                    textSize = 16f; gravity = Gravity.CENTER
                    setTextColor(fg); setTypeface(null, android.graphics.Typeface.BOLD)
                    background = Ui.rounded(this@WeekActivity, bg, 10f)
                }, LinearLayout.LayoutParams(0, d(58), 1f).apply { setMargins(d(2), d(4), d(2), 0) })
            }
            card.addView(cells, LinearLayout.LayoutParams(MATCH, WRAP))
            body.addView(card)
        }

        if (rules.isNotEmpty()) {
            body.addView(Ui.label(this,
                "Total sur 7 jours : $totalNotifs notifications · $totalAlarms jour(s) avec alarme", 16f, Ui.TEXT, true))
            body.addView(Ui.label(this,
                "Gris = rien · Bleu = des notifications · Rouge 🔔 = l'alarme a sonné ce jour-là.", 14f, Ui.GRAY))
        }
        body.addView(Ui.button(this, "FERMER", Ui.GRAY, 18f) { finish() },
            LinearLayout.LayoutParams(MATCH, d(60)).apply { topMargin = d(16) })
        setContentView(scroll)
    }
}
