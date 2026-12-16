plugins {
    // AGP 9 compiles Kotlin itself, so the separate kotlin-android plugin is no longer applied.
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.compose) apply false
}
