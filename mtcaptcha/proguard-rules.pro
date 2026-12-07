# Keep JavascriptInterface methods used by the WebView bridge.
-keepclassmembers class com.mtcaptcha.android.MTCaptchaJSBridge {
    @android.webkit.JavascriptInterface <methods>;
}
