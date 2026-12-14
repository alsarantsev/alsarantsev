package io.github.alsarantsev.writewell.desktop

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.window.WindowDraggableArea
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.rememberWindowState
import io.github.alsarantsev.writewell.ui.CheckPanel
import io.github.alsarantsev.writewell.ui.Hint
import io.github.alsarantsev.writewell.ui.WriteWellTheme
import io.github.alsarantsev.writewell.ui.panelActions
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.awt.KeyboardFocusManager
import java.awt.event.WindowEvent
import java.awt.event.WindowFocusListener

/** The small always-on-top window that appears next to the mouse after Ctrl+C twice. */
@Composable
fun CheckPopup(app: DesktopApp) {
    val windowState = rememberWindowState(
        size = DpSize(DesktopApp.POPUP_WIDTH.dp, DesktopApp.POPUP_HEIGHT.dp),
        position = app.popupPosition,
    )
    LaunchedEffect(app.popupPosition) { windowState.position = app.popupPosition }

    Window(
        onCloseRequest = app::closePopup,
        visible = app.popupVisible,
        title = "WriteWell",
        icon = AppIcons.window,
        undecorated = true,
        alwaysOnTop = true,
        resizable = true,
        state = windowState,
        onPreviewKeyEvent = { e ->
            when {
                e.type != KeyEventType.KeyDown -> false
                e.key == Key.Escape -> {
                    app.closePopup(); true
                }
                e.key == Key.Enter && (e.isCtrlPressed || e.isMetaPressed) -> {
                    if (app.canReplace) app.replaceInApp() else app.copyResult()
                    true
                }
                else -> false
            }
        },
    ) {
        val scope = rememberCoroutineScope()
        LaunchedEffect(app.popupFocusRequest) {
            if (app.popupVisible) {
                delay(50)
                TextBridge.focus(window)
            }
        }
        // Hide when the user clicks into another application (but not into our own menus).
        DisposableEffect(window) {
            val listener = object : WindowFocusListener {
                override fun windowGainedFocus(e: WindowEvent) = Unit
                override fun windowLostFocus(e: WindowEvent) {
                    scope.launch {
                        delay(200)
                        val ours = KeyboardFocusManager.getCurrentKeyboardFocusManager().activeWindow
                        if (ours == null && app.popupVisible && !app.demo) app.closePopup()
                    }
                }
            }
            window.addWindowFocusListener(listener)
            onDispose { window.removeWindowFocusListener(listener) }
        }

        val state by app.popupChecks.state.collectAsState()
        WriteWellTheme(dark = isSystemInDarkTheme()) {
            Surface(
                Modifier.fillMaxSize(),
                color = MaterialTheme.colorScheme.background,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Column(Modifier.fillMaxSize()) {
                    WindowDraggableArea {
                        Row(
                            Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Image(AppIcons.window, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("WriteWell", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.weight(1f))
                            TextButton(onClick = app::openPopupTextInEditor) { Text("Open in editor") }
                            TextButton(onClick = { app.openMain(MainTab.SETTINGS) }) { Text("Settings") }
                            TextButton(onClick = app::closePopup) { Text("✕") }
                        }
                    }
                    app.popupHint?.let {
                        Row(Modifier.padding(horizontal = 12.dp)) { Hint(it) }
                    }
                    CheckPanel(state, app.popupChecks.panelActions(), Modifier.weight(1f).fillMaxWidth()) {
                        OutlinedButton(onClick = app::copyResult, enabled = state.text.isNotEmpty()) { Text("Copy") }
                        if (app.canReplace) {
                            Button(onClick = app::replaceInApp, enabled = state.isModified) { Text("Replace") }
                        }
                    }
                }
            }
        }
    }
}
