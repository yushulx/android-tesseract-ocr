plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.dynamsoft.ocrlab"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.dynamsoft.ocrlab"
        minSdk = 24
        targetSdk = 35
        versionCode = 2
        versionName = "2.0.0"

        // Only English is bundled. Add more tessdata files to assets/tessdata to
        // extend the language list.
        resValue("string", "ocr_language", "eng")
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        viewBinding = true
    }

    packaging {
        resources.excludes += setOf(
            "META-INF/AL2.0",
            "META-INF/LGPL2.1",
            "META-INF/DEPENDENCIES"
        )
    }

    // Keep the APK small: the traineddata file is already compressed.
    androidResources {
        noCompress += "traineddata"
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.activity:activity-ktx:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.8.7")
    implementation("androidx.exifinterface:exifinterface:1.3.7")
    implementation("com.google.android.material:material:1.12.0")

    // On-device Tesseract 5 (fork of tess-two, built with CMake).
    implementation("cz.adaptech.tesseract4android:tesseract4android:4.9.0")

    // ML Kit on-device text recognition (Latin script, bundled model).
    implementation("com.google.mlkit:text-recognition:16.0.1")

    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.8.1")
}
