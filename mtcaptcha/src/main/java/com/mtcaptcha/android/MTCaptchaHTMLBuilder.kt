package com.mtcaptcha.android

import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener

internal object MTCaptchaHTMLBuilder {
    private val reservedKeys = setOf(
        "sitekey",
        "verified-callback",
        "verifyexpired-callback",
        "error-callback",
    )

    fun makeHtml(configuration: MTCaptchaConfiguration): String {
        val config = linkedMapOf<String, Any?>(
            "sitekey" to configuration.siteKey,
            "lowFrictionInvisible" to "force-visible",
            "verified-callback" to "mt_verifiedcb",
            "verifyexpired-callback" to "mt_verifyexpiredcb",
            "error-callback" to "mt_errorcb",
        )

        putText(config, "lang", configuration.lang)
        putText(config, "theme", configuration.theme)
        putText(config, "action", configuration.action)
        putText(config, "widgetSize", configuration.widgetSize)
        putText(config, "enableTestMode", configuration.enableTestMode)
        putParsedJson(config, "customLangText", configuration.customLangTextJSON)
        putParsedJson(config, "customStyle", configuration.customStyleJSON)

        // Anything in widgetOptions is forwarded as-is, including keys this SDK
        // does not know about yet.
        configuration.widgetOptions.forEach { (key, value) ->
            if (key !in reservedKeys && value != null) {
                config[key] = value
            }
        }

        val configBody = scriptSafe(encode(config))
        val webMessageBridge = MTCaptcha.WEB_MESSAGE_BRIDGE_NAME
        val legacyBridge = MTCaptcha.LEGACY_BRIDGE_NAME

        return """
        <!DOCTYPE html>
        <html>
        <head>
          <meta charset="UTF-8">
          <meta name="viewport" content="width=device-width, initial-scale=1, maximum-scale=1"/>
          <style>
            html, body {
              margin: 0;
              padding: 0;
              width: 100%;
              background-color: transparent;
            }
            a { pointer-events: none; }
          </style>
          <script type="text/javascript">
            function send(type, status) {
              try {
                var payload = JSON.stringify({
                  event: type,
                  status: status || {}
                });
                if (window.$webMessageBridge && window.$webMessageBridge.postMessage) {
                  window.$webMessageBridge.postMessage(payload);
                } else if (window.$legacyBridge && window.$legacyBridge.receiveMessage) {
                  window.$legacyBridge.receiveMessage(payload);
                }
              } catch (e) {}
            }

            function mt_verifiedcb(state) { send("verified", state); }
            function mt_verifyexpiredcb(state) { send("expired", state); }
            function mt_errorcb(state) { send("error", state); }

            var mtcaptchaConfig = $configBody;

            (function () {
              var service = document.createElement("script");
              service.async = true;
              service.src = "https://service.mtcaptcha.com/mtcv1/client/mtcaptcha.min.js";
              (document.getElementsByTagName("head")[0] || document.getElementsByTagName("body")[0]).appendChild(service);

              var service2 = document.createElement("script");
              service2.async = true;
              service2.src = "https://service2.mtcaptcha.com/mtcv1/client/mtcaptcha2.min.js";
              (document.getElementsByTagName("head")[0] || document.getElementsByTagName("body")[0]).appendChild(service2);
            })();
          </script>
        </head>
        <body>
          <div class="mtcaptcha"></div>
        </body>
        </html>
        """.trimIndent()
    }

    private class RawJson(val text: String)

    private fun putText(config: MutableMap<String, Any?>, key: String, value: String?) {
        val text = value?.trim().orEmpty()
        if (text.isNotEmpty()) {
            config[key] = text
        }
    }

    private fun putParsedJson(config: MutableMap<String, Any?>, key: String, raw: String?) {
        val text = raw?.trim().orEmpty()
        if (text.isEmpty()) return
        if (!text.startsWith("{") && !text.startsWith("[")) {
            throw IllegalArgumentException("Invalid JSON for $key")
        }
        try {
            val tokener = JSONTokener(text)
            val parsed = tokener.nextValue()
            if (tokener.more()) {
                throw IllegalArgumentException("Invalid JSON for $key")
            }
            if (parsed !is JSONObject && parsed !is JSONArray) {
                throw IllegalArgumentException("Invalid JSON for $key")
            }
            // Re-serialize so injected script cannot survive as executable JavaScript.
            config[key] = RawJson(parsed.toString())
        } catch (error: IllegalArgumentException) {
            throw error
        } catch (error: Exception) {
            throw IllegalArgumentException("Invalid JSON for $key", error)
        }
    }

    private fun encode(value: Any?): String {
        return when (value) {
            null -> "null"
            is RawJson -> value.text
            is String -> "\"" + escapeJson(value) + "\""
            is Boolean, is Int, is Long -> value.toString()
            is Float -> trimNumber(value.toString())
            is Double -> trimNumber(value.toString())
            is Number -> trimNumber(value.toString())
            is Map<*, *> -> value.entries
                .filter { it.key != null && it.value != null }
                .joinToString(prefix = "{", postfix = "}") { (key, nested) ->
                    encode(key.toString()) + ":" + encode(nested)
                }
            is Iterable<*> -> value.filterNotNull().joinToString(prefix = "[", postfix = "]") { encode(it) }
            is Array<*> -> value.filterNotNull().joinToString(prefix = "[", postfix = "]") { encode(it) }
            else -> encode(value.toString())
        }
    }

    private fun trimNumber(value: String): String {
        return if (value.endsWith(".0")) value.dropLast(2) else value
    }

    private fun escapeJson(value: String): String {
        val out = StringBuilder(value.length)
        for (ch in value) {
            when (ch) {
                '\\' -> out.append("\\\\")
                '"' -> out.append("\\\"")
                '\b' -> out.append("\\b")
                '\u000C' -> out.append("\\f")
                '\n' -> out.append("\\n")
                '\r' -> out.append("\\r")
                '\t' -> out.append("\\t")
                else -> if (ch.code < 0x20) {
                    out.append("\\u%04x".format(ch.code))
                } else {
                    out.append(ch)
                }
            }
        }
        return out.toString()
    }

    private fun scriptSafe(json: String): String {
        return json
            .replace("<", "\\u003c")
            .replace(">", "\\u003e")
            .replace("&", "\\u0026")
    }
}
