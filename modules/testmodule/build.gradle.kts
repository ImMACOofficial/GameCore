plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val build = (System.getenv("BUILD_NUMBER") ?: "1").toInt()

android {
    namespace = "com.immaco.gamecore.module.test"
    compileSdk = 34
    defaultConfig {
        applicationId = "com.immaco.gamecore.module.test"
        minSdk = 26
        targetSdk = 34
        versionCode = build
        versionName = "0.1.$build"
    }
    buildTypes { release { isMinifyEnabled = false } }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    lint { checkReleaseBuilds = false }
}

apply(from = rootProject.file("signing.gradle"))
