package com.mtcaptcha.android

import org.junit.Assert.assertEquals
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
        assertTrue(html.contains("MTCaptchaAndroid"))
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
}
