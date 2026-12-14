package io.github.alsarantsev.writewell.desktop

import com.sun.jna.Native
import com.sun.jna.platform.win32.User32
import com.sun.jna.platform.win32.WinDef
import java.awt.Robot
import java.awt.Toolkit
import java.awt.Window
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.StringSelection
import java.awt.event.KeyEvent
import java.util.concurrent.TimeUnit

/** The app the user was typing in, so we can return to it and paste the corrected text. */
sealed interface SourceApp {
    fun activate()

    data class WindowsWindow(val hwnd: WinDef.HWND) : SourceApp {
        override fun activate() {
            runCatching { Win32Focus.bringToFront(hwnd) }
        }
    }

    data class MacApp(val bundleId: String?, val path: String?) : SourceApp {
        override fun activate() {
            when {
                bundleId != null -> Shell.run("open", "-b", bundleId)
                path != null -> Shell.run("open", "-a", path)
            }
        }
    }
}

/** Clipboard access, keystroke simulation and window focus, per operating system. */
object TextBridge {

    fun readClipboardText(): String? {
        repeat(5) {
            try {
                val clip = Toolkit.getDefaultToolkit().systemClipboard
                return if (clip.isDataFlavorAvailable(DataFlavor.stringFlavor)) clip.getData(DataFlavor.stringFlavor) as String else null
            } catch (e: IllegalStateException) {
                Thread.sleep(40) // another app is holding the clipboard (Windows)
            } catch (e: Exception) {
                return null
            }
        }
        return null
    }

    fun writeClipboardText(text: String) {
        repeat(5) {
            try {
                Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(text), null)
                return
            } catch (e: IllegalStateException) {
                Thread.sleep(40)
            }
        }
    }

    /** Remembers the window/app that currently has focus. Call before showing our popup. */
    fun captureSourceApp(): SourceApp? = runCatching {
        when (Platform.os) {
            Os.WINDOWS -> User32.INSTANCE.GetForegroundWindow()?.let { SourceApp.WindowsWindow(it) }
            Os.MAC -> frontmostMacApp()
            Os.LINUX -> null
        }
    }.getOrNull()

    /** Simulates Ctrl+V / ⌘V. Needs the Accessibility permission on macOS. Call off the UI thread. */
    fun pasteKeystroke() {
        val robot = Robot()
        val modifier = if (Platform.os == Os.MAC) KeyEvent.VK_META else KeyEvent.VK_CONTROL
        robot.keyPress(modifier)
        robot.delay(30)
        robot.keyPress(KeyEvent.VK_V)
        robot.delay(30)
        robot.keyRelease(KeyEvent.VK_V)
        robot.keyRelease(modifier)
    }

    /** Tries hard to give our popup keyboard focus even though another app was in front. */
    fun focus(window: Window) {
        window.toFront()
        window.requestFocus()
        if (Platform.os == Os.WINDOWS) {
            runCatching { Win32Focus.bringToFront(WinDef.HWND(Native.getComponentPointer(window))) }
        }
    }

    private fun frontmostMacApp(): SourceApp? {
        // lsappinfo needs no extra permissions, unlike scripting System Events.
        val asn = Shell.run("lsappinfo", "front")?.trim()?.takeIf { it.startsWith("ASN:") }
        val bundleId = asn?.let { Shell.run("lsappinfo", "info", "-only", "bundleid", it) }
            ?.let { Regex("\"CFBundleIdentifier\"\\s*=\\s*\"([^\"]+)\"").find(it)?.groupValues?.get(1) }
        if (bundleId != null) return SourceApp.MacApp(bundleId, null)
        val path = Shell.run("osascript", "-e", "POSIX path of (path to frontmost application)")?.trim()?.ifBlank { null }
        return path?.let { SourceApp.MacApp(null, it) }
    }
}

private object Win32Focus {
    /** SetForegroundWindow only works for the foreground thread, so briefly attach to it. */
    fun bringToFront(target: WinDef.HWND) {
        val user32 = User32.INSTANCE
        val foreground = user32.GetForegroundWindow()
        val fgThread = user32.GetWindowThreadProcessId(foreground, null)
        val targetThread = user32.GetWindowThreadProcessId(target, null)
        val attach = fgThread != 0 && fgThread != targetThread
        if (attach) user32.AttachThreadInput(WinDef.DWORD(fgThread.toLong()), WinDef.DWORD(targetThread.toLong()), true)
        try {
            user32.ShowWindow(target, User32.SW_SHOW)
            user32.SetForegroundWindow(target)
            user32.SetFocus(target)
        } finally {
            if (attach) user32.AttachThreadInput(WinDef.DWORD(fgThread.toLong()), WinDef.DWORD(targetThread.toLong()), false)
        }
    }
}

internal object Shell {
    fun run(vararg command: String): String? = runCatching {
        val p = ProcessBuilder(*command).redirectErrorStream(true).start()
        val out = p.inputStream.bufferedReader().readText()
        if (!p.waitFor(3, TimeUnit.SECONDS)) {
            p.destroy()
            null
        } else if (p.exitValue() == 0) out else null
    }.getOrNull()
}
