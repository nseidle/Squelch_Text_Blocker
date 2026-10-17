plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.politicaladblocker.prototype"
    compileSdk = 35
    buildToolsVersion = "35.0.0"

    defaultConfig {
        applicationId = "com.politicaladblocker.prototype"
        minSdk = 26
        targetSdk = 35
        // Bump both on every build handed to a device; shown at the top of the app.
        versionCode = 16
        versionName = "0.10.0"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    testOptions {
        unitTests.all { it.testLogging { showStandardStreams = true } }
    }
}

// Copy each debug build to <project>/apk/ under a fixed name, so the phone's Dropbox app has
// one short path that always holds the latest build.
val publishDebugApk by tasks.registering(Copy::class) {
    from(layout.buildDirectory.file("outputs/apk/debug/app-debug.apk"))
    into(rootProject.layout.projectDirectory.dir("../apk"))
    rename { "Squelch.apk" }
}
tasks.matching { it.name == "assembleDebug" }.configureEach { finalizedBy(publishDebugApk) }

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    testImplementation("junit:junit:4.13.2")
}
