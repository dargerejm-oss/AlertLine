package fr.jmd.alertline

import android.app.Activity
import android.os.Bundle
import android.webkit.WebView
import android.webkit.WebViewClient

/** Mode d'emploi intégré : une page HTML livrée dans l'appli (assets/mode_emploi.html), sans internet. */
class HelpActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val web = WebView(this).apply {
            settings.javaScriptEnabled = false
            webViewClient = WebViewClient()
        }
        web.loadUrl("file:///android_asset/mode_emploi.html")
        setContentView(web)
    }
}
