import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.gifframe.widget"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.gifframe.widget"
        // OnePlus 7T shipped with Android 10 (API 29) and was updated up to Android 12.
        minSdk = 29
        targetSdk = 34
        versionCode = 4
        versionName = "1.3.0"
    }

    // Release signing comes from keystore.properties (git-ignored, see README). Without it the
    // release APK is built unsigned. Keep the same key: an update signed with another key
    // forces an uninstall, which removes the widget.
    val keystoreProps = rootProject.file("keystore.properties")
    if (keystoreProps.exists()) {
        val p = Properties().apply { keystoreProps.inputStream().use { load(it) } }
        signingConfigs.create("release") {
            storeFile = rootProject.file(p.getProperty("storeFile"))
            storePassword = p.getProperty("storePassword")
            keyAlias = p.getProperty("keyAlias")
            keyPassword = p.getProperty("keyPassword")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.findByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
    // Glide's standalone GIF decoder: exact per-frame delays and correct frame disposal.
    implementation("com.github.bumptech.glide:gifdecoder:4.16.0")
}
