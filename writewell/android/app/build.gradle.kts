import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.compiler)
}

android {
    namespace = "io.github.alsarantsev.writewell.android"
    compileSdk = libs.versions.android.compileSdk.get().toInt()
    // Compose 1.13 needs Android 37.1 APIs at compile time (runtime still works from minSdk).
    compileSdkMinor = libs.versions.android.compileSdkMinor.get().toInt()

    defaultConfig {
        applicationId = "io.github.alsarantsev.writewell"
        minSdk = libs.versions.android.minSdk.get().toInt()
        targetSdk = libs.versions.android.targetSdk.get().toInt()
        versionCode = 1
        versionName = "1.0.0"
    }

    sourceSets {
        // UI shared with the desktop app (common Compose APIs only).
        getByName("main").kotlin.srcDir("../../ui-shared/src")
    }

    // Release signing: set WRITEWELL_KEYSTORE (path to a .jks file), WRITEWELL_KEYSTORE_PASSWORD,
    // WRITEWELL_KEY_ALIAS and WRITEWELL_KEY_PASSWORD. Without them the release APK is signed with
    // the debug key, which is fine for trying the app but changes between machines and CI runs.
    val releaseKeystore = System.getenv("WRITEWELL_KEYSTORE")?.let(::file)?.takeIf { it.isFile }
    signingConfigs {
        if (releaseKeystore != null) {
            create("release") {
                storeFile = releaseKeystore
                storePassword = System.getenv("WRITEWELL_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("WRITEWELL_KEY_ALIAS")
                keyPassword = System.getenv("WRITEWELL_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName(if (releaseKeystore != null) "release" else "debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures { compose = true }

    // UI smoke tests run on the JVM with Robolectric (no emulator needed).
    testOptions { unitTests.isIncludeAndroidResources = true }

    packaging {
        resources {
            excludes += setOf(
                "/META-INF/{AL2.0,LGPL2.1}",
                "/META-INF/versions/9/OSGI-INF/MANIFEST.MF",
                "/META-INF/DEPENDENCIES",
                "/META-INF/INDEX.LIST",
            )
            pickFirsts += setOf("META-INF/LICENSE*", "META-INF/NOTICE*")
        }
    }
}

kotlin {
    compilerOptions { jvmTarget = JvmTarget.JVM_17 }
}

dependencies {
    implementation(project(":core"))
    implementation(libs.androidx.activity.compose)
    implementation(libs.compose.runtime)
    implementation(libs.compose.foundation)
    implementation(libs.compose.ui)
    implementation(libs.compose.material3)
    implementation(libs.kotlinx.coroutines.android)

    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.androidx.test.ext.junit)
    testImplementation(libs.androidx.compose.ui.test.junit4)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}
