package com.tripathitechnologies.melaready.ui

import android.net.Uri
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions

private const val PublicHost = "melaready-api.onrender.com"
private fun portalUrl(raw: String, hindi: Boolean): String? {
    return runCatching {
    val u = Uri.parse(raw.trim())
    val key = u.getQueryParameter("key") ?: return null
    if (u.scheme != "https" || u.encodedAuthority != PublicHost || u.path != "/help" || u.fragment != null || !key.matches(Regex("[A-Za-z0-9_-]{32}"))) return null
    "https://$PublicHost/help?key=$key" + if (hindi) "&lang=hi" else ""
    }.getOrNull()
}

@Composable
fun PublicHelpScreen(hindi: Boolean) {
    fun tr(en: String, hi: String) = if (hindi) hi else en
    var raw by remember { mutableStateOf("") }
    var url by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf("") }
    fun open(value: String) {
        val verified = portalUrl(value, hindi)
        if (verified == null) error = tr("Scan a valid MelaReady public QR, not a staff invitation.", "वैध MelaReady जन QR स्कैन करें, निजी कोड नहीं।")
        else { error = ""; raw = ""; url = verified }
    }
    val scanner = rememberLauncherForActivityResult(ScanContract()) { result -> result.contents?.let { open(it) } }
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (url == null) {
        Text(tr("Public Help & Assistance", "जन सहायता"), style = MaterialTheme.typography.titleLarge)
            Text(tr("No staff sign-in required. Scan the organiser’s public QR or paste its link. Emergency contacts and physical help are available without OTP.", "कर्मचारी साइन इन आवश्यक नहीं। आयोजक का जन QR स्कैन करें या लिंक डालें। आपात संपर्क और सहायता केंद्र बिना OTP उपलब्ध हैं।"))
            Button(onClick = { scanner.launch(ScanOptions().setDesiredBarcodeFormats(ScanOptions.QR_CODE).setPrompt(tr("Scan MelaReady public QR", "MelaReady जन QR स्कैन करें")).setBeepEnabled(false).setOrientationLocked(true)) }, modifier = Modifier.fillMaxWidth()) { Text(tr("Scan Public QR", "जन QR स्कैन करें")) }
            OutlinedTextField(raw, { raw = it.take(500) }, label = { Text(tr("Public Help URL", "जन सहायता लिंक")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedButton(onClick = { open(raw) }, enabled = raw.isNotBlank(), modifier = Modifier.fillMaxWidth()) { Text(tr("Open help portal", "सहायता पोर्टल खोलें")) }
            if (error.isNotEmpty()) Text(error, color = MaterialTheme.colorScheme.error)
            Text(tr("Immediate danger: contact official emergency services (112). Child helpline: 1098. MelaReady does not dispatch emergency services.", "तत्काल खतरे में आधिकारिक सेवा 112 से संपर्क करें। बाल सहायता 1098। MelaReady आपात सेवा नहीं भेजता।"))
        } else {
            OutlinedButton(onClick = { url = null }, modifier = Modifier.fillMaxWidth()) { Text(tr("Close / scan another event", "बंद करें / दूसरा कार्यक्रम स्कैन करें")) }
            val current = url!!
            key(current) {
                var web by remember { mutableStateOf<WebView?>(null) }
                AndroidView(factory = { ctx -> WebView(ctx).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true // Training recovery key for trusted portal origin only.
                    settings.allowFileAccess = false
                    settings.allowContentAccess = false
                    settings.javaScriptCanOpenWindowsAutomatically = false
                    settings.mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_NEVER_ALLOW
                    webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean = portalUrl(request.url.toString(), hindi) == null
                    }
                    loadUrl(current); web = this
                } }, modifier = Modifier.fillMaxWidth().weight(1f))
                DisposableEffect(Unit) { onDispose { web?.stopLoading(); web?.destroy() } }
            }
        }
    }
}
