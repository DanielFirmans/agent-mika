package com.wangzan101.mika.core.general

/**
 * Port to Mika's local Obsidian vault / Markdown notes store for To-Dos, homework/PR, and quick captures.
 * Reads and writes stay completely local (SAF vault + local daily fallback).
 */
interface ObsidianPort {
    suspend fun addTodo(text: String, tag: String = "todo"): ObsidianWriteResult
    suspend fun quickCapture(text: String, tag: String = "note"): ObsidianWriteResult
    fun listTodos(limit: Int = 20): List<String>
    fun search(query: String, maxChars: Int = 1800): String?
    suspend fun sync(): ObsidianSyncResult
    fun status(): ObsidianVaultStatus
}

data class ObsidianWriteResult(
    val ok: Boolean,
    val fileName: String? = null,
    val error: String? = null,
)

data class ObsidianSyncResult(
    val ok: Boolean,
    val written: Int = 0,
    val error: String? = null,
)

data class ObsidianVaultStatus(
    val enabled: Boolean,
    val folderLabel: String? = null,
)
