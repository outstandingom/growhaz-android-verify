package com.growhaz.verify.ui.screens

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.webkit.CookieManager
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.growhaz.verify.data.AuthSession
import com.growhaz.verify.ui.theme.GhBorder
import com.growhaz.verify.ui.theme.GhIceBg
import com.growhaz.verify.ui.theme.GhMuted
import com.growhaz.verify.ui.theme.GhNavy
import com.growhaz.verify.ui.theme.GhPink
import org.json.JSONObject

class WebPortalController {
    var webView: WebView? = null
    var currentLoadedUrl: String = ""

    fun openUrl(url: String) {
        val wv = webView ?: return
        wv.loadUrl(url)
    }
}

private val INTERNAL_HOST_SUFFIXES = listOf(
    "growhaz.in",
    "vercel.app",
    "supabase.co",
)

private fun isInternalHost(host: String?): Boolean {
    if (host.isNullOrBlank()) return false
    val h = host.lowercase()
    return INTERNAL_HOST_SUFFIXES.any { suffix -> h == suffix || h.endsWith(".$suffix") }
}

private fun buildSupabaseSyncScript(session: AuthSession): String {
    val storageKey = "sb-hkigsjwppfbtkuqhaxsp-auth-token"
    val userObj = JSONObject()
        .put("id", session.userId)
        .put("email", session.email)
        .put("aud", "authenticated")
        .put("role", "authenticated")
    val tokenPayload = JSONObject()
        .put("access_token", session.accessToken)
        .put("refresh_token", session.refreshToken)
        .put("token_type", "bearer")
        .put("expires_in", 3600)
        .put("user", userObj)
    val payloadJsonString = JSONObject.quote(tokenPayload.toString())
    val keyJsonString = JSONObject.quote(storageKey)
    return """
        (function() {
          try {
            var k = $keyJsonString;
            var existing = window.localStorage.getItem(k);
            if (!existing) {
              window.localStorage.setItem(k, $payloadJsonString);
              return 'SYNCED';
            }
            return 'ALREADY_SET';
          } catch (e) {
            return 'ERR';
          }
        })();
    """.trimIndent()
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun WebPortalScreen(
    targetUrl: String,
    navTrigger: Int,
    session: AuthSession?,
    controller: WebPortalController,
) {
    val context = LocalContext.current
    var progress by remember { mutableIntStateOf(0) }
    var canGoBack by remember { mutableStateOf(false) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var syncedSessionToken by remember { mutableStateOf<String?>(null) }
    var pendingFileCallback by remember { mutableStateOf<ValueCallback<Array<Uri>>?>(null) }

    val fileChooserLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val uris = WebChromeClient.FileChooserParams.parseResult(result.resultCode, result.data)
        pendingFileCallback?.onReceiveValue(uris)
        pendingFileCallback = null
    }

    BackHandler(enabled = canGoBack) {
        controller.webView?.goBack()
    }

    LaunchedEffect(targetUrl, navTrigger) {
        val wv = controller.webView ?: return@LaunchedEffect
        val loadedNorm = controller.currentLoadedUrl.trimEnd('/')
        val targetNorm = targetUrl.trimEnd('/')
        if (navTrigger > 0 || loadedNorm != targetNorm) {
            loadError = null
            wv.loadUrl(targetUrl)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.White)
            .statusBarsPadding(),
    ) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                WebView(ctx).apply {
                    controller.webView = this
                    settings.apply {
                        javaScriptEnabled = true
                        domStorageEnabled = true
                        @Suppress("DEPRECATION")
                        databaseEnabled = true
                        allowFileAccess = true
                        allowContentAccess = true
                        loadsImagesAutomatically = true
                        useWideViewPort = true
                        loadWithOverviewMode = true
                        mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                        userAgentString = userAgentString.replace("; wv", "")
                    }
                    CookieManager.getInstance().setAcceptCookie(true)
                    CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)

                    setDownloadListener { url, _, _, _, _ ->
                        runCatching {
                            ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                        }
                    }

                    webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(
                            view: WebView?,
                            request: WebResourceRequest?,
                        ): Boolean {
                            val uri = request?.url ?: return false
                            val scheme = uri.scheme?.lowercase().orEmpty()
                            if (scheme == "http" || scheme == "https") {
                                if (isInternalHost(uri.host)) {
                                    return false
                                }
                            }
                            runCatching {
                                ctx.startActivity(Intent(Intent.ACTION_VIEW, uri))
                            }
                            return true
                        }

                        override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                            loadError = null
                            canGoBack = view?.canGoBack() == true
                        }

                        override fun onPageFinished(view: WebView?, url: String?) {
                            canGoBack = view?.canGoBack() == true
                            controller.currentLoadedUrl = url.orEmpty()
                            if (
                                session != null &&
                                url?.contains("growhaz.in", ignoreCase = true) == true &&
                                syncedSessionToken != session.accessToken
                            ) {
                                syncedSessionToken = session.accessToken
                                val js = buildSupabaseSyncScript(session)
                                view?.evaluateJavascript(js) { res ->
                                    if (res?.contains("SYNCED") == true) {
                                        view.reload()
                                    }
                                }
                            }
                        }

                        override fun onReceivedError(
                            view: WebView?,
                            request: WebResourceRequest?,
                            error: WebResourceError?,
                        ) {
                            if (request?.isForMainFrame == true) {
                                loadError = error?.description?.toString()
                                    ?: "Unable to reach www.growhaz.in. Check your internet connection."
                            }
                        }
                    }

                    webChromeClient = object : WebChromeClient() {
                        override fun onProgressChanged(view: WebView?, newProgress: Int) {
                            progress = newProgress
                        }

                        override fun onShowFileChooser(
                            webView: WebView?,
                            filePathCallback: ValueCallback<Array<Uri>>?,
                            fileChooserParams: FileChooserParams?,
                        ): Boolean {
                            pendingFileCallback?.onReceiveValue(null)
                            pendingFileCallback = filePathCallback
                            val intent = runCatching { fileChooserParams?.createIntent() }.getOrNull()
                            if (intent == null) {
                                pendingFileCallback = null
                                return false
                            }
                            return runCatching {
                                fileChooserLauncher.launch(intent)
                                true
                            }.getOrElse {
                                pendingFileCallback = null
                                false
                            }
                        }
                    }

                    loadUrl(targetUrl)
                }
            },
            update = { wv ->
                controller.webView = wv
                canGoBack = wv.canGoBack()
            },
        )

        if (progress in 1..99 && loadError == null) {
            LinearProgressIndicator(
                progress = { progress / 100f },
                color = GhPink,
                trackColor = Color.Transparent,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.5.dp)
                    .align(Alignment.TopCenter),
            )
        }

        loadError?.let { err ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(GhIceBg)
                    .padding(24.dp),
                contentAlignment = Alignment.Center,
            ) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = Color.White,
                    border = BorderStroke(1.dp, GhBorder),
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.CloudOff,
                            contentDescription = null,
                            tint = GhNavy,
                            modifier = Modifier.size(40.dp),
                        )
                        Text(
                            text = "Could Not Load GrowHaz",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Black,
                            color = GhNavy,
                        )
                        Text(
                            text = err,
                            fontSize = 12.sp,
                            color = GhMuted,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(Modifier.height(4.dp))
                        Button(
                            onClick = {
                                loadError = null
                                controller.openUrl(targetUrl)
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = GhPink),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth().height(46.dp),
                        ) {
                            Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Text("  Reload Website", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}
