package com.mtcaptcha.android

import org.json.JSONObject

/**
 * Captcha lifecycle status mirrored from the MTCaptcha JavaScript widget.
 */
data class MTCaptchaState(
    val statusCode: Int = 0,
    val verifiedToken: String? = null,
    val isVerified: Boolean = false,
    val isVisible: Boolean = true,
    val statusDesc: String = "",
    val domID: String? = null,
) {
    companion object {
        fun fromJson(json: JSONObject?): MTCaptchaState {
            if (json == null) return MTCaptchaState()
            return MTCaptchaState(
                statusCode = json.optInt("statusCode", 0),
                verifiedToken = json.optString("verifiedToken", null)
                    ?.takeIf { it.isNotEmpty() && it != "null" },
                isVerified = json.optBoolean("isVerified", false),
                isVisible = json.optBoolean("isVisible", true),
                statusDesc = json.optString("statusDesc", ""),
                domID = json.optString("domID", null)
                    ?.takeIf { it.isNotEmpty() && it != "null" },
            )
        }
    }
}

/**
 * Events posted from the embedded MTCaptcha widget to native code.
 */
sealed class MTCaptchaEvent {
    data class Verified(val state: MTCaptchaState) : MTCaptchaEvent()
    data class Expired(val state: MTCaptchaState) : MTCaptchaEvent()
    data class Error(val state: MTCaptchaState) : MTCaptchaEvent()
}
