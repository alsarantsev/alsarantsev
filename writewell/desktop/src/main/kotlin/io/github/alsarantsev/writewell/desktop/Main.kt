package io.github.alsarantsev.writewell.desktop

import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.window.ApplicationScope
import androidx.compose.ui.window.Tray
import androidx.compose.ui.window.application
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import java.awt.SystemTray
import java.io.File
import java.io.RandomAccessFile
import java.nio.channels.FileLock
import javax.imageio.ImageIO
import javax.swing.JOptionPane
import kotlin.system.exitProcess

fun main(args: Array<String>) {
    val demo = "--demo" in args || System.getenv("WRITEWELL_DEMO") == "1"
    if (Platform.os == Os.MAC) System.setProperty("apple.awt.UIElement", "true")

    if (!demo && !SingleInstance.acquire()) {
        JOptionPane.showMessageDialog(
            null,
            "WriteWell is already running.\nLook for its icon in the system tray (Windows) or the menu bar (macOS).",
            "WriteWell",
            JOptionPane.INFORMATION_MESSAGE,
        )
        return
    }

    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    application {
        val app = remember { DesktopApp(scope, demo).also { it.start() } }
        DisposableEffect(Unit) { onDispose { app.shutdown() } }
        val hasTray = remember { runCatching { SystemTray.isSupported() }.getOrDefault(false) }
        if (hasTray) AppTray(app)
        MainWindow(app, exitOnClose = !hasTray)
        CheckPopup(app)
    }
    exitProcess(0)
}

@androidx.compose.runtime.Composable
private fun ApplicationScope.AppTray(app: DesktopApp) {
    Tray(
        icon = AppIcons.tray,
        tooltip = "WriteWell: press ${Platform.copyKeyName}+C twice to check selected text",
        onAction = { app.openMain() },
        menu = {
            Item("Check clipboard text", onClick = app::checkClipboard)
            Item("Open WriteWell", onClick = { app.openMain(MainTab.CHECK) })
            Item("Settings", onClick = { app.openMain(MainTab.SETTINGS) })
            Separator()
            Item("Quit WriteWell", onClick = {
                app.shutdown()
                exitApplication()
            })
        },
    )
}

object AppIcons {
    val window: Painter by lazy { load("writewell-icon.png") }
    val tray: Painter by lazy { load("writewell-tray.png") }

    private fun load(name: String): Painter {
        val stream = AppIcons::class.java.classLoader.getResourceAsStream(name) ?: error("Missing resource $name")
        return BitmapPainter(stream.use { ImageIO.read(it) }.toComposeImageBitmap())
    }
}

/** Prevents two copies from running (two keyboard hooks would open two popups). */
private object SingleInstance {
    private var lock: FileLock? = null

    fun acquire(): Boolean = runCatching {
        val file = File(Platform.dataDir, ".lock")
        val channel = RandomAccessFile(file, "rw").channel
        lock = channel.tryLock()
        lock != null
    }.getOrDefault(true)
}
