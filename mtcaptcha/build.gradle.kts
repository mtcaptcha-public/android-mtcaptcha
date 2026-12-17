plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
    `maven-publish`
}

val sdkVersion by extra("1.0.0")
val sdkName by extra("android-mtcaptcha")

android {
    namespace = "com.mtcaptcha.android"
    compileSdk = 34

    defaultConfig {
        minSdk = 21
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        consumerProguardFiles("consumer-rules.pro")

        buildConfigField("String", "SDK_VERSION", "\"$sdkVersion\"")
        buildConfigField("String", "SDK_NAME", "\"$sdkName\"")
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    buildFeatures {
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }

    kotlinOptions {
        jvmTarget = "11"
    }

    publishing {
        singleVariant("release") {
            withSourcesJar()
        }
    }
}

afterEvaluate {
    publishing {
        publications {
            create<MavenPublication>("release") {
                from(components["release"])
                groupId = "com.mtcaptcha.android"
                artifactId = "android-mtcaptcha"
                version = sdkVersion

                pom {
                    name.set("MTCaptcha Android SDK")
                    description.set("Official Android SDK for MTCaptcha.")
                    url.set("https://github.com/mtcaptcha-public/android-mtcaptcha")
                    licenses {
                        license {
                            name.set("MIT License")
                            url.set("https://opensource.org/licenses/MIT")
                        }
                    }
                    developers {
                        developer {
                            id.set("mtcaptcha")
                            name.set("MTCaptcha Public")
                        }
                    }
                    scm {
                        url.set("https://github.com/mtcaptcha-public/android-mtcaptcha")
                    }
                }
            }
        }
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.webkit)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    testImplementation(libs.junit)
    // JVM org.json so unit tests are not blocked by the Android stub jar.
    testImplementation("org.json:json:20240303")
}

tasks.register("generatePropsReadme") {
    val propsFile = project.file("mtcaptcha-props.json")
    val readmeFile = project.file("../README.md")
    doLast {
        generatePropsReadme(propsFile, readmeFile)
    }
}

tasks.named("preBuild").configure {
    dependsOn("generatePropsReadme")
}

private fun generatePropsReadme(propsFile: java.io.File, readmeFile: java.io.File) {
    val start = "<!-- props:start -->"
    val end = "<!-- props:end -->"
    val readme = readmeFile.readText()
    val startAt = readme.indexOf(start)
    val endAt = readme.indexOf(end)
    if (startAt < 0 || endAt < startAt) {
        throw GradleException("README.md is missing props:start / props:end markers")
    }

    @Suppress("UNCHECKED_CAST")
    val catalog = groovy.json.JsonSlurper().parse(propsFile) as Map<String, Any?>
    val intro = catalog["intro"] as String
    @Suppress("UNCHECKED_CAST")
    val themes = catalog["themes"] as List<String>
    @Suppress("UNCHECKED_CAST")
    val notes = catalog["notes"] as List<String>
    @Suppress("UNCHECKED_CAST")
    val props = catalog["props"] as List<Map<String, Any?>>

    val table = buildString {
        appendLine(intro)
        appendLine()
        appendLine("| Name | Config key | Type | Required | Default | Description |")
        appendLine("| --- | --- | --- | --- | --- | --- |")
        props.forEach { prop ->
            val configKey = prop["configKey"] as String?
            append("| ")
            append(code(prop["name"] as String))
            append(" | ")
            append(if (configKey.isNullOrBlank()) "—" else code(configKey))
            append(" | ")
            append(cell(prop["type"] as String))
            append(" | ")
            append(if (prop["required"] == true) "Yes" else "No")
            append(" | ")
            append(cell(prop["default"] as String))
            append(" | ")
            append(cell(prop["description"] as String))
            appendLine(" |")
        }
    }

    val generated = buildString {
        appendLine(start)
        append(table)
        appendLine()
        append("`theme` accepts ")
        append(themes.dropLast(1).joinToString(", ") { code(it) })
        append(", or ")
        append(code(themes.last()))
        appendLine(".")
        appendLine()
        notes.forEach { appendLine(it) }
        append(end)
    }

    val updated = readme.substring(0, startAt) + generated + readme.substring(endAt + end.length)
    if (updated != readme) {
        readmeFile.writeText(updated)
    }
}

private fun code(value: String): String = "`${value.replace("`", "")}`"

private fun cell(value: String): String = value.replace("|", "\\|").replace("\n", " ")
