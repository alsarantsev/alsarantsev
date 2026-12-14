package io.github.alsarantsev.writewell.desktop

import com.github.kwhat.jnativehook.GlobalScreen
import com.github.kwhat.jnativehook.NativeHookException
import com.github.kwhat.jnativehook.NativeInputEvent
import com.github.kwhat.jnativehook.keyboard.NativeKeyEvent
import com.github.kwhat.jnativehook.keyboard.NativeKeyListener
import java.util.logging.Level
import java.util.logging.Logger

/**
 * Detects "copy twice" (Ctrl+C, Ctrl+C or ⌘C, ⌘C within half a second) in any application.
 * The first press copies the selection as usual, so the selected text is already on the
 * clipboard when [onTrigger] runs. Nothing is intercepted or recorded: the listener only looks
 * at the C key while Ctrl/⌘ is held.
 */
class DoubleCopyTrigger(private val onTrigger: () -> Unit) : NativeKeyListener {

    private var lastCopyAt = 0L
    private var cIsDown = false
    var isRunning = false
        private set
    var lastError: String? = null
        private set

    fun start(): Boolean {
        if (isRunning) return true
        Logger.getLogger(GlobalScreen::class.java.getPackage().name).apply {
            level = Level.WARNING
            useParentHandlers = false
        }
        return try {
            GlobalScreen.registerNativeHook()
            GlobalScreen.addNativeKeyListener(this)
            isRunning = true
            lastError = null
            true
        } catch (e: NativeHookException) {
            lastError = e.message ?: "The keyboard hook could not be started."
            false
        } catch (e: Throwable) {
            lastError = "Keyboard hook unavailable on this system (${e.javaClass.simpleName})."
            false
        }
    }

    fun stop() {
        if (!isRunning) return
        runCatching {
            GlobalScreen.removeNativeKeyListener(this)
            GlobalScreen.unregisterNativeHook()
        }
        isRunning = false
    }

    override fun nativeKeyPressed(e: NativeKeyEvent) {
        if (e.keyCode != NativeKeyEvent.VC_C) return
        if (cIsDown) return // key auto-repeat while held down
        cIsDown = true
        val copyMask = if (Platform.os == Os.MAC) NativeInputEvent.META_MASK else NativeInputEvent.CTRL_MASK
        val otherMask = NativeInputEvent.SHIFT_MASK or NativeInputEvent.ALT_MASK or
            (if (Platform.os == Os.MAC) NativeInputEvent.CTRL_MASK else NativeInputEvent.META_MASK)
        if (e.modifiers and copyMask == 0 || e.modifiers and otherMask != 0) {
            lastCopyAt = 0
            return
        }
        val now = System.currentTimeMillis()
        if (now - lastCopyAt <= WINDOW_MS) {
            lastCopyAt = 0
            onTrigger()
        } else {
            lastCopyAt = now
        }
    }

    override fun nativeKeyReleased(e: NativeKeyEvent) {
        if (e.keyCode == NativeKeyEvent.VC_C) cIsDown = false
    }

    private companion object {
        const val WINDOW_MS = 500L
    }
}
