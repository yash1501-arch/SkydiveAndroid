plugins { id("com.android.application"); id("org.jetbrains.kotlin.android") }
android { namespace = "com.skydive.android"; compileSdk = 35
 defaultConfig { applicationId = "com.skydive.android"; minSdk = 26; targetSdk = 35; versionCode = 7; versionName = "0.7.0-m6-test" }
}
dependencies { implementation("androidx.core:core-ktx:1.15.0"); implementation("androidx.activity:activity-compose:1.10.0"); implementation("androidx.compose.ui:ui:1.7.6"); implementation("androidx.compose.material3:material3:1.3.1") }
