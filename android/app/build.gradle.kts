import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Release signing (the Play upload key) is read from android/keystore.properties, which is never
// committed: storeFile=<path to .jks>, storePassword=, keyAlias=, keyPassword=. Without it, release
// builds are left unsigned.
val keystoreProps = Properties().apply {
    rootProject.file("keystore.properties").takeIf { it.exists() }?.reader()?.use { load(it) }
}

android {
    namespace = "com.politicaladblocker.prototype"
    compileSdk = 36
    buildToolsVersion = "36.0.0"

    defaultConfig {
        // Permanent once published on Google Play. The Kotlin namespace above is internal only.
        applicationId = "app.squelchtext"
        minSdk = 26
        targetSdk = 36
        // Bump both on every build handed to a device; shown at the top of the app.
        versionCode = 22
        versionName = "1.0.0"
    }

    signingConfigs {
        if (keystoreProps.containsKey("storeFile")) {
            create("upload") {
                storeFile = file(keystoreProps.getProperty("storeFile"))
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            signingConfig = signingConfigs.findByName("upload")
        }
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
