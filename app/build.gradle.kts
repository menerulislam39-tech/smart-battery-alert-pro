plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.smartbattery.alert"
    // SDK 35 ceiling: AGP 8.7.3 supports max API 35. SDK 36 needs
    // AGP 8.13.2 + Gradle 8.14.8 (wrapper + CI workflow, out of scope
    // for this part) — see root build.gradle.kts.
    compileSdk = 35

    defaultConfig {
        applicationId = "com.smartbattery.alert"
        minSdk = 26
        targetSdk = 35
        versionCode = 11
        versionName = "0000000001"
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

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        aidl = true
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.workmanager)
    // Shizuku (13.1.5, Maven Central-এ যাচাই করা — সর্বশেষ): শুধু
    // Setup-এর ঐচ্ছিক ধাপে — ব্যাটারি-অপটিমাইজেশন ছাড় অ্যাপ নিজে
    // দেওয়ার জন্য। minSdk 26, তাই 13.1.0-এর desugaring শর্ত (min API
    // 23) এখানে লাগে না। provider ছাড়া Shizuku binder আসে না।
    implementation(libs.shizuku.api)
    implementation(libs.shizuku.provider)
}
