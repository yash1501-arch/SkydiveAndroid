plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.skydive.android"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.skydive.android.installtest"
        minSdk = 26
        targetSdk = 28
        versionCode = 11
        versionName = "0.7.4-android10-installfix"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
}
