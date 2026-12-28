package pl.przepisy.app

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONTokener
import kotlin.coroutines.resume

@SuppressLint("SetJavaScriptEnabled")
internal suspend fun renderRecipePage(context: Context, url: String): Pair<String, String>? =
    withContext(Dispatchers.Main) {
        withTimeoutOrNull(18_000) {
            suspendCancellableCoroutine { continuation ->
                val view = WebView(context)
                val handler = Handler(Looper.getMainLooper())
                var finished = false
                fun dispose() {
                    if (finished) return
                    finished = true
                    handler.removeCallbacksAndMessages(null)
                    view.stopLoading()
                    view.destroy()
                }
                view.settings.apply {
                    javaScriptEnabled = true
                    domStorageEnabled = true
                    allowFileAccess = false
                    allowContentAccess = false
                    blockNetworkImage = true
                    mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                }
                view.webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
                        request.isForMainFrame && request.url.scheme != "https"
                    override fun onPageFinished(webView: WebView, loaded: String) {
                        if (finished) return
                        handler.removeCallbacksAndMessages(null)
                        handler.postDelayed({
                            if (!finished && continuation.isActive && loaded.startsWith("https://")) {
                                webView.evaluateJavascript("(function(){return document.documentElement.outerHTML.slice(0,8000000);})()") { encoded ->
                                    if (continuation.isActive && !finished) {
                                        val result = runCatching { JSONTokener(encoded).nextValue() as? String }.getOrNull()
                                        dispose()
                                        continuation.resume(result?.let { it to loaded })
                                    }
                                }
                            }
                        }, 2400)
                    }
                }
                continuation.invokeOnCancellation { Handler(Looper.getMainLooper()).post { dispose() } }
                view.loadUrl(url)
            }
        }
    }
