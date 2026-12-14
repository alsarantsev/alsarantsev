@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package io.github.alsarantsev.writewell.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.alsarantsev.writewell.core.CheckState
import io.github.alsarantsev.writewell.core.EngineSource
import io.github.alsarantsev.writewell.core.IssueCategory
import io.github.alsarantsev.writewell.core.Notice
import io.github.alsarantsev.writewell.core.RewriteState
import io.github.alsarantsev.writewell.core.RewriteStyle
import io.github.alsarantsev.writewell.core.Suggestion

/** Callbacks from the check panel. The host app wires these to [io.github.alsarantsev.writewell.core.CheckController]. */
data class CheckActions(
    val accept: (id: String, replacement: String) -> Unit,
    val dismiss: (id: String) -> Unit,
    val acceptAll: () -> Unit,
    val undo: () -> Unit,
    val addToDictionary: (word: String) -> Unit,
    val rewrite: (RewriteStyle) -> Unit,
    val applyRewrite: () -> Unit,
    val discardRewrite: () -> Unit,
)

/**
 * The whole review UI: category filter, highlighted text, suggestion cards, overall feedback,
 * rewrite preview and an action bar. [primaryActions] lets each platform add its own buttons
 * (for example "Replace" and "Copy").
 */
@Composable
fun CheckPanel(
    state: CheckState,
    actions: CheckActions,
    modifier: Modifier = Modifier,
    showPreview: Boolean = true,
    previewMaxHeight: Int = 150,
    primaryActions: @Composable RowScope.() -> Unit = {},
) {
    var filter by rememberSaveable { mutableStateOf<IssueCategory?>(null) }
    var focusedId by remember { mutableStateOf<String?>(null) }
    val visible = state.suggestions.filter { filter == null || it.category == filter }
    val listState = rememberLazyListState()

    LaunchedEffect(focusedId) {
        val index = visible.indexOfFirst { it.id == focusedId }
        if (index >= 0) listState.animateScrollToItem(index)
    }

    Column(modifier) {
        StatusLine(state)
        CategoryFilter(state, filter) { filter = it }
        if (showPreview && state.text.isNotEmpty()) {
            HighlightedText(
                text = state.text,
                suggestions = visible,
                focusedId = focusedId,
                onClick = { focusedId = it },
                modifier = Modifier.fillMaxWidth().heightIn(max = previewMaxHeight.dp).padding(horizontal = 12.dp, vertical = 6.dp),
            )
        }
        state.notices.forEach { NoticeRow(it) }
        RewriteBox(state.rewrite, actions)

        LazyColumn(state = listState, modifier = Modifier.weight(1f, fill = true).fillMaxWidth()) {
            // No item keys on purpose: with keys, results that arrive later (and sort above the
            // current ones) would push the top of the list out of view.
            state.feedback?.let { feedback ->
                item { FeedbackCard(feedback) }
            }
            items(visible) { s ->
                SuggestionCard(
                    suggestion = s,
                    focused = s.id == focusedId,
                    onFocus = { focusedId = s.id },
                    onAccept = { rep -> actions.accept(s.id, rep) },
                    onDismiss = { actions.dismiss(s.id) },
                    onAddToDictionary = if (s.category == IssueCategory.SPELLING) ({ actions.addToDictionary(s.original) }) else null,
                )
            }
            if (state.isDone && state.suggestions.isEmpty() && state.notices.none { it.isError } && state.text.isNotBlank()) {
                item { AllGood(state.isModified) }
            }
        }
        ActionBar(state, actions, primaryActions)
    }
}

@Composable
private fun StatusLine(state: CheckState) {
    Column(Modifier.fillMaxWidth()) {
        if (state.isBusy) LinearProgressIndicator(Modifier.fillMaxWidth().height2())
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val count = state.suggestions.size
            Text(
                text = when {
                    !state.started -> "Ready"
                    state.isBusy && count == 0 -> "Checking…"
                    count == 0 && state.isModified -> "All done"
                    count == 0 -> "No issues found"
                    count == 1 -> "1 suggestion"
                    else -> "$count suggestions"
                },
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            if (state.isBusy) {
                Spacer(Modifier.width(8.dp))
                Text(
                    "waiting for " + state.running.joinToString(" & ") { it.label },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                )
            }
            Spacer(Modifier.weight(1f))
            state.language?.let {
                Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
            }
        }
    }
}

private fun Modifier.height2(): Modifier = this.then(Modifier.heightIn(min = 2.dp, max = 2.dp))

@Composable
private fun CategoryFilter(state: CheckState, selected: IssueCategory?, onSelect: (IssueCategory?) -> Unit) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        FilterChip(
            selected = selected == null,
            onClick = { onSelect(null) },
            label = { Text("All ${state.suggestions.size}") },
        )
        IssueCategory.entries.forEach { cat ->
            val n = state.count(cat)
            FilterChip(
                selected = selected == cat,
                onClick = { onSelect(if (selected == cat) null else cat) },
                label = { Text("${cat.label} $n") },
                leadingIcon = { Dot(cat.color()) },
                colors = FilterChipDefaults.filterChipColors(selectedContainerColor = cat.color().copy(alpha = 0.15f)),
            )
        }
    }
}

@Composable
private fun Dot(color: Color, size: Int = 8) {
    Box(Modifier.size(size.dp).clip(CircleShape).background(color))
}

/** The text with each suggestion highlighted in its category color. Tap a highlight to jump to its card. */
@Composable
fun HighlightedText(
    text: String,
    suggestions: List<Suggestion>,
    focusedId: String?,
    onClick: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val annotated: AnnotatedString = remember(text, suggestions, focusedId) {
        buildAnnotatedString {
            var pos = 0
            // Highlights must not overlap in an AnnotatedString link, so skip any that would.
            for (s in suggestions.sortedBy { it.start }) {
                if (s.start < pos || s.end > text.length) continue
                append(text.substring(pos, s.start))
                val color = s.category.color()
                val style = SpanStyle(
                    background = color.copy(alpha = if (s.id == focusedId) 0.35f else 0.14f),
                    textDecoration = TextDecoration.Underline,
                    color = Color.Unspecified,
                )
                withLink(LinkAnnotation.Clickable(tag = s.id, styles = TextLinkStyles(style = style)) { onClick(s.id) }) {
                    append(text.substring(s.start, s.end))
                }
                pos = s.end
            }
            append(text.substring(pos))
        }
    }
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
    ) {
        Box(Modifier.verticalScroll(rememberScrollState()).padding(10.dp)) {
            SelectionContainer {
                Text(annotated, style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 22.sp))
            }
        }
    }
}

@Composable
fun SuggestionCard(
    suggestion: Suggestion,
    focused: Boolean,
    onFocus: () -> Unit,
    onAccept: (String) -> Unit,
    onDismiss: () -> Unit,
    onAddToDictionary: (() -> Unit)?,
) {
    val color = suggestion.category.color()
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 4.dp)
            .then(if (focused) Modifier.border(1.5.dp, color, RoundedCornerShape(12.dp)) else Modifier)
            .clickable(onClick = onFocus),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Dot(color)
                Spacer(Modifier.width(6.dp))
                Text(suggestion.category.label.uppercase(), style = MaterialTheme.typography.labelSmall, color = color, fontWeight = FontWeight.Bold)
                Spacer(Modifier.width(8.dp))
                Text(
                    suggestion.title,
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (suggestion.source == EngineSource.CLAUDE) {
                    Text("AI", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                }
            }
            Spacer(Modifier.size(6.dp))
            if (suggestion.hasFix) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        suggestion.original.ifBlank { "␣" },
                        style = MaterialTheme.typography.bodyMedium.copy(textDecoration = TextDecoration.LineThrough),
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
                        modifier = Modifier.padding(vertical = 6.dp),
                    )
                    Text("→", modifier = Modifier.padding(vertical = 6.dp))
                    suggestion.replacements.forEach { rep ->
                        AssistChip(
                            onClick = { onAccept(rep) },
                            label = { Text(rep.ifEmpty { "(remove)" }, fontWeight = FontWeight.SemiBold) },
                        )
                    }
                }
            } else {
                Text(
                    "“${suggestion.original.take(140)}${if (suggestion.original.length > 140) "…" else ""}”",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f),
                )
            }
            if (suggestion.explanation.isNotBlank()) {
                Spacer(Modifier.size(4.dp))
                Text(suggestion.explanation, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f))
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                if (onAddToDictionary != null) TextButton(onClick = onAddToDictionary) { Text("Add to dictionary") }
                TextButton(onClick = onDismiss) { Text("Dismiss") }
                if (suggestion.hasFix) TextButton(onClick = { onAccept(suggestion.replacements.first()) }) { Text("Accept", fontWeight = FontWeight.Bold) }
            }
        }
    }
}

@Composable
private fun FeedbackCard(text: String) {
    Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.primaryContainer,
    ) {
        Column(Modifier.padding(12.dp)) {
            Text("Overall", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimaryContainer)
            Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onPrimaryContainer)
        }
    }
}

@Composable
private fun AllGood(modified: Boolean) {
    Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text("✓", style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.primary)
        Text(if (modified) "All suggestions handled" else "Looks good!", style = MaterialTheme.typography.titleSmall)
    }
}

@Composable
private fun NoticeRow(notice: Notice) {
    val error = notice.isError
    Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 3.dp),
        shape = RoundedCornerShape(8.dp),
        color = if (error) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surfaceVariant,
    ) {
        Text(
            notice.text,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            style = MaterialTheme.typography.bodySmall,
            color = if (error) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun RewriteBox(rewrite: RewriteState, actions: CheckActions) {
    when (rewrite) {
        RewriteState.Idle -> Unit
        is RewriteState.Running -> NoticeRow(Notice("Rewriting (${rewrite.style.label.lowercase()})…", isError = false))
        is RewriteState.Failed -> NoticeRow(Notice(rewrite.message))
        is RewriteState.Ready -> Surface(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp),
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.primaryContainer,
        ) {
            Column(Modifier.padding(12.dp)) {
                Text("Rewrite: ${rewrite.style.label}", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                Box(Modifier.heightIn(max = 180.dp).verticalScroll(rememberScrollState()).padding(vertical = 6.dp)) {
                    SelectionContainer { Text(rewrite.text, style = MaterialTheme.typography.bodyMedium) }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = actions.discardRewrite) { Text("Discard") }
                    TextButton(onClick = actions.applyRewrite) { Text("Use this text", fontWeight = FontWeight.Bold) }
                }
            }
        }
    }
}

@Composable
private fun ActionBar(state: CheckState, actions: CheckActions, primaryActions: @Composable RowScope.() -> Unit) {
    Surface(tonalElevation = 2.dp) {
        FlowRow(
            Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End),
            verticalArrangement = Arrangement.Center,
        ) {
            if (state.canUndo) TextButton(onClick = actions.undo) { Text("Undo") }
            RewriteMenu(enabled = state.text.isNotBlank() && state.rewrite !is RewriteState.Running, canRewrite = state.canRewrite, onPick = actions.rewrite)
            if (state.fixableCount > 1) OutlinedButton(onClick = actions.acceptAll) { Text("Accept all (${state.fixableCount})") }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), content = primaryActions)
        }
    }
}

@Composable
private fun RewriteMenu(enabled: Boolean, canRewrite: Boolean, onPick: (RewriteStyle) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        TextButton(onClick = { open = true }, enabled = enabled) {
            if (!enabled && canRewrite) CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp) else Text("Rewrite ▾")
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            if (!canRewrite) {
                DropdownMenuItem(text = { Text("Needs a Claude API key (Settings)") }, onClick = { open = false }, enabled = false)
            }
            RewriteStyle.entries.forEach { style ->
                DropdownMenuItem(
                    text = { Text(style.label) },
                    onClick = {
                        open = false
                        onPick(style)
                    },
                    enabled = canRewrite,
                )
            }
        }
    }
}
