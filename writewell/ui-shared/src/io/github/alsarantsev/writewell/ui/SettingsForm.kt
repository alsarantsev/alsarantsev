@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package io.github.alsarantsev.writewell.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import io.github.alsarantsev.writewell.core.AppSettings
import io.github.alsarantsev.writewell.core.ClaudeModels
import io.github.alsarantsev.writewell.core.DEFAULT_LANGUAGETOOL_URL
import io.github.alsarantsev.writewell.core.IssueCategory
import io.github.alsarantsev.writewell.core.Thoroughness

private val languageChoices = listOf(
    "auto" to "Detect automatically",
    "en-US" to "English (US)",
    "en-GB" to "English (UK)",
    "ru-RU" to "Russian",
    "uk-UA" to "Ukrainian",
    "de-DE" to "German",
    "fr" to "French",
    "es" to "Spanish",
    "he-IL" to "Hebrew (AI only)",
)

/**
 * Settings shared by both apps. [extra] adds platform-specific options at the end.
 * Every change is reported through [onChange]; the host saves it.
 */
@Composable
fun SettingsForm(
    settings: AppSettings,
    onChange: (AppSettings) -> Unit,
    modifier: Modifier = Modifier,
    extra: @Composable ColumnScope.() -> Unit = {},
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Section("AI checks with Claude") {
            SwitchRow(
                "Use Claude",
                "Grammar, spelling, wording and coherence, plus rewriting. Needs an API key from console.anthropic.com (paid per use).",
                settings.useClaude,
            ) { onChange(settings.copy(useClaude = it)) }
            if (settings.useClaude) {
                var showKey by remember { mutableStateOf(false) }
                OutlinedTextField(
                    value = settings.claudeApiKey,
                    onValueChange = { onChange(settings.copy(claudeApiKey = it.trim())) },
                    label = { Text("Claude API key") },
                    placeholder = { Text("sk-ant-…") },
                    singleLine = true,
                    visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = { TextButton(onClick = { showKey = !showKey }) { Text(if (showKey) "Hide" else "Show") } },
                    modifier = Modifier.fillMaxWidth(),
                )
                Label("Model")
                ChipChoice(
                    options = ClaudeModels.options.map { it.id to it.label },
                    selected = settings.claudeModel,
                    onSelect = { onChange(settings.copy(claudeModel = it)) },
                )
                ClaudeModels.options.firstOrNull { it.id == settings.claudeModel }?.let { Hint(it.note) }
                Label("Thoroughness")
                ChipChoice(
                    options = Thoroughness.entries.map { it.name to it.label },
                    selected = settings.thoroughness.name,
                    onSelect = { onChange(settings.copy(thoroughness = Thoroughness.valueOf(it))) },
                )
                Hint(settings.thoroughness.description)
            }
        }

        Section("Free checks with LanguageTool") {
            SwitchRow(
                "Use LanguageTool",
                "Fast spelling and grammar checks, no key needed. The public server allows about 20 checks per minute.",
                settings.useLanguageTool,
            ) { onChange(settings.copy(useLanguageTool = it)) }
            if (settings.useLanguageTool) {
                SwitchRow("Picky mode", "Also report style and wording issues.", settings.languageToolPicky) {
                    onChange(settings.copy(languageToolPicky = it))
                }
                OutlinedTextField(
                    value = settings.languageToolUrl,
                    onValueChange = { onChange(settings.copy(languageToolUrl = it.trim())) },
                    label = { Text("Server address") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    supportingText = { Text("Default: $DEFAULT_LANGUAGETOOL_URL. Use your own server for privacy.") },
                )
            }
        }

        Section("Language") {
            Label("Text language")
            Dropdown(
                options = languageChoices,
                selected = settings.language,
                onSelect = { onChange(settings.copy(language = it)) },
            )
            OutlinedTextField(
                value = settings.motherTongue,
                onValueChange = { onChange(settings.copy(motherTongue = it.trim())) },
                label = { Text("Your native language (code, optional)") },
                placeholder = { Text("e.g. ru") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                supportingText = { Text("Helps LanguageTool spot false friends from your native language.") },
            )
            OutlinedTextField(
                value = settings.explanationLanguage,
                onValueChange = { onChange(settings.copy(explanationLanguage = it)) },
                label = { Text("Explain suggestions in (optional)") },
                placeholder = { Text("Same as the text") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                supportingText = { Text("For example: Russian. Used for AI explanations.") },
            )
        }

        Section("What to check") {
            IssueCategory.entries.forEach { cat ->
                SwitchRow(cat.label, cat.hint(), cat in settings.enabledCategories) { on ->
                    val next = if (on) settings.enabledCategories + cat else settings.enabledCategories - cat
                    if (next.isNotEmpty()) onChange(settings.copy(enabledCategories = next))
                }
            }
        }

        Section("Personal dictionary") {
            if (settings.dictionary.isEmpty()) {
                Hint("Words you add with \"Add to dictionary\" appear here and are never flagged as misspellings.")
            } else {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    settings.dictionary.sortedBy { it.lowercase() }.forEach { word ->
                        InputChip(
                            selected = false,
                            onClick = { onChange(settings.copy(dictionary = settings.dictionary - word)) },
                            label = { Text(word) },
                            trailingIcon = { Text("✕") },
                        )
                    }
                }
            }
        }

        extra()
    }
}

@Composable
fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    Surface(shape = RoundedCornerShape(12.dp), tonalElevation = 1.dp, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            HorizontalDivider()
            content()
        }
    }
}

@Composable
fun SwitchRow(title: String, subtitle: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (subtitle != null) Hint(subtitle)
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
fun Hint(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f))
}

@Composable
private fun Label(text: String) {
    Text(text, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 4.dp))
}

@Composable
private fun ChipChoice(options: List<Pair<String, String>>, selected: String, onSelect: (String) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        options.forEach { (id, label) ->
            FilterChip(selected = id == selected, onClick = { onSelect(id) }, label = { Text(label) })
        }
    }
}

@Composable
private fun Dropdown(options: List<Pair<String, String>>, selected: String, onSelect: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val label = options.firstOrNull { it.first == selected }?.second ?: selected
    Box {
        OutlinedButton(onClick = { open = true }) { Text("$label  ▾") }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach { (id, text) ->
                DropdownMenuItem(text = { Text(text) }, onClick = {
                    open = false
                    onSelect(id)
                })
            }
        }
    }
    Spacer(Modifier.size(2.dp))
}
