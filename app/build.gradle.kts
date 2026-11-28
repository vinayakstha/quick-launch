plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
}

android {
    namespace = "com.quicklaunch.lite"

    // Platform 34 is installed; this is also the API the M21 runs.
    compileSdk = 34

    defaultConfig {
        applicationId = "com.quicklaunch.lite"
        minSdk = 30
        targetSdk = 34
        versionCode = 1
        versionName = "1.0"
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            // Personal-use build that can be installed with `adb install` directly.
            // Replace with your own keystore before publishing anywhere.
            signingConfig = signingConfigs.getByName("debug")
        }
        debug {
            // No debug tooling needed; keep the debug APK close to the release one.
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        buildConfig = false // nothing in the app reads BuildConfig
    }
}

// No runtime dependencies on purpose:
// ListView, Activity and the framework theme are all platform classes, so the APK is
// just our code + kotlin-stdlib (shrunk by R8). See README "Performance decisions".
dependencies {
}
