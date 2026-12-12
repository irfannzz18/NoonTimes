plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.noontimes.app"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.noonbytes.app"
        minSdk = 24
        targetSdk = 35
        versionCode = 3
        versionName = "1.2.0"
        val webUrl = providers.gradleProperty("noontimesBaseUrl").orElse("https://noonbytes-hfl2.onrender.com").get()
        buildConfigField("String", "WEB_APP_URL", "\"$webUrl\"")
    }
    buildFeatures { buildConfig = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}
