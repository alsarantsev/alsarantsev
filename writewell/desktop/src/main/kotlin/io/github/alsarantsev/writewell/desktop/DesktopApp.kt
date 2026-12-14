package io.github.alsarantsev.writewell.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.WindowPosition
import io.github.alsarantsev.writewell.core.AppSettings
import io.github.alsarantsev.writewell.core.CheckController
import io.github.alsarantsev.writewell.core.DefaultEngineProvider
import io.github.alsarantsev.writewell.core.EngineProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.awt.GraphicsEnvironment
import java.awt.MouseInfo
import java.awt.Toolkit

enum class MainTab(val label: String) { CHECK("Check text"), SETTINGS("Settings"), HELP("How to use") }

/** App-wide state for the desktop app. All mutating methods run on the Swing UI thread. */
class DesktopApp(private val scope: CoroutineScope, val demo: Boolean) {
    private val store = SettingsStore()
    val firstRun = store.isFirstRun

    var settings by mutableStateOf(store.load())
        private set

    private val engines: EngineProvider = if (demo) DemoEngines else DefaultEngineProvider(allowEnvironmentCredentials = true)

    val popupChecks = CheckController(scope, { settings }, engines, ::addToDictionary)
    val editorChecks = CheckController(scope, { settings }, engines, ::addToDictionary)

    var popupVisible by mutableStateOf(false)
        private set
    var popupPosition by mutableStateOf<WindowPosition>(WindowPosition.PlatformDefault)
        private set
    /** Bumped every time the popup should grab keyboard focus. */
    var popupFocusRequest by mutableIntStateOf(0)
        private set
    var popupHint by mutableStateOf<String?>(null)
        private set
    var canReplace by mutableStateOf(false)
        private set

    var mainVisible by mutableStateOf(firstRun)
    var mainTab by mutableStateOf(if (firstRun) MainTab.HELP else MainTab.CHECK)

    var triggerProblem by mutableStateOf<String?>(null)
        private set

    private var source: SourceApp? = null
    private val trigger = DoubleCopyTrigger { onDoubleCopy() }

    fun start() {
        applyTrigger()
        if (demo) showPopup(DemoEngines.SAMPLE, null, hint = "Demo mode: sample results, no network.")
    }

    fun shutdown() {
        trigger.stop()
        popupChecks.cancel()
        editorChecks.cancel()
    }

    fun updateSettings(new: AppSettings) {
        val triggerChanged = new.doubleCopyTrigger != settings.doubleCopyTrigger
        settings = new
        store.save(new)
        if (triggerChanged) applyTrigger()
    }

    private fun addToDictionary(word: String) {
        updateSettings(settings.copy(dictionary = settings.dictionary + word))
    }

    private fun applyTrigger() {
        if (demo) return
        if (settings.doubleCopyTrigger) {
            triggerProblem = if (trigger.start()) null else trigger.lastError
        } else {
            trigger.stop()
            triggerProblem = null
        }
    }

    /** Runs on the keyboard-hook thread: hand off immediately so typing is never slowed down. */
    private fun onDoubleCopy() {
        scope.launch(Dispatchers.IO) {
            val app = TextBridge.captureSourceApp()
            delay(CLIPBOARD_SETTLE_MS)
            val text = TextBridge.readClipboardText()
            withContext(Dispatchers.Main) {
                if (text.isNullOrBlank()) {
                    showPopup("", null, hint = "Select some text first, then press ${Platform.copyKeyName}+C twice.")
                } else {
                    showPopup(text, app)
                }
            }
        }
    }

    /** Tray / menu action: check whatever text is on the clipboard. */
    fun checkClipboard() {
        val text = TextBridge.readClipboardText()
        if (text.isNullOrBlank()) {
            showPopup("", null, hint = "The clipboard has no text. Copy some text first.")
        } else {
            showPopup(text, null, hint = "Checking clipboard text. Use Copy to take the result.")
        }
    }

    fun showPopup(text: String, from: SourceApp?, hint: String? = null) {
        source = from
        canReplace = from != null
        popupHint = hint
        popupPosition = positionNearCursor()
        popupChecks.check(text)
        popupVisible = true
        popupFocusRequest++
    }

    fun closePopup() {
        popupVisible = false
        popupChecks.cancel()
    }

    /** Puts the corrected text on the clipboard and pastes it over the selection in the original app. */
    fun replaceInApp() {
        val text = popupChecks.text
        val target = source
        TextBridge.writeClipboardText(text)
        closePopup()
        if (target == null) return
        scope.launch(Dispatchers.IO) {
            delay(120)
            target.activate()
            delay(if (Platform.os == Os.MAC) 450 else 220)
            runCatching { TextBridge.pasteKeystroke() }
        }
    }

    fun copyResult() {
        TextBridge.writeClipboardText(popupChecks.text)
        closePopup()
    }

    fun openMain(tab: MainTab? = null) {
        if (tab != null) mainTab = tab
        mainVisible = true
    }

    fun openPopupTextInEditor() {
        val text = popupChecks.text
        closePopup()
        mainTab = MainTab.CHECK
        mainVisible = true
        editorChecks.check(text)
    }

    private fun positionNearCursor(): WindowPosition {
        val pointer = runCatching { MouseInfo.getPointerInfo()?.location }.getOrNull() ?: return WindowPosition.PlatformDefault
        val config = GraphicsEnvironment.getLocalGraphicsEnvironment().screenDevices
            .map { it.defaultConfiguration }
            .firstOrNull { it.bounds.contains(pointer) } ?: return WindowPosition.PlatformDefault
        val insets = Toolkit.getDefaultToolkit().getScreenInsets(config)
        val left = config.bounds.x + insets.left
        val top = config.bounds.y + insets.top
        val right = config.bounds.x + config.bounds.width - insets.right
        val bottom = config.bounds.y + config.bounds.height - insets.bottom
        val x = (pointer.x + 16).coerceIn(left, (right - POPUP_WIDTH).coerceAtLeast(left))
        val below = pointer.y + 24
        val y = if (below + POPUP_HEIGHT <= bottom) below else (pointer.y - POPUP_HEIGHT - 12).coerceAtLeast(top)
        return WindowPosition(x.dp, y.dp)
    }

    companion object {
        const val POPUP_WIDTH = 470
        const val POPUP_HEIGHT = 620
        private const val CLIPBOARD_SETTLE_MS = 150L
    }
}
