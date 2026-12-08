plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val build = (System.getenv("BUILD_NUMBER") ?: "1").toInt()

android {
    namespace = "com.immaco.gamecore"
    compileSdk = 34
    defaultConfig {
        applicationId = "com.immaco.gamecore"
        minSdk = 26
        targetSdk = 34
        versionCode = build
        versionName = "0.1.$build"
        buildConfigField("String", "RELEASE_BASE",
            "\"https://github.com/ImMACOofficial/gamecore/releases/download/latest/\"")
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
        }
    }
    buildFeatures { compose = true; buildConfig = true }
    composeOptions { kotlinCompilerExtensionVersion = "1.5.14" }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    lint { checkReleaseBuilds = false }
}

apply(from = rootProject.file("signing.gradle"))

dependencies {
    val bom = platform("androidx.compose:compose-bom:2024.06.00")
    implementation(bom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.animation:animation")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
    implementation("androidx.activity:activity-compose:1.9.0")
}
