plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.phototidy.app"
    compileSdk = 36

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
            isMinifyEnabled = false
            // GitHub APK builds set APK_KEYSTORE_FILE, Play builds set UPLOAD_KEYSTORE_FILE.
            // With neither, the release build is unsigned (fine for CI checks, can't be installed).
            signingConfig = signingConfigs.findByName("githubApk") ?: signingConfigs.findByName("release")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2025.06.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.1")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.1")
    implementation("io.coil-kt:coil-compose:2.7.0")
    implementation("org.apache.commons:commons-compress:1.27.1")
    implementation("io.coil-kt:coil-video:2.7.0")
    implementation("androidx.work:work-runtime-ktx:2.10.1")
    implementation("androidx.credentials:credentials:1.5.0")
    implementation("androidx.credentials:credentials-play-services-auth:1.5.0")
    implementation("com.google.android.libraries.identity.googleid:googleid:1.1.1")
    implementation("com.google.android.gms:play-services-auth:21.3.0")
    // On-phone AI: photo labels and text reading (models bundled, work offline), Gemini Nano descriptions via AICore.
    implementation("com.google.mlkit:image-labeling:17.0.9")
    implementation("com.google.mlkit:text-recognition:16.0.1")
    implementation("com.google.mlkit:genai-image-description:1.0.0-beta1")
}
