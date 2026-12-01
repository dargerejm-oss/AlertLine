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

    /** Vérifie en arrière-plan (sans bloquer l'écran), puis affiche la proposition si besoin. */
    fun check(activity: Activity) {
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
                if (latest <= BuildConfig.BUILD_NUMBER) return@Thread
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
                // pas de réseau ou autre souci : on ne dérange pas l'utilisateur
            }
        }.start()
    }
}
