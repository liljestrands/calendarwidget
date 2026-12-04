plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "se.agendawidget"
    compileSdk = 35

    defaultConfig {
        applicationId = "se.agendawidget"
        minSdk = 26
        targetSdk = 35
        // Versionen räknas upp automatiskt av GitHub-bygget (fortsätter från 6 / 1.5).
        versionCode = 6 + (System.getenv("GITHUB_RUN_NUMBER") ?: "0").toInt()
        versionName = "1.5." + (System.getenv("GITHUB_RUN_NUMBER") ?: "0")
    }

    // A fixed key kept in the repo, so every cloud build can be installed
    // over the previous one without uninstalling the widget first.
    signingConfigs {
        getByName("debug") {
            storeFile = file("keystore/debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }

    buildTypes {
        getByName("debug") {
            signingConfig = signingConfigs.getByName("debug")
        }
        getByName("release") {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
}
