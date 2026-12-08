// Top-level build file for Smart Battery Alert Pro.
// Version set verified against published listings on 2026-12-08:
// Kotlin 2.3.21 (Gradle Plugin Portal, latest 2.3.x) + AGP 8.7.3 +
// Gradle 8.9: Kotlin 2.3.20-2.3.21 supports Gradle 7.6.3-9.3.0 and
// AGP 8.2.2-9.0.0 (kotlinlang.org), so AGP 8.7.3 + Gradle 8.9 fit.
// Compose BOM 2024.09.00, DataStore 1.3.0 and WorkManager 2.12.0
// are the stable releases listed on developer.android.com.
// This project is NOT compiled here (per the owner's order) — the
// first build in Android Studio / GitHub Actions is the real test.
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.compose) apply false
}
