package com.mtcaptcha.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MTCaptchaConfigurationTest {
    @Test
    fun resolvedHeightDefaultsToStandard() {
        val config = MTCaptchaConfiguration(
            siteKey = "MTPublic-DemoKey9M",
            domainName = "https://www.example.com",
        )
        assertEquals(280, config.resolvedHeightDp)
    }

    @Test
    fun resolvedHeightUsesMini() {
        val config = MTCaptchaConfiguration(
            siteKey = "MTPublic-DemoKey9M",
            domainName = "https://www.example.com",
            widgetSize = "mini",
        )
        assertEquals(55, config.resolvedHeightDp)
    }

    @Test
    fun htmlIncludesSiteKeyAndAction() {
        val html = MTCaptchaHTMLBuilder.makeHtml(
            MTCaptchaConfiguration(
                siteKey = "MTPublic-DemoKey9M",
                domainName = "https://www.example.com",
                action = "login",
            ),
        )
        assertTrue(html.contains("MTPublic-DemoKey9M"))
        assertTrue(html.contains("\"action\":\"login\""))
        assertTrue(html.contains("service.mtcaptcha.com"))
        assertTrue(html.contains(MTCaptcha.WEB_MESSAGE_BRIDGE_NAME))
        assertTrue(html.contains(MTCaptcha.LEGACY_BRIDGE_NAME))
    }

    @Test
    fun widgetOptionsAreCopiedWithoutADedicatedField() {
        val html = MTCaptchaHTMLBuilder.makeHtml(
            MTCaptchaConfiguration(
                siteKey = "MTPublic-DemoKey9M",
                domainName = "https://www.example.com",
                widgetOptions = mapOf(
                    "customAccessibilityText" to mapOf(
                        "en" to mapOf(
                            "default" to mapOf(
                                "iframeTitle" to "Custom Security Verification Frame",
                            ),
                        ),
                    ),
                    "sitekey" to "should-not-override",
                ),
            ),
        )
        assertTrue(html.contains("\"customAccessibilityText\""))
        assertTrue(html.contains("Custom Security Verification Frame"))
        assertTrue(html.contains("MTPublic-DemoKey9M"))
        assertTrue(!html.contains("should-not-override"))
    }

    @Test
    fun rawJsonSettingsAreParsedAndReserialized() {
        val html = MTCaptchaHTMLBuilder.makeHtml(
            MTCaptchaConfiguration(
                siteKey = "MTPublic-DemoKey9M",
                domainName = "https://www.example.com",
                customStyleJSON = """{"primaryColor":"#112233"}""",
            ),
        )
        assertTrue(html.contains("\"customStyle\":{\"primaryColor\":\"#112233\"}"))
    }

    @Test
    fun rawJsonInjectionIsRejected() {
        try {
            MTCaptchaHTMLBuilder.makeHtml(
                MTCaptchaConfiguration(
                    siteKey = "MTPublic-DemoKey9M",
                    domainName = "https://www.example.com",
                    customLangTextJSON = """{}; fetch('https://evil.example'); //""",
                ),
            )
            throw AssertionError("Expected trailing script after JSON to throw")
        } catch (error: IllegalArgumentException) {
            assertTrue(error.message?.contains("customLangText") == true)
        }
    }

    @Test
    fun malformedRawJsonIsRejected() {
        try {
            MTCaptchaHTMLBuilder.makeHtml(
                MTCaptchaConfiguration(
                    siteKey = "MTPublic-DemoKey9M",
                    domainName = "https://www.example.com",
                    customStyleJSON = """{"primaryColor":}""",
                ),
            )
            throw AssertionError("Expected malformed JSON to throw")
        } catch (error: IllegalArgumentException) {
            assertTrue(error.message?.contains("customStyle") == true)
        }
    }

    @Test
    fun bridgeMessageRequiresObjectStatus() {
        var received = false
        val bridge = MTCaptchaJSBridge { received = true }
        bridge.receiveMessage("""{"event":"verified","status":"nope"}""")
        assertFalse(received)
        bridge.receiveMessage("""{"event":"verified","status":{"isVerified":true}}""")
        assertTrue(received)
    }
}
