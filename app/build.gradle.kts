plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.compiler)
}

val javaVersion = 11
android {
    namespace = "be.mygod.vpnhotspot"

    compileOptions {
        sourceCompatibility(javaVersion)
        targetCompatibility(javaVersion)
    }
    compileSdk = 37
    defaultConfig {
        applicationId = "app.vpnify"
        minSdk = 29
        targetSdk = 37
        versionCode = 10600
        versionName = "1.0.6"
        ndk {
            abiFilters += listOf("arm64-v8a")
        }
    }
    buildFeatures {
        buildConfig = true
        compose = true
    }
    signingConfigs {
        create("vpnify") {
            val ksPath = System.getenv("VPNIFY_KEYSTORE_PATH")
            if (ksPath != null) {
                storeFile = file(ksPath)
                storePassword = System.getenv("VPNIFY_KEY_PASSWORD")
                keyAlias = "routify"
                keyPassword = System.getenv("VPNIFY_KEY_PASSWORD")
                enableV1Signing = true
                enableV2Signing = true
                enableV3Signing = true
            }
        }
    }
    buildTypes {
        release {
            isShrinkResources = true
            signingConfig = if (System.getenv("VPNIFY_KEYSTORE_PATH") != null) signingConfigs.getByName("vpnify") else signingConfigs.getByName("debug")
            isMinifyEnabled = true
            vcsInfo.include = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
    // The engine runs libxray.so from the app's native library folder, so the native code must be
    // extracted on install instead of loaded straight from the APK.
    packaging.jniLibs.useLegacyPackaging = true
    packaging.resources.excludes += listOf("**/*.kotlin_*", "META-INF/versions/**")
    lint.disable += "MissingTranslation"
    lint.checkReleaseBuilds = false
    lint.abortOnError = false
}

dependencies {
    implementation(platform(libs.compose.bom))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
    implementation("androidx.core:core-splashscreen:1.0.1")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation(libs.activity.compose)
    implementation(libs.core)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.zxing.core)
    implementation(libs.timber)
}
