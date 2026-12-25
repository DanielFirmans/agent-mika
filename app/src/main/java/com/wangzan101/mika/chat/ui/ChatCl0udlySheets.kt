package com.wangzan101.mika.chat.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wangzan101.mika.ui.components.ButtonKind
import com.wangzan101.mika.ui.components.ButtonSize
import com.wangzan101.mika.ui.components.MikaButton
import com.wangzan101.mika.ui.components.MikaDialog
import com.wangzan101.mika.ui.components.MikaTextField
import com.wangzan101.mika.ui.theme.MikaIcons
import com.wangzan101.mika.ui.theme.MikaTheme
import com.wangzan101.mika.ui.theme.MikaType
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val MonoStyle = MikaType.Hint.copy(fontFamily = FontFamily.Monospace, fontSize = 12.sp, lineHeight = 17.sp)

private val CHAT_FILE_PATH_REGEX = Regex(
    """(?:^|[\s"'`(])((?:/(?:storage/emulated/0|sdcard|workspaces|root|home|app|tmp)/[^\s"'`),:;]+)|[A-Za-z0-9_.\-/]+\.(?:kt|java|xml|json|md|txt|py|js|ts|tsx|css|html|sh|yaml|yml|toml|gradle|kts))""",
)

internal fun extractChatFiles(exchanges: List<Exchange>): List<String> {
    val found = linkedSetOf<String>()
    exchanges.forEach { ex ->
        ex.files.forEach { f -> if (f.name.isNotBlank()) found += f.name }
        ex.activities.forEach { act ->
            val blob = listOfNotNull(act.target, act.command, act.output).joinToString("\n")
            CHAT_FILE_PATH_REGEX.findAll(blob).forEach { m ->
                val p = m.groupValues[1].trim().trimEnd('.', ',', ';', ':')
                if (p.length in 3..220 && !p.startsWith("http")) found += p
            }
        }
        val answer = (ex.status as? ExchangeStatus.Done)?.answer.orEmpty() + "\n" + ex.deskReply.orEmpty()
        CHAT_FILE_PATH_REGEX.findAll(answer).forEach { m ->
            val p = m.groupValues[1].trim().trimEnd('.', ',', ';', ':')
            if (p.length in 3..220 && !p.startsWith("http") && (p.contains('/') || p.contains('.'))) found += p
        }
    }
    return found.toList()
}

/** Exact cl0udly "Files in this chat" sheet: lists files read/changed/mentioned in the current conversation. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ChatFilesInChatSheet(exchanges: List<Exchange>, onDismiss: () -> Unit) {
    val c = MikaTheme.colors
    val paths = remember(exchanges) { extractChatFiles(exchanges) }
    var previewPath by remember { mutableStateOf<String?>(null) }
    var expanded by remember { mutableStateOf(false) }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = c.surface) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(34.dp).clip(CircleShape).background(c.fill)
                        .clickable {
                            if (previewPath != null) previewPath = null else expanded = !expanded
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(if (previewPath != null) MikaIcons.Back else MikaIcons.External, null, Modifier.size(16.dp), tint = c.ink)
                }
                Text(
                    previewPath?.substringAfterLast('/') ?: "Files in this chat",
                    style = MikaType.BodyStrong.copy(fontSize = 16.sp),
                    color = c.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
                )
                Spacer(Modifier.size(34.dp))
            }
            if (previewPath != null) {
                val p = previewPath!!
                val file = remember(p) {
                    listOf(File(p), File("/storage/emulated/0", p.trimStart('/')), File("/storage/emulated/0/Geminizzo", p.trimStart('/')))
                        .firstOrNull { it.isFile }
                }
                Text(file?.path ?: p, style = MonoStyle.copy(fontSize = 11.sp), color = c.ink3, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Box(Modifier.fillMaxWidth().heightIn(max = if (expanded) 560.dp else 380.dp).clip(RoundedCornerShape(12.dp)).background(c.fill).border(1.dp, c.hair, RoundedCornerShape(12.dp)).verticalScroll(rememberScrollState()).padding(12.dp)) {
                    SelectionContainer {
                        Text(
                            file?.let { runCatching { it.readText().take(16_000) }.getOrElse { "Cannot preview file: ${it.message}" } }
                                ?: "File is not on local shared storage (referenced in chat only).",
                            style = MonoStyle,
                            color = c.ink,
                        )
                    }
                }
            } else if (paths.isEmpty()) {
                Text("No files referenced in this chat yet.", style = MikaType.Body, color = c.ink3, modifier = Modifier.padding(vertical = 20.dp))
            } else {
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = if (expanded) 580.dp else 440.dp)) {
                    items(paths) { rawPath ->
                        val name = rawPath.substringAfterLast('/')
                        val dir = rawPath.substringBeforeLast('/', "").trimStart('/')
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { previewPath = rawPath }.padding(horizontal = 8.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            Icon(MikaIcons.FileDoc, null, Modifier.size(20.dp), tint = c.ink2)
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(name, style = MikaType.BodyStrong.copy(fontSize = 15.sp), color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                if (dir.isNotBlank()) {
                                    Text(dir, style = MikaType.Hint.copy(fontSize = 12.5.sp), color = c.ink3, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Pinned chapters sheet matching cl0udly: jump to any pinned reply or unpin directly. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ChatChaptersSheet(
    chapters: List<Pair<String, String>>,
    onJump: (String) -> Unit,
    onUnpin: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val c = MikaTheme.colors
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = c.surface) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
            Text("Chapters", style = MikaType.Title, color = c.ink, modifier = Modifier.padding(bottom = 8.dp))
            if (chapters.isEmpty()) {
                Text("No pinned chapters in this chat.", style = MikaType.Body, color = c.ink3, modifier = Modifier.padding(vertical = 16.dp))
            } else {
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = 420.dp)) {
                    items(chapters, key = { it.first }) { (msgKey, title) ->
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { onJump(msgKey) }.padding(horizontal = 8.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Icon(MikaIcons.Pin, null, Modifier.size(18.dp), tint = c.accent)
                            Text(title, style = MikaType.Body, color = c.ink, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                            Box(
                                Modifier.size(32.dp).clip(CircleShape).clickable { onUnpin(msgKey) },
                                contentAlignment = Alignment.Center,
                            ) { Icon(MikaIcons.Trash, "Remove chapter", Modifier.size(16.dp), tint = c.ink3) }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ChatTimelineSheet(exchanges: List<Exchange>, onDismiss: () -> Unit) {
    val c = MikaTheme.colors
    val fmt = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }
    data class RowItem(val atMs: Long, val kind: String, val label: String, val detail: String, val color: Color)
    val rows = remember(exchanges) {
        buildList {
            exchanges.forEach { ex ->
                if (ex.goal.isNotBlank()) {
                    add(RowItem(ex.startedAt, "You", "You", displayUserBubbleText(ex.goal).take(120), c.ink))
                }
                ex.activities.forEach { act ->
                    val label = when {
                        act.kind == "thought" -> "Thought"
                        act.kind == "plan" -> act.label
                        act.command != null -> act.command.orEmpty().take(80)
                        else -> act.label
                    }
                    add(RowItem(act.atMs, act.kind, label, act.effect.orEmpty(), if (act.failed) c.bad else c.ink3))
                }
                val done = ex.status as? ExchangeStatus.Done
                if (done != null && done.answer.isNotBlank()) {
                    add(RowItem(ex.startedAt + (ex.elapsedMs ?: 0L), "Reply", "Reply", done.answer.replace('\n', ' ').take(120), c.accent))
                }
            }
        }
    }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = c.surface) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
            Text("Timeline", style = MikaType.Title, color = c.ink, modifier = Modifier.padding(bottom = 8.dp))
            if (rows.isEmpty()) {
                Text("Nothing has happened in this chat yet.", style = MikaType.Body, color = c.ink3, modifier = Modifier.padding(vertical = 16.dp))
            } else {
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = 460.dp)) {
                    items(rows) { r ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.Top) {
                            Text(if (r.atMs > 0L) fmt.format(Date(r.atMs)) else "--:--:--", style = MonoStyle.copy(fontSize = 11.sp), color = c.ink3, modifier = Modifier.width(64.dp))
                            Box(Modifier.padding(top = 5.dp).size(if (r.kind == "You" || r.kind == "Reply") 9.dp else 6.dp).background(r.color, CircleShape))
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(r.label, style = MikaType.Body.copy(fontSize = 13.5.sp), color = if (r.kind == "You") c.ink else c.ink2, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                if (r.detail.isNotBlank()) Text(r.detail, style = MikaType.Hint, color = r.color, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun RenameChatDialog(initialTitle: String, onSave: (String) -> Unit, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf(initialTitle) }
    MikaDialog(
        onDismissRequest = onDismiss,
        title = { Text(androidx.compose.ui.res.stringResource(com.wangzan101.mika.R.string.chat_rename_title)) },
        text = {
            MikaTextField(
                value = text,
                onValueChange = { text = it },
                placeholder = { Text(androidx.compose.ui.res.stringResource(com.wangzan101.mika.R.string.chat_rename_hint)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        actions = {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MikaButton(androidx.compose.ui.res.stringResource(com.wangzan101.mika.R.string.cancel), onClick = onDismiss, modifier = Modifier.weight(1f), kind = ButtonKind.Secondary, size = ButtonSize.Medium)
                MikaButton(androidx.compose.ui.res.stringResource(com.wangzan101.mika.R.string.save), onClick = { if (text.isNotBlank()) onSave(text.trim()); onDismiss() }, modifier = Modifier.weight(1f), size = ButtonSize.Medium)
            }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SelectTextSheet(text: String, onDismiss: () -> Unit) {
    val c = MikaTheme.colors
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = c.surface) {
        Box(Modifier.fillMaxWidth().heightIn(max = 520.dp).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 28.dp)) {
            SelectionContainer { Text(text, style = MikaType.Body.copy(fontSize = 16.sp, lineHeight = 25.sp), color = c.ink) }
        }
    }
}
