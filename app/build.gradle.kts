plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.skydive.android"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.skydive.android"
        minSdk = 26
        targetSdk = 35
        versionCode = 22
        versionName = "0.10.0-m11-goal-verification"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
}
