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
            val json = JSONObject(jsonData)
            val event = json.optString("event")
            if (event.isEmpty()) return
            // status may be absent; callers treat a missing object as empty.
            if (json.has("status") && !json.isNull("status") && json.opt("status") !is JSONObject) {
                return
            }
            listener(json)
        } catch (_: Exception) {
            // Ignore malformed messages from the widget.
        }
    }
}
