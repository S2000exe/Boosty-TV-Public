package ru.slartus.boostbuddy.ui.widgets

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import android.net.http.SslError
import android.os.Build
import android.os.SystemClock
import android.util.Log
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.webkit.CookieManager
import android.webkit.SslErrorHandler
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import okhttp3.OkHttpClient
import okhttp3.Request
import ru.slartus.boostbuddy.data.ktor.USER_AGENT
import ru.slartus.boostbuddy.ui.common.BackHandlerEffect
import ru.slartus.boostbuddy.ui.common.isTvPlatform
import ru.slartus.boostbuddy.ui.common.keyboardAsState
import ru.slartus.boostbuddy.ui.tv.TvDesign

@SuppressLint("SetJavaScriptEnabled")
@Composable
internal actual fun WebView(
    url: String,
    onCookieChange: (String) -> Unit,
    modifier: Modifier,
    onPageStatusChange: (WebPageStatus) -> Unit,
    onExitWebFocus: () -> Unit,
) {
    val tv = isTvPlatform()
    val context = LocalContext.current
    val keyboardOpen by keyboardAsState()
    val cookiesChanged by rememberUpdatedState(onCookieChange)
    val reportStatus by rememberUpdatedState(onPageStatusChange)
    val exitWebFocus by rememberUpdatedState(onExitWebFocus)
    var webViewFocused by remember { mutableStateOf(false) }
    val webViewMajorVersion = remember(context) {
        Regex("""Chrome/(\d+)""").find(WebSettings.getDefaultUserAgent(context))
            ?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
    }
    val webView = remember(context) {
        WebView(context).apply {
            setOnFocusChangeListener { _, hasFocus -> webViewFocused = hasFocus }
            settings.apply {
                javaScriptEnabled = true
                javaScriptCanOpenWindowsAutomatically = true
                domStorageEnabled = true
                setSupportMultipleWindows(true)
                userAgentString = USER_AGENT
            }
            webViewClient = object : WebViewClient() {
                private var mainPageFailed = false

                private fun publishBoostyCookies(url: String?) {
                    val uri = url?.let(Uri::parse) ?: return
                    if (uri.scheme == "https" && uri.host == "boosty.to") {
                        cookiesChanged(CookieManager.getInstance().getCookie(url).orEmpty())
                    }
                }

                override fun onLoadResource(view: WebView?, url: String?) {
                    publishBoostyCookies(url)
                }

                override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
                    mainPageFailed = false
                    reportStatus(WebPageStatus.Loading)
                    publishBoostyCookies(url)
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    publishBoostyCookies(url)
                    if (!mainPageFailed) reportStatus(WebPageStatus.Ready)
                }

                override fun onReceivedSslError(view: WebView?, handler: SslErrorHandler?, error: SslError?) {
                    handler?.cancel()
                    if (error?.url == view?.url) {
                        mainPageFailed = true
                        reportStatus(WebPageStatus.Failed)
                    }
                    Log.w(WV_TAG, "WebView TLS error code=${error?.primaryError}")
                }

                override fun onReceivedError(view: WebView?, request: WebResourceRequest?, error: WebResourceError?) {
                    if (request?.isForMainFrame == true) {
                        mainPageFailed = true
                        reportStatus(WebPageStatus.Failed)
                    }
                    Log.w(WV_TAG, "WebView error code=${error?.errorCode}")
                }

                override fun onReceivedHttpError(view: WebView?, request: WebResourceRequest?, error: WebResourceResponse?) {
                    if (request?.isForMainFrame == true) {
                        mainPageFailed = true
                        reportStatus(WebPageStatus.Failed)
                    }
                }

                override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? =
                    injectPolyfillsIfNeeded(request) ?: super.shouldInterceptRequest(view, request)
            }
        }
    }

    BackHandlerEffect(enabled = !tv && webViewFocused) { webView.clearFocus() }
    Column(modifier) {
        if (webViewMajorVersion in 1..62) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
            ) {
                Text(
                    modifier = Modifier.padding(12.dp),
                    text = "Обновите Android System WebView, чтобы открыть сайт Boosty.",
                    color = MaterialTheme.colorScheme.onErrorContainer,
                )
            }
        }
        if (tv) {
            AndroidView(
                modifier = Modifier.fillMaxWidth().weight(1f),
                factory = { context ->
                    RemoteWebView(context, webView, { keyboardOpen }, { exitWebFocus() }).apply {
                        post { requestFocus() }
                    }
                },
                update = {},
                onRelease = { view ->
                    view.removeView(webView)
                    webView.stopLoading()
                    webView.destroy()
                },
            )
        } else {
            AndroidView(
                modifier = Modifier.fillMaxWidth().weight(1f),
                factory = { webView },
                update = {},
                onRelease = { it.destroy() },
            )
        }
    }
    LaunchedEffect(url, webView) { webView.loadUrl(url) }
}

private class RemoteWebView(
    context: Context,
    private val page: WebView,
    private val keyboardOpen: () -> Boolean,
    private val exitWebFocus: () -> Unit,
) : FrameLayout(context) {
    private val density = resources.displayMetrics.density
    private val pointer = Paint(Paint.ANTI_ALIAS_FLAG)
    private val margin = 14 * density
    private var x = 0f
    private var y = 0f

    init {
        isFocusableInTouchMode = true
        descendantFocusability = FOCUS_AFTER_DESCENDANTS
        setWillNotDraw(false)
        addView(page, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))

    }

    override fun requestChildFocus(child: android.view.View, focused: android.view.View) {
        super.requestChildFocus(child, focused)
        invalidate()
    }

    override fun clearChildFocus(child: android.view.View) {
        super.clearChildFocus(child)
        invalidate()
    }

    override fun onFocusChanged(gainFocus: Boolean, direction: Int, previous: android.graphics.Rect?) {
        super.onFocusChanged(gainFocus, direction, previous)
        invalidate()
    }

    override fun onSizeChanged(width: Int, height: Int, oldWidth: Int, oldHeight: Int) {
        super.onSizeChanged(width, height, oldWidth, oldHeight)
        x = if (oldWidth == 0) width / 2f else x.clampToViewport(width)
        y = if (oldHeight == 0) height / 2f else y.clampToViewport(height)
    }

    override fun dispatchDraw(canvas: Canvas) {
        super.dispatchDraw(canvas)
        if (!hasFocus() || keyboardOpen()) return
        pointer.color = Color.BLACK
        canvas.drawCircle(x, y, 12 * density, pointer)
        pointer.color = Color.WHITE
        canvas.drawCircle(x, y, 10 * density, pointer)
        pointer.color = TvDesign.accent.toArgb()
        canvas.drawCircle(x, y, 5 * density, pointer)
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (keyboardOpen()) return super.dispatchKeyEvent(event)
        val code = event.keyCode
        if (code == KeyEvent.KEYCODE_DPAD_CENTER ||
            code == KeyEvent.KEYCODE_ENTER || code == KeyEvent.KEYCODE_NUMPAD_ENTER
        ) {
            if (event.action == KeyEvent.ACTION_UP && !event.isCanceled) clickPage()
            return true
        }
        if (code !in KeyEvent.KEYCODE_DPAD_UP..KeyEvent.KEYCODE_DPAD_RIGHT) {
            return super.dispatchKeyEvent(event)
        }
        if (event.action != KeyEvent.ACTION_DOWN) return true
        val step = (if (event.repeatCount >= 4) 54 else 18) * density
        when (code) {
            KeyEvent.KEYCODE_DPAD_UP -> {
                if (y <= margin) {
                    if (page.canScrollVertically(-1)) page.scrollBy(0, -step.toInt())
                    else if (event.repeatCount == 0) exitWebFocus()
                }
                y = (y - step).clampToViewport(height)
            }
            KeyEvent.KEYCODE_DPAD_DOWN -> {
                if (y >= height - margin) page.scrollBy(0, step.toInt())
                y = (y + step).clampToViewport(height)
            }
            KeyEvent.KEYCODE_DPAD_LEFT -> {
                if (x <= margin) page.scrollBy(-step.toInt(), 0)
                x = (x - step).clampToViewport(width)
            }
            KeyEvent.KEYCODE_DPAD_RIGHT -> {
                if (x >= width - margin) page.scrollBy(step.toInt(), 0)
                x = (x + step).clampToViewport(width)
            }
        }
        invalidate()
        return true
    }

    private fun Float.clampToViewport(size: Int): Float =
        if (size <= 2 * margin) size / 2f else coerceIn(margin, size - margin)

    private fun clickPage() {
        val time = SystemClock.uptimeMillis()
        for (action in CLICK_ACTIONS) {
            val event = MotionEvent.obtain(time, SystemClock.uptimeMillis(), action, x, y, 0)
            event.source = InputDevice.SOURCE_TOUCHSCREEN
            try {
                page.dispatchTouchEvent(event)
            } finally {
                event.recycle()
            }
        }
    }

    private companion object {
        val CLICK_ACTIONS = intArrayOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)
    }
}

// Перехватываем HTML-документы и инжектируем полифиллы в <head>
// ПЕРЕД любыми скриптами страницы. Работает только на Android 7 (API ≤ 25),
// где Chromium не поддерживает globalThis, queueMicrotask и др.
// Возвращает null, если перехват не нужен — вызывающий должен делегировать super.
private fun injectPolyfillsIfNeeded(request: WebResourceRequest?): WebResourceResponse? {
    if (Build.VERSION.SDK_INT > Build.VERSION_CODES.N_MR1) return null
    val accept = request?.requestHeaders?.get("Accept") ?: ""
    if (!accept.contains("text/html")) return null
    val uri = request?.url ?: return null
    if (uri.scheme != "https" || uri.host != "boosty.to" || request.method != "GET") return null
    val urlString = uri.toString()
    return try {
        val okRequest = Request.Builder()
            .url(urlString)
            .also { builder ->
                request.requestHeaders.forEach { (k, v) -> builder.header(k, v) }
                val cookies = CookieManager.getInstance().getCookie(urlString)
                if (!cookies.isNullOrEmpty()) builder.header("Cookie", cookies)
            }
            .build()
        val response = polyfillOkHttpClient.newCall(okRequest).execute()
        if (!response.isSuccessful) {
            Log.w(
                WV_TAG,
                "injectPolyfillsIfNeeded non-2xx (${response.code}), falling back to WebView"
            )
            return null
        }
        val body = response.body ?: return null
        val rawContentType = response.header("Content-Type") ?: "text/html"
        val mimeType = rawContentType.split(";").first().trim()
        val charset = rawContentType.split("charset=").getOrNull(1)?.trim() ?: "utf-8"
        // Chrome 53 не поддерживает type="module" → скрипт игнорируется.
        // Убираем атрибут чтобы скрипт загрузился как обычный defer-скрипт.
        // Помогает Chrome 63+ (dynamic import поддерживается).
        var html = body.string()
        html = html.replace(Regex("""\s*type="module""""), "")
        val headMatch = Regex("<head[^>]*>").find(html)
        val modified = if (headMatch != null) {
            html.substring(0, headMatch.range.last + 1) +
                    android7Polyfill +
                    html.substring(headMatch.range.last + 1)
        } else html
        WebResourceResponse(mimeType, charset, modified.byteInputStream(Charsets.UTF_8))
    } catch (e: Exception) {
        Log.e(WV_TAG, "Legacy WebView load failed: ${e.javaClass.simpleName}")
        null
    }
}

private const val WV_TAG = "BoostWebView"
private val polyfillOkHttpClient: OkHttpClient by lazy {
    OkHttpClient.Builder().followRedirects(false).build()
}

// Полифилл для Android 7 (Chromium < 71): globalThis, queueMicrotask, Promise.allSettled
private val android7Polyfill = """<script>""" +
        """(function(){""" +
        """if(typeof globalThis==='undefined'){globalThis=window;}""" +
        """if(typeof queueMicrotask==='undefined'){queueMicrotask=function(f){Promise.resolve().then(f);};}""" +
        """if(!Promise.allSettled){Promise.allSettled=function(ps){return Promise.all(ps.map(function(p){return Promise.resolve(p).then(function(v){return{status:'fulfilled',value:v};},function(e){return{status:'rejected',reason:e};});}));};}""" +
        """if(!Object.fromEntries){Object.fromEntries=function(it){var o={};for(var e of it){o[e[0]]=e[1];}return o;};}""" +
        """})();""" +
        """</script>"""