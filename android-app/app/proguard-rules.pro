# R8 rules for the release build (isMinifyEnabled = true in build.gradle.kts).
# Compose, AndroidX (WorkManager keeps its Worker classes), Coil, Play services and ML Kit ship their own rules.

# Keep file names and line numbers in crash stack traces (deobfuscated with mapping.txt).
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Credential Manager finds its Play services provider by class name.
# https://developer.android.com/identity/sign-in/credential-manager#proguard
-if class androidx.credentials.CredentialManager
-keep class androidx.credentials.playservices.** { *; }

# commons-compress (used for Takeout .zip files) refers to optional libraries the app doesn't include.
-dontwarn org.tukaani.xz.**
-dontwarn com.github.luben.zstd.**
-dontwarn org.brotli.dec.**
-dontwarn org.objectweb.asm.**
-dontwarn org.osgi.framework.**
