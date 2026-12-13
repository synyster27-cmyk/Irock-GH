plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Release signing is supplied through CI/local environment variables. No key or
// password is stored in this repository.
val releaseStoreFile = providers.environmentVariable("AVA_RELEASE_STORE_FILE").orNull
val releaseStorePassword = providers.environmentVariable("AVA_RELEASE_STORE_PASSWORD").orNull
val releaseKeyAlias = providers.environmentVariable("AVA_RELEASE_KEY_ALIAS").orNull
val releaseKeyPassword = providers.environmentVariable("AVA_RELEASE_KEY_PASSWORD").orNull
val hasReleaseSigning = listOf(
    releaseStoreFile, releaseStorePassword, releaseKeyAlias, releaseKeyPassword
).all { !it.isNullOrBlank() }

android {
    namespace = "com.memelab.editor"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.ava.editor"
        minSdk = 23
        targetSdk = 35
        // Stage 8: incremented from the previous project's 1 / 1.0 baseline.
        versionCode = 2
        versionName = "1.1.0"
        vectorDrawables.useSupportLibrary = true
    }

    signingConfigs {
        create("release") {
            if (hasReleaseSigning) {
                storeFile = file(releaseStoreFile!!)
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }

    buildTypes {
        getByName("release") {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            // Without all four secrets, Gradle produces an unsigned release APK.
            // This avoids silently signing with a debug key or embedding credentials.
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    buildFeatures {
        compose = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }


    testOptions {
        unitTests.isIncludeAndroidResources = true
    }
}
kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}


configurations.configureEach {
    resolutionStrategy.eachDependency {
        if (requested.group == "androidx.lifecycle") useVersion("2.10.0")
        if (requested.group == "androidx.core" && (requested.name == "core" || requested.name == "core-ktx")) useVersion("1.17.0")
    }
}

dependencies {
    implementation("androidx.activity:activity-ktx:1.13.0")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.10.0")
    implementation("com.microsoft.onnxruntime:onnxruntime-android:1.20.0")
    // Bundled (offline) ML Kit Text Recognition - Latin script; model ships inside the APK.
    implementation("com.google.mlkit:text-recognition:16.0.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")

    implementation(platform("androidx.compose:compose-bom:2026.04.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.ui:ui-text-google-fonts")
    implementation("androidx.core:core-ktx:1.17.0")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")

    debugImplementation("androidx.compose.ui:ui-tooling")

    // Local JVM regression tests. Robolectric supplies Android framework behavior without
    // requiring a connected device or emulator for these deterministic tests.
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.14.1")
}

// Hard gate: any direct debug APK assembly also executes the JVM regression suite first.
// A failing test prevents the APK task from running, even in manually configured CI workflows.
tasks.configureEach {
    if (name == "assembleDebug" || name == "assembleRelease") {
        dependsOn("testDebugUnitTest")
    }
}

// Surface Stage 7 profiling measurements in Codemagic logs as well as the JUnit report.
tasks.withType<org.gradle.api.tasks.testing.Test>().configureEach {
    testLogging {
        events("passed", "skipped", "failed")
        showStandardStreams = true
    }
}
