import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.androidx.baselineprofile)
}

// The release key's details live in keystore.properties at the project root (never committed; see
// keystore.properties.example). Without that file, release builds fall back to the debug key so they still build.
val keyProps = Properties().apply {
    val f = rootProject.file("keystore.properties")
    if (f.isFile) f.inputStream().use { input -> load(input) }
}
val releaseKeyFile: File? = keyProps.getProperty("storeFile")?.let { path ->
    listOf(rootProject.file(path), project.file(path)).firstOrNull { f -> f.isFile }
}

android {
    // The code's own package (namespace) stays games.androidports.app; only the installed app's ID changed.
    namespace = "games.androidports.app"
    compileSdk = 35

    defaultConfig {
        // PORTAL Launcher. Permanent once published: changing it again makes a separate app.
        applicationId = "games.portallauncher.app"
        minSdk = 26 // Android 8.0
        targetSdk = 35
        versionCode = 1
        versionName = "0.1.0"
        buildConfigField("String", "CATALOG_URL", "\"https://catalog.androidports.games\"")
        // The catalog Worker's write endpoints (compatibility reports, port suggestions).
        buildConfigField("String", "API_URL", "\"https://api.androidports.games\"")
        // PORTAL's own GitHub repo ("owner/repo"), where new versions of the app are released. The app checks its latest
        // full release and offers the update in the app (Home and Settings). Empty: no update check.
        buildConfigField("String", "RELEASE_REPO", "\"montotech/portal\"")
    }

    signingConfigs {
        if (releaseKeyFile != null) create("release") {
            storeFile = releaseKeyFile
            storePassword = keyProps.getProperty("storePassword")
            keyAlias = keyProps.getProperty("keyAlias")
            keyPassword = keyProps.getProperty("keyPassword")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Signed with the release key when keystore.properties is set up; otherwise (e.g. on another computer) with
            // the debug key, which must never be used for a build you share.
            signingConfig = signingConfigs.getByName(if (releaseKeyFile != null) "release" else "debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

// Treat the catalog's data classes as stable (see compose_stability.conf), so unchanged cards skip recomposition.
composeCompiler {
    stabilityConfigurationFile.set(rootProject.layout.projectDirectory.file("compose_stability.conf"))
}

// The baseline profile comes from the :baselineprofile module (./gradlew :app:generateBaselineProfile) and is saved in
// app/src/release/generated/baselineProfiles, so release builds always ship the latest one.
baselineProfile {
    // Lays the app's startup code out together in the dex files (works with R8, which release builds use).
    dexLayoutOptimization = true
}

dependencies {
    implementation(project(":core"))
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    implementation(libs.compose.material.icons)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.okhttp)
    implementation(libs.coil.compose)
    // Installs Compose's ahead-of-time startup profile on sideloaded installs (Play does this itself).
    implementation(libs.androidx.profileinstaller)
    // Periodic check for port updates in the background.
    implementation(libs.androidx.work.runtime)
    // Where the app's profile is produced.
    baselineProfile(project(":baselineprofile"))
}
