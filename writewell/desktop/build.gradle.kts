import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.compose.multiplatform)
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions { jvmTarget = JvmTarget.JVM_17 }
    // UI shared with the Android app (common Compose APIs only).
    sourceSets.named("main") { kotlin.srcDir("../ui-shared/src") }
}

dependencies {
    implementation(project(":core"))
    implementation(compose.desktop.currentOs)
    implementation(libs.compose.material3)
    implementation(libs.kotlinx.coroutines.swing)
    implementation(libs.jnativehook)
    implementation(libs.jna.platform)
}

val appVersion = "1.0.0"

compose.desktop {
    application {
        mainClass = "io.github.alsarantsev.writewell.desktop.MainKt"
        jvmArgs += listOf("-Dfile.encoding=UTF-8", "-Dapple.awt.application.name=WriteWell")

        nativeDistributions {
            targetFormats(TargetFormat.Dmg, TargetFormat.Msi, TargetFormat.Deb)
            packageName = "WriteWell"
            packageVersion = appVersion
            description = "Grammar, spelling, wording and coherence checker"
            vendor = "WriteWell"
            copyright = "© 2026 WriteWell contributors. MIT License."
            licenseFile.set(rootProject.file("LICENSE"))
            modules(
                "java.desktop", "java.logging", "java.naming", "java.net.http", "java.prefs",
                "java.sql", "java.management", "jdk.crypto.ec", "jdk.unsupported", "jdk.accessibility",
            )

            macOS {
                bundleID = "io.github.alsarantsev.writewell"
                iconFile.set(project.file("icons/WriteWell.icns"))
                // Menu-bar app: no Dock icon, like other always-running helpers.
                infoPlist {
                    extraKeysRawXml = """
                        <key>LSUIElement</key>
                        <true/>
                        <key>NSAppleEventsUsageDescription</key>
                        <string>WriteWell switches back to the app you were writing in to paste the corrected text.</string>
                    """.trimIndent()
                }
            }
            windows {
                iconFile.set(project.file("icons/WriteWell.ico"))
                menuGroup = "WriteWell"
                shortcut = true
                perUserInstall = true
                dirChooser = true
                upgradeUuid = "6f1c8a52-3c1e-4c43-9a7e-2b8f5d0e9a41"
            }
            linux {
                iconFile.set(project.file("icons/WriteWell.png"))
            }
        }
    }
}
