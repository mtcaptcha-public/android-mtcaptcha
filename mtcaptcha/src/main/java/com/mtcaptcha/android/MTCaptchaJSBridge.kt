package com.mtcaptcha.android

import android.webkit.JavascriptInterface
import org.json.JSONObject

/**
 * Bridge between the MTCaptcha WebView and native Android code.
 */
internal class MTCaptchaJSBridge(
    private val listener: (JSONObject) -> Unit,
) {
    @JavascriptInterface
    fun receiveMessage(jsonData: String) {
        try {
            listener(JSONObject(jsonData))
        } catch (_: Exception) {
            // Ignore malformed messages from the widget.
        }
    }
}
