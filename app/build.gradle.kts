plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.directgames"
    compileSdk = 36
    System.getenv("ANDROID_NDK_LATEST_HOME")?.let { ndkVersion = it.substringAfterLast('/') }

    defaultConfig {
        applicationId = "com.directgames.tv"
        minSdk = 28
        // Up to this level one question is enough to see the games on a stick or card.
        targetSdk = 28
        versionCode = 13
        versionName = "0.8.0"
        // Most boxes have a 32-bit Android, whatever their processor.
        ndk { abiFilters += listOf("armeabi-v7a", "arm64-v8a") }
        externalNativeBuild { cmake { arguments += "-DANDROID_STL=c++_static" } }
    }
    signingConfigs {
        // Android's public test key. What is handed out gets the app's own key afterwards (sign.sh).
        create("test") { storeFile = rootProject.file("keystore/testkey.p12"); storePassword = "android"; keyAlias = "testkey"; keyPassword = "android"; storeType = "pkcs12" }
    }
    buildTypes {
        release {
            // -Pquick: for trying things out, several times as fast to build.
            val quick = providers.gradleProperty("quick").isPresent
            isMinifyEnabled = !quick
            isShrinkResources = !quick
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName("test")
        }
    }
    // Finished native parts from an earlier run, when their source is the same (app.yml).
    val ready = file("ready")
    if (ready.isDirectory) sourceSets["main"].jniLibs.srcDir(ready) else externalNativeBuild { cmake { path = file("../native/retro/CMakeLists.txt"); version = "3.22.1" } }
    buildFeatures { compose = true }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
    packaging { jniLibs.useLegacyPackaging = true; resources.excludes += listOf("META-INF/*.version", "META-INF/LICENSE*", "META-INF/NOTICE*") }
    testOptions { unitTests.isReturnDefaultValues = true }
    lint { abortOnError = false; checkReleaseBuilds = false }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2025.12.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.12.1")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.4")
    implementation("io.github.webrtc-sdk:android:125.6422.07")
    implementation("io.coil-kt:coil-compose:2.7.0")
    implementation("com.google.zxing:core:3.5.3")
    implementation("org.apache.commons:commons-compress:1.28.0")
    implementation("org.tukaani:xz:1.11")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}
