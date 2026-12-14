// Shared, UI-free checking engine used by both the desktop and the Android app.
// Plain Kotlin/JVM so it compiles for desktop JVMs and for Android (via D8).
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.jvm)
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions { jvmTarget = JvmTarget.JVM_17 }
}

dependencies {
    api(libs.kotlinx.coroutines.core)
    implementation(libs.anthropic.java)
    implementation(libs.okhttp)
    implementation(libs.jackson.module.kotlin)

    testImplementation(libs.kotlin.test.junit)
    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(libs.kotlinx.coroutines.test)
}
