// Signing: the private key is never in the repository. CI passes it through repository secrets.
// With the same key on every build, a new APK installs over the old one as an update.
// Without the secrets (local build), the debug key is used so the project still builds.
val ciKey = System.getenv("KEYSTORE_FILE")?.let { file(it) }?.takeIf { it.exists() }

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "dev.novyra.translate"
    compileSdk = 35

    defaultConfig {
        applicationId = "dev.novyra.translate"
        minSdk = 26
        targetSdk = 35
        // CI sets VERSION_CODE to the run number, so every build is newer than the last one.
        versionCode = System.getenv("VERSION_CODE")?.toIntOrNull() ?: 1
        versionName = "1.1.0"
    }

    signingConfigs {
        if (ciKey != null) create("release") {
            storeFile = ciKey
            storePassword = System.getenv("KEYSTORE_PASSWORD")
            keyAlias = System.getenv("KEY_ALIAS")
            keyPassword = System.getenv("KEY_PASSWORD")
        }
    }
    val appSigning = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
    buildTypes {
        debug { signingConfig = appSigning }
        release {
            signingConfig = appSigning
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.2")
    implementation(platform("androidx.compose:compose-bom:2024.09.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
    implementation("androidx.work:work-runtime-ktx:2.9.1")
    implementation("androidx.compose.runtime:runtime-livedata")
    implementation("com.microsoft.onnxruntime:onnxruntime-android:1.19.2")

    // Unit tests run on the JVM, so org.json (normally part of Android) is added for tests only.
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}
