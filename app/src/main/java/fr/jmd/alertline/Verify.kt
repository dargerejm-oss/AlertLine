package fr.jmd.alertline

import android.app.Activity
import android.app.AlertDialog
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.widget.LinearLayout
import java.util.Calendar

/** Vérifie qu'une alerte est complète et qu'elle SONNERA vraiment, puis l'explique en clair. */
object Verify {

    /** level : 0 = bon, 1 = à vérifier, 2 = bloquant (l'alarme ne sonnera pas) */
    data class Check(val level: Int, val text: String)

    fun checks(ctx: Context, r: Rule): List<Check> {
        val out = mutableListOf<Check>()
        fun ok(t: String) = out.add(Check(0, t))
        fun warn(t: String) = out.add(Check(1, t))
        fun err(t: String) = out.add(Check(2, t))

        // 1. Quoi surveiller
        if (r.match.isBlank()) err("Aucun nom ni mot à surveiller : l'alarme ne peut pas se déclencher.")
        else ok("Surveille « ${r.match} » (${Rule.scopeLabel(r.scope)}).")

        // 2. L'appli surveillée
        if (r.app.isEmpty()) ok("Surveille toutes les applis.")
        else if (try { ctx.packageManager.getPackageInfo(r.app, 0); false } catch (e: Exception) { true })
            err("L'appli surveillée n'est pas installée sur ce téléphone.")
        else ok("Appli surveillée : ${Rule.appLabel(ctx, r.app)}.")

        // 3. Seuil, jours, heures
        ok(if (r.threshold <= 1) "Alarme dès le 1er message." else "Alarme dès ${r.threshold} notifications.")
        when {
            r.days == 0 -> err("Aucun jour n'est choisi.")
            r.endMin <= r.startMin -> err("L'heure de fin est avant l'heure de début.")
            else -> {
                ok("Surveillance : ${r.daysLabel()}, de ${r.timeLabel()}.")
                if (r.enabled && r.isActiveAt(Calendar.getInstance())) ok("Elle surveille en ce moment.")
            }
        }
        if (!r.enabled) err("L'alerte est désactivée (interrupteur sur la page d'accueil).")

        // 4. Comment être prévenu
        val ways = listOfNotNull(
            "son".takeIf { r.sound }, "vibration".takeIf { r.vibrate },
            "écran rouge".takeIf { r.visual }, "flash".takeIf { r.flash },
            "lecture vocale".takeIf { r.readAloud })
        if (ways.isEmpty()) err("Aucun moyen de vous prévenir : cochez son, vibration, écran ou flash.")
        else ok("Vous serez prévenu par : ${ways.joinToString(", ")}.")
        if (r.flash && !ctx.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_FLASH))
            warn("Ce téléphone n'a pas de lampe flash utilisable.")

        // 5. Ce que fait Android
        val listenerOk = Settings.Secure.getString(ctx.contentResolver, "enabled_notification_listeners")
            ?.contains(ctx.packageName) == true
        if (!listenerOk) err("AlertLine n'a pas l'accès aux notifications : rien ne peut être détecté.")
        else if (Store.connectedAt(ctx) == 0L) warn("L'accès est donné mais le service n'est pas encore démarré par Android.")
        else ok("AlertLine reçoit bien les notifications.")
        if (Build.VERSION.SDK_INT >= 33 &&
            ctx.checkSelfPermission("android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED)
            err("Les notifications d'AlertLine ne sont pas autorisées : l'alarme ne s'affichera pas.")
        if (Build.VERSION.SDK_INT >= 34 &&
            !ctx.getSystemService(NotificationManager::class.java).canUseFullScreenIntent())
            warn("L'alarme plein écran n'est pas autorisée : sur écran verrouillé, seule une bannière s'affichera.")
        if (!ctx.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(ctx.packageName))
            warn("Batterie : Android peut endormir AlertLine. Faites les réglages Xiaomi.")

        // 6. Ce qui peut la bloquer
        if (Store.paused(ctx)) err("Le mode vacances est en cours : aucune alarme ne sonnera.")
        val qs = Store.quietStart(ctx); val qe = Store.quietEnd(ctx)
        if (qs >= 0 && qe >= 0 && r.days != 0 && r.endMin > r.startMin) {
            val overlap = if (qs < qe) r.startMin < qe && r.endMin > qs else !(r.startMin >= qe && r.endMin <= qs)
            if (overlap) warn("Une partie des horaires tombe dans « Silence la nuit » : l'alarme n'y sonnera pas.")
        }

        // 7. Preuve réelle : a-t-on déjà vu une vraie notification ?
        val raw = Store.rawLog(ctx)
        if (r.app.isNotEmpty() && raw.none { it.optString("p") == r.app })
            warn("AlertLine n'a encore reçu aucune notification de ${Rule.appLabel(ctx, r.app)} : faites un vrai test.")
        else if (raw.any { r.matchesNotif(it.optString("title"), it.optString("text")) &&
                    (r.app.isEmpty() || it.optString("p") == r.app) })
            ok("Une vraie notification correspondante a déjà été reçue : la détection fonctionne.")
        else warn("Aucune notification reçue ne correspond encore : faites un vrai test (envoyez-vous un message).")
        return out
    }

    private fun icon(level: Int) = when (level) { 2 -> "❌"; 1 -> "⚠️"; else -> "✅" }

    /** Affiche le tableau final : verdict, récapitulatif de l'alerte, puis chaque contrôle avec son icône. */
    fun show(act: Activity, r: Rule, onClose: (() -> Unit)? = null) {
        val list = checks(act, r)
        val errors = list.count { it.level == 2 }
        val warns = list.count { it.level == 1 }
        val (title, color) = when {
            errors > 0 -> "❌  Elle NE SONNERA PAS" to Ui.RED
            warns > 0 -> "⚠️  À vérifier ($warns point${if (warns > 1) "s" else ""})" to Ui.ORANGE
            else -> "✅  Tout est bon" to Ui.GREEN
        }
        fun dp(v: Int) = Ui.dp(act, v)
        val col = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }

        // Bandeau de verdict
        col.addView(Ui.label(act, title, 24f, android.graphics.Color.WHITE, true).apply {
            background = Ui.rounded(act, color, 0f); setPadding(dp(18), dp(18), dp(18), dp(18))
        })

        val body = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(10), dp(16), dp(10)) }
        col.addView(body)

        // Tableau récapitulatif
        fun row(label: String, value: String) {
            val line = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(5), 0, dp(5)) }
            line.addView(Ui.label(act, label, 15f, Ui.GRAY, true), LinearLayout.LayoutParams(0, ViewGroupWrap, 2f))
            line.addView(Ui.label(act, value, 16f, Ui.TEXT), LinearLayout.LayoutParams(0, ViewGroupWrap, 3f))
            body.addView(line)
        }
        body.addView(Ui.label(act, r.name, 20f, Ui.TEXT, true))
        row("Appli", Rule.appLabel(act, r.app))
        row("Surveille", "« ${r.match} »")
        row("Quand", (if (r.days == 0b1111111) "Tous les jours" else r.daysLabel()) + ", " +
                (if (r.startMin == 0 && r.endMin == 24 * 60) "24 h/24" else r.timeLabel()))
        row("Alarme dès", if (r.threshold <= 1) "le 1er message" else "${r.threshold} notifications")
        row("Prévenu par", listOfNotNull("🔊".takeIf { r.sound }, "📳".takeIf { r.vibrate }, "💡".takeIf { r.visual },
            "🔦".takeIf { r.flash }, "🗣".takeIf { r.readAloud }).joinToString(" ").ifEmpty { "—" })

        // Contrôles : les problèmes d'abord
        body.addView(Ui.label(act, "Contrôles", 18f, Ui.BLUE, true).apply { setPadding(0, dp(14), 0, dp(4)) })
        for (c in list.sortedByDescending { it.level }) {
            val line = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(5), 0, dp(5)) }
            line.addView(android.widget.TextView(act).apply { text = icon(c.level); textSize = 20f; setPadding(0, 0, dp(10), 0) })
            line.addView(Ui.label(act, c.text, 15f, when (c.level) { 2 -> Ui.RED; 1 -> Ui.ORANGE; else -> Ui.TEXT }, c.level > 0),
                LinearLayout.LayoutParams(0, ViewGroupWrap, 1f))
            body.addView(line)
        }

        val scroll = android.widget.ScrollView(act).apply { addView(col) }
        AlertDialog.Builder(act).setView(scroll)
            .setPositiveButton("OK") { _, _ -> }
            .setNeutralButton("TESTER L'ALARME") { _, _ -> Alarm.fire(act, r, r.threshold) }
            .setNegativeButton("RÉGLAGES XIAOMI") { _, _ -> act.startActivity(Intent(act, XiaomiActivity::class.java)) }
            .setOnDismissListener { onClose?.invoke() }
            .show()
    }

    private const val ViewGroupWrap = android.view.ViewGroup.LayoutParams.WRAP_CONTENT
}
