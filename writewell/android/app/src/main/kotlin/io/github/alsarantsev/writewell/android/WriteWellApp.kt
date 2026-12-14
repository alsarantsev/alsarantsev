package io.github.alsarantsev.writewell.android

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.widget.Toast
import io.github.alsarantsev.writewell.core.AppSettings
import io.github.alsarantsev.writewell.core.DefaultEngineProvider
import io.github.alsarantsev.writewell.core.EngineProvider
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File

class WriteWellApp : Application() {
    lateinit var settings: SettingsRepository
        private set
    /** Checking engines (LanguageTool and Claude). Tests swap in offline fakes. */
    var engines: EngineProvider = DefaultEngineProvider()

    override fun onCreate() {
        super.onCreate()
        settings = SettingsRepository(File(filesDir, "settings.json"))
    }
}

val Context.writeWell: WriteWellApp get() = applicationContext as WriteWellApp

/** Settings stored as JSON in the app's private storage (other apps cannot read it). */
class SettingsRepository(private val file: File) {
    private val state = MutableStateFlow(load())
    val flow: StateFlow<AppSettings> = state.asStateFlow()
    val current: AppSettings get() = state.value

    // Android has no ANTHROPIC_API_KEY environment, and the desktop-only shortcut is irrelevant here.
    private fun load(): AppSettings =
        if (file.isFile) AppSettings.fromJson(file.readText()) else AppSettings()

    @Synchronized
    fun update(settings: AppSettings) {
        state.value = settings
        runCatching {
            val tmp = File(file.parentFile, "settings.json.tmp")
            tmp.writeText(AppSettings.toJson(settings))
            if (!tmp.renameTo(file)) {
                file.writeText(tmp.readText())
                tmp.delete()
            }
        }
    }

    fun addToDictionary(word: String) = update(current.copy(dictionary = current.dictionary + word))
}

fun Context.copyToClipboard(text: String) {
    val clipboard = getSystemService(ClipboardManager::class.java) ?: return
    clipboard.setPrimaryClip(ClipData.newPlainText("WriteWell", text))
    // Android 13+ shows its own confirmation.
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
        Toast.makeText(this, "Copied", Toast.LENGTH_SHORT).show()
    }
}
