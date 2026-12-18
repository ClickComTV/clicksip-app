plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Push notifications need a Firebase project. Drop its google-services.json
// next to this file; without it the app still works while it is open.
if (file("google-services.json").exists()) {
    apply(plugin = "com.google.gms.google-services")
}

android {
    namespace = "com.clicksip.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.clicksip.app"
        minSdk = 26
        targetSdk = 35
        // CI sets BUILD_NUMBER so every build is newer than the last one.
        val build = System.getenv("BUILD_NUMBER")?.toIntOrNull() ?: 1
        versionCode = build
        versionName = "1.0.$build"
    }

    // Release key: never in the repository. CI writes it from the
    // RELEASE_KEYSTORE_BASE64 secret; locally point CLICKSIP_KEYSTORE at it.
    // Without it the release APK stays unsigned (it can't be installed), so a
    // build can never go out signed with a key that others have.
    val releaseKeystore = System.getenv("CLICKSIP_KEYSTORE")?.let { file(it) }?.takeIf { it.exists() }
    signingConfigs {
        if (releaseKeystore != null) {
            create("clicksip") {
                storeFile = releaseKeystore
                storePassword = System.getenv("CLICKSIP_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("CLICKSIP_KEY_ALIAS") ?: "clicksip"
                keyPassword = System.getenv("CLICKSIP_KEY_PASSWORD") ?: System.getenv("CLICKSIP_KEYSTORE_PASSWORD")
            }
        }
    }

    buildTypes {
        debug {
            // Test builds install as a separate app and can never replace
            // the real ClickSIP on a phone.
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
        release {
            isMinifyEnabled = false
            signingConfig = releaseKeystore?.let { signingConfigs.getByName("clicksip") }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures {
        viewBinding = true
        buildConfig = true
    }
    packaging {
        jniLibs { useLegacyPackaging = true }
    }
}

dependencies {
    implementation("org.linphone:linphone-sdk-android:5.4.+")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.material:material:1.12.0")
    implementation("androidx.constraintlayout:constraintlayout:2.2.0")
    implementation("androidx.recyclerview:recyclerview:1.3.2")
    // Live intercom picture while ringing (RTSP through the PBX).
    implementation("androidx.media3:media3-exoplayer:1.5.1")
    implementation("androidx.media3:media3-exoplayer-rtsp:1.5.1")
    implementation(platform("com.google.firebase:firebase-bom:33.7.0"))
    implementation("com.google.firebase:firebase-messaging")
}
