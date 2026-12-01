package fr.jmd.alertline

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * Mise à jour automatique : au démarrage, on regarde la dernière version publiée sur GitHub.
 * Si elle est plus récente que cette version, on propose de télécharger le nouvel APK.
 * (Le téléchargement et l'installation se font avec le navigateur ; Android demande la permission.)
 */
object Updater {
    private const val API = "https://api.github.com/repos/dargerejm-oss/AlertLine/releases/latest"

    private const val PREFS = "alertline"
    private const val KEY_LAST = "upd_last_check"
    private const val MIN_GAP_MS = 60L * 60L * 1000L   // vérification automatique au plus une fois par heure

    /**
     * Vérifie en arrière-plan (sans bloquer l'écran), puis affiche la proposition si besoin.
     * manual = true : lancée par le bouton ; ignore la limite d'une heure et annonce le résultat.
     */
    fun check(activity: Activity, manual: Boolean = false) {
        val prefs = activity.getSharedPreferences(PREFS, Activity.MODE_PRIVATE)
        if (!manual) {
            val last = prefs.getLong(KEY_LAST, 0L)
            if (System.currentTimeMillis() - last < MIN_GAP_MS) return
        }
        prefs.edit().putLong(KEY_LAST, System.currentTimeMillis()).apply()
        fun say(msg: String) = activity.runOnUiThread {
            if (!activity.isFinishing) android.widget.Toast.makeText(activity, msg, android.widget.Toast.LENGTH_LONG).show()
        }
        Thread {
            try {
                val conn = (URL(API).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 8000
                    readTimeout = 8000
                    setRequestProperty("Accept", "application/vnd.github+json")
                }
                if (conn.responseCode != 200) return@Thread
                val json = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
                val tag = json.optString("tag_name")                       // ex. "v5"
                val latest = tag.removePrefix("v").toIntOrNull() ?: return@Thread
                if (latest <= BuildConfig.BUILD_NUMBER) {
                    if (manual) say("Tu as déjà la dernière version d'AlertLine.")
                    return@Thread
                }
                val assets = json.optJSONArray("assets") ?: return@Thread
                var url: String? = null
                for (i in 0 until assets.length()) {
                    val a = assets.getJSONObject(i)
                    if (a.optString("name") == "AlertLine.apk") url = a.optString("browser_download_url")
                }
                if (url.isNullOrEmpty()) return@Thread
                val apkUrl = url
                activity.runOnUiThread {
                    if (activity.isFinishing) return@runOnUiThread
                    AlertDialog.Builder(activity)
                        .setTitle("Mise à jour disponible")
                        .setMessage("Une nouvelle version d'AlertLine est disponible (n° $latest). Tu veux la télécharger ?")
                        .setPositiveButton("Télécharger") { _, _ ->
                            activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(apkUrl)))
                        }
                        .setNegativeButton("Plus tard", null)
                        .show()
                }
            } catch (e: Exception) {
                // pas de réseau ou autre souci : silencieux, sauf si l'utilisateur a demandé la vérification
                if (manual) say("Impossible de vérifier pour le moment (connexion ?).")
            }
        }.start()
    }
}
