plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

android {
    namespace = "com.example.pulse_music_player"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.example.pulse_music_player"
        minSdk = 26
        targetSdk = 37
        versionCode = 9
        versionName = "1.6.2"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    // The phone's Pulse was built on another computer. With that computer's debug key here,
    // new builds install as updates. The key is not in Git; without it the usual key is used.
    val sharedDebugKey = rootProject.file("pulse-debug.keystore")
    if (sharedDebugKey.exists()) {
        signingConfigs.getByName("debug") {
            storeFile = sharedDebugKey
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }

    buildTypes {
        debug {
            // Android runs debuggable apps without most of its optimizations, and making the
            // mix is heavy work. Set this to true for a while to use Android Studio's debugger.
            isDebuggable = false
        }
        release {
            optimization {
                enable = true
                packageScope = setOf("androidx.**", "kotlin.**", "kotlinx.**")
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
    }
    sourceSets.getByName("androidTest").assets.directories.add("schemas")
}

// Room saves each database version here. Migrations are tested against these files.
ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.session)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)
    constraints {
        // room-testing needs this version, and device tests use the app's copy of the library.
        implementation(libs.kotlinx.serialization.json)
    }
    testImplementation(libs.junit)
    testImplementation(libs.org.json) // Android has it built in; plain unit tests do not.
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.room.testing)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}