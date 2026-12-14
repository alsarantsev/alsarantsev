// Desktop build (Windows / macOS / Linux) + the shared engine.
// The Android app lives in ./android as its own Gradle build (it reuses ../core),
// so the desktop app can be built without the Android SDK.
rootProject.name = "writewell"

pluginManagement {
    repositories {
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositories {
        mavenCentral()
        google()
    }
}

include(":core")
include(":desktop")
