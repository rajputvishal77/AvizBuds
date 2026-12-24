plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.avizbuds"
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }

    defaultConfig {
        applicationId = "com.avizbuds"
        minSdk = 26
        targetSdk = 35
        versionCode = 6
        versionName = "2.1-m3e"
    }

    buildFeatures {
        compose = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    val m3e = "1.6.0-alpha03"
    implementation("androidx.core:core-ktx:1.16.0")
    implementation("androidx.activity:activity-compose:1.13.1")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.9.4")
    implementation("androidx.savedstate:savedstate:1.3.1")
    implementation("androidx.compose.ui:ui:1.13.0-alpha03")
    implementation("androidx.compose.ui:ui-graphics:1.13.0-alpha03")
    implementation("androidx.compose.foundation:foundation:1.14.0-alpha03")
    implementation("androidx.compose.animation:animation:1.13.0-alpha03")
    implementation("androidx.compose.material3:material3:$m3e")
    implementation("androidx.compose.material3:material3-ripple:$m3e")
}
