/*
 * Inbox/thread architecture based on Instachat (Andrey Neto, MIT).
 * See assets/licenses/Instachat-MIT.txt. No cookie export or generic JavaScript bridge.
 */
package com.wa.beastclient.ui.screens

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.wa.beastclient.R
import com.wa.beastclient.ui.theme.LocalWaColors
import java.net.URI
import java.security.MessageDigest
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.delay
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

private const val ORIGIN = "https://www.instagram.com"
private const val DIRECT_URL = "$ORIGIN/direct/inbox/"
private const val LOGIN_URL = "$ORIGIN/accounts/login/"
private const val MAX_RESPONSE = 1_750_000
private val idPattern = Regex("[0-9]{1,120}")

internal fun isCajuzInstagramPage(value: String): Boolean = runCatching {
    val url = URI(value)
    url.scheme.equals("https", ignoreCase = true) && url.rawUserInfo == null &&
        (url.port == -1 || url.port == 443) &&
        url.host?.lowercase(Locale.ROOT) in setOf("www.instagram.com", "instagram.com", "accountscenter.instagram.com")
}.getOrDefault(false)

private fun isDirectPage(value: String): Boolean = runCatching {
    val u = URI(value)
    isCajuzInstagramPage(value) && u.host.equals("www.instagram.com", ignoreCase = true) &&
        u.path.orEmpty().startsWith("/direct/")
}.getOrDefault(false)

private fun instagramProfile(scope: String): String =
    "cajuz-ig-" + MessageDigest.getInstance("SHA-256").digest(scope.toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it.toInt() and 0xff) }

internal data class CajuzIgThread(val id: String, val name: String, val preview: String, val date: Long, val unread: Boolean)
internal data class CajuzIgMessage(val id: String, val senderId: String, val text: String, val date: Long)
internal data class CajuzIgInbox(val viewer: String?, val threads: List<CajuzIgThread>)
private data class CajuzIgReply(val requestId: String, val status: Int, val body: JsonObject?)
private data class CajuzIgRequest(val id: String, val thread: String?)

private fun JsonObject.string(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull
private fun JsonObject.rows(key: String): List<JsonObject> =
    (this[key] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
private fun JsonObject.obj(key: String): JsonObject? = this[key] as? JsonObject
private fun JsonObject.number(key: String): Long = string(key)?.toLongOrNull() ?: 0L

internal fun parseCajuzIgInbox(root: JsonObject): CajuzIgInbox? {
    val inbox = root.obj("inbox") ?: return null
    val viewer = root.obj("viewer")?.let { it.string("pk_id") ?: it.string("pk") }?.takeIf(idPattern::matches)
    val threads = inbox.rows("threads").take(100).mapNotNull { row ->
        val id = row.string("thread_id")?.takeIf(idPattern::matches) ?: return@mapNotNull null
        val name = row.string("thread_title")?.takeIf(String::isNotBlank)
            ?: row.rows("users").mapNotNull { it.string("full_name")?.takeIf(String::isNotBlank) ?: it.string("username") }
                .joinToString(", ")
        val item = row.rows("items").firstOrNull()
        CajuzIgThread(id, name.take(120), item?.string("text").orEmpty().take(200),
            maxOf(row.number("last_activity_at"), item?.number("timestamp") ?: 0L), row.number("read_state") != 0L)
    }.distinctBy { it.id }.sortedByDescending { it.date }
    return CajuzIgInbox(viewer, threads)
}

internal fun parseCajuzIgThread(root: JsonObject, expectedId: String): List<CajuzIgMessage>? {
    val thread = root.obj("thread") ?: return null
    if (thread.string("thread_id") != expectedId) return null
    return thread.rows("items").take(100).mapNotNull { item ->
        val id = item.string("item_id")?.takeIf { it.isNotBlank() && it.length <= 160 } ?: return@mapNotNull null
        CajuzIgMessage(id, item.string("user_id").orEmpty(), item.string("text").orEmpty().take(4000), item.number("timestamp"))
    }.distinctBy { it.id }.sortedBy { it.date }
}

internal fun cajuzIgDiagnostic(status: Int): String = when (status) {
    401 -> "IG-D01"
    403, 429 -> "IG-D02"
    200, 413, 422 -> "IG-D03"
    else -> "IG-D04"
}

private fun getInstagramReadUrl(threadId: String?): String? = when {
    threadId == null -> "/api/v1/direct_v2/inbox/?thread_message_limit=1&limit=20"
    idPattern.matches(threadId) -> "/api/v1/direct_v2/threads/$threadId/?limit=30"
    else -> null
}

@SuppressLint("SetJavaScriptEnabled", "RequiresFeature")
@Composable
internal fun CajuzInstagramDirectPane(
    accountScope: String,
    modifier: Modifier = Modifier,
    paneVisible: Boolean = true,
    onClose: () -> Unit
) {
    val colors = LocalWaColors.current
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val available = remember {
        runCatching {
            WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE) &&
                WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)
        }.getOrDefault(false)
    }
    key(accountScope) {
        var started by remember { mutableStateOf(false) }
        var visibleLogin by remember { mutableStateOf(true) }
        var nativeReady by remember { mutableStateOf(false) }
        var failure by remember { mutableStateOf(false) }
        var selected by remember { mutableStateOf<CajuzIgThread?>(null) }
        var browser by remember { mutableStateOf<WebView?>(null) }
        var inbox by remember { mutableStateOf<CajuzIgInbox?>(null) }
        var history by remember { mutableStateOf<Map<String, List<CajuzIgMessage>>>(emptyMap()) }
        var syncError by remember { mutableStateOf<String?>(null) }
        var directStarted by remember { mutableStateOf(false) }
        var failedNavigation by remember { mutableStateOf(false) }
        var directRestricted by remember { mutableStateOf(false) }
        var request by remember { mutableStateOf<CajuzIgRequest?>(null) }
        var attempt by remember { mutableStateOf(0) }
        var loginTimedOut by remember { mutableStateOf(false) }
        var triedDirect by remember { mutableStateOf(false) }
        var pageVisible by remember { mutableStateOf(false) }

        fun retryLogin() {
            request = null
            nativeReady = false
            visibleLogin = true
            selected = null
            inbox = null
            history = emptyMap()
            syncError = null
            directStarted = false
            failedNavigation = false
            directRestricted = false
            failure = false
            loginTimedOut = false
            triedDirect = false
            pageVisible = false
            started = true
            attempt += 1
        }

        fun load(threadId: String? = null) {
            val web = browser ?: return
            val path = getInstagramReadUrl(threadId) ?: return
            if (!isDirectPage(web.url.orEmpty()) || request != null || failedNavigation || directRestricted) return
            val rid = UUID.randomUUID().toString()
            request = CajuzIgRequest(rid, threadId)
            syncError = null
            val js = """
                (() => {
                  if (window.location.origin !== '$ORIGIN' || !window.location.pathname.startsWith('/direct/')) return;
                  const bridge = window.CajuzDirectResponse;
                  if (!bridge) return;
                  const finish = (status, body) => bridge.postMessage(JSON.stringify({ id: "$rid", status, body }));
                  fetch("$path", {
                    method: 'GET', credentials: 'same-origin', redirect: 'error', cache: 'no-store',
                    headers: { 'X-IG-App-ID': '936619743392459', 'X-Requested-With': 'XMLHttpRequest' }
                  }).then(async (r) => {
                    if (!r.ok) { finish(r.status, null); return; }
                    const t = await r.text();
                    if (t.length > $MAX_RESPONSE) { finish(413, null); return; }
                    try { finish(r.status, JSON.parse(t)); }
                    catch (_) { finish(422, null); }
                  }).catch(() => finish(0, null));
                })();
            """.trimIndent()
            web.evaluateJavascript(js, null)
        }

        // A timeout must never expire while the user is in an authenticator or
        // after the login page has rendered, including an MFA challenge.
        LaunchedEffect(started, visibleLogin, failure, attempt, pageVisible, paneVisible, lifecycle) {
            if (!started || !visibleLogin || failure || pageVisible || !paneVisible) return@LaunchedEffect
            lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                delay(22_000)
                loginTimedOut = true
                failure = true
            }
        }
        LaunchedEffect(request, lifecycle) {
            val active = request ?: return@LaunchedEffect
            lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                delay(20_000)
                if (request == active) {
                    request = null
                    syncError = "IG-D04"
                    if (directStarted) visibleLogin = false
                }
            }
        }
        BackHandler(enabled = paneVisible) {
            when {
                selected != null -> { selected = null; request = null; if (!directRestricted) syncError = null }
                started && visibleLogin && browser?.canGoBack() == true -> browser?.goBack()
                else -> onClose()
            }
        }
        DisposableEffect(context, accountScope, available, started, attempt) {
            val view = if (available && started) runCatching {
                WebView(context).apply {
                    val configured = runCatching {
                        WebViewCompat.setProfile(this, instagramProfile(accountScope))
                        WebViewCompat.addWebMessageListener(
                            this, "CajuzDirectResponse", setOf(ORIGIN)
                        ) { view, msg, source, mainFrame, _ ->
                            if (!mainFrame || source.toString().trimEnd('/') != ORIGIN ||
                                !isDirectPage(view.url.orEmpty())) return@addWebMessageListener
                            val active = request ?: return@addWebMessageListener
                            val raw = msg.data?.takeIf { it.length <= MAX_RESPONSE + 150 } ?: return@addWebMessageListener
                            val root = runCatching { Json.parseToJsonElement(raw) as? JsonObject }.getOrNull()
                                ?: return@addWebMessageListener
                            val reply = CajuzIgReply(root.string("id").orEmpty(), root.number("status").toInt(), root.obj("body"))
                            if (reply.requestId != active.id) return@addWebMessageListener
                            request = null
                            if (active.thread == null) visibleLogin = false
                            if (reply.status != 200 || reply.body == null) {
                                syncError = cajuzIgDiagnostic(reply.status)
                                if (reply.status in setOf(401, 403, 429)) directRestricted = true
                                return@addWebMessageListener
                            }
                            if (active.thread == null) {
                                val result = parseCajuzIgInbox(reply.body)
                                if (result == null) syncError = "IG-D03" else {
                                    if (inbox?.viewer != null && inbox?.viewer != result.viewer) {
                                        history = emptyMap()
                                        selected = null
                                    }
                                    inbox = result
                                }
                            } else if (selected?.id == active.thread) {
                                val result = parseCajuzIgThread(reply.body, active.thread)
                                if (result == null) syncError = "IG-D03" else {
                                    history = (history.entries.toList().takeLast(7)
                                        .associate { it.key to it.value } - active.thread) + (active.thread to result)
                                }
                            }
                        }
                    }.isSuccess
                    if (!configured) {
                        failure = true
                        return@apply
                    }
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.allowFileAccess = false
                    settings.allowContentAccess = false
                    settings.javaScriptCanOpenWindowsAutomatically = false
                    settings.setSupportMultipleWindows(false)
                    settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                    settings.safeBrowsingEnabled = true
                    webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(v: WebView, req: WebResourceRequest): Boolean {
                            if (!req.isForMainFrame || isCajuzInstagramPage(req.url.toString())) return false
                            request = null
                            failure = true
                            return true
                        }

                        override fun onPageCommitVisible(v: WebView, url: String) {
                            if (isCajuzInstagramPage(url)) pageVisible = true
                        }

                        override fun onPageStarted(v: WebView, url: String, favicon: Bitmap?) {
                            if (!isCajuzInstagramPage(url)) {
                                v.stopLoading()
                                request = null
                                failure = true
                            }
                        }

                        private fun syncRenderedDirect(v: WebView, url: String) {
                            if (!isDirectPage(url) || !isDirectPage(v.url.orEmpty()) ||
                                directStarted || failedNavigation || failure) return
                            directStarted = true
                            nativeReady = true
                            load()
                        }

                        override fun doUpdateVisitedHistory(v: WebView, url: String, isReload: Boolean) {
                            // Instagram can move into Direct without a new full-page navigation.
                            if (pageVisible && !isReload && isDirectPage(url)) {
                                v.postDelayed({ if (browser === v) syncRenderedDirect(v, url) }, 500)
                            }
                        }

                        override fun onPageFinished(v: WebView, url: String) {
                            val same = runCatching { URI(url) }.getOrNull()
                            if (!triedDirect && same?.host == "www.instagram.com" && same.path == "/" && isCajuzInstagramPage(url)) {
                                triedDirect = true
                                v.loadUrl(DIRECT_URL)
                                return
                            }
                            syncRenderedDirect(v, url)
                        }

                        override fun onReceivedError(v: WebView, req: WebResourceRequest, err: WebResourceError) {
                            if (req.isForMainFrame) {
                                request = null
                                failedNavigation = true
                                if (isDirectPage(req.url.toString())) {
                                    visibleLogin = false
                                    syncError = "IG-D04"
                                } else failure = true
                            }
                        }

                        override fun onReceivedHttpError(v: WebView, req: WebResourceRequest, err: WebResourceResponse) {
                            if (req.isForMainFrame) {
                                request = null
                                failedNavigation = true
                                if (isDirectPage(req.url.toString())) {
                                    visibleLogin = false
                                    syncError = cajuzIgDiagnostic(err.statusCode)
                                } else failure = true
                            }
                        }

                        override fun onRenderProcessGone(v: WebView, detail: RenderProcessGoneDetail): Boolean {
                            (v.parent as? ViewGroup)?.removeView(v)
                            request = null
                            failure = true
                            return true
                        }
                    }
                }
            }.getOrNull() else null
            browser = view
            if (started && !failure) {
                if (view == null || runCatching { view.loadUrl(LOGIN_URL) }.isFailure) failure = true
            }
            onDispose {
                if (browser === view) browser = null
                if (view != null) {
                    (view.parent as? ViewGroup)?.removeView(view)
                    runCatching { view.destroy() }
                }
            }
        }

        // Authentication must not live inside the swipe/animation container of Conversas.
        if (paneVisible && started && visibleLogin && !failure) {
            val cancelLogin: () -> Unit = {
                request = null
                started = false
            }
            Dialog(onDismissRequest = cancelLogin, properties = DialogProperties(usePlatformDefaultWidth = false)) {
                Column(Modifier.fillMaxSize().background(colors.elevatedBar)) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.cajuz_instagram_login_title), Modifier.weight(1f),
                            color = colors.textPrimary, fontWeight = FontWeight.SemiBold)
                        TextButton(onClick = cancelLogin) { Text(stringResource(android.R.string.cancel)) }
                    }
                    Box(Modifier.fillMaxWidth().weight(1f).clipToBounds(), contentAlignment = Alignment.Center) {
                        browser?.let { CajuzIgWebHost(it, Modifier.fillMaxSize()) }
                        if (!pageVisible) CircularProgressIndicator(Modifier.size(26.dp))
                    }
                }
            }
        }
        Box(modifier, contentAlignment = Alignment.Center) {
            // Retain the isolated renderer in-app after the official login and first inbox response.
            if (started && !failure && (!visibleLogin || !paneVisible)) {
                browser?.let { CajuzIgWebHost(it, Modifier.size(1.dp).alpha(0f), hidden = true) }
            }
            if (paneVisible && (!started || !visibleLogin || failure)) {
                Column(Modifier.fillMaxSize().background(colors.elevatedBar).padding(horizontal = 12.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        if (selected != null) TextButton(onClick = {
                            selected = null; request = null; syncError = null
                        }) { Text(stringResource(R.string.cajuz_instagram_back)) }
                        Text(selected?.name?.ifBlank { stringResource(R.string.cajuz_instagram_conversation) }
                            ?: stringResource(R.string.cajuz_instagram_direct),
                            Modifier.weight(1f), fontWeight = FontWeight.SemiBold, color = colors.textPrimary,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (nativeReady && !failure && !directRestricted && !failedNavigation) TextButton(enabled = request == null, onClick = { load(selected?.id) }) {
                            Text(stringResource(R.string.cajuz_instagram_retry))
                        }
                    }
                    syncError?.let { code ->
                        Text(stringResource(R.string.cajuz_instagram_sync_error, code), color = colors.textSecondary)
                        if (inbox != null) Text(stringResource(R.string.cajuz_instagram_local_copy), color = colors.textSecondary)
                        if (code == "IG-D01") TextButton(onClick = ::retryLogin) {
                            Text(stringResource(R.string.cajuz_instagram_open))
                        }
                    }
                    when {
                        !available -> Text(stringResource(R.string.cajuz_instagram_unsupported), color = colors.textSecondary)
                        failure -> {
                            Text(stringResource(if (loginTimedOut) R.string.cajuz_instagram_login_timeout
                                else R.string.cajuz_instagram_native_error), color = colors.textSecondary)
                            TextButton(onClick = ::retryLogin) { Text(stringResource(R.string.cajuz_instagram_retry)) }
                        }
                        !started -> TextButton(onClick = ::retryLogin) {
                            Text(stringResource(R.string.cajuz_instagram_open))
                        }
                        selected != null -> {
                            if (request != null) CircularProgressIndicator(Modifier.size(24.dp))
                            LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(history[selected?.id].orEmpty(), key = { it.id }) { msg ->
                                    val own = msg.senderId.isNotBlank() && msg.senderId == inbox?.viewer
                                    Box(Modifier.fillMaxWidth(), contentAlignment = if (own) Alignment.CenterEnd else Alignment.CenterStart) {
                                        Text(msg.text.ifBlank { stringResource(R.string.cajuz_instagram_nontext) },
                                            Modifier.fillMaxWidth(0.82f).background(
                                                if (own) colors.accentGreen.copy(alpha = 0.13f) else colors.divider.copy(alpha = 0.18f),
                                                RoundedCornerShape(12.dp)).padding(10.dp),
                                            color = colors.textPrimary)
                                    }
                                }
                            }
                        }
                        inbox == null -> if (syncError == null) CircularProgressIndicator(Modifier.size(24.dp)) else Unit
                        inbox?.threads?.isEmpty() == true -> Text(stringResource(R.string.cajuz_instagram_empty), color = colors.textSecondary)
                        else -> LazyColumn(Modifier.fillMaxSize()) {
                            items(inbox?.threads.orEmpty(), key = { it.id }) { row ->
                                Column(Modifier.fillMaxWidth().clickable(enabled = request == null, role = Role.Button) {
                                    selected = row
                                    if (syncError !in setOf("IG-D01", "IG-D02")) load(row.id)
                                }.padding(vertical = 12.dp)) {
                                    Text(row.name.ifBlank { stringResource(R.string.cajuz_instagram_conversation) },
                                        color = colors.textPrimary, fontWeight = if (row.unread) FontWeight.Bold else FontWeight.Medium,
                                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    if (row.preview.isNotBlank()) Text(row.preview, color = colors.textSecondary,
                                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                HorizontalDivider(color = colors.divider)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CajuzIgWebHost(web: WebView, modifier: Modifier, hidden: Boolean = false) {
    AndroidView(
        factory = { FrameLayout(it) },
        modifier = modifier,
        onRelease = { host -> if (web.parent === host) host.removeView(web) },
        update = { host ->
            if (web.parent !== host) {
                (web.parent as? ViewGroup)?.removeView(web)
                host.addView(web, FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
                ))
            }
            web.importantForAccessibility = if (hidden)
                View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS else View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
        }
    )
}
