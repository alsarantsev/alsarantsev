package io.github.alsarantsev.writewell.desktop

import java.io.File

enum class Os { WINDOWS, MAC, LINUX }

object Platform {
    val os: Os = System.getProperty("os.name").orEmpty().lowercase().let {
        when {
            it.contains("win") -> Os.WINDOWS
            it.contains("mac") || it.contains("darwin") -> Os.MAC
            else -> Os.LINUX
        }
    }

    /** "Ctrl" on Windows/Linux, "⌘" on macOS. */
    val copyKeyName: String get() = if (os == Os.MAC) "⌘" else "Ctrl"

    /** Where settings are stored, following each OS's conventions. */
    val dataDir: File by lazy {
        val home = System.getProperty("user.home")
        val dir = when (os) {
            Os.WINDOWS -> File(System.getenv("APPDATA") ?: "$home\\AppData\\Roaming", "WriteWell")
            Os.MAC -> File(home, "Library/Application Support/WriteWell")
            Os.LINUX -> File(System.getenv("XDG_CONFIG_HOME") ?: "$home/.config", "writewell")
        }
        dir.apply { mkdirs() }
    }
}
