package com.wangzan101.mika.obsidian

import com.wangzan101.mika.core.general.ObsidianPort
import com.wangzan101.mika.core.general.ObsidianSyncResult
import com.wangzan101.mika.core.general.ObsidianVaultStatus
import com.wangzan101.mika.core.general.ObsidianWriteResult

/** App-side bridge from [ObsidianNotes] core tool to [ObsidianSyncManager]. */
class AppObsidianPort(
    private val manager: ObsidianSyncManager,
) : ObsidianPort {
    override suspend fun addTodo(text: String, tag: String): ObsidianWriteResult {
        val cleanTag = tag.ifBlank { "todo" }
        val r = manager.quickCapture(text, cleanTag)
        return ObsidianWriteResult(
            ok = r.isSuccess,
            fileName = r.getOrNull(),
            error = r.exceptionOrNull()?.message,
        )
    }

    override suspend fun quickCapture(text: String, tag: String): ObsidianWriteResult {
        val cleanTag = tag.ifBlank { "note" }
        val r = manager.quickCapture(text, cleanTag)
        return ObsidianWriteResult(
            ok = r.isSuccess,
            fileName = r.getOrNull(),
            error = r.exceptionOrNull()?.message,
        )
    }

    override fun listTodos(limit: Int): List<String> = manager.readUncheckedTasks(limit)

    override fun search(query: String, maxChars: Int): String? =
        manager.searchVault(query, maxChars = maxChars, forceVault = true)

    override suspend fun sync(): ObsidianSyncResult {
        val r = manager.syncAll()
        return ObsidianSyncResult(
            ok = r.isSuccess,
            written = r.getOrDefault(0),
            error = r.exceptionOrNull()?.message,
        )
    }

    override fun status(): ObsidianVaultStatus {
        val cfg = manager.settings.current()
        return ObsidianVaultStatus(enabled = cfg.enabled || cfg.treeUri != null, folderLabel = cfg.folderLabel)
    }
}
