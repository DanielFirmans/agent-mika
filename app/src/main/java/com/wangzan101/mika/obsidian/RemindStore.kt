package com.wangzan101.mika.obsidian

import com.wangzan101.mika.MikaApp
import com.wangzan101.mika.core.workspace.AtomicFiles
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

@Serializable
enum class RemindKind { Reminded, Keep }

@Serializable
data class RemindEntry(
    val id: String = UUID.randomUUID().toString().replace("-", "").take(12),
    val kind: RemindKind,
    val content: String,
    val createdAtMs: Long = System.currentTimeMillis(),
    val done: Boolean = false,
)

/**
 * Fast local index for `/reminded` (tasks) and `/keep` (notes), mirrored asynchronously to the
 * Obsidian daily Markdown file so AI reads finish in <5ms while Obsidian stays 100% compatible.
 */
class RemindStore(private val app: MikaApp) {
    private val file = File(app.filesDir, "remind/entries.json")
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; prettyPrint = false }
    private val lock = Any()
    private val _entries = MutableStateFlow(loadFromDisk())
    val entries: StateFlow<List<RemindEntry>> = _entries.asStateFlow()

    private fun loadFromDisk(): List<RemindEntry> = runCatching {
        if (!file.isFile) return emptyList()
        json.decodeFromString<List<RemindEntry>>(file.readText()).sortedByDescending { it.createdAtMs }
    }.getOrDefault(emptyList())

    private fun persistLocked(next: List<RemindEntry>) {
        val sorted = next.sortedByDescending { it.createdAtMs }
        _entries.value = sorted
        file.parentFile?.mkdirs()
        runCatching {
            AtomicFiles.write(
                file,
                json.encodeToString(sorted),
                durable = false,
                move = AtomicFiles.Move.Rename,
                fallback = AtomicFiles.Fallback.WriteDirect,
            )
        }
    }

    private fun mirrorToObsidianAsync(entry: RemindEntry, prefix: String = "") {
        val tag = if (entry.kind == RemindKind.Reminded) "reminded" else "keep"
        val stamp = formatFullStamp(entry.createdAtMs)
        val body = if (prefix.isNotEmpty()) "[$prefix] ${entry.content} ($stamp)" else "${entry.content} ($stamp)"
        app.appScope.launch(Dispatchers.IO) {
            runCatching { app.obsidian.quickCapture(body, tag) }
        }
    }

    fun add(kind: RemindKind, content: String): RemindEntry? {
        val clean = content.trim()
        if (clean.isEmpty()) return null
        val entry = RemindEntry(kind = kind, content = clean)
        synchronized(lock) { persistLocked(_entries.value + entry) }
        mirrorToObsidianAsync(entry)
        return entry
    }

    fun update(id: String, kind: RemindKind, content: String): RemindEntry? {
        val clean = content.trim()
        if (clean.isEmpty()) return null
        var updated: RemindEntry? = null
        synchronized(lock) {
            val next = _entries.value.map {
                if (it.id == id) it.copy(kind = kind, content = clean).also { u -> updated = u } else it
            }
            if (updated != null) persistLocked(next)
        }
        updated?.let { mirrorToObsidianAsync(it, prefix = "edited") }
        return updated
    }

    fun toggleDone(id: String): RemindEntry? {
        var updated: RemindEntry? = null
        synchronized(lock) {
            val next = _entries.value.map {
                if (it.id == id) it.copy(done = !it.done).also { u -> updated = u } else it
            }
            if (updated != null) persistLocked(next)
        }
        updated?.let { if (it.done) mirrorToObsidianAsync(it, prefix = "done") }
        return updated
    }

    fun delete(id: String): Boolean {
        var removed = false
        synchronized(lock) {
            val cur = _entries.value
            val next = cur.filterNot { it.id == id }
            removed = next.size != cur.size
            if (removed) persistLocked(next)
        }
        return removed
    }

    fun findById(id: String): RemindEntry? = _entries.value.firstOrNull { it.id == id }

    /** Zero-disk-I/O snapshot injected directly into front-desk context for instant (<1ms) answers. */
    fun formatForDesk(maxTasks: Int = 15, maxKeeps: Int = 10): String? {
        val list = _entries.value
        if (list.isEmpty()) return null
        val activeTasks = list.filter { it.kind == RemindKind.Reminded && !it.done }.take(maxTasks)
        val recentKeeps = list.filter { it.kind == RemindKind.Keep }.take(maxKeeps)
        if (activeTasks.isEmpty() && recentKeeps.isEmpty()) return null
        return buildString {
            if (activeTasks.isNotEmpty()) {
                appendLine("Active Reminded tasks (answer directly from here without dispatch_task, include day/date/time):")
                activeTasks.forEach {
                    appendLine("- [${formatFullStamp(it.createdAtMs)}] ${it.content}")
                }
            }
            if (recentKeeps.isNotEmpty()) {
                if (isNotEmpty()) appendLine()
                appendLine("Saved Keep notes (answer directly from here without dispatch_task, include day/date/time):")
                recentKeeps.forEach {
                    appendLine("- [${formatFullStamp(it.createdAtMs)}] ${it.content}")
                }
            }
        }.trimEnd()
    }

    companion object {
        private val ID_LOCALE = Locale("id", "ID")

        fun formatMonth(atMs: Long): String =
            SimpleDateFormat("MMM yyyy", ID_LOCALE).format(Date(atMs))

        fun formatMonthKey(atMs: Long): String =
            SimpleDateFormat("yyyy-MM", Locale.US).format(Date(atMs))

        /** Human-readable Indonesian timestamp: `Senin · 21 Des 2026 · 00:30`. */
        fun formatFullStamp(atMs: Long): String =
            SimpleDateFormat("EEEE · dd MMM yyyy · HH:mm", ID_LOCALE).format(Date(atMs))
    }
}
