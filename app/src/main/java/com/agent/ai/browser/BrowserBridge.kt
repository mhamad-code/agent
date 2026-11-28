package com.agent.ai.browser

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.webkit.WebView
import java.io.File
import java.io.FileOutputStream
import java.lang.ref.WeakReference
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/**
 * The one place the agent touches the browser. Everything runs on the WebView that the
 * browser screen owns; when the screen is closed the agent is told so instead of failing
 * silently. Password fields and cookies are never read.
 */
object BrowserBridge {

    data class ConsoleLine(val level: String, val message: String, val source: String, val at: Long)

    data class NetworkLine(val url: String, val method: String, val failed: Boolean, val at: Long)

    private var view: WeakReference<WebView>? = null

    private val _console = MutableStateFlow<List<ConsoleLine>>(emptyList())
    val console: StateFlow<List<ConsoleLine>> = _console.asStateFlow()

    private val _network = MutableStateFlow<List<NetworkLine>>(emptyList())
    val network: StateFlow<List<NetworkLine>> = _network.asStateFlow()

    private val _browsing = MutableStateFlow(false)
    val browsing: StateFlow<Boolean> = _browsing.asStateFlow()

    private val stopped = AtomicBoolean(false)

    var lastUrl: String? = null
    var lastTitle: String? = null

    fun attach(webView: WebView) {
        view = WeakReference(webView)
    }

    fun detach(webView: WebView) {
        if (view?.get() === webView) view = null
    }

    fun available(): Boolean = view?.get() != null

    fun logConsole(level: String, message: String, source: String) {
        _console.value = (_console.value + ConsoleLine(level, message, source, System.currentTimeMillis()))
            .takeLast(120)
    }

    fun logNetwork(url: String, method: String, failed: Boolean) {
        _network.value = (_network.value + NetworkLine(url, method, failed, System.currentTimeMillis()))
            .takeLast(120)
    }

    fun clearLogs() {
        _console.value = emptyList()
        _network.value = emptyList()
    }

    fun startBrowsing() {
        stopped.set(false)
        _browsing.value = true
    }

    fun stop() {
        stopped.set(true)
        _browsing.value = false
    }

    private fun stoppedNow(): Boolean = stopped.get()

    private suspend fun evaluate(script: String): String {
        val webView = view?.get() ?: return ""
        return withContext(Dispatchers.Main) {
            suspendCancellableCoroutine { continuation ->
                runCatching {
                    webView.evaluateJavascript(script) { value -> continuation.resume(value.orEmpty()) }
                }.onFailure { continuation.resume("") }
            }
        }
    }

    /** JSON quoted values arrive as `"text"`; this strips the quotes and the escapes. */
    private fun unquote(value: String): String {
        val trimmed = value.trim()
        if (!trimmed.startsWith("\"")) return trimmed
        return runCatching {
            org.json.JSONTokener(trimmed).nextValue() as? String ?: trimmed
        }.getOrDefault(trimmed)
    }

    suspend fun open(url: String): String {
        val webView = view?.get() ?: return "The browser is not open. Ask the user to open the Browser screen."
        startBrowsing()
        withContext(Dispatchers.Main) { webView.loadUrl(url) }
        lastUrl = url
        val loaded = withTimeoutOrNull(20_000) {
            while (withContext(Dispatchers.Main) { webView.progress } < 100) {
                kotlinx.coroutines.delay(250)
            }
            true
        }
        return if (loaded == true) "Opened $url" else "Loading $url took longer than 20 seconds."
    }

    suspend fun pageText(): String {
        if (!available()) return "The browser is not open."
        val script = """
            (function(){
              var text = (document.body ? document.body.innerText : '') || '';
              return JSON.stringify(text.slice(0, 20000));
            })()
        """.trimIndent()
        return unquote(evaluate(script))
    }

    suspend fun outline(): String {
        if (!available()) return "The browser is not open."
        val script = """
            (function(){
              var parts = [];
              var nodes = document.querySelectorAll('h1,h2,h3,a[href],button');
              for (var i = 0; i < nodes.length && parts.length < 60; i++) {
                var node = nodes[i];
                var label = (node.innerText || node.getAttribute('aria-label') || '').trim().replace(/\s+/g,' ');
                if (!label) continue;
                parts.push(node.tagName.toLowerCase() + ': ' + label.slice(0, 120));
              }
              return JSON.stringify(parts.join('\n'));
            })()
        """.trimIndent()
        return unquote(evaluate(script))
    }

    suspend fun click(selector: String): String {
        if (!available()) return "The browser is not open."
        if (stoppedNow()) return "Stopped by the user."
        val script = """
            (function(){
              var el = document.querySelector(${quote(selector)});
              if (!el) return JSON.stringify('No element matches the selector.');
              if (el.type === 'password') return JSON.stringify('Password fields are off limits.');
              el.scrollIntoView({block:'center'});
              el.click();
              return JSON.stringify('Clicked ' + el.tagName.toLowerCase());
            })()
        """.trimIndent()
        return unquote(evaluate(script))
    }

    suspend fun type(selector: String, text: String): String {
        if (!available()) return "The browser is not open."
        if (stoppedNow()) return "Stopped by the user."
        val script = """
            (function(){
              var el = document.querySelector(${quote(selector)});
              if (!el) return JSON.stringify('No element matches the selector.');
              if (el.type === 'password') return JSON.stringify('Password fields are off limits.');
              el.focus();
              el.value = ${quote(text)};
              el.dispatchEvent(new Event('input', {bubbles:true}));
              el.dispatchEvent(new Event('change', {bubbles:true}));
              return JSON.stringify('Typed into ' + el.tagName.toLowerCase());
            })()
        """.trimIndent()
        return unquote(evaluate(script))
    }

    suspend fun scroll(deltaY: Int): String {
        if (!available()) return "The browser is not open."
        val script = "window.scrollBy(0, ${deltaY}); JSON.stringify('Scrolled to ' + window.scrollY);"
        return unquote(evaluate(script))
    }

    suspend fun reload(): String {
        val webView = view?.get() ?: return "The browser is not open."
        withContext(Dispatchers.Main) { webView.reload() }
        return "Reloaded ${lastUrl.orEmpty()}"
    }

    suspend fun waitFor(selector: String, timeoutMs: Long = 10_000): String {
        if (!available()) return "The browser is not open."
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            val found = unquote(
                evaluate("(function(){return JSON.stringify(!!document.querySelector(${quote(selector)}));})()")
            )
            if (found == "true") return "The element appeared."
            kotlinx.coroutines.delay(400)
        }
        return "The element did not appear in ${timeoutMs / 1000} seconds."
    }

    /** Custom JavaScript, after the user approved it. */
    suspend fun runScript(script: String): String {
        if (!available()) return "The browser is not open."
        return unquote(evaluate(script)).take(4_000)
    }

    /** A screenshot of what is on screen, saved inside the app so the agent can name it. */
    suspend fun screenshot(context: Context): File? {
        val webView = view?.get() ?: return null
        val bitmap = withContext(Dispatchers.Main) {
            runCatching {
                val shot = Bitmap.createBitmap(
                    webView.width.coerceAtLeast(1),
                    webView.height.coerceAtLeast(1),
                    Bitmap.Config.ARGB_8888,
                )
                webView.draw(Canvas(shot))
                shot
            }.getOrNull()
        } ?: return null
        return withContext(Dispatchers.IO) {
            runCatching {
                val dir = File(context.filesDir, "screenshots").apply { mkdirs() }
                val file = File(dir, "page-${System.currentTimeMillis()}.png")
                FileOutputStream(file).use { output ->
                    bitmap.compress(Bitmap.CompressFormat.PNG, 90, output)
                }
                file
            }.getOrNull()
        }
    }

    private fun quote(value: String): String = org.json.JSONObject.quote(value)
}
