package app.shamelaepub.engine

import android.content.Context
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import androidx.webkit.WebViewAssetLoader
import androidx.webkit.WebViewClientCompat
import app.shamelaepub.net.ShamelaProxy
import java.io.ByteArrayInputStream

/**
 * Serves the engine page and the JS core from assets/web/ on
 * https://appassets.androidplatform.net/, and answers the core's /api/ calls
 * natively (no CORS proxy needed on Android).
 */
class EngineWebViewClient(
    context: Context,
    private val proxy: ShamelaProxy,
    private val onPageError: (String) -> Unit,
) : WebViewClientCompat() {
    // The loader strips the "/web/" prefix before calling the handler, so add it back:
    // https://appassets.androidplatform.net/web/x.js -> assets/web/x.js
    private val assets = WebViewAssetLoader.AssetsPathHandler(context).let { files ->
        WebViewAssetLoader.Builder()
            .addPathHandler("/web/") { path -> files.handle("web/$path") }
            .build()
    }

    override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
        val url = request.url
        if (url.host != WebViewAssetLoader.DEFAULT_DOMAIN) return null
        val path = url.path ?: return null
        if (path.startsWith("/api/")) {
            val res = proxy.handle(path.removePrefix("/api/")) { url.getQueryParameter(it) }
            return WebResourceResponse(
                res.contentType,
                "utf-8",
                res.status,
                reason(res.status),
                mapOf("Cache-Control" to "no-store"),
                ByteArrayInputStream(res.body.toByteArray(Charsets.UTF_8)),
            )
        }
        return assets.shouldInterceptRequest(url)
    }

    override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, errorResponse: WebResourceResponse) {
        if (request.isForMainFrame) onPageError("HTTP ${errorResponse.statusCode}")
    }

    override fun onRenderProcessGone(view: WebView, detail: android.webkit.RenderProcessGoneDetail): Boolean {
        onPageError(if (detail.didCrash()) "renderer crashed" else "renderer killed (out of memory)")
        return true // the service destroys and rebuilds the WebView
    }

    private fun reason(status: Int) = when (status) {
        200 -> "OK"
        400 -> "Bad Request"
        404 -> "Not Found"
        502 -> "Bad Gateway"
        else -> "Error"
    }

    companion object {
        const val ENGINE_URL = "https://${WebViewAssetLoader.DEFAULT_DOMAIN}/web/engine.html"
    }
}
