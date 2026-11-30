import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// Pure-JVM module: models, catalog sync, search. No Android dependencies, so it is fast to test
// (./gradlew :core:test) and can be reused by a future installer/updater module.
plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
}

// No jvmToolchain(): that demands a specific JDK be installed. Instead compile to Java 17 bytecode with
// whatever JDK Gradle runs on (Android Studio's bundled JDK), matching the :app module.
java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}
kotlin { compilerOptions { jvmTarget.set(JvmTarget.JVM_17) } }

dependencies {
    api(libs.kotlinx.serialization.json)
    api(libs.kotlinx.coroutines.core)
    testImplementation(kotlin("test"))
}

tasks.test { useJUnit() }
