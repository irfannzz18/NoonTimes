plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.noontimes.app"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.noontimes.app"
        minSdk = 24
        targetSdk = 35
        versionCode = 1
        versionName = "1.0.0"
        val webUrl = providers.gradleProperty("noontimesBaseUrl").orElse("https://noontimes.onrender.com").get()
        buildConfigField("String", "WEB_APP_URL", "\"$webUrl\"")
    }
    buildFeatures { buildConfig = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}
