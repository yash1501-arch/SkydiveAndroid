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
        targetSdk = 28
        versionCode = 10
        versionName = "0.7.3-android10"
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
