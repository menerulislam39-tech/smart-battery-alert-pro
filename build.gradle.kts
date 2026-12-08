// Top-level build file for Smart Battery Alert Pro.
// Version set verified 2026-12-08 (Google Maven AAR metadata +
// developer.android.com release notes) — see libs.versions.toml.
// Kotlin 2.3.21 FROZEN (owner's condition) + AGP 8.7.3 + Gradle 8.9
// (CI pins Gradle 8.9 in .github/workflows/android.yml; the wrapper
// file is outside this part's scope, so AGP/Gradle stay put).
// compileSdk/targetSdk stay 35: AGP 8.7.3 supports max API 35.
// Library caps for this ceiling (all stable, all verified to exist):
// core-ktx 1.16.0 (AAR minCompileSdk 35, minAgp 8.6.0),
// activity-compose 1.10.1 (AAR minCompileSdk 35),
// lifecycle 2.9.4 (2025-09-17, last 2.9.x patch),
// Compose BOM 2025.06.01 (UI/Runtime 1.8.3, Material3 1.3.2),
// DataStore 1.3.0 + WorkManager 2.12.0 (already the latest stable).
// SDK 36 path — VERIFIED but NOT applied here: it needs AGP 8.13.2
// (min Gradle 8.13, max API 36.1, R8 supports Kotlin 2.3) +
// Gradle 8.14.8 (latest 8.x) + core-ktx 1.18.0 + activity-compose
// 1.12.4 + lifecycle 2.10.0 + Compose BOM 2026.06.01 (UI 1.11.4).
// That needs TWO files outside this part's scope: the Gradle wrapper
// (8.9 -> 8.14.8) and .github/workflows/android.yml (Gradle 8.9 pin).
// Deliberately NOT taken: core-ktx 1.19.1 (AAR minCompileSdk 37,
// minAgp 9.1.0), Compose BOM 2026.12.00 / Compose 1.12+ (needs
// compileSdk 37 + AGP 9.2.0), AGP 9.x (major upgrade; Kotlin 2.3.21's
// tested AGP range tops out at 9.0.0).
// This project is NOT compiled here (per the owner's order) — the
// first build in Android Studio / GitHub Actions is the real test.
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.compose) apply false
}
