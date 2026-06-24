package lab.app.data

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.View
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import java.io.ByteArrayOutputStream
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener

private const val RenderedWebWidth = 1080
private const val RenderedWebHeight = 1920
private const val RenderedWebLoadTimeoutMillis = 20_000L
private const val RenderedWebSettleDelayMillis = 550L
private const val RenderedWebMaxTextChars = 200_000

class RenderedWebToolsClient(
    context: Context,
) {
    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())

    suspend fun read(
        request: WebFetchRequest,
    ): Result<FetchedWebPage> = runCatching {
        require(request.method.isBlank() || request.method.equals("GET", ignoreCase = true)) {
            "Rendered web engine only supports GET navigation."
        }
        withContext(Dispatchers.Main.immediate) {
            renderOnMain(request)
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private suspend fun renderOnMain(
        request: WebFetchRequest,
    ): FetchedWebPage = suspendCancellableCoroutine { continuation ->
        val webView = WebView(appContext)
        var completed = false

        fun finish(result: Result<FetchedWebPage>) {
            if (completed) return
            completed = true
            mainHandler.removeCallbacksAndMessages(webView)
            runCatching {
                webView.stopLoading()
                webView.destroy()
            }
            if (continuation.isActive) {
                result.fold(
                    onSuccess = continuation::resume,
                    onFailure = continuation::resumeWithException,
                )
            }
        }

        val timeout = Runnable {
            if (!completed && continuation.isActive) {
                finish(Result.failure(IllegalStateException("Rendered web load timed out.")))
            }
        }
        mainHandler.postAtTime(timeout, webView, SystemClock.uptimeMillis() + RenderedWebLoadTimeoutMillis)

        continuation.invokeOnCancellation {
            mainHandler.removeCallbacksAndMessages(webView)
            runCatching {
                webView.stopLoading()
                webView.destroy()
            }
        }

        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            cacheMode = WebSettings.LOAD_DEFAULT
            userAgentString = DefaultRenderedWebUserAgent
            loadsImagesAutomatically = true
            blockNetworkImage = false
            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
        }
        webView.setBackgroundColor(android.graphics.Color.WHITE)
        layoutWebView(webView)
        webView.webViewClient = object : WebViewClient() {
            override fun onPageFinished(
                view: WebView,
                url: String,
            ) {
                mainHandler.postAtTime(
                    {
                        if (completed || !continuation.isActive) return@postAtTime
                        extractRenderedPage(
                            webView = view,
                            request = request,
                            finalUrl = url,
                            complete = ::finish,
                        )
                    },
                    webView,
                    SystemClock.uptimeMillis() + RenderedWebSettleDelayMillis,
                )
            }
        }

        val normalizedUrl = request.url.trim().let { raw ->
            if (raw.contains("://")) raw else "https://$raw"
        }
        val headers = request.headers
            .mapKeys { it.key.trim() }
            .filterKeys(String::isNotBlank)
        webView.loadUrl(normalizedUrl, headers)
    }

    private fun extractRenderedPage(
        webView: WebView,
        request: WebFetchRequest,
        finalUrl: String,
        complete: (Result<FetchedWebPage>) -> Unit,
    ) {
        webView.evaluateJavascript(RenderedWebSnapshotScript) { raw ->
            runCatching {
                val jsonText = decodeJavascriptString(raw)
                val snapshot = JSONObject(jsonText)
                val text = snapshot.optString("text")
                    .trim()
                    .truncateAtWordBoundary(request.maxChars.coerceIn(1, RenderedWebMaxTextChars))
                val screenshot = captureWebViewScreenshot(webView)
                complete(
                    Result.success(
                        FetchedWebPage(
                            requestUrl = request.url,
                            finalUrl = snapshot.optString("url").ifBlank { finalUrl },
                            title = snapshot.optString("title"),
                            contentType = snapshot.optString("content_type").ifBlank { "text/html" },
                            statusCode = 200,
                            requestMethod = "GET",
                            markdown = text,
                            wasTruncated = text.length < snapshot.optString("text").trim().length,
                            links = snapshot.optJSONArray("links").toFetchedLinks(),
                            forms = snapshot.optJSONArray("forms").toFetchedForms(),
                            engine = "android_webview",
                            renderedBrowser = true,
                            playwright = false,
                            javascriptExecution = true,
                            screenshotBase64 = screenshot,
                            screenshotMimeType = "image/jpeg",
                        )
                    )
                )
            }.getOrElse { throwable ->
                complete(Result.failure(throwable))
            }
        }
    }

    private fun layoutWebView(webView: WebView) {
        val widthSpec = View.MeasureSpec.makeMeasureSpec(RenderedWebWidth, View.MeasureSpec.EXACTLY)
        val heightSpec = View.MeasureSpec.makeMeasureSpec(RenderedWebHeight, View.MeasureSpec.EXACTLY)
        webView.measure(widthSpec, heightSpec)
        webView.layout(0, 0, RenderedWebWidth, RenderedWebHeight)
    }

    private fun captureWebViewScreenshot(webView: WebView): String {
        layoutWebView(webView)
        val bitmap = Bitmap.createBitmap(RenderedWebWidth, RenderedWebHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        webView.draw(canvas)
        val output = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, 86, output)
        bitmap.recycle()
        return android.util.Base64.encodeToString(output.toByteArray(), android.util.Base64.NO_WRAP)
    }

    private fun decodeJavascriptString(raw: String?): String {
        val value = raw.orEmpty()
        if (value.isBlank() || value == "null") return "{}"
        return runCatching { JSONTokener(value).nextValue() as? String }
            .getOrNull()
            ?: value
    }

    private fun JSONArray?.toFetchedLinks(): List<FetchedWebLink> {
        if (this == null) return emptyList()
        return buildList {
            for (index in 0 until length()) {
                val link = optJSONObject(index) ?: continue
                val url = link.optString("url").trim()
                if (url.isBlank()) continue
                add(
                    FetchedWebLink(
                        index = link.optInt("index", size + 1),
                        text = link.optString("text").trim(),
                        url = url,
                    )
                )
            }
        }
    }

    private fun JSONArray?.toFetchedForms(): List<FetchedWebForm> {
        if (this == null) return emptyList()
        return buildList {
            for (index in 0 until length()) {
                val form = optJSONObject(index) ?: continue
                add(
                    FetchedWebForm(
                        index = form.optInt("index", size + 1),
                        method = form.optString("method").ifBlank { "GET" }.uppercase(),
                        action = form.optString("action"),
                        text = form.optString("text"),
                        inputs = form.optJSONArray("inputs").toFetchedInputs(),
                    )
                )
            }
        }
    }

    private fun JSONArray?.toFetchedInputs(): List<FetchedWebInput> {
        if (this == null) return emptyList()
        return buildList {
            for (index in 0 until length()) {
                val input = optJSONObject(index) ?: continue
                add(
                    FetchedWebInput(
                        index = input.optInt("index", size + 1),
                        name = input.optString("name"),
                        type = input.optString("type").ifBlank { "text" },
                        value = input.optString("value"),
                        label = input.optString("label"),
                        required = input.optBoolean("required", false),
                        options = input.optJSONArray("options").toStringList(),
                    )
                )
            }
        }
    }

    private fun JSONArray?.toStringList(): List<String> {
        if (this == null) return emptyList()
        return buildList {
            for (index in 0 until length()) {
                optString(index).trim().takeIf(String::isNotEmpty)?.let(::add)
            }
        }
    }
}

private const val DefaultRenderedWebUserAgent =
    "Mozilla/5.0 (Linux; Android 15) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0 Mobile Safari/537.36 LabWebView/1.0"

private val RenderedWebSnapshotScript = """
    (function() {
      function clean(value, max) {
        return String(value || '').replace(/\s+/g, ' ').trim().slice(0, max || 200000);
      }
      function labelFor(el) {
        if (!el) return '';
        if (el.id) {
          var labels = document.getElementsByTagName('label');
          for (var index = 0; index < labels.length; index++) {
            if (labels[index].getAttribute('for') === el.id) {
              return clean(labels[index].innerText || labels[index].textContent, 300);
            }
          }
        }
        var wrapped = el.closest('label');
        if (wrapped) return clean(wrapped.innerText || wrapped.textContent, 300);
        return clean(el.getAttribute('aria-label') || el.getAttribute('placeholder') || '', 300);
      }
      var links = Array.prototype.slice.call(document.querySelectorAll('a[href]'), 0, 200).map(function(a, index) {
        return {
          index: index + 1,
          text: clean(a.innerText || a.textContent || a.getAttribute('aria-label') || a.href, 500),
          url: a.href
        };
      });
      var forms = Array.prototype.slice.call(document.forms || [], 0, 50).map(function(form, formIndex) {
        var inputs = Array.prototype.slice.call(form.querySelectorAll('input, textarea, select'), 0, 100).map(function(el, inputIndex) {
          var options = el.tagName && el.tagName.toLowerCase() === 'select'
            ? Array.prototype.slice.call(el.options || [], 0, 100).map(function(option) { return clean(option.text || option.value, 300); })
            : [];
          return {
            index: inputIndex + 1,
            name: el.name || '',
            type: (el.type || el.tagName || 'text').toLowerCase(),
            value: el.value || '',
            label: labelFor(el),
            required: !!el.required,
            options: options
          };
        });
        return {
          index: formIndex + 1,
          method: (form.method || 'GET').toUpperCase(),
          action: form.action || location.href,
          text: clean(form.innerText || form.textContent || '', 1000),
          inputs: inputs
        };
      });
      return JSON.stringify({
        url: location.href,
        title: document.title || '',
        content_type: document.contentType || 'text/html',
        text: clean((document.body && document.body.innerText) || document.documentElement.innerText || '', 200000),
        links: links,
        forms: forms
      });
    })()
""".trimIndent()

private fun String.truncateAtWordBoundary(maxChars: Int): String {
    if (length <= maxChars) return this
    val candidate = substring(0, maxChars)
    val lastBreak = candidate.lastIndexOfAny(charArrayOf(' ', '\n', '\t'))
    val cutoff = if (lastBreak >= maxChars / 2) lastBreak else maxChars
    return candidate.substring(0, cutoff).trimEnd() + "\n\n...[truncated]"
}
