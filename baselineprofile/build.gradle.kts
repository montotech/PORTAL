plugins {
    alias(libs.plugins.android.test)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.androidx.baselineprofile)
}

// Records which code the app runs while it starts and while someone uses it, so Android can precompile exactly that
// code at install time instead of interpreting it at first (the biggest cold-start and first-scroll win on slow
// devices). Runs the app on a connected phone or handheld: ./gradlew :app:generateBaselineProfile
android {
    namespace = "games.androidports.baselineprofile"
    compileSdk = 35

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }

    defaultConfig {
        // Profiles are recorded on Android 9+ (this is the test app's minimum, not PORTAL's own).
        minSdk = 28
        targetSdk = 35
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    targetProjectPath = ":app"
}

baselineProfile {
    // The device plugged in over USB (or Wi-Fi debugging); no emulator image to download.
    useConnectedDevices = true
}

dependencies {
    implementation(libs.androidx.test.ext.junit)
    implementation(libs.androidx.uiautomator)
    implementation(libs.androidx.benchmark.macro.junit4)
}
