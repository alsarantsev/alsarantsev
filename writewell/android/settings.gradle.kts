// Android app. Shares the engine (../core) and UI (../ui-shared) with the desktop app.
// Build from this folder:  ./gradlew assembleDebug
rootProject.name = "writewell-android"

pluginManagement {
    repositories {
        google {
            mavenContent {
                includeGroupAndSubgroups("androidx")
                includeGroupAndSubgroups("com.android")
                includeGroupAndSubgroups("com.google")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
    }
    versionCatalogs {
        create("libs") { from(files("../gradle/libs.versions.toml")) }
    }
}

include(":app")
include(":core")
project(":core").projectDir = file("../core")
