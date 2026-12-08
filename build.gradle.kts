// Top-level build file for Smart Battery Alert Pro.
// Version set verified against published listings on 2026-12-08:
// AGP 8.7.3 + Kotlin 2.0.21 + Compose BOM 2024.09.00 are used together
// in real projects; DataStore 1.3.0 and WorkManager 2.12.0 are the
// stable releases listed on developer.android.com.
// This project is NOT compiled here (per the owner's order) — the
// first build in Android Studio is the real test of this set.
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.compose) apply false
}
