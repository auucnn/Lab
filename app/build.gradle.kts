import java.io.File
import java.util.Properties
import com.posthog.android.PostHogCliExecTask

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.posthog.android)
}

val localProperties = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.exists()) load(file.inputStream())
}

fun localOrEnv(
    localName: String,
    envName: String,
    defaultValue: String = "",
): String = (System.getenv(envName) ?: localProperties.getProperty(localName, defaultValue)).trim()

val posthogCliHost = localOrEnv(
    localName = "posthog.cliHost",
    envName = "POSTHOG_CLI_HOST",
    defaultValue = localProperties.getProperty("posthog.host", "https://us.posthog.com")
        .replace(".i.posthog.com", ".posthog.com"),
)
val posthogProjectId = localOrEnv("posthog.projectId", "POSTHOG_PROJECT_ID")
val posthogCliApiKey = localOrEnv("posthog.cliApiKey", "POSTHOG_CLI_API_KEY")
val posthogExecutable = localOrEnv("posthog.executable", "POSTHOG_EXECUTABLE")

fun defaultCompileSdk(): Int = termuxSupportedCompileSdk() ?: 37

fun configuredCompileSdkMinor(api: Int): Int? = providers.gradleProperty("lab.compileSdkMinor")
    .orNull
    ?.trim()
    ?.toIntOrNull()
    ?: localProperties.getProperty("lab.compileSdkMinor")
        ?.trim()
        ?.toIntOrNull()
    ?: if (File(
            System.getenv("ANDROID_HOME")
                ?: System.getenv("ANDROID_SDK_ROOT")
                ?: File(System.getProperty("user.home"), "android-sdk").absolutePath,
            "platforms/android-$api.0",
        ).isDirectory
    ) {
        0
    } else {
        null
    }

fun termuxSupportedCompileSdk(): Int? {
    val prefix = System.getenv("PREFIX").orEmpty()
    val aapt2 = File(prefix, "bin/aapt2")
    if (!prefix.startsWith("/data/data/com.termux/") || !aapt2.canExecute()) return null
    val sdkRoot = System.getenv("ANDROID_HOME")
        ?: System.getenv("ANDROID_SDK_ROOT")
        ?: File(System.getProperty("user.home"), "android-sdk").absolutePath
    val platformsDir = File(sdkRoot, "platforms")
    return platformsDir
        .listFiles { file -> file.isDirectory && file.name.startsWith("android-") }
        .orEmpty()
        .mapNotNull { platformDir ->
            val api = platformDir.name.removePrefix("android-").toIntOrNull() ?: return@mapNotNull null
            val androidJar = File(platformDir, "android.jar")
            if (!androidJar.isFile || !canAapt2ReadFramework(aapt2, androidJar)) return@mapNotNull null
            api
        }
        .maxOrNull()
}

fun canAapt2ReadFramework(aapt2: File, androidJar: File): Boolean = runCatching {
    ProcessBuilder(aapt2.absolutePath, "dump", "packagename", androidJar.absolutePath)
        .redirectError(ProcessBuilder.Redirect.DISCARD)
        .redirectOutput(ProcessBuilder.Redirect.DISCARD)
        .start()
        .waitFor() == 0
}.getOrDefault(false)

fun configuredCompileSdk(): Int = providers.gradleProperty("lab.compileSdk")
    .orNull
    ?.trim()
    ?.toIntOrNull()
    ?: localProperties.getProperty("lab.compileSdk")
        ?.trim()
        ?.toIntOrNull()
    ?: defaultCompileSdk()

android {
    namespace = "lab.app"
    compileSdk {
        val api = configuredCompileSdk()
        version = release(api) {
            configuredCompileSdkMinor(api)?.let { minorApiLevel = it }
        }
    }

    defaultConfig {
        applicationId = "lab.app"
        minSdk = 26
        targetSdk = 37
        versionCode = 9
        versionName = "1.6.2"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables {
            useSupportLibrary = true
        }

        buildConfigField("String", "POSTHOG_API_KEY", "\"${localProperties.getProperty("posthog.apiKey", "")}\"")
        buildConfigField("String", "POSTHOG_HOST", "\"${localProperties.getProperty("posthog.host", "https://us.i.posthog.com")}\"")
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        buildConfig = true
        compose = true
        aidl = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
        jniLibs {
            keepDebugSymbols += setOf(
                "**/libandroidx.graphics.path.so",
                "**/libdatastore_shared_counter.so",
            )
        }
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.process)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.documentfile)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.google.material)
    implementation(libs.squareup.okhttp)
    implementation(libs.jsoup)
    implementation(libs.flexmark.html2md.converter)
    implementation(libs.snakeyaml)
    implementation(libs.shizuku.api)
    implementation(libs.shizuku.provider)
    implementation(libs.android.app.process)
    implementation(libs.posthog.android)
    implementation(libs.jsch)
    implementation(libs.commons.net)

    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)

    testImplementation(libs.junit4)
    testImplementation(libs.squareup.okhttp.mockwebserver)
    testImplementation(libs.json)
}

tasks.withType<PostHogCliExecTask>().configureEach {
    onlyIf {
        posthogProjectId.isNotBlank() && posthogCliApiKey.isNotBlank()
    }
    postHogHost.set(posthogCliHost)
    if (posthogProjectId.isNotBlank()) {
        postHogProjectId.set(posthogProjectId)
    }
    if (posthogCliApiKey.isNotBlank()) {
        postHogApiKey.set(posthogCliApiKey)
    }
    if (posthogExecutable.isNotBlank()) {
        postHogExecutable.set(posthogExecutable)
    }
}
