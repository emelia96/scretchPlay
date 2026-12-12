plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.stretchplay"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.stretchplay"
        minSdk = 29
        targetSdk = 34
        versionCode = 5
        versionName = "0.5"
    }

    buildFeatures { buildConfig = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    implementation("dev.rikka.shizuku:api:13.1.5")
    implementation("dev.rikka.shizuku:provider:13.1.5")
    implementation("org.lsposed.hiddenapibypass:hiddenapibypass:4.3")
    implementation("com.github.topjohnwu.libsu:service:6.0.0")
    
    // Library ADB Bawaan
    implementation("com.github.MuntashirAkon:libadb-android:1.0.1")
    implementation("org.conscrypt:conscrypt-android:2.5.2")
}
