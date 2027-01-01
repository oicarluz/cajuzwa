package com.wa.beastclient.ui.screens

import androidx.annotation.StringRes
import com.wa.beastclient.ui.components.LocalCajuzScrollTop
import com.wa.beastclient.ui.components.CajuzImmersiveForm
import com.wa.beastclient.ui.components.cajuzFormScrollPadding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.ui.graphics.SolidColor
import com.wa.beastclient.ui.components.CajuzFab
import com.wa.beastclient.ui.components.CajuzExpressiveSearchField
import com.wa.beastclient.ui.components.cajuzFabInset
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.background
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.staggeredgrid.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.wa.beastclient.R
import com.wa.beastclient.domain.google.DriveNoteStyle
import java.text.Normalizer
import java.util.Locale

@Composable
internal fun CajuzFullNoteEditor(
    onDismissRequest: () -> Unit,
    title: @Composable () -> Unit,
    text: @Composable () -> Unit,
    confirmButton: @Composable () -> Unit,
    dismissButton: @Composable () -> Unit,
    containerColor: Color = MaterialTheme.colorScheme.surface,
) {
    androidx.compose.ui.window.Dialog(onDismissRequest = onDismissRequest,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Surface(Modifier.fillMaxSize(), color = containerColor, contentColor = MaterialTheme.colorScheme.onSurface) {
            CajuzImmersiveForm(containerColor, header = {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp,vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) { title() }
                    dismissButton()
                    confirmButton()
                }
            }, body = { Box(Modifier.fillMaxSize().padding(horizontal=16.dp)) { text() } })
        }
    }
}

internal val noteTask = Regex("""^- \[([ xX])](?: (.*))?$""")
private val noteMarks = Regex("\\p{M}+")
private fun String.noteSearchKey() = Normalizer.normalize(this, Normalizer.Form.NFD)
    .replace(noteMarks, "").lowercase(Locale.ROOT)

internal enum class NoteDriveStatus(val label: Int) {
    CONFIRMED(R.string.carluz_note_synced),
    PENDING(R.string.carluz_note_pending),
    STALLED(R.string.carluz_note_stalled),
    OFFLINE(R.string.carluz_note_offline),
    LOCAL(R.string.carluz_note_local),
}

@Composable
private fun NoteDriveDot(status: NoteDriveStatus) {
    val dark = MaterialTheme.colorScheme.surface.luminance() < .35f
    val color = when (status) {
        NoteDriveStatus.CONFIRMED -> if (dark) Color(0xFF82D9A2) else Color(0xFF18834B)
        NoteDriveStatus.PENDING, NoteDriveStatus.STALLED -> if (dark) Color(0xFFFFB96F) else Color(0xFFB45B00)
        NoteDriveStatus.OFFLINE -> if (dark) Color(0xFFFF9090) else Color(0xFFBE2C36)
        NoteDriveStatus.LOCAL -> MaterialTheme.colorScheme.outline
    }
    val label = stringResource(status.label)
    Box(Modifier.size(7.dp).background(color, CircleShape)
        .semantics { contentDescription = label })
}

internal data class CajuzWallNote(
    val id: String,
    val title: String,
    val body: String,
    val style: DriveNoteStyle = DriveNoteStyle(),
    val driveStatus: NoteDriveStatus = NoteDriveStatus.LOCAL,
    val workspaceTitle: String? = null,
)

internal val cajuzNoteShape = RoundedCornerShape(24.dp)
private val cajuzWallCardShape = RoundedCornerShape(16.dp)

@StringRes
internal fun noteToneLabel(tone: String): Int = when (tone) {
    "rose" -> R.string.cajuz_wall_rose
    "lilac" -> R.string.cajuz_wall_lilac
    "mint" -> R.string.cajuz_wall_mint
    "sand" -> R.string.cajuz_wall_sand
    else -> R.string.cajuz_wall_plain
}

@Composable
internal fun noteToneColor(tone: String): Color {
    val colors = MaterialTheme.colorScheme
    val dark = colors.surface.luminance() < .35f
    return when (tone) {
        "rose" -> if (dark) Color(0xFF392331) else Color(0xFFFBE9EE)
        "lilac" -> if (dark) Color(0xFF302843) else Color(0xFFEEE9FB)
        "mint" -> if (dark) Color(0xFF213930) else Color(0xFFE7F2ED)
        "sand" -> if (dark) Color(0xFF392F25) else Color(0xFFF8EEDF)
        else -> colors.surface
    }
}

internal fun cleanNoteBody(body: String): String = body.lineSequence().filter { line ->
    val item = noteTask.matchEntire(line)
    item == null || item.groupValues[2].isNotBlank()
}.joinToString("\n").trimEnd()

/** Explicit first-read state: cached cards are never replaced by a remote loading state. */
@Composable
internal fun CajuzNotesLoadState(failed: Boolean, onRetry: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 24.dp)
            .testTag(if (failed) "notes-load-error" else "notes-loading"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (!failed) CircularProgressIndicator(Modifier.size(28.dp), strokeWidth = 3.dp)
        Text(stringResource(if (failed) R.string.cajuz_notes_problem else R.string.carluz_notes_loading),
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (failed) TextButton(onClick = onRetry) { Text(stringResource(R.string.cajuz_mail_retry)) }
    }
}

@Composable
internal fun CajuzNotesWall(
    notes: List<CajuzWallNote>,
    bottom: Dp,
    ready: Boolean,
    busy: Boolean,
    onNew: (Boolean) -> Unit,
    onOpen: (CajuzWallNote) -> Unit,
    onPin: ((CajuzWallNote) -> Unit)? = null,
    onToggle: ((CajuzWallNote, String) -> Unit)? = null,
    showSearch:Boolean=true,
    loadFailed: Boolean = false,
    onRetry: () -> Unit = {},
    above: LazyStaggeredGridScope.() -> Unit = {},
) {
    var query by rememberSaveable { mutableStateOf("") }
    val searchKey = if(showSearch)query.trim().noteSearchKey()else ""
    val results = remember(notes, searchKey) {
        notes.filter { searchKey in (it.title + " " + it.body + " " + it.workspaceTitle.orEmpty()).noteSearchKey() }
    }
    val pinned = results.filter { it.style.pinned }
    val others = results.filterNot { it.style.pinned }
    val colors = MaterialTheme.colorScheme
    val card: @Composable (CajuzWallNote) -> Unit = { note ->
        // Plain notes use a quiet Material tonal surface. A chosen note color is
        // the only reason to use a colored card. Stored styles remain unchanged.
        val container = if (note.style.tone == "plain") colors.surfaceContainerHigh
            else noteToneColor(note.style.tone)
        val pinLabel = stringResource(
            if (note.style.pinned) R.string.cajuz_notes_unpin else R.string.cajuz_notes_pin
        )
        var pinMenu by remember(note.id) { mutableStateOf(false) }
        Box(Modifier.fillMaxWidth()) {
            Card(
                shape = cajuzWallCardShape,
                colors = CardDefaults.cardColors(
                    containerColor = container, contentColor = colors.onSurface,
                ),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                modifier = Modifier.fillMaxWidth().clip(cajuzWallCardShape)
                    .testTag("note-card-${note.id}")
                    .combinedClickable(
                        enabled = !busy,
                        onClick = { onOpen(note) },
                        onLongClickLabel = if (onPin != null) pinLabel else null,
                        onLongClick = if (onPin != null) ({ pinMenu = true }) else null,
                    ),
            ) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    // Status stays at a predictable corner without competing with
                    // the title or squeezing long names. Unpinned cards have no pin glyph.
                    if (note.driveStatus != NoteDriveStatus.LOCAL || note.style.pinned) {
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (note.driveStatus != NoteDriveStatus.LOCAL) NoteDriveDot(note.driveStatus)
                            Spacer(Modifier.weight(1f))
                            if (note.style.pinned) {
                                if (onPin != null) {
                                    IconButton(
                                        onClick = { onPin(note) },
                                        enabled = !busy,
                                        modifier = Modifier.size(28.dp),
                                    ) {
                                        Icon(Icons.Rounded.PushPin, pinLabel,
                                            tint = colors.onSurfaceVariant,
                                            modifier = Modifier.size(16.dp))
                                    }
                                } else {
                                    Icon(Icons.Rounded.PushPin, stringResource(R.string.cajuz_wall_pinned),
                                        tint = colors.onSurfaceVariant,
                                        modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                    }
                    if (note.title.isNotBlank() || note.body.isBlank()) {
                        Text(
                            note.title.ifBlank { stringResource(R.string.cajuz_wall_untitled) },
                            color = colors.onSurface, style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 3, overflow = TextOverflow.Ellipsis,
                        )
                    }
                    // Titleless notes show their body exactly once, as in Keep.
                    CajuzNotePreview(
                        note.body,
                        if (!busy && onToggle != null) ({ newBody -> onToggle(note, newBody) }) else null,
                        compact = true,
                    )
                    note.workspaceTitle?.takeIf { it.isNotBlank() }?.let { title ->
                        Surface(
                            modifier = Modifier.testTag("note-workspace-${note.id}"),
                            shape = CircleShape, color = colors.surfaceContainerHighest,
                            contentColor = colors.onSurfaceVariant,
                        ) {
                            Text(title, Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                style = MaterialTheme.typography.labelSmall, maxLines = 1,
                                overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
            DropdownMenu(expanded = pinMenu && !busy, onDismissRequest = { pinMenu = false }) {
                DropdownMenuItem(
                    text = { Text(pinLabel) },
                    leadingIcon = { Icon(Icons.Rounded.PushPin, null) },
                    onClick = { pinMenu = false; onPin?.invoke(note) },
                )
            }
        }
    }
    var createMenu by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxSize()) {
    LazyVerticalStaggeredGrid(
        columns = StaggeredGridCells.Adaptive(146.dp),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = LocalCajuzScrollTop.current + 8.dp, bottom = bottom + 88.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalItemSpacing = 8.dp,
    ) {
        if (showSearch) item("search", span = StaggeredGridItemSpan.FullLine) {
            CajuzExpressiveSearchField(query, { query = it },
                stringResource(R.string.cajuz_wall_search), Modifier.fillMaxWidth())
        }
        above()
        if (!ready || loadFailed) item("initial-note-state", span = StaggeredGridItemSpan.FullLine) {
            CajuzNotesLoadState(loadFailed, onRetry)
        }
        if (pinned.isNotEmpty()) {
            item("pinned", span = StaggeredGridItemSpan.FullLine) {
                Text(stringResource(R.string.cajuz_wall_pinned), color = colors.onSurface, style = MaterialTheme.typography.labelMedium)
            }
            items(pinned, key = { it.id }, itemContent = { card(it) })
        }
        if (pinned.isNotEmpty() && others.isNotEmpty()) {
            item("notes", span = StaggeredGridItemSpan.FullLine) {
                Text(stringResource(R.string.cajuz_wall_title), color = colors.onSurface, style = MaterialTheme.typography.labelMedium)
            }
        }
        items(others, key = { it.id }, itemContent = { card(it) })
        if (ready && !loadFailed && results.isEmpty()) item("empty", span = StaggeredGridItemSpan.FullLine) {
            Text(stringResource(if (searchKey.isBlank()) R.string.cajuz_wall_empty else R.string.cajuz_wall_no_results),
                Modifier.padding(10.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    if (ready && !busy && !loadFailed) Box(Modifier.align(Alignment.BottomEnd).cajuzFabInset(bottom)) {
        CajuzFab(onClick = { createMenu = true }) {
            Icon(Icons.Rounded.Add, stringResource(R.string.carluz_drive_new_note))
        }
        DropdownMenu(expanded = createMenu, onDismissRequest = { createMenu = false }) {
            DropdownMenuItem(text = { Text(stringResource(R.string.cajuz_wall_new_text)) },
                onClick = { createMenu = false; onNew(false) })
            DropdownMenuItem(text = { Text(stringResource(R.string.cajuz_wall_new_list)) },
                leadingIcon = { Icon(Icons.Rounded.Checklist, null) },
                onClick = { createMenu = false; onNew(true) })
        }
    }
    }
}

@Composable
internal fun CajuzNotePreview(
    body: String, onToggle: ((String) -> Unit)? = null, compact: Boolean = false,
) {
    val lines = remember(body) { body.split('\n') }
    for ((index, line) in lines.take(if (compact) 6 else 9).withIndex()) {
        val item = noteTask.matchEntire(line)
        if (item == null) {
            if (line.isNotEmpty()) Text(line, style = MaterialTheme.typography.bodySmall,
                maxLines = 4, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            val checked = item.groupValues[1] != " "
            val value = item.groupValues[2].ifBlank { stringResource(R.string.cajuz_wall_item) }
            val toggle = if (onToggle == null) Modifier else Modifier.toggleable(checked, role = Role.Checkbox) { newValue ->
                val next = lines.toMutableList()
                next[index] = "- [" + (if (newValue) "x" else " ") + "] " + item.groupValues[2]
                onToggle(next.joinToString("\n"))
            }.heightIn(min = 40.dp)
            Row(toggle.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked, onCheckedChange = null, modifier = Modifier.padding(end = 6.dp))
                Text(value, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall,
                    maxLines = 2, overflow = TextOverflow.Ellipsis,
                    textDecoration = if (checked) TextDecoration.LineThrough else TextDecoration.None)
            }
        }
    }
    if (compact && lines.size > 6 && lines.drop(6).any { it.isNotBlank() }) {
        Text("…", color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
internal fun NotePlainField(
    value: String, onChange: (String) -> Unit, label: String,
    modifier: Modifier = Modifier, enabled: Boolean = true, title: Boolean = false, singleLine: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    val type = if (title) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.bodyLarge
    BasicTextField(value, onChange, modifier.semantics { contentDescription = label }, enabled = enabled,
        singleLine = singleLine, textStyle = type.copy(color = colors.onSurface), cursorBrush = SolidColor(colors.primary),
        decorationBox = { field ->
            Box(Modifier.padding(vertical = 8.dp)) {
                if (value.isEmpty()) Text(label, style = type, color = colors.onSurfaceVariant)
                field()
            }
        })
}

internal fun noteIsChecklist(body: String): Boolean =
    body.isNotEmpty() && body.split('\n').all(noteTask::matches)

internal fun noteToChecklist(body: String): String = body.lineSequence().filter(String::isNotBlank)
    .map { if (noteTask.matches(it)) it else "- [ ] $it" }.toList().ifEmpty { listOf("- [ ] ") }.joinToString("\n")

@Composable
internal fun CajuzCompactNoteEditor(
    title: String, body: String, style: DriveNoteStyle, maxTitle: Int, maxBody: Int, busy: Boolean,
    onTitle: (String) -> Unit, onBody: (String) -> Unit, onStyle: (DriveNoteStyle) -> Unit,
    onBack: () -> Unit, onDelete: (() -> Unit)?,
    error: Boolean = false,
    workspaceControl: (@Composable () -> Unit)? = null,
) {
    val checklist = noteIsChecklist(body)
    var palette by rememberSaveable { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    androidx.compose.ui.window.Dialog(onDismissRequest = { if (!busy) onBack() },
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Surface(Modifier.fillMaxSize(), color = noteToneColor(style.tone), contentColor = colors.onSurface) {
            CajuzImmersiveForm(noteToneColor(style.tone), header = {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp,vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onBack, enabled = !busy) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.cajuz_wall_save_back))
                    }
                    Spacer(Modifier.weight(1f))
                    IconToggleButton(style.pinned, { onStyle(style.copy(pinned = it)) }, enabled = !busy) {
                        Icon(Icons.Rounded.PushPin,
                            stringResource(if (style.pinned) R.string.cajuz_notes_unpin else R.string.cajuz_notes_pin),
                            tint = if (style.pinned) colors.primary else colors.onSurfaceVariant)
                    }
                }
            }, body = {
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).cajuzFormScrollPadding()
                    .padding(horizontal = 20.dp, vertical = 12.dp)) {
                    NotePlainField(title, { onTitle(it.take(maxTitle)) }, stringResource(R.string.cajuz_notes_title),
                        Modifier.fillMaxWidth(), !busy, title = true)
                    workspaceControl?.let { control ->
                        Box(Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 4.dp)) { control() }
                    }
                    Spacer(Modifier.height(6.dp))
                    CajuzNoteBodyField(body, onBody, maxBody, !busy)
                    if (error) Text(stringResource(R.string.cajuz_notes_problem), color = colors.error)
                    if (busy) CajuzSyncInline(CajuzSyncTone.WORKING)
                }
            }, footer = {
                Row(Modifier.fillMaxWidth().padding(horizontal=16.dp), verticalAlignment = Alignment.CenterVertically) {
                    val next = if (checklist) body + "\n- [ ] " else noteToChecklist(body)
                    IconButton({ onBody(next) }, enabled = !busy && next.length <= maxBody) {
                        if (checklist) Icon(Icons.Rounded.Add, stringResource(R.string.cajuz_wall_add_item))
                        else Icon(Icons.Rounded.Checklist, stringResource(R.string.cajuz_wall_make_list))
                    }
                    Box {
                        IconButton({ palette = true }, enabled = !busy) {
                            Icon(Icons.Rounded.Palette, stringResource(R.string.cajuz_wall_color))
                        }
                        DropdownMenu(expanded = palette, onDismissRequest = { palette = false }) {
                            DriveNoteStyle.tones.forEach { tone ->
                                DropdownMenuItem(text = { Text(stringResource(noteToneLabel(tone))) },
                                    leadingIcon = {
                                        Box(Modifier.size(18.dp)
                                            .background(noteToneColor(tone), CircleShape))
                                    },
                                    onClick = { palette = false; onStyle(style.copy(tone = tone)) })
                            }
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    if (onDelete != null) IconButton(onDelete, enabled = !busy) {
                        Icon(Icons.Rounded.Delete, stringResource(R.string.cajuz_notes_delete))
                    }
                }
            })
        }
    }
}

@Composable
internal fun CajuzNoteBodyField(body: String, onChange: (String) -> Unit, maxLength: Int, enabled: Boolean) {
    if (!noteIsChecklist(body)) {
        NotePlainField(body, { onChange(it.take(maxLength)) }, stringResource(R.string.cajuz_notes_body),
            Modifier.fillMaxWidth().heightIn(min = 120.dp), enabled)
        return
    }
    val lines = body.split('\n')
    fun update(index: Int, replacement: String?) {
        val next = lines.toMutableList()
        if (replacement == null) next.removeAt(index) else next[index] = replacement
        val value = next.ifEmpty { listOf("- [ ] ") }.joinToString("\n")
        if (value.length <= maxLength) onChange(value)
    }
    for ((index, line) in lines.withIndex()) {
        val item = noteTask.matchEntire(line) ?: continue
        val checked = item.groupValues[1] != " "
        val value = item.groupValues[2]
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked, onCheckedChange = { update(index, if (it) "- [x] $value" else "- [ ] $value") }, enabled = enabled)
            NotePlainField(value, { update(index, if (checked) "- [x] ${it.replace("\n", " ")}" else "- [ ] ${it.replace("\n", " ")}") },
                stringResource(R.string.cajuz_wall_item), Modifier.weight(1f), enabled, singleLine = true)
            IconButton({ update(index, null) }, enabled = enabled) {
                Icon(Icons.Rounded.Close, stringResource(R.string.cajuz_wall_remove_item))
            }
        }
    }
}
