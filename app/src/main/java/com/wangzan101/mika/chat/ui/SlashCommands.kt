package com.wangzan101.mika.chat.ui

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import com.wangzan101.mika.cap.sandbox.SandboxDirs
import java.io.File
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wangzan101.mika.MikaApp
import com.wangzan101.mika.cap.sandbox.AndroidSandbox
import com.wangzan101.mika.cap.sandbox.SandboxState
import com.wangzan101.mika.core.learn.memory.MemoryKind
import com.wangzan101.mika.core.learn.memory.MemorySource
import com.wangzan101.mika.downloads.DownloadStatus
import com.wangzan101.mika.files.ExternalStorage
import com.wangzan101.mika.memory.MemoryScope
import com.wangzan101.mika.obsidian.RemindKind
import com.wangzan101.mika.obsidian.RemindStore
import com.wangzan101.mika.settings.McpServerConfig
import com.wangzan101.mika.ui.components.MikaDialog
import com.wangzan101.mika.ui.components.MikaDropdownItem
import com.wangzan101.mika.ui.components.MikaDropdownMenu
import com.wangzan101.mika.ui.components.keepsKeyboard
import com.wangzan101.mika.ui.theme.MikaIcons
import com.wangzan101.mika.ui.theme.MikaTheme
import com.wangzan101.mika.ui.theme.MikaType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import java.util.Locale
import java.util.UUID

/** Navigation & prompt hooks provided by MainActivity/ChatScreen for slash commands and interactive cards. */
data class SlashHostActions(
    val openMemory: () -> Unit = {},
    val openRemind: () -> Unit = {},
    val openDownloads: () -> Unit = {},
    val openSettings: () -> Unit = {},
    val sendPrompt: (String) -> Unit = {},
)

val LocalSlashHost = staticCompositionLocalOf { SlashHostActions() }

/** Inline agent-style confirmation & live progress cards produced by `/download`, `/memory`, `/reminded`, `/keep`. */
sealed class SlashFeedCard(
    val cardId: String = UUID.randomUUID().toString().take(10),
    var afterTurnIndex: Int = Int.MAX_VALUE,
) {
    data class DownloadCard(val downloadId: String) : SlashFeedCard()
    data class MemoryAdded(val memoryId: String?, val scope: MemoryScope, val content: String) : SlashFeedCard()
    data class MemoryDeleted(val query: String, val removed: List<String>) : SlashFeedCard()
    data class RemindSaved(val entryId: String, val kind: RemindKind, val content: String, val createdAtMs: Long) : SlashFeedCard()
}

object SlashChatFeed {
    private val _byConv = MutableStateFlow<Map<String, List<SlashFeedCard>>>(emptyMap())
    val byConv: StateFlow<Map<String, List<SlashFeedCard>>> = _byConv.asStateFlow()

    fun add(conversationId: String?, card: SlashFeedCard, afterTurnIndex: Int = Int.MAX_VALUE) {
        card.afterTurnIndex = afterTurnIndex
        val key = conversationId ?: "__draft__"
        val cur = _byConv.value
        val list = cur[key].orEmpty() + card
        _byConv.value = cur + (key to list.takeLast(12))
    }

    fun remove(conversationId: String?, cardId: String) {
        val key = conversationId ?: "__draft__"
        val cur = _byConv.value
        val list = cur[key].orEmpty().filterNot { it.cardId == cardId }
        _byConv.value = if (list.isEmpty()) cur - key else cur + (key to list)
    }

    fun cardsFor(conversationId: String?): List<SlashFeedCard> =
        _byConv.value[conversationId ?: "__draft__"].orEmpty()
}

data class SlashCommandSpec(
    val name: String,
    val argsHint: String,
    val description: String,
    val immediate: Boolean = false,
)

/** Active slash commands (9 total; /opencode, /mika, /status, /help, /new removed as requested). */
val SLASH_COMMANDS: List<SlashCommandSpec> = listOf(
    SlashCommandSpec("download", "[name] <link>", "Live download card (supports 'audio')"),
    SlashCommandSpec("reminded", "<task>", "Save task to Remind + Obsidian instantly"),
    SlashCommandSpec("keep", "<note>", "Save note to Remind + Obsidian instantly"),
    SlashCommandSpec("memory", "[work|private|del] <text>", "Save/delete Memory with inline card"),
    SlashCommandSpec("learn", "<topic/file>", "Study mode picker, mindmap & quiz deck"),
    SlashCommandSpec("mcp", "<json>", "Add MCP server(s) from JSON config"),
    SlashCommandSpec("ls", "<path>", "List /sdcard/<path> (Send to chat)"),
    SlashCommandSpec("sh", "<cmd>", "Run shell command (Send to chat)"),
    SlashCommandSpec("compact", "", "Summarize conversation to save tokens", immediate = true),
)

private val OPENCODE_SKILL_COMMAND = SlashCommandSpec("skill", "<name>", "Run installed OpenCode skill")

internal fun availableSlashCommands(isOpenCode: Boolean): List<SlashCommandSpec> =
    if (isOpenCode) SLASH_COMMANDS + OPENCODE_SKILL_COMMAND else SLASH_COMMANDS

private val SKILL_QUERY_RE = Regex("""(?:^|\s)/skill\s+(\S*)$""", RegexOption.IGNORE_CASE)

/** Returns the typed skill filter right after `/skill ` (empty string right after space), or null when inactive. */
internal fun findActiveSkillQuery(text: String): String? {
    if (text.contains('\n')) return null
    return SKILL_QUERY_RE.find(text)?.groupValues?.getOrNull(1)?.lowercase(Locale.ROOT)
}

/** Reads installed OpenCode skills/commands from `dirs.home/.config/opencode/{skills,commands}`. */
internal fun listOpenCodeSkills(context: Context): List<Pair<String, String>> = runCatching {
    val base = File(SandboxDirs(context).home, ".config/opencode")
    val found = linkedMapOf<String, String>()
    fun frontmatterDesc(file: File, fallback: String): String = runCatching {
        file.bufferedReader().useLines { lines ->
            val head = lines.take(20).toList()
            head.firstOrNull { it.trimStart().startsWith("description:", ignoreCase = true) }
                ?.substringAfter(':')
                ?.trim()
                ?.trim('"', '\'')
                ?.takeIf { it.isNotEmpty() }
                ?: fallback
        }
    }.getOrDefault(fallback)
    val skillsDir = File(base, "skills")
    if (skillsDir.isDirectory) {
        skillsDir.listFiles().orEmpty().sortedBy { it.name.lowercase(Locale.ROOT) }.forEach { entry ->
            when {
                entry.isDirectory -> {
                    val skillMd = File(entry, "SKILL.md")
                    if (skillMd.isFile) found.putIfAbsent(entry.name, frontmatterDesc(skillMd, "OpenCode skill"))
                }
                entry.isFile && entry.extension.equals("md", ignoreCase = true) -> {
                    found.putIfAbsent(entry.nameWithoutExtension, frontmatterDesc(entry, "OpenCode skill"))
                }
            }
        }
    }
    val cmdsDir = File(base, "commands")
    if (cmdsDir.isDirectory) {
        cmdsDir.listFiles().orEmpty().sortedBy { it.name.lowercase(Locale.ROOT) }.forEach { entry ->
            if (entry.isFile && entry.extension.equals("md", ignoreCase = true)) {
                found.putIfAbsent(entry.nameWithoutExtension, frontmatterDesc(entry, "OpenCode command"))
            }
        }
    }
    found.entries.map { it.key to it.value }
}.getOrDefault(emptyList())

private fun isDownloadUrlToken(token: String): Boolean =
    token.startsWith("http://", true) || token.startsWith("https://", true) || token.startsWith("magnet:", true)

/**
 * Normalizes both `/download [audio] [nama] <link>` and `<link> /download [audio] [nama]`
 * into the canonical `/download ... <link>` command form.
 */
internal fun normalizeSlashInput(rawInput: String): String {
    val trimmed = rawInput.trim()
    if (trimmed.startsWith("/")) return trimmed
    val tokens = trimmed.split(Regex("\\s+")).filter { it.isNotBlank() }
    val dlIdx = tokens.indexOfFirst { it.equals("/download", ignoreCase = true) }
    if (dlIdx > 0) {
        val urlIdx = tokens.subList(0, dlIdx).indexOfLast(::isDownloadUrlToken)
        if (urlIdx >= 0) {
            val url = tokens[urlIdx]
            val trailing = tokens.drop(dlIdx + 1)
            return buildString {
                append("/download ")
                if (trailing.isNotEmpty()) append(trailing.joinToString(" ")).append(' ')
                append(url)
            }
        }
    }
    return trimmed
}

/** Finds an active `/query` token at the start of input or after whitespace (ignoring slashes inside URLs). */
internal fun findActiveSlashRange(text: String, commands: List<SlashCommandSpec> = SLASH_COMMANDS): IntRange? {
    if (text.contains('\n')) return null
    val slashIdx = text.lastIndexOf('/')
    if (slashIdx < 0) return null
    if (slashIdx > 0 && !text[slashIdx - 1].isWhitespace()) return null
    val spaceIdx = text.indexOf(' ', startIndex = slashIdx)
    val firstToken = (if (spaceIdx < 0) text.substring(slashIdx + 1) else text.substring(slashIdx + 1, spaceIdx)).lowercase(Locale.ROOT)
    // Hide once a complete command is already typed followed by arguments.
    if (spaceIdx >= 0 && firstToken.isNotEmpty() && commands.any { it.name == firstToken }) return null
    val end = if (spaceIdx < 0) text.length else spaceIdx
    return slashIdx until end
}

/** Compact popup directly above the composer: strictly max 3 visible rows (126.dp), rest scrollable. */
@Composable
internal fun SlashCommandPopup(
    text: String,
    onPick: (SlashCommandSpec) -> Unit,
    modifier: Modifier = Modifier,
    isOpenCode: Boolean = false,
    onPickSkill: (String) -> Unit = {},
) {
    val context = LocalContext.current
    val skillQuery = if (isOpenCode) findActiveSkillQuery(text) else null
    if (skillQuery != null) {
        val skills by produceState<List<Pair<String, String>>>(emptyList(), context) {
            value = withContext(Dispatchers.IO) { listOpenCodeSkills(context) }
        }
        val matches = remember(skills, skillQuery) {
            skills.filter { (name, desc) ->
                skillQuery.isEmpty() || name.lowercase(Locale.ROOT).startsWith(skillQuery) ||
                    name.lowercase(Locale.ROOT).contains(skillQuery) || desc.lowercase(Locale.ROOT).contains(skillQuery)
            }
        }
        if (matches.isEmpty()) return
        val c = MikaTheme.colors
        val shape = RoundedCornerShape(16.dp)
        Column(
            modifier
                .fillMaxWidth()
                .padding(bottom = 8.dp)
                .heightIn(max = 126.dp)
                .clip(shape)
                .background(c.surface)
                .border(1.dp, c.hair, shape)
                .keepsKeyboard()
                .verticalScroll(rememberScrollState()),
        ) {
            matches.forEachIndexed { idx, (skillName, desc) ->
                if (idx > 0) Box(Modifier.fillMaxWidth().height(0.5.dp).background(c.hair.copy(alpha = 0.5f)))
                Row(
                    Modifier
                        .fillMaxWidth()
                        .height(42.dp)
                        .clickable { onPickSkill(skillName) }
                        .padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        skillName,
                        style = MikaType.BodyStrong.copy(fontFamily = FontFamily.Monospace, fontSize = 14.sp),
                        color = c.accent,
                        maxLines = 1,
                    )
                    Text(
                        desc,
                        style = MikaType.Hint.copy(fontSize = 11.5.sp),
                        color = c.ink2,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
        return
    }
    val commands = remember(isOpenCode) { availableSlashCommands(isOpenCode) }
    val range = findActiveSlashRange(text, commands) ?: return
    val query = text.substring(range.first + 1, range.last + 1).lowercase(Locale.ROOT)
    val matches = remember(query, commands) {
        commands.filter { query.isEmpty() || it.name.startsWith(query) || it.description.lowercase().contains(query) }
    }
    if (matches.isEmpty()) return
    val c = MikaTheme.colors
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier
            .fillMaxWidth()
            .padding(bottom = 8.dp)
            .heightIn(max = 126.dp)
            .clip(shape)
            .background(c.surface)
            .border(1.dp, c.hair, shape)
            .keepsKeyboard()
            .verticalScroll(rememberScrollState()),
    ) {
        matches.forEachIndexed { idx, cmd ->
            if (idx > 0) Box(Modifier.fillMaxWidth().height(0.5.dp).background(c.hair.copy(alpha = 0.5f)))
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(42.dp)
                    .clickable { onPick(cmd) }
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    "/${cmd.name}",
                    style = MikaType.BodyStrong.copy(fontFamily = FontFamily.Monospace, fontSize = 14.sp),
                    color = c.accent,
                    maxLines = 1,
                )
                if (cmd.argsHint.isNotEmpty()) {
                    Text(
                        cmd.argsHint,
                        style = MikaType.Hint.copy(fontFamily = FontFamily.Monospace, fontSize = 11.sp),
                        color = c.ink3,
                        maxLines = 1,
                    )
                }
                Text(
                    cmd.description,
                    style = MikaType.Hint.copy(fontSize = 11.5.sp),
                    color = c.ink2,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

sealed interface SlashOutcome {
    data object NotSlash : SlashOutcome
    data object Handled : SlashOutcome
    data class ForwardPrompt(val prompt: String) : SlashOutcome
    data class ShowDialog(
        val title: String,
        val body: String,
        val monospace: Boolean = false,
        val sendToChatText: String? = null,
    ) : SlashOutcome
}

private const val LEARN_TAG_OPEN = "[LEARN_USER:"
private const val LEARN_TAG_CLOSE = "]"
private const val COMPACT_TAG_OPEN = "[COMPACT_USER:"
private const val DEEPER_THINKING_SUFFIX = "(Pikirkan lebih mendalam dan jelaskan langkah demi langkah.)"

/** Structured /compact checkpoint prompt that every API & model understands consistently. */
internal fun buildCompactPrompt(): String = buildString {
    appendLine("$COMPACT_TAG_OPEN/compact$LEARN_TAG_CLOSE")
    appendLine("Ringkas seluruh percakapan ini secara padat dan jelas sebagai checkpoint konteks baru:")
    appendLine("1. Tujuan utama & preferensi pengguna")
    appendLine("2. Keputusan, fakta penting, dan hasil yang sudah selesai")
    appendLine("3. File, perintah, atau data penting yang masih relevan")
    appendLine("4. Langkah berikutnya yang belum selesai")
    append("Langsung tulis ringkasannya tanpa basa-basi.")
}

/** Strips hidden instruction blocks/suffixes so the user chat bubble stays clean. */
fun displayUserBubbleText(raw: String): String {
    var out = raw
    for (open in listOf(LEARN_TAG_OPEN, COMPACT_TAG_OPEN)) {
        if (out.startsWith(open)) {
            val end = out.indexOf(LEARN_TAG_CLOSE)
            if (end > open.length) return out.substring(open.length, end).trim()
        }
    }
    out = out.trimEnd()
    if (out.endsWith(DEEPER_THINKING_SUFFIX)) {
        out = out.removeSuffix(DEEPER_THINKING_SUFFIX).trimEnd()
    }
    return out
}

suspend fun handleSlashCommand(
    context: Context,
    rawInput: String,
    conversationId: String?,
    assistantNickname: String,
    host: SlashHostActions,
    onNewChat: () -> Unit,
    afterTurnIndex: Int = Int.MAX_VALUE,
    isOpenCode: Boolean = false,
): SlashOutcome {
    val trimmed = normalizeSlashInput(rawInput)
    if (!trimmed.startsWith("/")) return SlashOutcome.NotSlash
    val spaceIdx = trimmed.indexOfFirst { it.isWhitespace() }
    val name = (if (spaceIdx < 0) trimmed.drop(1) else trimmed.substring(1, spaceIdx)).lowercase()
    val arg = (if (spaceIdx < 0) "" else trimmed.substring(spaceIdx + 1)).trim()
    val app = context.applicationContext as? MikaApp ?: return SlashOutcome.NotSlash

    return when (name) {
        "download" -> {
            if (arg.isEmpty()) {
                host.openDownloads()
                SlashOutcome.Handled
            } else {
                var rest = arg
                val audioOnly = rest.startsWith("audio ", ignoreCase = true)
                if (audioOnly) rest = rest.substring(6).trim()
                val tokens = rest.split(Regex("\\s+")).filter { it.isNotBlank() }
                val urlIdx = tokens.indexOfLast(::isDownloadUrlToken)
                if (urlIdx < 0) {
                    SlashOutcome.ShowDialog("Download", "Usage:\n/download [audio] [nama] <link>\n<link> /download [audio] [nama]")
                } else {
                    val url = tokens[urlIdx]
                    val customName = if (urlIdx > 0) tokens.subList(0, urlIdx).joinToString(" ").trim().takeIf { it.isNotEmpty() } else null
                    val finalName = customName?.let { n ->
                        if (n.contains('.')) n else {
                            val ext = url.substringBefore('?').substringBefore('#').substringAfterLast('.', "").takeIf { it.length in 2..5 && it.all(Char::isLetterOrDigit) }
                            if (ext != null) "$n.$ext" else n
                        }
                    }
                    runCatching { app.downloads.enqueue(url, preferredName = finalName, audioOnly = audioOnly) }
                        .fold(
                            onSuccess = { item ->
                                SlashChatFeed.add(conversationId, SlashFeedCard.DownloadCard(item.id), afterTurnIndex = afterTurnIndex)
                                SlashOutcome.Handled
                            },
                            onFailure = { e -> SlashOutcome.ShowDialog("Download error", e.message ?: "Failed to queue URL") },
                        )
                }
            }
        }
        "reminded" -> {
            if (arg.isEmpty()) {
                host.openRemind()
                SlashOutcome.Handled
            } else {
                val entry = app.remind.add(RemindKind.Reminded, arg)
                if (entry != null) {
                    SlashChatFeed.add(conversationId, SlashFeedCard.RemindSaved(entry.id, entry.kind, entry.content, entry.createdAtMs), afterTurnIndex = afterTurnIndex)
                }
                SlashOutcome.Handled
            }
        }
        "keep" -> {
            if (arg.isEmpty()) {
                host.openRemind()
                SlashOutcome.Handled
            } else {
                val entry = app.remind.add(RemindKind.Keep, arg)
                if (entry != null) {
                    SlashChatFeed.add(conversationId, SlashFeedCard.RemindSaved(entry.id, entry.kind, entry.content, entry.createdAtMs), afterTurnIndex = afterTurnIndex)
                }
                SlashOutcome.Handled
            }
        }
        "memory" -> {
            if (arg.isEmpty()) {
                host.openMemory()
                SlashOutcome.Handled
            } else if (arg.startsWith("del ", true) || arg.startsWith("delete ", true) || arg.startsWith("hapus ", true)) {
                val query = arg.substringAfter(' ').trim()
                if (query.isEmpty()) {
                    SlashOutcome.ShowDialog("Memory", "Usage: /memory del <keyword>")
                } else {
                    val removed = withContext(Dispatchers.IO) {
                        val store = app.memory.store()
                        store.reloadIfNeeded()
                        val matches = store.items.value.filter { it.content.contains(query, ignoreCase = true) }
                        matches.mapNotNull { item -> if (store.forget(item.id).isSuccess) item.content else null }
                    }
                    SlashChatFeed.add(conversationId, SlashFeedCard.MemoryDeleted(query, removed), afterTurnIndex = afterTurnIndex)
                    SlashOutcome.Handled
                }
            } else {
                val firstWord = arg.substringBefore(' ').lowercase()
                val (scope, content) = when (firstWord) {
                    "work" -> MemoryScope.Work to arg.substringAfter(' ', "").trim()
                    "private" -> MemoryScope.Private to arg.substringAfter(' ', "").trim()
                    "custom" -> MemoryScope.Custom to arg.substringAfter(' ', "").trim()
                    "global" -> MemoryScope.Global to arg.substringAfter(' ', "").trim()
                    else -> MemoryScope.Global to arg
                }
                if (content.isEmpty()) {
                    SlashOutcome.ShowDialog("Memory", "Usage:\n/memory <text> (Global)\n/memory work <text>\n/memory private <text>\n/memory custom <text>\n/memory del <keyword>")
                } else {
                    val savedId = withContext(Dispatchers.IO) {
                        val res = app.memory.store().add(
                            kind = MemoryKind.fact,
                            content = content,
                            keywords = MemoryScope.withScope(emptyList(), scope),
                            source = MemorySource("manual", atMs = System.currentTimeMillis()),
                        )
                        res.getOrNull()?.item?.id
                    }
                    SlashChatFeed.add(conversationId, SlashFeedCard.MemoryAdded(savedId, scope, content), afterTurnIndex = afterTurnIndex)
                    SlashOutcome.Handled
                }
            }
        }
        "mcp" -> {
            if (arg.isEmpty()) {
                val existing = app.mcpServers.servers.value
                val body = if (existing.isEmpty()) {
                    "No MCP servers yet.\n\nPaste JSON after /mcp, e.g.:\n/mcp {\"mcp\":{\"stitch\":{\"type\":\"remote\",\"url\":\"https://stitch.googleapis.com/mcp\",\"enabled\":true,\"headers\":{\"X-Goog-Api-Key\":\"KEY\"}}}}"
                } else {
                    existing.joinToString("\n") { "• ${it.name} (${it.transport}): ${it.url.ifBlank { it.command }}" }
                }
                SlashOutcome.ShowDialog("MCP servers", body)
            } else {
                val msg = withContext(Dispatchers.IO) { importMcpJson(app, arg) }
                SlashOutcome.ShowDialog("MCP import", msg)
            }
        }
        "ls" -> {
            val rel = arg.trimStart('/')
            val target = if (rel.isEmpty()) "/sdcard" else "/sdcard/$rel"
            if (!ExternalStorage.isGranted(context)) {
                SlashOutcome.ShowDialog("Storage access required", "Turn on All files access in Settings › OpenCode engine so sandbox can read /sdcard.")
            } else {
                runSandboxCmd(app, "ls -la \"$target\" 2>&1 | head -n 80", "ls $target")
            }
        }
        "sh" -> {
            if (arg.isEmpty()) SlashOutcome.ShowDialog("Shell", "Usage: /sh <command>")
            else runSandboxCmd(app, arg, "$ $arg")
        }
        "compact" -> SlashOutcome.ForwardPrompt(buildCompactPrompt())
        "skill" -> {
            if (!isOpenCode) {
                SlashOutcome.NotSlash
            } else if (arg.isEmpty()) {
                val skills = withContext(Dispatchers.IO) { listOpenCodeSkills(context) }
                val body = if (skills.isEmpty()) {
                    "No OpenCode skills installed yet.\nPut skills under ~/.config/opencode/skills/<name>/SKILL.md or commands under ~/.config/opencode/commands/<name>.md."
                } else {
                    skills.joinToString("\n") { (n, d) -> "• /skill $n — $d" }
                }
                SlashOutcome.ShowDialog("OpenCode skills", body)
            } else {
                SlashOutcome.ForwardPrompt("/skill $arg")
            }
        }
        "learn" -> {
            val topic = if (arg.isNotEmpty()) arg else "materi/file yang saya kirim"
            val display = if (arg.isNotEmpty()) "/learn $arg" else "/learn"
            SlashOutcome.ForwardPrompt(
                buildString {
                    appendLine("$LEARN_TAG_OPEN$display$LEARN_TAG_CLOSE")
                    appendLine("Mode belajar interaktif untuk: $topic")
                    appendLine("1. Baca/cek dulu materi, PDF, teks, atau lampiran yang saya berikan.")
                    appendLine("2. Berikan ringkasan sangat singkat (gunakan LaTeX `\$\$...\$\$` / `\$...\$` untuk rumus matematika).")
                    appendLine("3. JANGAN langsung lempar soal kuis! Tanya dulu mau belajar dengan cara apa menggunakan blok ini persis:")
                    appendLine("[LEARN_MODE]")
                    appendLine("TOPIC: $topic")
                    appendLine("[/LEARN_MODE]")
                },
            )
        }
        else -> SlashOutcome.NotSlash
    }
}

private suspend fun runSandboxCmd(app: MikaApp, cmd: String, title: String): SlashOutcome =
    withContext(Dispatchers.IO) {
        runCatching {
            val sandbox = AndroidSandbox(app, SandboxState.get(app))
            val res = sandbox.run(
                workspace = "slash",
                argv = listOf("/bin/sh", "-c", cmd),
                cwd = null,
                timeoutMs = 30_000L,
                onProgress = {},
            )
            val text = res.output.trim().ifEmpty { "(no output)" }.take(4000)
            val forChat = "Hasil command `$title` (exit ${res.exitCode}):\n```\n${text.take(2800)}\n```"
            SlashOutcome.ShowDialog("$title  (exit ${res.exitCode})", text, monospace = true, sendToChatText = forChat)
        }.getOrElse { e ->
            SlashOutcome.ShowDialog("Sandbox error", e.message ?: "Command failed")
        }
    }

/** Parses OpenCode (`"mcp": {...}`) and standard (`"mcpServers": {...}`) JSON into [McpServerStore]. */
private fun importMcpJson(app: MikaApp, raw: String): String {
    val root = runCatching { Json.parseToJsonElement(raw) as? JsonObject }.getOrNull()
        ?: return "Invalid JSON. Check braces and quotes."
    val container = (root["mcp"] as? JsonObject) ?: (root["mcpServers"] as? JsonObject) ?: root
    if (container.isEmpty()) return "No MCP entries found in JSON."
    val added = mutableListOf<String>()
    val failed = mutableListOf<String>()
    container.forEach { (name, elem) ->
        val obj = elem as? JsonObject ?: return@forEach
        val url = (obj["url"] as? JsonPrimitive)?.contentOrNull.orEmpty().trim()
        val enabled = (obj["enabled"] as? JsonPrimitive)?.booleanOrNull ?: true
        val type = (obj["type"] as? JsonPrimitive)?.contentOrNull.orEmpty().lowercase()
        val headersObj = obj["headers"] as? JsonObject
        val headers = headersObj?.mapNotNull { (k, v) ->
            (v as? JsonPrimitive)?.contentOrNull?.let { k to it }
        }?.toMap().orEmpty()
        val commandStr = when (val c = obj["command"]) {
            is JsonPrimitive -> c.contentOrNull.orEmpty()
            is JsonArray -> c.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.joinToString(" ")
            else -> ""
        }
        val argsStr = (obj["args"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }?.joinToString(" ").orEmpty()
        val fullCmd = listOf(commandStr, argsStr).filter { it.isNotBlank() }.joinToString(" ").trim()
        val isStdio = fullCmd.isNotEmpty() && (url.isEmpty() || type == "stdio" || type == "local")
        val cfg = McpServerConfig(
            name = name,
            url = if (isStdio) "" else url,
            enabled = enabled,
            transport = if (isStdio) "stdio" else "streamable-http",
            command = if (isStdio) fullCmd else "",
            headers = headers,
        )
        val res = app.mcpServers.add(cfg)
        if (res.isSuccess) added += name else failed += "$name: ${res.exceptionOrNull()?.message ?: "invalid"}"
    }
    return buildString {
        if (added.isNotEmpty()) appendLine("Added (${added.size}): ${added.joinToString(", ")}")
        if (failed.isNotEmpty()) appendLine("Failed:\n${failed.joinToString("\n")}")
        if (added.isEmpty() && failed.isEmpty()) append("No valid MCP entries found.")
    }.trim()
}

@Composable
internal fun SlashResultDialog(
    outcome: SlashOutcome.ShowDialog,
    onDismiss: () -> Unit,
    onSendToChat: ((String) -> Unit)? = null,
) {
    val c = MikaTheme.colors
    MikaDialog(
        onDismissRequest = onDismiss,
        title = { Text(outcome.title) },
        text = {
            Column(Modifier.fillMaxWidth().heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                Text(
                    outcome.body,
                    style = if (outcome.monospace) MikaType.Hint.copy(fontFamily = FontFamily.Monospace) else MikaType.Body,
                    color = c.ink,
                )
            }
        },
        actions = {
            if (outcome.sendToChatText != null && onSendToChat != null) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(
                        Modifier.weight(1f).height(44.dp).clip(RoundedCornerShape(12.dp))
                            .background(c.fill).border(1.dp, c.hair, RoundedCornerShape(12.dp))
                            .clickable(onClick = onDismiss),
                        contentAlignment = Alignment.Center,
                    ) { Text("Close", style = MikaType.BodyStrong, color = c.ink, maxLines = 1) }
                    Box(
                        Modifier.weight(1f).height(44.dp).clip(RoundedCornerShape(12.dp))
                            .background(c.accent)
                            .clickable { val msg = outcome.sendToChatText; onDismiss(); onSendToChat(msg) },
                        contentAlignment = Alignment.Center,
                    ) { Text("Send to chat", style = MikaType.BodyStrong, color = c.onAccent, maxLines = 1) }
                }
            } else {
                Box(
                    Modifier.fillMaxWidth().height(44.dp).clip(RoundedCornerShape(12.dp))
                        .background(c.accent).clickable(onClick = onDismiss),
                    contentAlignment = Alignment.Center,
                ) { Text("OK", style = MikaType.BodyStrong, color = c.onAccent, maxLines = 1) }
            }
        },
    )
}

// ---------- Inline Chat Feed Cards (/download live, /memory, /reminded, /keep) ----------

@Composable
internal fun SlashFeedCardsBlock(
    cards: List<SlashFeedCard>,
    conversationId: String?,
    modifier: Modifier = Modifier,
) {
    if (cards.isEmpty()) return
    Column(modifier.fillMaxWidth().padding(bottom = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        cards.forEach { card ->
            when (card) {
                is SlashFeedCard.DownloadCard -> InlineDownloadCard(card, conversationId)
                is SlashFeedCard.MemoryAdded -> InlineMemoryAddedCard(card, conversationId)
                is SlashFeedCard.MemoryDeleted -> InlineMemoryDeletedCard(card)
                is SlashFeedCard.RemindSaved -> InlineRemindSavedCard(card, conversationId)
            }
        }
    }
}

@Composable
internal fun SlashFeedSection(conversationId: String?, modifier: Modifier = Modifier) {
    val all by SlashChatFeed.byConv.collectAsState()
    val cards = all[conversationId ?: "__draft__"].orEmpty()
    SlashFeedCardsBlock(cards, conversationId, modifier)
}

@Composable
private fun InlineDownloadCard(card: SlashFeedCard.DownloadCard, conversationId: String?) {
    val c = MikaTheme.colors
    val context = LocalContext.current
    val app = context.applicationContext as? MikaApp ?: return
    val host = LocalSlashHost.current
    val dlState by app.downloads.store.state.collectAsState()
    val item = dlState.items.firstOrNull { it.id == card.downloadId } ?: return
    val cardShape = RoundedCornerShape(18.dp)
    val badgeBg = when (item.status) {
        DownloadStatus.Completed -> c.okSoft
        DownloadStatus.Failed, DownloadStatus.Cancelled -> c.badSoft
        DownloadStatus.Paused -> c.warnSoft
        else -> c.accentSoft
    }
    val badgeFg = when (item.status) {
        DownloadStatus.Completed -> c.ok
        DownloadStatus.Failed, DownloadStatus.Cancelled -> c.bad
        DownloadStatus.Paused -> c.warn
        else -> c.accent
    }
    val stats = buildString {
        append(fmtBytes(item.downloadedBytes))
        if (item.totalBytes > 0L) append(" / ").append(fmtBytes(item.totalBytes))
        if (item.speedBytesPerSec > 0L) append(" • ").append(fmtBytes(item.speedBytesPerSec)).append("/s")
        if (item.segments > 0) append(" • ").append(item.segments).append(" rays")
    }

    var showInspector by remember(item.id) { mutableStateOf(false) }
    var showCardMenu by remember(item.id) { mutableStateOf(false) }
    val telemetryMap by app.downloads.telemetry.collectAsState()

    Column(
        Modifier.fillMaxWidth().clip(cardShape).background(c.surface).border(1.dp, c.hair, cardShape).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(c.accentSoft), contentAlignment = Alignment.Center) {
                Icon(MikaIcons.Download, null, Modifier.size(20.dp), tint = c.accent)
            }
            Column(Modifier.weight(1f)) {
                Text(item.fileName, style = MikaType.BodyStrong, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${item.sourceKind} • ${item.folderLabel}", style = MikaType.Hint, color = c.ink3, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Box(Modifier.clip(CircleShape).background(badgeBg).padding(horizontal = 10.dp, vertical = 4.dp)) {
                Text(item.status.name, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = badgeFg, maxLines = 1)
            }
            Box {
                Box(
                    Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .clickable { showCardMenu = true },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(MikaIcons.MoreVertical, contentDescription = "More", tint = c.ink2, modifier = Modifier.size(16.dp))
                }
                MikaDropdownMenu(
                    expanded = showCardMenu,
                    onDismissRequest = { showCardMenu = false },
                    minWidth = 160.dp,
                ) {
                    MikaDropdownItem(
                        label = "Dismiss",
                        icon = MikaIcons.Close,
                        onClick = {
                            showCardMenu = false
                            SlashChatFeed.remove(conversationId, card.cardId)
                        },
                    )
                    MikaDropdownItem(
                        label = "Delete file",
                        icon = MikaIcons.Trash,
                        tint = c.bad,
                        showDividerBelow = false,
                        onClick = {
                            showCardMenu = false
                            app.downloads.remove(item.id, deleteFile = true)
                            SlashChatFeed.remove(conversationId, card.cardId)
                        },
                    )
                }
            }
        }
        val frac = item.progressFraction
        if (frac != null) {
            LinearProgressIndicator(
                progress = { frac },
                modifier = Modifier.fillMaxWidth().height(5.dp).clip(CircleShape),
                color = badgeFg,
                trackColor = c.fill,
            )
        } else if (item.isActive) {
            LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth().height(5.dp).clip(CircleShape),
                color = badgeFg,
                trackColor = c.fill,
            )
        }
        Text(stats, style = MikaType.Caption, color = c.ink2, maxLines = 1, modifier = Modifier.padding(top = 2.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(
                Modifier.weight(1f).height(36.dp).clip(RoundedCornerShape(10.dp)).background(c.fill)
                    .clickable { showInspector = true },
                contentAlignment = Alignment.Center,
            ) { Text("Inspect", style = MikaType.Caption.copy(fontWeight = FontWeight.SemiBold), color = c.accent, maxLines = 1) }
            if (item.isActive) {
                Box(
                    Modifier.weight(1f).height(36.dp).clip(RoundedCornerShape(10.dp)).background(c.surface)
                        .border(1.dp, c.hair, RoundedCornerShape(10.dp))
                        .clickable { app.downloads.pause(item.id) },
                    contentAlignment = Alignment.Center,
                ) { Text("Pause", style = MikaType.Caption.copy(fontWeight = FontWeight.SemiBold), color = c.ink, maxLines = 1) }
            } else if (item.status == DownloadStatus.Paused || item.status == DownloadStatus.Failed) {
                Box(
                    Modifier.weight(1f).height(36.dp).clip(RoundedCornerShape(10.dp)).background(c.accentSoft)
                        .clickable { app.downloads.resume(item.id) },
                    contentAlignment = Alignment.Center,
                ) { Text("Resume", style = MikaType.Caption.copy(fontWeight = FontWeight.SemiBold), color = c.accent, maxLines = 1) }
            } else {
                Box(
                    Modifier.weight(1f).height(36.dp).clip(RoundedCornerShape(10.dp)).background(c.fill)
                        .clickable { app.downloads.openFile(context, item) },
                    contentAlignment = Alignment.Center,
                ) { Text("Open", style = MikaType.Caption.copy(fontWeight = FontWeight.SemiBold), color = c.ink, maxLines = 1) }
            }
            if (item.status == DownloadStatus.Completed) {
                Box(
                    Modifier.weight(1f).height(36.dp).clip(RoundedCornerShape(10.dp)).background(c.accentSoft)
                        .clickable {
                            if (!app.downloads.shareFile(context, item)) {
                                Toast.makeText(context, "File unavailable to share", Toast.LENGTH_SHORT).show()
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) { Text("Share", style = MikaType.Caption.copy(fontWeight = FontWeight.SemiBold), color = c.accent, maxLines = 1) }
            } else {
                Box(
                    Modifier.weight(1f).height(36.dp).clip(RoundedCornerShape(10.dp)).background(c.badSoft)
                        .clickable {
                            if (item.isActive) app.downloads.cancel(item.id)
                            SlashChatFeed.remove(conversationId, card.cardId)
                        },
                    contentAlignment = Alignment.Center,
                ) { Text(if (item.isActive) "Cancel" else "Dismiss", style = MikaType.Caption.copy(fontWeight = FontWeight.SemiBold), color = c.bad, maxLines = 1) }
            }
        }
    }
    if (showInspector) {
        com.wangzan101.mika.downloads.ui.PrismDownloadInspectorSheet(
            item = item,
            telemetry = telemetryMap[item.id],
            config = dlState.config,
            onDismiss = { showInspector = false },
            onPause = { app.downloads.pause(item.id) },
            onResume = { app.downloads.resume(item.id) },
            onCancel = { app.downloads.cancel(item.id) },
            onOpenFolder = {
                if (!app.downloads.openFile(context, item)) {
                    Toast.makeText(context, "File unavailable", Toast.LENGTH_SHORT).show()
                }
            },
            onToggleLimit = { enabled, bps -> app.downloads.setSpeedLimit(enabled, bps) },
        )
    }
}

@Composable
private fun InlineMemoryAddedCard(card: SlashFeedCard.MemoryAdded, conversationId: String?) {
    val c = MikaTheme.colors
    val app = LocalContext.current.applicationContext as? MikaApp
    val host = LocalSlashHost.current
    val shape = RoundedCornerShape(16.dp)
    Column(
        Modifier.fillMaxWidth().clip(shape).background(c.surface).border(1.dp, c.hair, shape).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(MikaIcons.Check, null, Modifier.size(16.dp), tint = c.ok)
            Text("Memory added · ${card.scope.label}", style = MikaType.Caption.copy(fontWeight = FontWeight.SemiBold), color = c.ok, modifier = Modifier.weight(1f))
        }
        Text(card.content, style = MikaType.Body, color = c.ink)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(
                Modifier.weight(1f).height(36.dp).clip(RoundedCornerShape(10.dp)).background(c.fill)
                    .clickable { host.openMemory() },
                contentAlignment = Alignment.Center,
            ) { Text("Open map", style = MikaType.Caption.copy(fontWeight = FontWeight.SemiBold), color = c.ink, maxLines = 1) }
            Box(
                Modifier.weight(1f).height(36.dp).clip(RoundedCornerShape(10.dp)).background(c.badSoft)
                    .clickable {
                        card.memoryId?.let { id -> runCatching { app?.memory?.store()?.forget(id) } }
                        SlashChatFeed.remove(conversationId, card.cardId)
                    },
                contentAlignment = Alignment.Center,
            ) { Text("Undo", style = MikaType.Caption.copy(fontWeight = FontWeight.SemiBold), color = c.bad, maxLines = 1) }
        }
    }
}

@Composable
private fun InlineMemoryDeletedCard(card: SlashFeedCard.MemoryDeleted) {
    val c = MikaTheme.colors
    val host = LocalSlashHost.current
    val shape = RoundedCornerShape(16.dp)
    Column(
        Modifier.fillMaxWidth().clip(shape).background(c.surface).border(1.dp, c.hair, shape).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            if (card.removed.isEmpty()) "No memory matched \"${card.query}\"" else "Memory deleted (${card.removed.size})",
            style = MikaType.Caption.copy(fontWeight = FontWeight.SemiBold),
            color = if (card.removed.isEmpty()) c.warn else c.ink2,
        )
        card.removed.forEach { Text("• $it", style = MikaType.Caption, color = c.ink3) }
        Box(
            Modifier.fillMaxWidth().height(36.dp).clip(RoundedCornerShape(10.dp)).background(c.fill)
                .clickable { host.openMemory() },
            contentAlignment = Alignment.Center,
        ) { Text("Open map", style = MikaType.Caption.copy(fontWeight = FontWeight.SemiBold), color = c.ink) }
    }
}

@Composable
private fun InlineRemindSavedCard(card: SlashFeedCard.RemindSaved, conversationId: String?) {
    val c = MikaTheme.colors
    val app = LocalContext.current.applicationContext as? MikaApp
    val host = LocalSlashHost.current
    val isTask = card.kind == RemindKind.Reminded
    val shape = RoundedCornerShape(16.dp)
    Column(
        Modifier.fillMaxWidth().clip(shape).background(c.surface).border(1.dp, c.hair, shape).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(if (isTask) MikaIcons.ListChecks else MikaIcons.Book, null, Modifier.size(16.dp), tint = c.accent)
            Text(
                if (isTask) "Reminded saved" else "Keep saved",
                style = MikaType.Caption.copy(fontWeight = FontWeight.SemiBold),
                color = c.accent,
                modifier = Modifier.weight(1f),
            )
            Text(RemindStore.formatFullStamp(card.createdAtMs), fontSize = 10.sp, color = c.ink3)
        }
        Text(card.content, style = MikaType.Body, color = c.ink)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(
                Modifier.weight(1f).height(36.dp).clip(RoundedCornerShape(10.dp)).background(c.fill)
                    .clickable { host.openRemind() },
                contentAlignment = Alignment.Center,
            ) { Text("Open Remind", style = MikaType.Caption.copy(fontWeight = FontWeight.SemiBold), color = c.ink, maxLines = 1) }
            Box(
                Modifier.weight(1f).height(36.dp).clip(RoundedCornerShape(10.dp)).background(c.badSoft)
                    .clickable {
                        app?.remind?.delete(card.entryId)
                        SlashChatFeed.remove(conversationId, card.cardId)
                    },
                contentAlignment = Alignment.Center,
            ) { Text("Undo", style = MikaType.Caption.copy(fontWeight = FontWeight.SemiBold), color = c.bad, maxLines = 1) }
        }
    }
}

private fun fmtBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    val kb = bytes / 1024.0
    val mb = kb / 1024.0
    val gb = mb / 1024.0
    return when {
        gb >= 1.0 -> String.format(Locale.US, "%.1f GB", gb)
        mb >= 1.0 -> String.format(Locale.US, "%.1f MB", mb)
        kb >= 1.0 -> String.format(Locale.US, "%.0f KB", kb)
        else -> "$bytes B"
    }
}

// ---------- Interactive /learn Mode Picker & Multi-Question Quiz Deck ----------

data class LearnModePrompt(val topic: String)

data class LearnQuiz(
    val question: String,
    val options: List<Pair<String, String>>,
    val answerKey: String,
    val explanation: String,
)

private val MODE_BLOCK_REGEX = Regex("""\[LEARN_MODE]\s*(.*?)\s*\[/LEARN_MODE]""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
private val QUIZ_BLOCK_REGEX = Regex("""\[LEARN_QUIZ]\s*(.*?)\s*\[/LEARN_QUIZ]""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))

fun extractLearnBlocks(text: String): Triple<String, LearnModePrompt?, List<LearnQuiz>> {
    var cleaned = text
    var modePrompt: LearnModePrompt? = null
    MODE_BLOCK_REGEX.find(cleaned)?.let { m ->
        val topicLine = m.groupValues[1].lines().firstOrNull { it.trim().startsWith("TOPIC:", true) }
        val topic = topicLine?.substringAfter(':')?.trim().orEmpty().ifEmpty { "topik ini" }
        modePrompt = LearnModePrompt(topic)
        cleaned = cleaned.replace(m.value, "")
    }
    val quizzes = mutableListOf<LearnQuiz>()
    for (m in QUIZ_BLOCK_REGEX.findAll(cleaned).toList()) {
        val raw = m.groupValues[1]
        var question = ""
        var ans = ""
        var exp = ""
        val opts = linkedMapOf<String, String>()
        val optLineRegex = Regex("""^([A-F])\s*[:.)]\s*(.+)$""", RegexOption.IGNORE_CASE)
        raw.lines().forEach { l ->
            val line = l.trim()
            val optMatch = optLineRegex.matchEntire(line)
            when {
                line.startsWith("Q:", true) -> question = line.substring(2).trim()
                line.startsWith("ANS:", true) -> ans = line.substring(4).trim().uppercase().take(1)
                line.startsWith("EXP:", true) -> exp = line.substring(4).trim()
                optMatch != null -> opts[optMatch.groupValues[1].uppercase()] = optMatch.groupValues[2].trim()
            }
        }
        val hasUnknown = opts.values.any { it.equals("Belum tahu", ignoreCase = true) }
        if (!hasUnknown) {
            val nextLetter = ('A'..'F').firstOrNull { it.toString() !in opts }?.toString() ?: "F"
            opts[nextLetter] = "Belum tahu"
        }
        if (question.isNotBlank() && opts.size >= 3) {
            val ordered = opts.entries
                .sortedWith(compareBy({ it.value.equals("Belum tahu", ignoreCase = true) }, { it.key }))
                .map { it.key to it.value }
            quizzes += LearnQuiz(question, ordered, ans, exp)
            cleaned = cleaned.replace(m.value, "")
        }
    }
    return Triple(cleaned.trim(), modePrompt, quizzes)
}

@Composable
internal fun LearnModeCard(mode: LearnModePrompt, modifier: Modifier = Modifier) {
    val c = MikaTheme.colors
    val host = LocalSlashHost.current
    var quizCount by remember { mutableIntStateOf(5) }
    val choiceCount = if (quizCount >= 5) 4 else 3
    val lastLetter = ('A' + choiceCount).toString()
    val quizLetters = (0 until choiceCount).map { ('A' + it).toString() }
    val options = listOf(
        "A" to ("Jelaskan lebih dalam" to "$LEARN_TAG_OPEN" + "Jelaskan lebih dalam$LEARN_TAG_CLOSE\nJelaskan lebih dalam tentang ${mode.topic} secara bertahap dan mudah dipahami. Gunakan LaTeX untuk rumus matematika."),
        "B" to ("Mindmap" to "$LEARN_TAG_OPEN" + "Mindmap$LEARN_TAG_CLOSE\nBuatkan mindmap terstruktur yang jelas tentang ${mode.topic}."),
        "C" to ("Workflow" to "$LEARN_TAG_OPEN" + "Workflow$LEARN_TAG_CLOSE\nBuatkan workflow langkah-demi-langkah tentang ${mode.topic}."),
        "D" to ("Mulai Quiz ($quizCount soal · A–$lastLetter)" to buildString {
            appendLine("${LEARN_TAG_OPEN}Mulai Quiz ($quizCount soal)$LEARN_TAG_CLOSE")
            appendLine("Buatkan $quizCount soal kuis bertingkat tentang ${mode.topic} menggunakan EXACTLY format ini untuk setiap soal (jangan lewatkan [/LEARN_QUIZ]):")
            appendLine("[LEARN_QUIZ]")
            appendLine("Q: <pertanyaan>")
            quizLetters.forEach { l -> appendLine("$l: <pilihan $l>") }
            appendLine("$lastLetter: Belum tahu")
            appendLine("ANS: <${quizLetters.joinToString("|")}>")
            appendLine("EXP: <penjelasan singkat dan jelas>")
            appendLine("[/LEARN_QUIZ]")
        }),
    )
    val cardShape = RoundedCornerShape(16.dp)
    Column(
        modifier.fillMaxWidth().clip(cardShape).background(c.surface).border(1.dp, c.hair, cardShape).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text("Mau belajar dengan cara apa?", style = MikaType.BodyStrong, color = c.ink)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Quiz:", style = MikaType.Hint, color = c.ink3)
            listOf(3, 5, 10).forEach { cnt ->
                val sel = quizCount == cnt
                Box(
                    Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(if (sel) c.accentSoft else c.fill)
                        .border(1.dp, if (sel) c.accent else c.hair, RoundedCornerShape(999.dp))
                        .clickable { quizCount = cnt }
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                ) {
                    Text("$cnt soal", style = MikaType.Hint.copy(fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Normal), color = if (sel) c.accent else c.ink2)
                }
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEach { (key, pair) ->
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(c.fill)
                        .border(1.dp, c.hair, RoundedCornerShape(12.dp))
                        .clickable { host.sendPrompt(pair.second) }
                        .padding(horizontal = 12.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(26.dp).clip(CircleShape).background(c.surface), contentAlignment = Alignment.Center) {
                        Text(key, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = c.accent)
                    }
                    Spacer(Modifier.width(10.dp))
                    Text(pair.first, style = MikaType.Body, color = c.ink, modifier = Modifier.weight(1f))
                    Icon(MikaIcons.ChevronRight, null, Modifier.size(16.dp), tint = c.ink3)
                }
            }
        }
    }
}

@Composable
internal fun LearnQuizDeckCard(quizzes: List<LearnQuiz>, modifier: Modifier = Modifier) {
    val c = MikaTheme.colors
    val host = LocalSlashHost.current
    var qIndex by remember(quizzes) { mutableIntStateOf(0) }
    val safeIdx = qIndex.coerceIn(0, quizzes.lastIndex)
    val quiz = quizzes[safeIdx]
    var picked by remember(safeIdx, quiz.question) { mutableStateOf<String?>(null) }
    val cardShape = RoundedCornerShape(16.dp)

    Column(
        modifier.fillMaxWidth().clip(cardShape).background(c.surface).border(1.dp, c.hair, cardShape).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (quizzes.size > 1) "Quiz · ${safeIdx + 1}/${quizzes.size}" else "Quiz",
                style = MikaType.Caption.copy(fontWeight = FontWeight.SemiBold),
                color = c.accent,
                modifier = Modifier.weight(1f),
            )
            if (quizzes.size > 1 && safeIdx > 0) {
                Text(
                    "‹ Prev",
                    style = MikaType.Caption,
                    color = c.ink3,
                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { qIndex = safeIdx - 1 }.padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
        }
        Text(quiz.question, style = MikaType.BodyStrong, color = c.ink, lineHeight = 22.sp)
        val unknownKey = quiz.options.lastOrNull { it.second.equals("Belum tahu", ignoreCase = true) }?.first
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            quiz.options.forEach { (key, label) ->
                val isPicked = picked == key
                val isRight = picked != null && key == quiz.answerKey
                val isWrong = isPicked && key != unknownKey && key != quiz.answerKey
                val bg = when {
                    isRight -> c.okSoft
                    isWrong -> c.badSoft
                    isPicked -> c.accentSoft
                    else -> c.fill
                }
                val edge = when {
                    isRight -> c.ok
                    isWrong -> c.bad
                    isPicked -> c.accent
                    else -> c.hair
                }
                val badgeBg = when {
                    isRight -> c.ok
                    isWrong -> c.bad
                    isPicked -> c.accent
                    else -> c.surface
                }
                val badgeFg = if (isRight || isWrong || isPicked) c.onAccent else c.ink2
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(bg)
                        .border(1.dp, edge, RoundedCornerShape(12.dp))
                        .clickable { if (picked == null) picked = key }
                        .padding(horizontal = 12.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(26.dp).clip(CircleShape).background(badgeBg), contentAlignment = Alignment.Center) {
                        Text(key, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = badgeFg)
                    }
                    Spacer(Modifier.width(10.dp))
                    Text(label, style = MikaType.Body, color = c.ink, modifier = Modifier.weight(1f))
                    if (isRight) Icon(MikaIcons.Check, null, Modifier.size(16.dp), tint = c.ok)
                    if (isWrong) Icon(MikaIcons.Close, null, Modifier.size(16.dp), tint = c.bad)
                }
            }
        }
        if (picked != null) {
            val verdict = when {
                picked == unknownKey -> "Belum tahu — ini jawabannya (${quiz.answerKey}):"
                picked == quiz.answerKey -> "Benar!"
                else -> "Kurang tepat — jawaban yang benar adalah ${quiz.answerKey}:"
            }
            val verdictColor = when {
                picked == unknownKey -> c.accent
                picked == quiz.answerKey -> c.ok
                else -> c.bad
            }
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(c.fill)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(verdict, style = MikaType.Caption.copy(fontWeight = FontWeight.SemiBold), color = verdictColor)
                if (quiz.explanation.isNotBlank()) {
                    Text(quiz.explanation, style = MikaType.Caption, color = c.ink2, lineHeight = 18.sp)
                }
            }
            // Symmetric next action buttons — no manual typing required!
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(
                    Modifier.weight(1f).height(38.dp).clip(RoundedCornerShape(10.dp))
                        .background(c.fill).border(1.dp, c.hair, RoundedCornerShape(10.dp))
                        .clickable {
                            host.sendPrompt("${LEARN_TAG_OPEN}Jelaskan lagi$LEARN_TAG_CLOSE\nJelaskan lebih dalam konsep dari pertanyaan ini: \"${quiz.question}\" dengan rumus LaTeX jika ada.")
                        },
                    contentAlignment = Alignment.Center,
                ) { Text("Jelaskan lagi", style = MikaType.Caption.copy(fontWeight = FontWeight.SemiBold), color = c.ink, maxLines = 1) }
                Box(
                    Modifier.weight(1f).height(38.dp).clip(RoundedCornerShape(10.dp))
                        .background(c.accent)
                        .clickable {
                            if (safeIdx < quizzes.lastIndex) {
                                qIndex = safeIdx + 1
                            } else {
                                val nextCount = quizzes.size.coerceAtLeast(5)
                                val choiceCount = (quiz.options.size - 1).coerceIn(3, 5)
                                val lastL = ('A' + choiceCount).toString()
                                val ansLetters = (0 until choiceCount).joinToString("|") { ('A' + it).toString() }
                                host.sendPrompt(
                                    "${LEARN_TAG_OPEN}Lanjut Quiz ›$LEARN_TAG_CLOSE\nLanjut $nextCount soal kuis berikutnya tentang topik yang sama dengan format [LEARN_QUIZ] ... [/LEARN_QUIZ] (pilihan A–$lastL, $lastL selalu Belum tahu, ANS: <$ansLetters>).",
                                )
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        if (safeIdx < quizzes.lastIndex) "Soal berikutnya ›" else "Lanjut Quiz ›",
                        style = MikaType.Caption.copy(fontWeight = FontWeight.SemiBold),
                        color = c.onAccent,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}
