package io.github.alsarantsev.writewell.android

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import io.github.alsarantsev.writewell.ui.CheckPanel
import io.github.alsarantsev.writewell.ui.Hint
import io.github.alsarantsev.writewell.ui.Section
import io.github.alsarantsev.writewell.ui.SettingsForm
import io.github.alsarantsev.writewell.ui.WriteWellTheme
import io.github.alsarantsev.writewell.ui.panelActions

class MainActivity : ComponentActivity() {
    private val model: CheckViewModel by viewModels()

    private enum class Tab(val label: String) { SETUP("Start"), CHECK("Check"), SETTINGS("Settings") }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val initialTab = when (intent.getStringExtra(EXTRA_TAB)) {
            "settings" -> Tab.SETTINGS
            "check" -> Tab.CHECK
            else -> if (writeWell.settings.current.hasClaudeKey) Tab.CHECK else Tab.SETUP
        }
        setContent {
            WriteWellTheme(dark = isSystemInDarkTheme()) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    var tab by rememberSaveable { mutableStateOf(initialTab) }
                    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
                        Row(
                            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text("WriteWell", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.padding(4.dp))
                            Tab.entries.forEach { t ->
                                FilterChip(selected = tab == t, onClick = { tab = t }, label = { Text(t.label) })
                            }
                        }
                        HorizontalDivider()
                        when (tab) {
                            Tab.SETUP -> SetupTab(onOpenSettings = { tab = Tab.SETTINGS }, onTry = { tab = Tab.CHECK })
                            Tab.CHECK -> CheckTab()
                            Tab.SETTINGS -> SettingsTab()
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun CheckTab() {
        val state by model.controller.state.collectAsState()
        var editor by rememberSaveable { mutableStateOf("") }
        LaunchedEffect(state.text) { if (state.started) editor = state.text }
        val stale = state.started && editor != state.text

        Column(Modifier.fillMaxSize().imePadding().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = editor,
                onValueChange = { editor = it },
                placeholder = { Text("Type or paste text to check…") },
                modifier = Modifier.fillMaxWidth().heightIn(min = 120.dp, max = 220.dp),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { model.controller.check(editor) }, enabled = editor.isNotBlank()) { Text("Check") }
                TextButton(onClick = {
                    editor = ""
                    model.controller.check("")
                }) { Text("Clear") }
            }
            Surface(Modifier.fillMaxWidth().weight(1f), shape = MaterialTheme.shapes.large, tonalElevation = 1.dp) {
                when {
                    !state.started || state.text.isBlank() -> Box(Modifier.padding(16.dp)) { Hint("Suggestions will appear here.") }
                    stale -> Box(Modifier.padding(16.dp)) { Hint("The text has changed. Tap Check to see new suggestions.") }
                    else -> CheckPanel(state, model.controller.panelActions(), Modifier.fillMaxSize(), showPreview = false) {
                        Button(onClick = { copyToClipboard(state.text) }) { Text("Copy") }
                    }
                }
            }
        }
    }

    @Composable
    private fun SettingsTab() {
        val settings by writeWell.settings.flow.collectAsState()
        Column(Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(12.dp)) {
            SettingsForm(settings, writeWell.settings::update) {
                FloatingButtonSection()
                Section("Privacy") {
                    Hint("Text is sent only to the services you turn on above: LanguageTool and/or Anthropic (Claude). Your API key is stored only on this device.")
                }
            }
        }
    }

    @Composable
    private fun FloatingButtonSection() {
        // Re-read when returning from system settings.
        var enabled by remember { mutableStateOf(FloatingButtonService.isEnabled(this)) }
        val lifecycleOwner = LocalLifecycleOwner.current
        LaunchedEffect(lifecycleOwner) {
            lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) { enabled = FloatingButtonService.isEnabled(this@MainActivity) }
        }
        Section("Floating button (optional)") {
            Text(if (enabled) "On: a ✓ button appears when you select text in a text field." else "Off")
            Hint(
                "Some apps hide \"Check writing\" from their selection menu. The floating button works there too. " +
                    "It uses Android's accessibility service only to see which text you selected in the field you are editing; " +
                    "WriteWell reads that text only when you tap the button and sends it only to the checkers you turned on.",
            )
            if (FloatingButtonService.mayNeedRestrictedSettings) {
                Hint(
                    "If Android says the setting is restricted (common for apps installed from a file): open App info for WriteWell, " +
                        "tap ⋮ › Allow restricted settings, then try again.",
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }) {
                    Text(if (enabled) "Turn off" else "Turn on")
                }
                OutlinedButton(onClick = {
                    startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
                }) { Text("App info") }
            }
        }
    }

    @Composable
    private fun SetupTab(onOpenSettings: () -> Unit, onTry: () -> Unit) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Section("Check text in any app") {
                Text("1. Select text in any app: messages, email, browser, notes…")
                Text("2. In the menu that appears (Copy, Paste…), tap ⋮ or \"More\", then Check writing.")
                Text("3. Review the suggestions, then tap Replace to put the corrected text back.")
                Hint("If the text can't be edited (a web page, for example), use Copy instead.")
            }
            Section("Other ways") {
                Text("• Share text to WriteWell from any app's Share menu.")
                Text("• Turn on the floating button (Settings) for apps without \"Check writing\" in their menu.")
                Text("• Paste text into the Check tab.")
            }
            Section("Get better suggestions") {
                Text("LanguageTool (free) checks spelling and grammar. Add a Claude API key for wording and coherence suggestions and rewrites.")
                Hint("Create a key at console.anthropic.com › API keys. Anthropic bills usage per check.")
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onOpenSettings) { Text("Open Settings") }
                OutlinedButton(onClick = onTry) { Text("Try it here") }
            }
        }
    }

    companion object {
        const val EXTRA_TAB = "io.github.alsarantsev.writewell.TAB"
    }
}
