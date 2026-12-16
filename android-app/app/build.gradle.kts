plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.phototidy.app"
    // Compile against Android 17 (API 37.2), like letter-lantern. targetSdk stays 36 so app behaviour doesn't change.
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }
    buildToolsVersion = "37.0.0"

    defaultConfig {
        applicationId = "com.phototidy.app"
        minSdk = 30          // Android 11+: needed for the system "move to trash" and "allow edit" dialogs
        targetSdk = 36
        // Play Store needs a bigger number for every upload; the publish workflow sets VERSION_CODE.
        // Minutes since 2024-01-01 (same as the Play workflow), so test builds, stable releases and Play uploads always go up together.
        versionCode = (System.getenv("VERSION_CODE")?.toIntOrNull()
            ?: ((System.currentTimeMillis() / 60_000L) - 28_401_120L).toInt())
        // Google sign-in: the "Web client" ID from Google Cloud, given to GitHub as the GOOGLE_WEB_CLIENT_ID secret.
        buildConfigField("String", "GOOGLE_WEB_CLIENT_ID", "\"${System.getenv("GOOGLE_WEB_CLIENT_ID") ?: ""}\"")
        // Other clouds (optional): Dropbox "App key" and Microsoft "Application (client) ID", as GitHub secrets.
        buildConfigField("String", "DROPBOX_APP_KEY", "\"${System.getenv("DROPBOX_APP_KEY") ?: ""}\"")
        buildConfigField("String", "ONEDRIVE_CLIENT_ID", "\"${System.getenv("ONEDRIVE_CLIENT_ID") ?: ""}\"")
        // Microsoft redirect: base64 SHA-1 of the signing key. Each workflow sets the hash for the key it signs with
        // (ONEDRIVE_APK_SIGNATURE_HASH for GitHub APKs, ONEDRIVE_PLAY_SIGNATURE_HASH for Play).
        buildConfigField("String", "ONEDRIVE_SIGNATURE_HASH", "\"${System.getenv("ONEDRIVE_SIGNATURE_HASH") ?: ""}\"")
        versionName = System.getenv("VERSION_NAME") ?: ("1.0.0-test." + (System.getenv("GITHUB_RUN_NUMBER") ?: "0"))
    }

    signingConfigs {
        // Debug builds use Android Studio's own per-computer debug key (~/.android/debug.keystore).
        // No key is kept in this repository, and debug builds are never published.

        // Play Store upload key. Only present on GitHub when the UPLOAD_KEYSTORE_* secrets are set
        // (see docs/PLAY_STORE.md). Never stored in the repository.
        val uploadStore = System.getenv("UPLOAD_KEYSTORE_FILE")
        if (uploadStore != null) {
            create("release") {
                storeFile = file(uploadStore)
                storePassword = System.getenv("UPLOAD_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("UPLOAD_KEY_ALIAS")
                keyPassword = System.getenv("UPLOAD_KEY_PASSWORD")
            }
        }
        // Key for the APKs published on GitHub Releases. Only present on GitHub when the APK_KEYSTORE_*
        // secrets are set (see docs/GITHUB_APK_KEY.md). Never stored in the repository.
        val apkStore = System.getenv("APK_KEYSTORE_FILE")
        if (apkStore != null) {
            create("githubApk") {
                storeFile = file(apkStore)
                storePassword = System.getenv("APK_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("APK_KEY_ALIAS")
                keyPassword = System.getenv("APK_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            // R8 shrinks, optimizes and obfuscates the code, and drops unused resources, for a smaller download.
            // The mapping file for readable crash reports goes inside the .aab, so Play picks it up by itself.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // GitHub APK builds set APK_KEYSTORE_FILE, Play builds set UPLOAD_KEYSTORE_FILE.
            // With neither, the release build is unsigned (fine for CI checks, can't be installed).
            signingConfig = signingConfigs.findByName("githubApk") ?: signingConfigs.findByName("release")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    testOptions {
        // Unit tests run on the computer with Robolectric (real Android classes, no emulator needed).
        unitTests {
            isIncludeAndroidResources = true
            all {
                it.systemProperty("robolectric.graphicsMode", "NATIVE")
                it.maxHeapSize = "2g"
            }
        }
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

kotlin {
    compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
}

dependencies {
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.material3)
    implementation(libs.compose.material.icons.core)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.coil.compose)
    implementation(libs.coil.video)
    implementation(libs.commons.compress)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.androidx.credentials)
    implementation(libs.androidx.credentials.play.services.auth)
    implementation(libs.googleid)
    implementation(libs.play.services.auth)
    // On-phone AI: photo labels and text reading (models bundled, work offline), Gemini Nano descriptions via AICore.
    implementation(libs.mlkit.image.labeling)
    implementation(libs.mlkit.text.recognition)
    implementation(libs.mlkit.genai.image.description)

    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.androidx.test.junit)
}
