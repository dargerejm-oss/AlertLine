package fr.jmd.alertline

import android.app.Activity
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView

/** Les réglages à faire UNE SEULE FOIS sur Xiaomi (HyperOS) pour que l'alarme ne soit jamais coupée. */
class XiaomiActivity : Activity() {

    private lateinit var body: LinearLayout
    private val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
    private val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT
    private fun d(v: Int) = Ui.dp(this, v)
    private fun prefs() = getSharedPreferences("alertline_xiaomi", Context.MODE_PRIVATE)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val scroll = ScrollView(this).apply { setBackgroundColor(Ui.BG) }
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(col)
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Ui.ORANGE)
            setPadding(d(20), d(26), d(20), d(18))
        }
        header.addView(Ui.label(this, "Réglages Xiaomi", 28f, Color.WHITE, true))
        header.addView(Ui.label(this, "À faire une seule fois", 16f, Color.WHITE))
        col.addView(header)
        body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(d(16), d(8), d(16), d(48))
        }
        col.addView(body)
        setContentView(scroll)
    }

    override fun onResume() {
        super.onResume()
        build()
    }

    private fun item(title: String, help: String, ok: Boolean, buttonText: String,
                     manualKey: String?, action: () -> Unit) {
        val card = Ui.card(this)
        card.addView(Ui.label(this, (if (ok) "✅ " else "❌ ") + title, 19f, if (ok) Ui.GREEN else Ui.RED, true))
        card.addView(Ui.label(this, help, 15f, Ui.GRAY))
        card.addView(Ui.button(this, buttonText, Ui.BLUE, 16f, action),
            LinearLayout.LayoutParams(MATCH, d(56)).apply { topMargin = d(8) })
        if (manualKey != null) {
            card.addView(Ui.button(this, if (ok) "Je n'ai pas encore fait ça" else "✔  C'est fait", Ui.GRAY, 15f) {
                prefs().edit().putBoolean(manualKey, !ok).apply()
                build()
            }, LinearLayout.LayoutParams(MATCH, d(52)).apply { topMargin = d(6) })
        }
        body.addView(card)
    }

    private fun open(vararg intents: Intent) {
        for (i in intents) {
            try { startActivity(i); return } catch (_: Exception) {}
        }
        try { startActivity(Intent(Settings.ACTION_SETTINGS)) } catch (_: Exception) {}
    }

    private fun build() {
        body.removeAllViews()
        val pkg = Uri.parse("package:$packageName")
        body.addView(Ui.label(this,
            "Xiaomi coupe parfois les applis en arrière-plan. Ces 5 réglages l'en empêchent. " +
                    "Quand tout est vert, l'alarme est fiable.", 16f, Ui.TEXT))

        val battery = getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName)
        item("1. Batterie : aucune restriction",
            "Appuyez, puis choisissez « Aucune restriction » (ou « Autoriser »).",
            battery, "OUVRIR LE RÉGLAGE BATTERIE", null) {
            open(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, pkg),
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkg))
        }

        item("2. Démarrage automatique",
            "Cherchez AlertLine dans la liste et activez l'interrupteur. Sans cela, Xiaomi peut ne pas relancer l'appli.",
            prefs().getBoolean("autostart", false), "OUVRIR LE DÉMARRAGE AUTOMATIQUE", "autostart") {
                open(Intent().setComponent(ComponentName("com.miui.securitycenter",
                    "com.miui.permcenter.autostart.AutoStartManagementActivity")),
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkg))
            }

        val dnd = try { getSystemService(NotificationManager::class.java).isNotificationPolicyAccessGranted } catch (_: Exception) { false }
        item("3. Ne pas déranger : laisser passer AlertLine",
            "Autorisez AlertLine. Les alarmes passent déjà par défaut, mais c'est plus sûr.",
            dnd, "OUVRIR « NE PAS DÉRANGER »", null) {
            open(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS),
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkg))
        }

        item("4. Verrouiller l'appli dans les applis récentes",
            "Ouvrez la vue des applis récentes, appuyez longuement sur AlertLine, puis sur le cadenas. " +
                    "Ne la fermez jamais en la balayant.",
            prefs().getBoolean("lock", false), "COMPRIS", "lock") { }

        item("5. Notifications de LINE et de Gmail actives",
            "Dans les réglages de notifications de LINE et de Gmail, laissez les notifications activées, même en silencieux.",
            prefs().getBoolean("notifs", false), "OUVRIR LES RÉGLAGES DES NOTIFICATIONS", "notifs") {
                open(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            }

        body.addView(Ui.label(this,
            "Le volume « alarme » est remis au maximum automatiquement quand l'alarme sonne.", 15f, Ui.GRAY))
        body.addView(Ui.button(this, "FERMER", Ui.GRAY, 18f) { finish() },
            LinearLayout.LayoutParams(MATCH, d(60)).apply { topMargin = d(16) })
    }
}
