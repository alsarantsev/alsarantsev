package io.github.alsarantsev.writewell.desktop

import io.github.alsarantsev.writewell.core.AppSettings
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.nio.file.attribute.PosixFilePermissions

/** Saves settings as JSON in the user's app-data folder. The file is readable by the owner only. */
class SettingsStore(private val file: File = File(Platform.dataDir, "settings.json")) {

    fun load(): AppSettings = if (file.isFile) AppSettings.fromJson(file.readText()) else AppSettings()

    fun save(settings: AppSettings) {
        runCatching {
            val tmp = File(file.parentFile, "settings.json.tmp")
            tmp.writeText(AppSettings.toJson(settings))
            restrictToOwner(tmp)
            Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        }.onFailure { System.err.println("WriteWell: could not save settings: ${it.message}") }
    }

    val isFirstRun: Boolean get() = !file.exists()

    private fun restrictToOwner(f: File) {
        if (Platform.os == Os.WINDOWS) return // %APPDATA% is already private to the user
        runCatching { Files.setPosixFilePermissions(f.toPath(), PosixFilePermissions.fromString("rw-------")) }
    }
}
