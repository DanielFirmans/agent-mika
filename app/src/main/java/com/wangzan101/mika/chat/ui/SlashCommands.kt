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
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wangzan101.mika.MikaApp
import com.wangzan101.mika.cap.sandbox.AndroidSandbox
import com.wangzan101.mika.cap.sandbox.SandboxState
import com.wangzan101.mika.chat.ConversationStore
import com.wangzan101.mika.core.learn.memory.MemoryKind
import com.wangzan101.mika.core.learn.memory.MemorySource
import com.wangzan101.mika.files.ExternalStorage
import com.wangzan101.mika.settings.ExecutionEngine
import com.wangzan101.mika.settings.FeatureFlags
import com.wangzan101.mika.settings.McpServerConfig
import com.wangzan101.mika.ui.components.MikaDialog
import com.wangzan101.mika.ui.theme.MikaIcons
import com.wangzan101.mika.ui.theme.MikaTheme
import com.wangzan101.mika.ui.theme.MikaType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull

/** Optional navigation hooks provided by MainActivity so slash commands open app screens directly. */
data class SlashHostActions(
    val openMemory: () -> Unit = {},
    val openDownloads: () -> Unit = {},
    val openSettings: () -> Unit = {},
)

val LocalSlashHost = staticCompositionLocalOf { SlashHostActions() }

data class SlashCommandSpec(
    val name: String,
    val argsHint: String,
    val description: String,
    val immediate: Boolean = false,
)

val SLASH_COMMANDS: List<SlashCommandSpec> = listOf(
    SlashCommandSpec("opencode", "", "Switch this chat to OpenCode engine", immediate = true),
    SlashCommandSpec("mika", "", "Switch this chat back to Mika engine", immediate = true),
    SlashCommandSpec("download", "<link>", "Queue download (add 'audio' for audio only)"),
    SlashCommandSpec("memory", "<text>", "Save directly to Memory (empty opens Memory Map)"),
    SlashCommandSpec("learn", "<topic/file>", "Interactive study: explain, mindmap, workflow & quiz"),
    SlashCommandSpec("mcp", "<json>", "Add MCP server(s) from JSON config"),
    SlashCommandSpec("ls", "<path>", "Fast list of /sdcard/<path> in sandbox"),
    SlashCommandSpec("sh", "<cmd>", "Run shell command directly in sandbox"),
    SlashCommandSpec("status", "", "Engine, OpenCode, storage, GitHub & model status", immediate = true),
    SlashCommandSpec("compact", "", "Summarize conversation to save tokens", immediate = true),
    SlashCommandSpec("new", "", "Start a new chat", immediate = true),
    SlashCommandSpec("help", "", "Show all slash commands", immediate = true),
)

/** Clean popup card rendered directly above the composer when typing `/...`. */
@Composable
internal fun SlashCommandPopup(
    text: String,
    onPick: (SlashCommandSpec) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (!text.startsWith("/") || text.contains(' ') || text.contains('\n')) return
    val query = text.removePrefix("/").lowercase()
    val matches = remember(query) {
        SLASH_COMMANDS.filter { query.isEmpty() || it.name.startsWith(query) || it.description.lowercase().contains(query) }
    }
    if (matches.isEmpty()) return
    val c = MikaTheme.colors
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier
            .fillMaxWidth()
            .padding(bottom = 8.dp)
            .heightIn(max = 260.dp)
            .clip(shape)
            .background(c.surface)
            .border(1.dp, c.hair, shape)
            .verticalScroll(rememberScrollState())
            .padding(vertical = 4.dp),
    ) {
        matches.forEachIndexed { idx, cmd ->
            if (idx > 0) Box(Modifier.fillMaxWidth().height(0.5.dp).background(c.hair.copy(alpha = 0.5f)))
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable { onPick(cmd) }
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    "/${cmd.name}",
                    style = MikaType.BodyStrong.copy(fontFamily = FontFamily.Monospace),
                    color = c.accent,
                    maxLines = 1,
                )
                if (cmd.argsHint.isNotEmpty()) {
                    Text(
                        cmd.argsHint,
                        style = MikaType.Hint.copy(fontFamily = FontFamily.Monospace),
                        color = c.ink3,
                        maxLines = 1,
                    )
                }
                Text(
                    cmd.description,
                    style = MikaType.Hint,
                    color = c.ink2,
                    maxLines = 1,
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
    data class ShowDialog(val title: String, val body: String, val monospace: Boolean = false) : SlashOutcome
}

/** Handles slash commands directly; returns [SlashOutcome.ForwardPrompt] for `/learn` & `/compact`. */
suspend fun handleSlashCommand(
    context: Context,
    rawInput: String,
    conversationId: String?,
    assistantNickname: String,
    host: SlashHostActions,
    onNewChat: () -> Unit,
): SlashOutcome {
    val trimmed = rawInput.trim()
    if (!trimmed.startsWith("/")) return SlashOutcome.NotSlash
    val spaceIdx = trimmed.indexOfFirst { it.isWhitespace() }
    val name = (if (spaceIdx < 0) trimmed.drop(1) else trimmed.substring(1, spaceIdx)).lowercase()
    val arg = (if (spaceIdx < 0) "" else trimmed.substring(spaceIdx + 1)).trim()
    val app = context.applicationContext as? MikaApp ?: return SlashOutcome.NotSlash

    return when (name) {
        "opencode" -> {
            setEngine(context, conversationId, ExecutionEngine.OpenCode)
            Toast.makeText(context, "Engine: OpenCode", Toast.LENGTH_SHORT).show()
            SlashOutcome.Handled
        }
        "mika" -> {
            setEngine(context, conversationId, ExecutionEngine.Mika)
            Toast.makeText(context, "Engine: $assistantNickname", Toast.LENGTH_SHORT).show()
            SlashOutcome.Handled
        }
        "new" -> {
            onNewChat()
            SlashOutcome.Handled
        }
        "help" -> {
            val body = SLASH_COMMANDS.joinToString("\n") { cmd ->
                val sig = if (cmd.argsHint.isNotEmpty()) "/${cmd.name} ${cmd.argsHint}" else "/${cmd.name}"
                "$sig — ${cmd.description}"
            }
            SlashOutcome.ShowDialog("Slash commands", body)
        }
        "download" -> {
            if (arg.isEmpty()) {
                host.openDownloads()
                SlashOutcome.Handled
            } else {
                val audioOnly = arg.startsWith("audio ", ignoreCase = true)
                val url = if (audioOnly) arg.substring(6).trim() else arg
                if (url.isBlank()) {
                    SlashOutcome.ShowDialog("Download", "Usage: /download <url>\nor /download audio <url>")
                } else {
                    runCatching { app.downloads.enqueue(url, audioOnly = audioOnly) }
                        .fold(
                            onSuccess = {
                                Toast.makeText(context, if (audioOnly) "Audio download queued" else "Download queued", Toast.LENGTH_SHORT).show()
                                SlashOutcome.Handled
                            },
                            onFailure = { e -> SlashOutcome.ShowDialog("Download error", e.message ?: "Failed to queue URL") },
                        )
                }
            }
        }
        "memory" -> {
            if (arg.isEmpty()) {
                host.openMemory()
                SlashOutcome.Handled
            } else {
                val ok = withContext(Dispatchers.IO) {
                    app.memory.store().add(
                        kind = MemoryKind.fact,
                        content = arg,
                        keywords = emptyList(),
                        source = MemorySource("manual", atMs = System.currentTimeMillis()),
                    ).isSuccess
                }
                Toast.makeText(
                    context,
                    if (ok) "Saved to Memory" else "Could not save memory",
                    Toast.LENGTH_SHORT,
                ).show()
                SlashOutcome.Handled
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
        "status" -> {
            val flags = FeatureFlags.get(context)
            val convStore = ConversationStore.shared(context)
            val activeEngine = (conversationId?.let { convStore.runEngine(it) }?.let { ExecutionEngine.parse(it) }
                ?: flags.executionEngine()).name
            val ocInstall = app.openCode.runtime.install.value.state.name
            val ocServer = app.openCode.server.status.value.state.name
            val ocModel = listOfNotNull(app.openCode.settings.modelProvider, app.openCode.settings.modelId).joinToString("/").ifEmpty { "auto / server default" }
            val storage = if (ExternalStorage.isGranted(context)) "On (/sdcard)" else "Off"
            val gh = app.github.account?.login?.let { "@$it" } ?: "Not signed in"
            val mcpCount = app.mcpServers.servers.value.size
            val body = buildString {
                appendLine("Engine: $activeEngine")
                appendLine("OpenCode: $ocInstall · Server: $ocServer")
                appendLine("OpenCode model: $ocModel")
                appendLine("All files access: $storage")
                appendLine("GitHub: $gh")
                appendLine("MCP servers: $mcpCount")
            }.trimEnd()
            SlashOutcome.ShowDialog("Status", body)
        }
        "compact" -> SlashOutcome.ForwardPrompt(
            "Summarize our entire conversation so far concisely into key decisions, completed items, open tasks, and important file paths or facts so we can continue with minimal context.",
        )
        "learn" -> {
            val topic = if (arg.isNotEmpty()) arg else "the material/attachment I shared"
            SlashOutcome.ForwardPrompt(
                buildString {
                    appendLine("[Interactive Study Mode for: $topic]")
                    appendLine("1. First read/inspect any PDF, text, attachment, or topic I gave.")
                    appendLine("2. Give a clear short summary, a compact mindmap/workflow diagram, and ask how I want to study (explain deeper, mindmap, workflow, or quiz).")
                    appendLine("3. Include 1 interactive quiz question wrapped EXACTLY in this format so the app renders boxed A/B/C/D buttons (always put D as 'Belum tahu'):")
                    appendLine("[LEARN_QUIZ]")
                    appendLine("Q: <question>")
                    appendLine("A: <option A>")
                    appendLine("B: <option B>")
                    appendLine("C: <option C>")
                    appendLine("D: Belum tahu")
                    appendLine("ANS: <A|B|C>")
                    appendLine("EXP: <clear explanation of the right answer>")
                    appendLine("[/LEARN_QUIZ]")
                },
            )
        }
        else -> SlashOutcome.NotSlash
    }
}

private fun setEngine(context: Context, conversationId: String?, next: ExecutionEngine) {
    if (conversationId != null) {
        val store = ConversationStore.shared(context)
        store.setSettings(conversationId, store.settings(conversationId).copy(engine = next.name.lowercase()))
    } else {
        FeatureFlags.get(context).setExecutionEngine(next)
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
            SlashOutcome.ShowDialog("$title  (exit ${res.exitCode})", text, monospace = true)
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
internal fun SlashResultDialog(outcome: SlashOutcome.ShowDialog, onDismiss: () -> Unit) {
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
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("OK", fontWeight = FontWeight.SemiBold) }
        },
    )
}

// ---------- Interactive /learn Quiz Card (Mika-styled, stacked A/B/C/D with D = "Belum tahu") ----------

data class LearnQuiz(
    val question: String,
    val options: List<Pair<String, String>>,
    val answerKey: String,
    val explanation: String,
)

private val QUIZ_BLOCK_REGEX = Regex("""\[LEARN_QUIZ]\s*(.*?)\s*\[/LEARN_QUIZ]""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))

fun extractLearnQuiz(text: String): Pair<String, LearnQuiz?> {
    val m = QUIZ_BLOCK_REGEX.find(text) ?: return text to null
    val raw = m.groupValues[1]
    var question = ""
    var ans = ""
    var exp = ""
    val opts = linkedMapOf<String, String>()
    raw.lines().forEach { l ->
        val line = l.trim()
        when {
            line.startsWith("Q:", ignoreCase = true) -> question = line.substring(2).trim()
            line.startsWith("A:", ignoreCase = true) -> opts["A"] = line.substring(2).trim()
            line.startsWith("B:", ignoreCase = true) -> opts["B"] = line.substring(2).trim()
            line.startsWith("C:", ignoreCase = true) -> opts["C"] = line.substring(2).trim()
            line.startsWith("D:", ignoreCase = true) -> opts["D"] = line.substring(2).trim()
            line.startsWith("ANS:", ignoreCase = true) -> ans = line.substring(4).trim().uppercase().take(1)
            line.startsWith("EXP:", ignoreCase = true) -> exp = line.substring(4).trim()
        }
    }
    opts.putIfAbsent("D", "Belum tahu")
    if (question.isBlank() || opts.size < 3) return text to null
    val ordered = listOf("A", "B", "C", "D").mapNotNull { k -> opts[k]?.let { k to it } }
    val cleaned = text.replace(m.value, "").trim()
    return cleaned to LearnQuiz(question, ordered, ans, exp)
}

@Composable
internal fun LearnQuizCard(quiz: LearnQuiz, modifier: Modifier = Modifier) {
    val c = MikaTheme.colors
    var picked by remember(quiz.question) { mutableStateOf<String?>(null) }
    val cardShape = RoundedCornerShape(16.dp)
    Column(
        modifier
            .fillMaxWidth()
            .clip(cardShape)
            .background(c.surface)
            .border(1.dp, c.hair, cardShape)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(quiz.question, style = MikaType.BodyStrong, color = c.ink, lineHeight = 22.sp)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            quiz.options.forEach { (key, label) ->
                val isPicked = picked == key
                val isRight = picked != null && key == quiz.answerKey
                val isWrong = isPicked && key != "D" && key != quiz.answerKey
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
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(bg)
                        .border(1.dp, edge, RoundedCornerShape(12.dp))
                        .clickable { if (picked == null) picked = key }
                        .padding(horizontal = 12.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier.size(26.dp).clip(CircleShape).background(badgeBg),
                        contentAlignment = Alignment.Center,
                    ) {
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
                picked == "D" -> "Belum tahu — ini jawabannya (${quiz.answerKey}):"
                picked == quiz.answerKey -> "Benar!"
                else -> "Kurang tepat — jawaban yang benar adalah ${quiz.answerKey}:"
            }
            val verdictColor = when {
                picked == "D" -> c.accent
                picked == quiz.answerKey -> c.ok
                else -> c.bad
            }
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(c.fill)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(verdict, style = MikaType.Caption.copy(fontWeight = FontWeight.SemiBold), color = verdictColor)
                if (quiz.explanation.isNotBlank()) {
                    Text(quiz.explanation, style = MikaType.Caption, color = c.ink2, lineHeight = 18.sp)
                }
            }
        }
    }
}
