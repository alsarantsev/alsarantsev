package io.github.alsarantsev.writewell.desktop

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.ApplicationScope
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.rememberWindowState
import io.github.alsarantsev.writewell.ui.CheckPanel
import io.github.alsarantsev.writewell.ui.Hint
import io.github.alsarantsev.writewell.ui.Section
import io.github.alsarantsev.writewell.ui.SettingsForm
import io.github.alsarantsev.writewell.ui.SwitchRow
import io.github.alsarantsev.writewell.ui.WriteWellTheme
import io.github.alsarantsev.writewell.ui.panelActions

@Composable
fun ApplicationScope.MainWindow(app: DesktopApp, exitOnClose: Boolean) {
    Window(
        onCloseRequest = { if (exitOnClose) exitApplication() else app.mainVisible = false },
        visible = app.mainVisible,
        title = "WriteWell",
        icon = AppIcons.window,
        state = rememberWindowState(size = DpSize(1120.dp, 780.dp)),
    ) {
        WriteWellTheme(dark = isSystemInDarkTheme()) {
            Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                Column(Modifier.fillMaxSize()) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text("WriteWell", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(12.dp))
                        MainTab.entries.forEach { tab ->
                            FilterChip(selected = app.mainTab == tab, onClick = { app.mainTab = tab }, label = { Text(tab.label) })
                        }
                    }
                    HorizontalDivider()
                    when (app.mainTab) {
                        MainTab.CHECK -> EditorTab(app)
                        MainTab.SETTINGS -> SettingsTab(app)
                        MainTab.HELP -> HelpTab(app)
                    }
                }
            }
        }
    }
}

@Composable
private fun EditorTab(app: DesktopApp) {
    val controller = app.editorChecks
    val state by controller.state.collectAsState()
    var editor by remember { mutableStateOf(state.text) }
    // Accepting a suggestion changes the checked text: mirror it into the editor.
    LaunchedEffect(state.text) { if (state.started) editor = state.text }
    val stale = state.started && editor != state.text
    val check = { controller.check(editor) }

    Row(Modifier.fillMaxSize().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = editor,
                onValueChange = { editor = it },
                placeholder = { Text("Type or paste your text here, then press Check (${Platform.copyKeyName}+Enter).") },
                modifier = Modifier.weight(1f).fillMaxWidth().onPreviewKeyEvent {
                    if (it.type == KeyEventType.KeyDown && it.key == Key.Enter && (it.isCtrlPressed || it.isMetaPressed)) {
                        check()
                        true
                    } else {
                        false
                    }
                },
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Button(onClick = check, enabled = editor.isNotBlank()) { Text("Check") }
                OutlinedButton(onClick = { TextBridge.readClipboardText()?.let { editor = it } }) { Text("Paste") }
                TextButton(onClick = {
                    editor = ""
                    controller.check("")
                }) { Text("Clear") }
                Spacer(Modifier.weight(1f))
                Hint("${editor.length} characters")
            }
        }
        Surface(Modifier.weight(1f).fillMaxHeight(), shape = RoundedCornerShape(12.dp), tonalElevation = 1.dp) {
            when {
                !state.started || state.text.isBlank() && editor.isBlank() -> Centered("Suggestions will appear here.")
                stale -> Centered("The text has changed. Press Check to see new suggestions.")
                else -> CheckPanel(state, controller.panelActions(), Modifier.fillMaxSize(), previewMaxHeight = 200) {
                    Button(onClick = { TextBridge.writeClipboardText(state.text) }) { Text("Copy text") }
                }
            }
        }
    }
}

@Composable
private fun Centered(text: String) {
    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) { Hint(text) }
}

@Composable
private fun SettingsTab(app: DesktopApp) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 760.dp).verticalScroll(rememberScrollState()).padding(16.dp)) {
            SettingsForm(app.settings, app::updateSettings) {
                Section("Shortcut") {
                    SwitchRow(
                        "Press ${Platform.copyKeyName}+C twice to check",
                        "Select text in any app and press ${Platform.copyKeyName}+C twice quickly. A popup with suggestions opens next to the mouse pointer.",
                        app.settings.doubleCopyTrigger,
                    ) { app.updateSettings(app.settings.copy(doubleCopyTrigger = it)) }
                    app.triggerProblem?.let { Text("Shortcut unavailable: $it", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                    if (Platform.os == Os.MAC) {
                        Hint("macOS asks for permission once: allow WriteWell in System Settings › Privacy & Security › Accessibility and › Input Monitoring, then restart WriteWell.")
                    }
                    Hint("You can also use the tray / menu-bar icon › Check clipboard text.")
                }
                Section("About") {
                    Hint("WriteWell 1.0.0 · Settings are stored in ${Platform.dataDir.absolutePath}")
                    Hint("Text is sent only to the services you enable above: LanguageTool and/or Anthropic (Claude).")
                }
            }
        }
    }
}

@Composable
private fun HelpTab(app: DesktopApp) {
    val key = Platform.copyKeyName
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier.widthIn(max = 760.dp).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Section("Check text in any app") {
                Text("1. Select text in any program: email, browser, Word, Slack, WhatsApp Desktop…")
                Text("2. Press $key+C twice quickly.")
                Text("3. Review the suggestions in the popup: Accept, Dismiss, or Accept all.")
                Text("4. Press Replace ($key+Enter) to paste the corrected text over your selection, or Copy to take it yourself.")
                Hint("Esc closes the popup. The tray / menu-bar icon stays available while WriteWell runs.")
            }
            Section("What gets checked") {
                Text("• Spelling and Grammar: LanguageTool (free) and Claude AI.")
                Text("• Wording and Coherence: Claude AI, plus LanguageTool's style rules in picky mode.")
                Text("• Rewrite: Claude rewrites the whole text: improve, more formal, friendlier, shorter or simpler.")
            }
            Section("Getting the most out of it") {
                Text("Add a Claude API key in Settings for wording and coherence suggestions.")
                Hint("Create a key at console.anthropic.com › API keys. Usage is billed by Anthropic per check; Haiku is the cheapest model.")
                if (Platform.os == Os.MAC) {
                    Text("On macOS, allow WriteWell under Privacy & Security › Accessibility and › Input Monitoring so the shortcut and Replace work.")
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { app.mainTab = MainTab.SETTINGS }) { Text("Open Settings") }
                OutlinedButton(onClick = { app.mainTab = MainTab.CHECK }) { Text("Try it in the editor") }
            }
        }
    }
}
