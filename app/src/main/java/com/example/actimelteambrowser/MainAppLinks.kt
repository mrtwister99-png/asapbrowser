package com.example.actimelteambrowser

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.widget.TextView
import android.util.TypedValue
import androidx.core.graphics.toColorInt
import java.net.URISyntaxException

// Odkazy pro jine aplikace (intent:, tel:, mailto:, market:, tomovnice: ...). WebView je samo neumi
// a ukazalo by ERR_UNKNOWN_URL_SCHEME.

// tyhle adresy zustavaji ve WebView jako dosud
private val WEB_SCHEMES = setOf("http", "https", "about", "data", "blob", "javascript", "file", "content")

/** true = odkaz patri jine aplikaci a je vyrizeny (WebView ho nenacita). */
internal fun MainActivity.openAppLink(view: WebView, request: WebResourceRequest, incognito: Boolean): Boolean {
    val scheme = request.url.scheme?.lowercase() ?: return false
    if (scheme in WEB_SCHEMES) return false
    if (!request.hasGesture()) return true   // bez klepnuti uzivatele se nic nespousti
    val mainFrame = request.isForMainFrame
    val intent = try {
        if (scheme == "intent") Intent.parseUri(request.url.toString(), Intent.URI_INTENT_SCHEME)
        else Intent(Intent.ACTION_VIEW, request.url)
    } catch (e: URISyntaxException) {
        noteError(e)
        appLinkFailed()
        return true
    }
    val fallback = intent.getStringExtra("browser_fallback_url")
    intent.removeExtra("browser_fallback_url")
    // stranka nesmi vybrat konkretni komponentu ani si pujcit pristup k souborum
    intent.addCategory(Intent.CATEGORY_BROWSABLE)
    intent.component = null
    intent.selector = null
    intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK   // prepise i priznaky pro pristup k URI
    val dataScheme = intent.data?.scheme?.lowercase()
    if (dataScheme == "file" || dataScheme == "content") return true

    val launch = { launchAppLink(intent, view, fallback, mainFrame) }
    if (incognito) confirmAppLink(launch) else launch()
    return true
}

private fun MainActivity.launchAppLink(intent: Intent, view: WebView, fallback: String?, mainFrame: Boolean) {
    try {
        startActivity(intent)
    } catch (e: ActivityNotFoundException) {
        noteError(e)
        appLinkFallback(view, fallback, mainFrame)
    } catch (e: SecurityException) {
        noteError(e)
        appLinkFallback(view, fallback, mainFrame)
    }
}

private fun MainActivity.appLinkFallback(view: WebView, fallback: String?, mainFrame: Boolean) {
    val scheme = fallback?.let { Uri.parse(it).scheme?.lowercase() }
    if (mainFrame && fallback != null && (scheme == "http" || scheme == "https")) view.loadUrl(fallback)
    else appLinkFailed()
}

private fun MainActivity.appLinkFailed() {
    AppToast.show(this, "Aplikace pro tenhle odkaz není nainstalovaná.", false, AppToast.Kind.ERROR)
}

// anonymni karta: nez se odejde do jine aplikace, zeptame se
private fun MainActivity.confirmAppLink(onOpen: () -> Unit) {
    showStyledDialog(title = "Otevřít v jiné aplikaci?", positiveText = "Otevřít", onPositive = { onOpen(); true }) { _ ->
        val tv = TextView(this)
        tv.text = "Odkaz z anonymní karty opustí prohlížeč. Druhá aplikace si ho může zapamatovat."
        tv.setTextColor("#CCCCCC".toColorInt())
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
        tv
    }
}
