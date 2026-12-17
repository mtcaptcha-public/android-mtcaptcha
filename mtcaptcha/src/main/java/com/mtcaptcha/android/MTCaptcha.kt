package com.mtcaptcha.android

import android.annotation.SuppressLint
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.View
import android.view.ViewGroup
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import org.json.JSONObject
import java.util.Collections

/**
 * Main entry point for the MTCaptcha Android SDK.
 *
 * Each instance manages a [WebView] that renders the MTCaptcha widget and exposes
 * verified / expired / error callbacks.
 *
 * Call [destroy] when the host screen goes away. When [context] is a [LifecycleOwner],
 * the widget also tears itself down on `ON_DESTROY`.
 */
class MTCaptcha(
    context: Context,
    private val configuration: MTCaptchaConfiguration,
) {
    var onVerified: ((MTCaptchaState) -> Unit)? = null
    var onExpired: ((MTCaptchaState) -> Unit)? = null
    var onError: ((MTCaptchaState) -> Unit)? = null

    private val appContext = context.applicationContext
    private val hostContext = context
    private val mainHandler = Handler(Looper.getMainLooper())
    private var verifiedToken: String? = null
    private var lastState: MTCaptchaState = MTCaptchaState()
    private var destroyed = false
    private var networkErrorReported = false
    private var loadFailed = false
    private var primaryScriptFailed = false
    private var backupScriptFailed = false
    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    private var lifecycleOwner: LifecycleOwner? = null
    private var lifecycleObserver: DefaultLifecycleObserver? = null
    private var usesWebMessageListener = false
    private var webView: WebView? = null

    private val bridge = MTCaptchaJSBridge { json ->
        mainHandler.post { handleMessage(json) }
    }

    private val webMessageListener = WebViewCompat.WebMessageListener { _, message, _, _, _ ->
        val data = message.data ?: return@WebMessageListener
        bridge.receiveMessage(data)
    }

    /**
     * Android [View] to add to your layout or wrap with Compose `AndroidView`.
     */
    val view: View

    init {
        val heightPx = TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            configuration.resolvedHeightDp.toFloat(),
            context.resources.displayMetrics,
        ).toInt()

        val container = FrameLayout(context).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                heightPx,
            )
        }
        view = container

        try {
            val created = createConfiguredWebView()
            webView = created
            container.addView(created)
            attachBridge(created)
            watchNetwork()
            attachLifecycle(context)
            // Posted so the caller can attach onError before the first load result arrives.
            mainHandler.post { if (!destroyed) loadWidget() }
        } catch (error: Throwable) {
            mainHandler.post {
                reportError(
                    MTCaptchaState(
                        statusCode = ERROR_WEBVIEW_UNAVAILABLE,
                        statusDesc = "WebView unavailable: ${error.message ?: error.javaClass.simpleName}",
                    ),
                )
            }
        }
    }

    /** Preferred height for the widget container in dp. */
    val preferredHeightDp: Int
        get() = configuration.resolvedHeightDp

    /** Current verified token, or `null` when not verified. */
    fun getVerifiedToken(): String? = verifiedToken

    /** Latest captcha state received from the widget. */
    fun getStatus(): MTCaptchaState = lastState

    /** Reloads the widget and clears the current token. */
    fun reset() {
        if (destroyed) return
        verifiedToken = null
        lastState = MTCaptchaState()
        networkErrorReported = false
        loadFailed = false
        primaryScriptFailed = false
        backupScriptFailed = false
        loadWidget()
    }

    /** Tears down the WebView. The handle is unusable afterward. */
    fun destroy() {
        if (destroyed) return
        destroyed = true
        onVerified = null
        onExpired = null
        onError = null
        detachLifecycle()
        stopWatchingNetwork()
        view.visibility = View.GONE
        destroyWebView()
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun createConfiguredWebView(): WebView {
        return WebView(hostContext).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            setBackgroundColor(0x00000000)
            isVerticalScrollBarEnabled = false
            isHorizontalScrollBarEnabled = false
            webViewClient = createWebViewClient()
            webChromeClient = WebChromeClient()
            settings.userAgentString =
                "${BuildConfig.SDK_NAME}/${BuildConfig.SDK_VERSION} ${settings.userAgentString}"
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
        }
    }

    private fun createWebViewClient(): WebViewClient {
        return object : WebViewClient() {
            override fun shouldOverrideUrlLoading(
                view: WebView?,
                request: WebResourceRequest?,
            ): Boolean {
                val url = request?.url?.toString() ?: return false
                if (url.startsWith("http://") || url.startsWith("https://")) {
                    openExternalUrl(url)
                    return true
                }
                return false
            }

            override fun onReceivedError(
                view: WebView,
                request: WebResourceRequest,
                error: WebResourceError,
            ) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    handleResourceError(
                        url = request.url,
                        errorCode = error.errorCode,
                        isForMainFrame = request.isForMainFrame,
                    )
                }
            }

            @Deprecated("Deprecated in Java")
            override fun onReceivedError(
                view: WebView?,
                errorCode: Int,
                description: String?,
                failingUrl: String?,
            ) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) return
                handleResourceError(
                    url = failingUrl?.let(Uri::parse),
                    errorCode = errorCode,
                    isForMainFrame = true,
                )
            }

            override fun onRenderProcessGone(
                view: WebView?,
                detail: RenderProcessGoneDetail?,
            ): Boolean {
                mainHandler.post {
                    if (destroyed) return@post
                    recreateWebViewAfterCrash()
                }
                return true
            }
        }
    }

    private fun attachBridge(target: WebView) {
        val allowedOrigins = allowedMessageOrigins()
        if (
            WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER) &&
            allowedOrigins.isNotEmpty()
        ) {
            WebViewCompat.addWebMessageListener(
                target,
                WEB_MESSAGE_BRIDGE_NAME,
                allowedOrigins,
                webMessageListener,
            )
            usesWebMessageListener = true
        } else {
            target.addJavascriptInterface(bridge, LEGACY_BRIDGE_NAME)
            usesWebMessageListener = false
        }
    }

    private fun detachBridge(target: WebView) {
        if (usesWebMessageListener &&
            WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)
        ) {
            WebViewCompat.removeWebMessageListener(target, WEB_MESSAGE_BRIDGE_NAME)
        } else {
            target.removeJavascriptInterface(LEGACY_BRIDGE_NAME)
        }
    }

    private fun allowedMessageOrigins(): Set<String> {
        val origins = linkedSetOf<String>()
        normalizeOrigin(configuration.domainName)?.let(origins::add)
        origins.add("https://service.mtcaptcha.com")
        origins.add("https://service2.mtcaptcha.com")
        origins.add("https://www.mtcaptcha.com")
        origins.add("https://mtcaptcha.com")
        return Collections.unmodifiableSet(origins)
    }

    private fun normalizeOrigin(value: String): String? {
        return try {
            val uri = Uri.parse(value.trim())
            val scheme = uri.scheme?.lowercase() ?: return null
            val host = uri.host?.lowercase() ?: return null
            if (scheme != "http" && scheme != "https") return null
            val port = uri.port
            if (port != -1 && port != uri.portForScheme()) {
                "$scheme://$host:$port"
            } else {
                "$scheme://$host"
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun Uri.portForScheme(): Int {
        return when (scheme?.lowercase()) {
            "http" -> 80
            "https" -> 443
            else -> -1
        }
    }

    private fun openExternalUrl(url: String) {
        try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
            if (hostContext !is Activity) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            hostContext.startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            // No browser available (kiosk, work profile, TV). Ignore.
        } catch (_: Exception) {
            // Ignore unexpected activity launch failures from the host.
        }
    }

    private fun loadWidget() {
        val target = webView
        if (destroyed || target == null) return
        if (!isNetworkAvailable()) {
            reportNetworkError()
            return
        }
        networkErrorReported = false
        loadFailed = false
        primaryScriptFailed = false
        backupScriptFailed = false
        val html = try {
            MTCaptchaHTMLBuilder.makeHtml(configuration)
        } catch (error: IllegalArgumentException) {
            reportError(
                MTCaptchaState(
                    statusCode = ERROR_INVALID_CONFIG,
                    statusDesc = error.message ?: "Invalid captcha configuration",
                ),
            )
            return
        }
        target.loadDataWithBaseURL(
            configuration.domainName,
            html,
            "text/html",
            "UTF-8",
            null,
        )
    }

    private fun handleResourceError(url: Uri?, errorCode: Int, isForMainFrame: Boolean) {
        if (errorCode !in NETWORK_ERROR_CODES) return
        if (isForMainFrame) {
            mainHandler.post { reportNetworkError() }
            return
        }

        val host = url?.host ?: return
        if (!isMtcaptchaHost(host)) return

        val path = url.path.orEmpty()
        mainHandler.post {
            when {
                path.contains("mtcaptcha.min.js") -> {
                    primaryScriptFailed = true
                    if (backupScriptFailed) reportNetworkError()
                }
                path.contains("mtcaptcha2.min.js") -> {
                    backupScriptFailed = true
                    if (primaryScriptFailed) reportNetworkError()
                }
            }
        }
    }

    private fun isMtcaptchaHost(host: String): Boolean {
        val normalized = host.lowercase()
        return normalized == "mtcaptcha.com" || normalized.endsWith(".mtcaptcha.com")
    }

    private fun reportNetworkError() {
        if (destroyed || networkErrorReported) return
        networkErrorReported = true
        loadFailed = true
        verifiedToken = null
        val state = MTCaptchaState(
            statusCode = ERROR_NETWORK,
            statusDesc = CONNECTION_ERROR_MESSAGE,
            isVerified = false,
        )
        lastState = state
        onError?.invoke(state)
    }

    private fun reportError(state: MTCaptchaState) {
        if (destroyed) return
        if (!state.isVerified) {
            verifiedToken = null
        } else {
            verifiedToken = state.verifiedToken
        }
        lastState = state
        onError?.invoke(state)
    }

    private fun watchNetwork() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return
        val manager = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onLost(network: Network) {
                mainHandler.post {
                    if (!isNetworkAvailable()) reportNetworkError()
                }
            }

            override fun onAvailable(network: Network) {
                mainHandler.post {
                    if (destroyed) return@post
                    if (loadFailed || networkErrorReported) {
                        networkErrorReported = false
                        loadWidget()
                    }
                }
            }
        }
        networkCallback = callback
        try {
            manager.registerDefaultNetworkCallback(callback)
        } catch (_: SecurityException) {
            networkCallback = null
        } catch (_: RuntimeException) {
            // TooManyRequestsException on API 31+, or other register failures.
            networkCallback = null
        }
    }

    private fun stopWatchingNetwork() {
        val callback = networkCallback ?: return
        networkCallback = null
        val manager = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        try {
            manager.unregisterNetworkCallback(callback)
        } catch (_: Exception) {
            // Already unregistered or callback was never accepted by the system.
        }
    }

    private fun attachLifecycle(context: Context) {
        val owner = context as? LifecycleOwner ?: return
        val observer = object : DefaultLifecycleObserver {
            override fun onDestroy(owner: LifecycleOwner) {
                destroy()
            }
        }
        lifecycleOwner = owner
        lifecycleObserver = observer
        owner.lifecycle.addObserver(observer)
    }

    private fun detachLifecycle() {
        val owner = lifecycleOwner
        val observer = lifecycleObserver
        lifecycleOwner = null
        lifecycleObserver = null
        if (owner != null && observer != null) {
            owner.lifecycle.removeObserver(observer)
        }
    }

    private fun isNetworkAvailable(): Boolean {
        val manager = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            val network = manager.activeNetwork ?: return false
            val capabilities = manager.getNetworkCapabilities(network) ?: return false
            return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        }
        @Suppress("DEPRECATION")
        val info = manager.activeNetworkInfo
        @Suppress("DEPRECATION")
        return info != null && info.isConnected
    }

    private fun handleMessage(json: JSONObject) {
        if (destroyed) return
        val eventName = json.optString("event")
        if (eventName !in ALLOWED_EVENTS) return
        val statusJson = json.optJSONObject("status") ?: JSONObject()
        val state = MTCaptchaState.fromJson(statusJson)
        lastState = state

        when (eventName) {
            "verified" -> {
                verifiedToken = state.verifiedToken
                onVerified?.invoke(state)
            }
            "expired" -> {
                verifiedToken = null
                onExpired?.invoke(state)
            }
            "error" -> {
                if (!isNetworkAvailable()) {
                    reportNetworkError()
                } else {
                    reportError(state)
                }
            }
        }
    }

    private fun recreateWebViewAfterCrash() {
        if (destroyed) return
        val container = view as? ViewGroup ?: return
        destroyWebView()
        try {
            val created = createConfiguredWebView()
            webView = created
            container.addView(created)
            attachBridge(created)
            reportError(
                MTCaptchaState(
                    statusCode = ERROR_RENDER_PROCESS_GONE,
                    statusDesc = "WebView renderer process crashed",
                    isVerified = false,
                ),
            )
            loadWidget()
        } catch (error: Throwable) {
            reportError(
                MTCaptchaState(
                    statusCode = ERROR_WEBVIEW_UNAVAILABLE,
                    statusDesc = "WebView unavailable: ${error.message ?: error.javaClass.simpleName}",
                    isVerified = false,
                ),
            )
        }
    }

    private fun destroyWebView() {
        val target = webView ?: return
        webView = null
        try {
            detachBridge(target)
        } catch (_: Exception) {
            // Bridge may already be gone after a renderer crash.
        }
        (target.parent as? ViewGroup)?.removeView(target)
        target.stopLoading()
        try {
            target.destroy()
        } catch (_: Exception) {
            // WebView may already be destroyed after a renderer crash.
        }
    }

    companion object {
        const val VERSION = BuildConfig.SDK_VERSION

        /** Shown when the widget cannot reach MTCaptcha because the device is offline. */
        const val CONNECTION_ERROR_MESSAGE =
            "Failed to reach web service, Please check your internet connection and try again"

        internal const val WEB_MESSAGE_BRIDGE_NAME = "mtCaptchaBridge"
        internal const val LEGACY_BRIDGE_NAME = "MTCaptchaAndroid"

        const val ERROR_NETWORK = -100
        const val ERROR_INVALID_CONFIG = -101
        const val ERROR_RENDER_PROCESS_GONE = -102
        const val ERROR_WEBVIEW_UNAVAILABLE = -103

        private val ALLOWED_EVENTS = setOf("verified", "expired", "error")

        private val NETWORK_ERROR_CODES = setOf(
            WebViewClient.ERROR_HOST_LOOKUP,
            WebViewClient.ERROR_CONNECT,
            WebViewClient.ERROR_IO,
            WebViewClient.ERROR_TIMEOUT,
            WebViewClient.ERROR_PROXY_AUTHENTICATION,
        )
    }
}

/**
 * Optional factory matching a multi-widget SDK style.
 */
class MTCaptchaSDK(private val context: Context) {
    fun createWidget(configuration: MTCaptchaConfiguration): MTCaptcha {
        return MTCaptcha(context, configuration)
    }

    fun createWidget(siteKey: String, domainName: String): MTCaptcha {
        return MTCaptcha(
            context,
            MTCaptchaConfiguration(siteKey = siteKey, domainName = domainName),
        )
    }
}
