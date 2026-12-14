package io.github.alsarantsev.writewell.android

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.alsarantsev.writewell.ui.CheckPanel
import io.github.alsarantsev.writewell.ui.Hint
import io.github.alsarantsev.writewell.ui.WriteWellTheme
import io.github.alsarantsev.writewell.ui.panelActions

/**
 * Opens as a sheet over the current app when the user picks "Check writing" from the
 * text-selection menu, shares text to WriteWell, or taps the floating button.
 */
class ProcessTextActivity : ComponentActivity() {

    private val model: CheckViewModel by viewModels()

    private enum class Origin { SELECTION_MENU, SHARE, FLOATING_BUTTON }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        val origin = when {
            intent.hasExtra(EXTRA_REQUEST_ID) -> Origin.FLOATING_BUTTON
            intent.action == Intent.ACTION_SEND -> Origin.SHARE
            else -> Origin.SELECTION_MENU
        }
        val text = when (origin) {
            Origin.SHARE -> intent.getStringExtra(Intent.EXTRA_TEXT)
            Origin.FLOATING_BUTTON -> intent.getStringExtra(EXTRA_TEXT)
            Origin.SELECTION_MENU -> intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)?.toString()
        }.orEmpty()
        val readOnly = when (origin) {
            Origin.SELECTION_MENU -> intent.getBooleanExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, false)
            Origin.SHARE -> true
            Origin.FLOATING_BUTTON -> false
        }
        model.startOnce(text)

        setContent {
            WriteWellTheme(dark = isSystemInDarkTheme()) {
                Sheet(
                    readOnly = readOnly,
                    onReplace = { replace(origin, it) },
                    onCopy = {
                        copyToClipboard(it)
                        finish()
                    },
                    onClose = ::finish,
                )
            }
        }
    }

    private fun replace(origin: Origin, text: String) {
        when (origin) {
            Origin.SELECTION_MENU -> setResult(RESULT_OK, Intent().putExtra(Intent.EXTRA_PROCESS_TEXT, text))
            Origin.FLOATING_BUTTON -> SelectionBridge.complete(intent.getStringExtra(EXTRA_REQUEST_ID).orEmpty(), text, this)
            Origin.SHARE -> copyToClipboard(text)
        }
        finish()
    }

    @Composable
    private fun Sheet(readOnly: Boolean, onReplace: (String) -> Unit, onCopy: (String) -> Unit, onClose: () -> Unit) {
        val state by model.controller.state.collectAsState()
        val actions = remember { model.controller.panelActions() }
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.35f))
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClose)
                .windowInsetsPadding(WindowInsets.statusBars),
        ) {
            Surface(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .fillMaxHeight(0.9f)
                    // Swallow taps so they don't reach the scrim.
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {},
                shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp),
                color = MaterialTheme.colorScheme.background,
                tonalElevation = 2.dp,
            ) {
                Column(Modifier.windowInsetsPadding(WindowInsets.navigationBars)) {
                    Box(Modifier.fillMaxWidth().padding(top = 8.dp), contentAlignment = Alignment.Center) {
                        Box(Modifier.size(width = 36.dp, height = 4.dp).background(MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(2.dp)))
                    }
                    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("WriteWell", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.weight(1f))
                        TextButton(onClick = { startActivity(Intent(this@ProcessTextActivity, MainActivity::class.java).putExtra(MainActivity.EXTRA_TAB, "settings")) }) { Text("Settings") }
                        TextButton(onClick = onClose) { Text("Close") }
                    }
                    if (readOnly) {
                        Row(Modifier.padding(horizontal = 16.dp)) { Hint("This text can't be edited here. Use Copy to take the corrected version.") }
                    }
                    CheckPanel(state, actions, Modifier.weight(1f).fillMaxWidth(), previewMaxHeight = 180) {
                        OutlinedButton(onClick = { onCopy(state.text) }, enabled = state.text.isNotEmpty()) { Text("Copy") }
                        if (!readOnly) {
                            Button(onClick = { onReplace(state.text) }, enabled = state.isModified) { Text("Replace") }
                        }
                    }
                    Spacer(Modifier.width(1.dp))
                }
            }
        }
    }

    companion object {
        const val EXTRA_TEXT = "io.github.alsarantsev.writewell.TEXT"
        const val EXTRA_REQUEST_ID = "io.github.alsarantsev.writewell.REQUEST_ID"
    }
}
