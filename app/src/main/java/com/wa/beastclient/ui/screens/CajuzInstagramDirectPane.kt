/*
 * AndroidView login-screen structure adapted from Instachat (Andrey Neto, MIT).
 * Original license: licenses/Instachat-MIT.txt. No script bridge or token extraction.
 */
package com.wa.beastclient.ui.screens

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.wa.beastclient.R
import java.net.URI
import java.security.MessageDigest
import kotlinx.coroutines.delay

private const val DIRECT_URL = "https://www.instagram.com/direct/inbox/"
private const val LOGIN_URL = "https://www.instagram.com/accounts/login/?next=%2Fdirect%2Finbox%2F"

internal fun isCajuzInstagramPage(value: String): Boolean = runCatching {
    val url = URI(value)
    url.scheme.equals("https", ignoreCase = true) && url.rawUserInfo == null &&
        (url.port == -1 || url.port == 443) &&
        url.host?.lowercase(java.util.Locale.ROOT) in setOf(
            "www.instagram.com", "instagram.com", "accountscenter.instagram.com"
        )
}.getOrDefault(false)

private fun instagramProfile(scope: String): String =
    "cajuz-ig-" + MessageDigest.getInstance("SHA-256").digest(scope.toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it.toInt() and 0xff) }

@SuppressLint("SetJavaScriptEnabled", "RequiresFeature")
@Composable
internal fun CajuzInstagramDirectPane(accountScope: String, modifier: Modifier = Modifier, onClose: () -> Unit) {
    val context = LocalContext.current
    val isolatedProfiles = remember {
        runCatching { WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE) }.getOrDefault(false)
    }
    key(accountScope) {
        var ready by remember { mutableStateOf(false) }
        var failed by remember { mutableStateOf(false) }
        var opened by remember { mutableStateOf(false) }
        var browser by remember { mutableStateOf<WebView?>(null) }
        var attempt by remember { mutableStateOf(0) }
        LaunchedEffect(opened, ready, failed, attempt) {
            if (opened && !ready && !failed) {
                delay(14_000)
                if (!ready) failed = true
            }
        }
        fun openInBrowser() {
            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(DIRECT_URL))) }
        }
        BackHandler {
            val web = browser
            if (web?.canGoBack() == true && !failed) web.goBack() else onClose()
        }
        Column(modifier) {
            Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
            if (isolatedProfiles && opened && !failed) {
                key(attempt) {
                AndroidView(
                    factory = { ctx ->
                        WebView(ctx).apply {
                            val configured = runCatching {
                                WebViewCompat.setProfile(this, instagramProfile(accountScope))
                            }.isSuccess
                            if (!configured) {
                                failed = true
                            } else {
                                settings.javaScriptEnabled = true
                                settings.domStorageEnabled = true
                                settings.allowFileAccess = false
                                settings.allowContentAccess = false
                                settings.javaScriptCanOpenWindowsAutomatically = false
                                settings.setSupportMultipleWindows(false)
                                settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                                settings.safeBrowsingEnabled = true
                                webViewClient = object : WebViewClient() {
                                    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
                                        request.isForMainFrame && !isCajuzInstagramPage(request.url.toString())

                                    override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
                                        ready = false
                                        if (!isCajuzInstagramPage(url)) {
                                            view.stopLoading()
                                            failed = true
                                        }
                                    }
                                    override fun onPageCommitVisible(view: WebView, url: String) {
                                        if (isCajuzInstagramPage(url)) ready = true
                                    }
                                    override fun onReceivedHttpError(
                                        view: WebView, request: WebResourceRequest, errorResponse: WebResourceResponse
                                    ) {
                                        if (request.isForMainFrame) failed = true
                                    }
                                    override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                                        failed = true
                                        return true
                                    }
                                    override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                                        if (request.isForMainFrame) failed = true
                                    }
                                }
                                browser = this
                                loadUrl(LOGIN_URL)
                            }
                        }
                    },
                    modifier = Modifier.fillMaxSize(),
                    onRelease = { web -> web.stopLoading(); web.destroy(); browser = null },
                    update = {}
                )
                }
                if (!ready) CircularProgressIndicator()
            }
            if (!opened || !isolatedProfiles || failed) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (isolatedProfiles && !opened) {
                        TextButton(onClick = { opened = true }) {
                            Text(stringResource(R.string.cajuz_instagram_open))
                        }
                    }
                    if (failed) Text(stringResource(R.string.cajuz_instagram_load_error))
                }
            }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp), horizontalArrangement = Arrangement.End) {
                if (isolatedProfiles && opened) {
                    TextButton(onClick = { ready = false; failed = false; attempt += 1 }) {
                        Text(stringResource(R.string.cajuz_instagram_retry))
                    }
                }
                TextButton(onClick = ::openInBrowser) {
                    Text(stringResource(R.string.cajuz_instagram_browser))
                }
            }
        }
    }
}
