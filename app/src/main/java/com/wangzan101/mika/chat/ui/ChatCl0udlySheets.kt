package com.wangzan101.mika.chat.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.runtime.LaunchedEffect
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val MonoStyle = MikaType.Hint.copy(fontFamily = FontFamily.Monospace, fontSize = 12.sp, lineHeight = 17.sp)

private fun findDefaultDir(): File {
    val gem = File("/storage/emulated/0/Geminizzo")
    if (gem.isDirectory) return gem
    return File("/storage/emulated/0")
}

private fun runShellQuick(dir: File, vararg args: String): String = runCatching {
    val pb = ProcessBuilder(*args).directory(dir).redirectErrorStream(true)
    pb.environment()["GIT_CONFIG_NOSYSTEM"] = "1"
    val proc = pb.start()
    val out = proc.inputStream.bufferedReader().readText().take(12_000)
    proc.waitFor()
    out.trim()
}.getOrElse { it.message ?: "Command failed" }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ChatGitSheet(onDismiss: () -> Unit) {
    val c = MikaTheme.colors
    var dir by remember { mutableStateOf(findDefaultDir()) }
    var statusText by remember { mutableStateOf("Loading…") }
    var logText by remember { mutableStateOf("") }
    val repos = remember(dir) {
        buildList {
            if (File(dir, ".git").exists()) add(dir)
            dir.listFiles()?.filter { it.isDirectory && File(it, ".git").exists() }?.sortedBy { it.name }?.forEach { add(it) }
        }
    }
    var selectedRepo by remember { mutableStateOf<File?>(null) }
    val activeDir = selectedRepo ?: repos.firstOrNull() ?: dir

    LaunchedEffect(activeDir) {
        withContext(Dispatchers.IO) {
            if (!File(activeDir, ".git").exists()) {
                statusText = "No Git repo found in ${activeDir.path}."
                logText = ""
            } else {
                statusText = runShellQuick(activeDir, "git", "status", "--short", "--branch").ifBlank { "Clean working tree" }
                logText = runShellQuick(activeDir, "git", "log", "-n", "12", "--oneline")
            }
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = c.surface) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(MikaIcons.Branch, null, Modifier.size(20.dp), tint = c.ink2)
                Text("Git", style = MikaType.Title, color = c.ink, modifier = Modifier.weight(1f))
                Text(activeDir.name, style = MikaType.Hint, color = c.ink3)
            }
            if (repos.size > 1) {
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    repos.forEach { repo ->
                        val sel = repo == activeDir
                        Box(
                            Modifier.clip(CircleShape).background(if (sel) c.accentSoft else c.fill)
                                .border(1.dp, if (sel) c.accent else c.hair, CircleShape)
                                .clickable { selectedRepo = repo }.padding(horizontal = 10.dp, vertical = 5.dp),
                        ) { Text(repo.name, style = MikaType.Hint, color = if (sel) c.accent else c.ink2) }
                    }
                }
            }
            Box(Modifier.fillMaxWidth().heightIn(max = 200.dp).clip(RoundedCornerShape(12.dp)).background(c.fill).border(1.dp, c.hair, RoundedCornerShape(12.dp)).verticalScroll(rememberScrollState()).padding(12.dp)) {
                Text(statusText, style = MonoStyle, color = c.ink)
            }
            if (logText.isNotBlank()) {
                Text("Recent commits", style = MikaType.Caption.copy(fontWeight = FontWeight.SemiBold), color = c.ink2)
                Box(Modifier.fillMaxWidth().heightIn(max = 220.dp).clip(RoundedCornerShape(12.dp)).background(c.fill).border(1.dp, c.hair, RoundedCornerShape(12.dp)).verticalScroll(rememberScrollState()).padding(12.dp)) {
                    Text(logText, style = MonoStyle, color = c.ink2)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ChatChangesSheet(onDismiss: () -> Unit) {
    val c = MikaTheme.colors
    var diffText by remember { mutableStateOf("Loading…") }
    var statText by remember { mutableStateOf("") }
    var activeRepo by remember { mutableStateOf<File?>(null) }

    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            val base = findDefaultDir()
            val repo = if (File(base, ".git").exists()) base
            else base.listFiles()?.firstOrNull { it.isDirectory && File(it, ".git").exists() }
            activeRepo = repo
            if (repo == null) {
                statText = ""
                diffText = "No Git repo found in ${base.path}."
            } else {
                statText = runShellQuick(repo, "git", "diff", "--stat")
                diffText = runShellQuick(repo, "git", "diff").ifBlank { "No uncommitted changes." }
            }
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = c.surface) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(MikaIcons.Diff, null, Modifier.size(20.dp), tint = c.ink2)
                Text("Changes", style = MikaType.Title, color = c.ink, modifier = Modifier.weight(1f))
                activeRepo?.let { Text(it.name, style = MikaType.Hint, color = c.ink3) }
            }
            if (statText.isNotBlank()) {
                Text(statText, style = MonoStyle, color = c.ink2)
            }
            Box(Modifier.fillMaxWidth().heightIn(max = 420.dp).clip(RoundedCornerShape(12.dp)).background(if (c.isDark) Color(0xFF0A0A0C) else c.fill).border(1.dp, c.hair, RoundedCornerShape(12.dp)).verticalScroll(rememberScrollState()).padding(12.dp)) {
                Column {
                    diffText.lines().take(240).forEach { line ->
                        val color = when {
                            line.startsWith("+") && !line.startsWith("+++") -> c.ok
                            line.startsWith("-") && !line.startsWith("---") -> c.bad
                            line.startsWith("@@") || line.startsWith("diff ") -> c.accent
                            else -> c.ink2
                        }
                        Text(line, style = MonoStyle, color = color)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ChatFilesSheet(onDismiss: () -> Unit) {
    val c = MikaTheme.colors
    var dir by remember { mutableStateOf(findDefaultDir()) }
    var entries by remember { mutableStateOf<List<File>>(emptyList()) }
    var previewFile by remember { mutableStateOf<File?>(null) }
    var previewText by remember { mutableStateOf("") }

    LaunchedEffect(dir) {
        entries = withContext(Dispatchers.IO) {
            runCatching {
                dir.listFiles().orEmpty()
                    .sortedWith(compareBy({ !it.isDirectory }, { it.name.lowercase(Locale.ROOT) }))
                    .take(150)
            }.getOrDefault(emptyList())
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = c.surface) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (previewFile != null || dir.parentFile != null) {
                    Box(
                        Modifier.size(32.dp).clip(CircleShape).background(c.fill)
                            .clickable {
                                if (previewFile != null) {
                                    previewFile = null
                                } else {
                                    dir.parentFile?.let { dir = it }
                                }
                            },
                        contentAlignment = Alignment.Center,
                    ) { Icon(MikaIcons.Back, "Up", Modifier.size(16.dp), tint = c.ink) }
                }
                Text(previewFile?.name ?: dir.name.ifBlank { "/" }, style = MikaType.Title, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            }
            Text(previewFile?.path ?: dir.path, style = MonoStyle.copy(fontSize = 11.sp), color = c.ink3, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (previewFile != null) {
                Box(Modifier.fillMaxWidth().heightIn(max = 420.dp).clip(RoundedCornerShape(12.dp)).background(c.fill).border(1.dp, c.hair, RoundedCornerShape(12.dp)).verticalScroll(rememberScrollState()).padding(12.dp)) {
                    SelectionContainer { Text(previewText, style = MonoStyle, color = c.ink) }
                }
            } else {
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = 420.dp)) {
                    items(entries, key = { it.absolutePath }) { f ->
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable {
                                if (f.isDirectory) {
                                    dir = f
                                } else {
                                    previewFile = f
                                    previewText = runCatching { f.readText().take(16_000) }.getOrElse { "Cannot preview file: ${it.message}" }
                                }
                            }.padding(horizontal = 8.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(if (f.isDirectory) MikaIcons.Folder else MikaIcons.FileDoc, null, Modifier.size(18.dp), tint = if (f.isDirectory) c.accent else c.ink3)
                            Text(f.name, style = MikaType.Body, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                            if (f.isFile) Text("${(f.length() / 1024).coerceAtLeast(1)} KB", style = MikaType.Hint, color = c.ink3)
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
        title = { Text("Rename chat") },
        text = {
            MikaTextField(
                value = text,
                onValueChange = { text = it },
                placeholder = { Text("Conversation title") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        actions = {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MikaButton("Cancel", onClick = onDismiss, modifier = Modifier.weight(1f), kind = ButtonKind.Secondary, size = ButtonSize.Medium)
                MikaButton("Save", onClick = { if (text.isNotBlank()) onSave(text.trim()); onDismiss() }, modifier = Modifier.weight(1f), size = ButtonSize.Medium)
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
