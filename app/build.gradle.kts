plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("com.google.devtools.ksp")
}

android {
    namespace = "com.md.juniversalcopy"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.md.juniversalcopy"
        minSdk = 26
        targetSdk = 35
        versionCode = 2
        versionName = "2.0.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // Keep the APK smaller; most modern phones are arm64.
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a", "x86_64") }
    }

    signingConfigs {
        // Test signing so the release APK is installable for personal use.
        // This is NOT a Play Store release key. Replace with a private
        // keystore (kept outside git) before publishing anywhere.
        create("testRelease") {
            // Set unconditionally: on a fresh CI runner the debug keystore
            // is created by the workflow (or by assembleDebug) before the
            // release packaging task runs, but not yet at configuration time.
            storeFile = file("${System.getProperty("user.home")}/.android/debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("testRelease")
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    packaging {
        resources { excludes += "/META-INF/{AL2.0,LGPL2.1}" }
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.activity:activity-ktx:1.9.3")
    implementation("com.google.android.material:material:1.12.0")
    implementation("androidx.recyclerview:recyclerview:1.3.2")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")

    // Permanent local storage
    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    ksp("androidx.room:room-compiler:2.6.1")

    // On-device Scanner OCR, Bangla + English only.
    // English: ML Kit Latin script, bundled model, offline.
    implementation("com.google.mlkit:text-recognition:16.0.1")
    // Bangla: ML Kit has no Bengali model, so Tesseract is used. Its
    // language data downloads once on first use, then works offline.
    implementation("cz.adaptech.tesseract4android:tesseract4android:4.8.0")

    testImplementation("junit:junit:4.13.2")
}
