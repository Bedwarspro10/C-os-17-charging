plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.chargefx.coloros"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.chargefx.coloros"
        minSdk = 30
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    // .coz files are ZIPs that are already stored; never let aapt try to compress/alter them.
    androidResources {
        noCompress.addAll(listOf("coz", "ttf", "webp"))
    }
}

kotlin { jvmToolchain(17) }

dependencies {
    implementation("androidx.core:core-ktx:1.16.0")
}
