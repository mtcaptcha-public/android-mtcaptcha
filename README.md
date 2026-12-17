[![MTCaptcha](https://www.mtcaptcha.com/brand/logo.svg)](https://www.mtcaptcha.com/)

# android-mtcaptcha

Official Android SDK for [MTCaptcha](https://www.mtcaptcha.com/). Embeds the MTCaptcha widget in a `WebView` for View and Jetpack Compose apps, with verified / expired / error callbacks. Token checks stay on your backend.

A login demo lives in [mtcaptcha-android-example](https://github.com/mtcaptcha-public/mtcaptcha-android-example), next to this repository.

## Why MTCaptcha

- GDPR compliance
- Enterprise friendly
- Accessibility compliance
- Adaptive risk engine
- High availability around the world

Learn more at [mtcaptcha.com](https://www.mtcaptcha.com/). Integration details are in the [developer guide](https://docs.mtcaptcha.com/dev-guide-quickstart).

## Requirements

- Android 5.0+ (API 21)
- Kotlin or Java
- Internet permission (declared by the library)

## Installation

Maven Central publishing is not available yet. Install from a local project or `mavenLocal()`.

### Local project (sibling repo)

In your app `settings.gradle.kts`:

```kotlin
include(":mtcaptcha")
project(":mtcaptcha").projectDir = file("../android-mtcaptcha/mtcaptcha")
```

Then:

```kotlin
dependencies {
    implementation(project(":mtcaptcha"))
}
```

### Local Maven publish

From this repository:

```bash
./gradlew :mtcaptcha:publishToMavenLocal
```

In the app:

```kotlin
repositories {
    mavenLocal()
    google()
    mavenCentral()
}

dependencies {
    implementation("com.mtcaptcha.android:android-mtcaptcha:1.0.0")
}
```

Create a site key in the [MTCaptcha Admin Console](https://admin.mtcaptcha.com/) and allow the domain you pass as `domainName`.

## Basic usage (Compose)

```kotlin
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import com.mtcaptcha.android.MTCaptcha
import com.mtcaptcha.android.MTCaptchaConfiguration

val context = LocalContext.current
val configuration = MTCaptchaConfiguration(
    siteKey = "YOUR_SITE_KEY",
    domainName = "https://www.example.com",
    action = "login",
)

val captcha = remember {
    MTCaptcha(context, configuration).also {
        it.onVerified = { state -> token = state.verifiedToken }
        it.onExpired = { token = null }
        it.onError = { state -> Log.e("MTCaptcha", state.statusDesc) }
    }
}

DisposableEffect(captcha) {
    onDispose { captcha.destroy() }
}

AndroidView(
    factory = { captcha.view },
    modifier = Modifier
        .fillMaxWidth()
        .height(configuration.resolvedHeightDp.dp),
)
```

## Basic usage (Views)

```kotlin
val captcha = MTCaptcha(
    this,
    MTCaptchaConfiguration(
        siteKey = "YOUR_SITE_KEY",
        domainName = "https://www.example.com",
        action = "login",
    ),
)
captcha.onVerified = { state -> /* enable submit */ }
container.addView(captcha.view)

override fun onDestroy() {
    captcha.destroy()
    super.onDestroy()
}
```

When the host `Context` is a `LifecycleOwner` (for example an `Activity` or `Fragment`), the widget also calls `destroy()` on `ON_DESTROY`. Still call `destroy()` yourself for application contexts or custom owners.
## Props

<!-- props:start -->
Add a prop to this list in `mtcaptcha/mtcaptcha-props.json`. Building the plugin rewrites the table below from that file. Fields on `MTCaptchaConfiguration` use their Kotlin names. Any other widget option goes in `widgetOptions` under the config key. Nested maps become JSON objects and lists become arrays.

| Name | Config key | Type | Required | Default | Description |
| --- | --- | --- | --- | --- | --- |
| `siteKey` | `sitekey` | `String` | Yes | — | Site key from the MTCaptcha Admin Console. |
| `domainName` | — | `String` | Yes | — | Fully qualified domain configured for the site. WebView base URL. Android-only. |
| `enableTestMode` | `enableTestMode` | `String` | No | — | Test key from the Admin Console, next to the private key. |
| `lang` | `lang` | `String` | No | — | Active language code, for example `en`, `fr`, or `ta`. |
| `customLangText` | `customLangText` | `Map` or JSON `String` | No | — | Label overrides keyed by language code. Pass a map in `widgetOptions`, or a JSON object string as `customLangTextJSON`. |
| `customAccessibilityText` | `customAccessibilityText` | `Map` | No | — | Screen-reader labels keyed by language, then by `default` or a widget state. Pass in `widgetOptions`. |
| `customFonts` | `customFonts` | `Map` | No | — | Default font family and custom font files. Pass in `widgetOptions`. Each font has `family`, `url`, and `format` (`woff2`, `woff`, `truetype`, or `opentype`). |
| `customStyle` | `customStyle` | `Map` or JSON `String` | No | — | Color, font, and border overrides. Pass a map in `widgetOptions`, or a JSON object string as `customStyleJSON`. |
| `theme` | `theme` | `String` | No | `basic` | Preset widget theme. |
| `challengeType` | `challengeType` | `String` | No | `standard` | `imageonly` or `standard`. Pass in `widgetOptions`. Use `imageonly` to force image challenges. |
| `action` | `action` | `String` | No | — | Action tag stored with the token. Must match `^[a-zA-Z0-9\-_. ,]{1,30}$`. |
| `widgetSize` | `widgetSize` | `String` | No | `standard` | `mini` or `standard`. |
| `miniFormWidth` | `miniFormWidth` | `Int` | No | responsive | Mini widget width, from 265 to 600. Pass in `widgetOptions`. |
| `miniFormHeight` | `miniFormHeight` | `Int` | No | `45` | Mini widget height, from 42 to 55. Pass in `widgetOptions`. |
| `loadAnimation` | `loadAnimation` | `Boolean` | No | `true` | Set to `false` to disable the loading animation. Pass in `widgetOptions`. |
| `autoFadeOuterText` | `autoFadeOuterText` | `Boolean` | No | — | When `true`, outer text fades on its own. Pass in `widgetOptions`. |
| `lowFrictionInvisible` | `lowFrictionInvisible` | `String` | No | `force-visible` | `force-visible` or `force-invisible`. The plugin sends `force-visible` unless `widgetOptions` sets this key. |
| `autoFormValidate` | `autoFormValidate` | `Boolean` | No | — | Blocks HTML form submit until the captcha is complete. Pass in `widgetOptions`. |
| `preferredHeightDp` | — | `Int` | No | `280`, or `55` when `widgetSize` is `mini` | Widget container height in dp. Android-only. |
| `widgetOptions` | — | `Map<String, Any?>` | No | empty | Extra widget settings copied into `mtcaptchaConfig`, including options added later. |
| `onVerified` | `verified-callback` | `(MTCaptchaState) -> Unit` | No | — | The user is verified. `state.verifiedToken` is set. Set on the `MTCaptcha` instance. |
| `onExpired` | `verifyexpired-callback` | `(MTCaptchaState) -> Unit` | No | — | The last verified token expired. Set on the `MTCaptcha` instance. |
| `onError` | `error-callback` | `(MTCaptchaState) -> Unit` | No | — | A widget, site key, or connection error occurred. Set on the `MTCaptcha` instance. |

`theme` accepts `basic`, `overcast`, `neowhite`, `goldbezel`, `blackmoon`, `darkruby`, `touchoforange`, `caribbean`, `woodyallen`, `chrome`, or `highcontrast`.

`sitekey` and the verified, expired, and error callback names are set by the plugin. Those keys inside `widgetOptions` are ignored. The WebView document is created by the plugin, so the Svelte `id` and `className` props have no Android equivalent. Use one `MTCaptcha` widget per WebView.
<!-- props:end -->

```kotlin
MTCaptchaConfiguration(
    siteKey = "YOUR_SITE_KEY",
    domainName = "https://www.example.com",
    lang = "en",
    action = "login",
    widgetSize = "standard",
    widgetOptions = mapOf(
        "customAccessibilityText" to mapOf(
            "en" to mapOf(
                "default" to mapOf(
                    "iframeTitle" to "Custom Security Verification Frame",
                ),
            ),
        ),
        "customFonts" to mapOf(
            "defaultFontFamily" to "sans-serif",
        ),
        "challengeType" to "imageonly",
        "loadAnimation" to false,
    ),
)
```

## Methods

| API | Description |
| --- | --- |
| `getVerifiedToken()` | Returns the current token, or `null`. |
| `getStatus()` | Returns the latest captcha state. |
| `reset()` | Reloads the widget. |
| `destroy()` | Tears down the WebView and network listener. Always call this when the screen goes away. |
| `view` | Android `View` to embed in your UI. |

## Server verification

Keep the private key on the server. Do not embed it in the Android app.

Send `getVerifiedToken()` to your backend and validate with CheckToken:

[Validate Token (With Private Key)](https://docs.mtcaptcha.com/dev-guide-validate-token)

```text
https://service.mtcaptcha.com/mtcv1/api/checktoken?privatekey=YOUR_PRIVATE_KEY&token=VERIFIED_TOKEN
```

## Example

```bash
cd ../mtcaptcha-android-example
./gradlew :app:assembleDebug
# or open the folder in Android Studio
```

## Next.js / React / Vue / Svelte / iOS

- Next.js: [`nextjs-mtcaptcha`](https://github.com/mtcaptcha-public/nextjs-mtcaptcha)
- React: [`react-mtcaptcha`](https://github.com/mtcaptcha-public/react-mtcaptcha)
- Vue: [`vue-mtcaptcha`](https://github.com/mtcaptcha-public/vue-mtcaptcha)
- Svelte: [`svelte-mtcaptcha`](https://github.com/mtcaptcha-public/svelte-mtcaptcha)
- iOS: [`ios-mtcaptcha`](https://github.com/mtcaptcha-public/ios-mtcaptcha)
- React Native: [`react-native-mtcaptcha`](https://github.com/mtcaptcha-public/react-native-mtcaptcha)

## License

MIT. See [LICENSE](LICENSE).

## Support

Issues and feature requests: [GitHub issue tracker](https://github.com/mtcaptcha-public/android-mtcaptcha/issues).
