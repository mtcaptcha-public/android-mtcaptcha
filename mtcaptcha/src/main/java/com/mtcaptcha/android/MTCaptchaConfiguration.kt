package com.mtcaptcha.android

/**
 * Configuration for the MTCaptcha Android widget.
 *
 * @property siteKey Site key from the MTCaptcha Admin Console.
 * @property domainName Fully qualified domain configured for the site (WebView base URL),
 * for example `https://www.example.com`.
 * @property lang Active language code, for example `en`, `fr`, or `ta`.
 * @property theme Preset widget theme.
 * @property action Action tag stored with the token.
 * @property widgetSize `mini` or `standard`.
 * @property enableTestMode Test key from the Admin Console.
 * @property customLangTextJSON JSON object string for label overrides.
 * @property customStyleJSON JSON object string for style overrides.
 * @property widgetOptions Extra widget settings copied straight into `mtcaptchaConfig`.
 * Keys use the JavaScript option names (`customAccessibilityText`, `customFonts`, and any
 * option added later). Nested maps and lists are serialized as JSON objects and arrays.
 * Android-only settings such as [domainName] and [preferredHeightDp] do not belong here.
 * @property preferredHeightDp Preferred widget height in dp. Defaults adapt to [widgetSize].
 */
data class MTCaptchaConfiguration(
    val siteKey: String,
    val domainName: String,
    val lang: String? = null,
    val theme: String? = null,
    val action: String? = null,
    val widgetSize: String? = null,
    val enableTestMode: String? = null,
    val customLangTextJSON: String? = null,
    val customStyleJSON: String? = null,
    val widgetOptions: Map<String, Any?> = emptyMap(),
    val preferredHeightDp: Int? = null,
) {
    val resolvedHeightDp: Int
        get() = preferredHeightDp
            ?: if (widgetSize == "mini") 55 else 280
}
