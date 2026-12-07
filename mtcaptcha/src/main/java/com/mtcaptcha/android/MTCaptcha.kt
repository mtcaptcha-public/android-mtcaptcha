package com.mtcaptcha.android

import android.annotation.SuppressLint
import android.app.Activity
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
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import org.json.JSONObject

/**
 * Main entry point for the MTCaptcha Android SDK.
 *
 * Each instance manages a [WebView] that renders the MTCaptcha widget and exposes
 * verified / expired / error callbacks.
 */
class MTCaptcha(
    context: Context,
    private val configuration: MTCaptchaConfiguration,
) {
    var onVerified: ((MTCaptchaState) -> Unit)? = null
    var onExpired: ((MTCaptchaState) -> Unit)? = null
    var onError: ((MTCaptchaState) -> Unit)? = null

    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private var verifiedToken: String? = null
    private var lastState: MTCaptchaState = MTCaptchaState()
    private var destroyed = false
    private var networkErrorReported = false
    private var networkCallback: ConnectivityManager.NetworkCallback? = null

    @SuppressLint("SetJavaScriptEnabled")
    private val webView: WebView = WebView(context).apply {
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        setBackgroundColor(0x00000000)
        isVerticalScrollBarEnabled = false
        isHorizontalScrollBarEnabled = false

        webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(
                view: WebView?,
                request: WebResourceRequest?,
            ): Boolean {
                val url = request?.url?.toString() ?: return false
                if (url.startsWith("http://") || url.startsWith("https://")) {
                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
                    if (context !is Activity) {
                        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    context.startActivity(intent)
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
                    handleResourceError(request.url, error.errorCode)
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
                handleResourceError(failingUrl?.let(Uri::parse), errorCode)
            }
        }

        webChromeClient = WebChromeClient()
        settings.userAgentString =
            "${BuildConfig.SDK_NAME}/${BuildConfig.SDK_VERSION} ${settings.userAgentString}"

        layoutParams = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT,
        )
    }

    private val bridge = MTCaptchaJSBridge { json ->
        mainHandler.post { handleMessage(json) }
    }

    /**
     * Android [View] to add to your layout or wrap with Compose `AndroidView`.
     */
    val view: View

    init {
        webView.addJavascriptInterface(bridge, "MTCaptchaAndroid")

        val heightPx = TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            configuration.resolvedHeightDp.toFloat(),
            context.resources.displayMetrics,
        ).toInt()

        view = FrameLayout(context).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                heightPx,
            )
            addView(webView)
        }

        watchNetwork()
        // Posted so the caller can attach onError before the first load result arrives.
        mainHandler.post { if (!destroyed) loadWidget() }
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
        loadWidget()
    }

    /** Tears down the WebView. The handle is unusable afterward. */
    fun destroy() {
        if (destroyed) return
        destroyed = true
        onVerified = null
        onExpired = null
        onError = null
        stopWatchingNetwork()
        view.visibility = View.GONE
        webView.removeJavascriptInterface("MTCaptchaAndroid")
        webView.stopLoading()
        webView.destroy()
    }

    private fun loadWidget() {
        if (!isNetworkAvailable()) {
            reportNetworkError()
            return
        }
        networkErrorReported = false
        val html = MTCaptchaHTMLBuilder.makeHtml(configuration)
        webView.loadDataWithBaseURL(
            configuration.domainName,
            html,
            "text/html",
            "UTF-8",
            null,
        )
    }

    private fun handleResourceError(url: Uri?, errorCode: Int) {
        val host = url?.host ?: return
        if (!host.endsWith("mtcaptcha.com")) return
        if (errorCode !in NETWORK_ERROR_CODES) return
        mainHandler.post { reportNetworkError() }
    }

    private fun isConnectionFailure(statusDesc: String): Boolean {
        val text = statusDesc.lowercase()
        return "internet" in text || "network" in text || "connection" in text || "web service" in text
    }

    private fun reportNetworkError() {
        if (destroyed || networkErrorReported) return
        networkErrorReported = true
        val state = MTCaptchaState(statusDesc = CONNECTION_ERROR_MESSAGE)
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
                mainHandler.post { networkErrorReported = false }
            }
        }
        networkCallback = callback
        manager.registerDefaultNetworkCallback(callback)
    }

    private fun stopWatchingNetwork() {
        val callback = networkCallback ?: return
        networkCallback = null
        val manager = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        manager.unregisterNetworkCallback(callback)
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
        val state = MTCaptchaState.fromJson(json.optJSONObject("status"))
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
                if (!isNetworkAvailable() || isConnectionFailure(state.statusDesc)) {
                    reportNetworkError()
                } else {
                    onError?.invoke(state)
                }
            }
        }
    }

    companion object {
        const val VERSION = BuildConfig.SDK_VERSION

        /** Shown when the widget cannot reach MTCaptcha because the device is offline. */
        const val CONNECTION_ERROR_MESSAGE =
            "Failed to reach web service, Please check your internet connection and try again"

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
