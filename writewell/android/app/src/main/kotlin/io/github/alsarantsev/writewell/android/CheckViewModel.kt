package io.github.alsarantsev.writewell.android

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.alsarantsev.writewell.core.CheckController

/** Keeps a check alive across configuration changes (rotation, dark mode, …). */
class CheckViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as WriteWellApp

    val controller = CheckController(
        scope = viewModelScope,
        settings = { app.settings.current },
        engineProvider = app.engines,
        onAddToDictionary = app.settings::addToDictionary,
    )

    /** The text this view model was started with, so a re-created activity doesn't check twice. */
    var startedWith: String? = null

    fun startOnce(text: String) {
        if (startedWith == text) return
        startedWith = text
        controller.check(text)
    }

    override fun onCleared() {
        controller.cancel()
    }
}
