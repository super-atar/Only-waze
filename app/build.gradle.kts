plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.meni.wazeonly"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.meni.wazeonly"
        minSdk = 28          // Lock task features API needs Android 9+
        targetSdk = 34
        versionCode = 1
        versionName = "1.0"

        // Exposed to code as BuildConfig.LOCK_ADB (see gradle.properties).
        val lockAdb = (project.findProperty("lockAdb") as String?) ?: "false"
        buildConfigField("boolean", "LOCK_ADB", lockAdb)
    }

    buildFeatures {
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    lint {
        abortOnError = false
    }
}

// Intentionally NO dependencies: the app uses only the Android framework.
