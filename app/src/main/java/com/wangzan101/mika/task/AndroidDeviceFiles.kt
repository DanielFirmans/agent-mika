package com.wangzan101.mika.task

import android.os.Bundle
import android.os.ParcelFileDescriptor
import com.wangzan101.mika.cap.phone.shell.HelperHub
import com.wangzan101.mika.cap.sandbox.AndroidSandbox
import com.wangzan101.mika.cap.sandbox.AttachmentLimits
import com.wangzan101.mika.cap.sandbox.SandboxDirs
import com.wangzan101.mika.cap.sandbox.WorkspaceKey
import com.wangzan101.mika.settings.DeviceDirectory
import com.wangzan101.mika.settings.DeviceDirectoryStore
import com.wangzan101.mika.core.cap.devicefiles.DeviceDirectoryHint
import com.wangzan101.mika.core.workspace.DeviceFileEntry
import com.wangzan101.mika.core.workspace.DeviceFileImport
import com.wangzan101.mika.core.cap.devicefiles.DeviceFilePage
import com.wangzan101.mika.core.cap.devicefiles.DeviceFilesPort
import com.wangzan101.mika.core.workspace.DeviceFileSearchQuery
import com.wangzan101.mika.core.workspace.DeviceFileSearchResult
import com.wangzan101.mika.core.workspace.SandboxError
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** Read device files through the shell helper and copy them into the conversation workspace. */
internal class AndroidDeviceFiles(
    private val hub: HelperHub,
    private val directoryStore: DeviceDirectoryStore,
    private val copies: DeviceWorkspaceImports,
    /** 已授「所有文件访问权限」时直接读共享存储,不再依赖手机助手和按路径的授权。 */
    private val allFiles: () -> Boolean = { false },
) : DeviceFilesPort {
    constructor(hub: HelperHub, dirs: SandboxDirs, sandbox: AndroidSandbox, directoryStore: DeviceDirectoryStore,
        imports: DeviceImportStore, resolveWorkspace: (String) -> WorkspaceKey = WorkspaceKey::parse,
        conversationIdFor: (String) -> String = { it },
        limits: () -> AttachmentLimits = { AttachmentLimits.DEFAULT },
        allFiles: () -> Boolean = { false },
    ) : this(hub, directoryStore, DeviceWorkspaceImports(dirs, sandbox::freeBytes, imports, resolveWorkspace, conversationIdFor, limits), allFiles)

    private fun hint(directory: DeviceDirectory): DeviceDirectoryHint {
        val status = try { hub.listFiles(directory.path, null, 1).getString("status") ?: "helper_error" }
        catch (_: Exception) { "helper_unavailable" }
        return DeviceDirectoryHint(directory.path, directory.name, directory.description, directory.source, status)
    }

    override suspend fun listDirectoryHints(): List<DeviceDirectoryHint> = withContext(Dispatchers.IO) {
        directoryStore.directories().map(::hint)
    }

    override suspend fun updateDirectoryDescription(path: String, description: String): DeviceDirectoryHint = withContext(Dispatchers.IO) {
        val updated = try { directoryStore.updateDescription(path, description) }
        catch (_: NoSuchElementException) { throw failure("not_found", "Directory hint not found.") }
        catch (_: IllegalArgumentException) { throw failure("invalid", "Invalid directory description.") }
        hint(updated)
    }

    override suspend fun list(path: String?, cursor: String?, limit: Int): DeviceFilePage = withContext(Dispatchers.IO) {
        if (path == null) {
            if (allFiles()) {
                return@withContext DeviceFilePage(localRoots())
            }
            val allowed = directoryStore.authorizationSnapshot().directories.map { it.path }.toSet()
            return@withContext DeviceFilePage(directoryStore.directories().filter { it.path in allowed }
                .map { DeviceFileEntry(it.name, it.path, true) })
        }
        if (useLocal()) return@withContext localPage(path, cursor, limit)
        val response = callHelper { hub.listFiles(path, cursor, limit.coerceIn(1, 128)) }
        requireOk(response)
        val names = response.getStringArrayList("names") ?: arrayListOf()
        val types = response.getIntArray("types") ?: intArrayOf()
        val sizes = response.getLongArray("sizes")?.takeIf { it.size == names.size }
        val modified = response.getLongArray("modified")?.takeIf { it.size == names.size }
        if (names.size != types.size) throw failure("helper_error", "Invalid directory response from phone helper.")
        val entries = names.mapIndexedNotNull { index, name ->
            when (types[index]) {
                1, 2 -> DeviceFileEntry(name, path.trimEnd('/') + "/" + name, types[index] == 2,
                    sizes?.get(index)?.takeIf { it >= 0 && types[index] == 1 },
                    modified?.get(index)?.takeIf { it >= 0 })
                else -> null
            }
        }
        DeviceFilePage(entries, response.getString("next"))
    }

    override suspend fun search(query: DeviceFileSearchQuery): DeviceFileSearchResult = withContext(Dispatchers.IO) {
        if (useLocal()) return@withContext localSearch(query)
        val after = query.modifiedAfter
        val before = query.modifiedBefore
        val response = callHelper { hub.searchFiles(query.path, query.name, query.extension, after ?: -1, before ?: -1, query.maxDepth, query.maxEntries, query.timeoutMs) }
        requireOk(response)
        val paths = response.getStringArrayList("paths") ?: throw failure("helper_error", "Invalid search response from phone helper.")
        val types = response.getIntArray("types")?.takeIf { it.size == paths.size }
        val sizes = response.getLongArray("sizes")?.takeIf { it.size == paths.size }
        val modified = response.getLongArray("modified")?.takeIf { it.size == paths.size }
        val entries = paths.mapIndexedNotNull { index, path ->
            val isDirectory = types?.get(index) == 2
            if (isDirectory && !query.includeDirectories) return@mapIndexedNotNull null
            DeviceFileEntry(
                name = File(path).name,
                path = path,
                isDirectory = isDirectory,
                size = sizes?.get(index)?.takeIf { it >= 0 && !isDirectory },
                modifiedAt = modified?.get(index)?.takeIf { it >= 0 },
            )
        }
        DeviceFileSearchResult(entries, response.getInt("visited"), response.getBoolean("truncated"), response.getString("reason"))
    }

    override suspend fun importFile(path: String, workspace: String): DeviceFileImport =
        if (useLocal()) {
            if (!com.wangzan101.mika.files.ExternalStorage.contains(path)) throw failure("device_access_denied", "Path is outside shared storage.")
            val file = File(path)
            if (!file.isFile || !file.canRead()) throw failure("not_found", "File is not readable.")
            copies.fromLocal(path, workspace) { java.io.FileInputStream(file) }
        } else copies.fromHelper(path, workspace) {
            val response = callHelper { hub.openFile(path) }
            requireOk(response)
            @Suppress("DEPRECATION")
            response.getParcelable<ParcelFileDescriptor>("fd")
                ?: throw failure("helper_error", "Phone helper did not return a file.")
        }

    private fun useLocal(): Boolean = allFiles()

    private fun localRoots(): List<DeviceFileEntry> =
        com.wangzan101.mika.files.ExternalStorage.root()?.let { listOf(DeviceFileEntry("Internal storage", it.path, true)) } ?: emptyList()

    private fun localPage(path: String, cursor: String?, limit: Int): DeviceFilePage {
        if (!com.wangzan101.mika.files.ExternalStorage.contains(path)) throw failure("device_access_denied", "Path is outside shared storage.")
        val dir = File(path)
        if (!dir.isDirectory) throw failure("not_found", "Not a directory.")
        val children = dir.listFiles() ?: throw failure("device_access_denied", "Could not read directory.")
        val sorted = children.sortedWith(compareBy({ !it.isDirectory }, { it.name.lowercase() }))
        val max = limit.coerceIn(1, 128)
        val start = cursor?.toIntOrNull()?.coerceAtLeast(0) ?: 0
        val slice = sorted.drop(start).take(max)
        val entries = slice.map { e ->
            DeviceFileEntry(e.name, e.path, e.isDirectory, e.length().takeIf { !e.isDirectory }, e.lastModified().takeIf { it > 0 })
        }
        val next = (start + slice.size).takeIf { it < sorted.size }?.toString()
        return DeviceFilePage(entries, next)
    }

    private fun localSearch(q: DeviceFileSearchQuery): DeviceFileSearchResult {
        if (!com.wangzan101.mika.files.ExternalStorage.contains(q.path)) throw failure("device_access_denied", "Path is outside shared storage.")
        val deadline = System.currentTimeMillis() + q.timeoutMs
        val out = ArrayList<DeviceFileEntry>()
        var visited = 0
        var truncated = false
        var reason: String? = null
        val ext = q.extension?.trim()?.trimStart('.')?.lowercase()?.takeIf { it.isNotEmpty() }
        val needle = q.name?.takeIf { it.isNotBlank() }
        fun matches(name: String): Boolean {
            if (needle != null && !name.contains(needle, ignoreCase = true)) return false
            if (ext != null && !name.lowercase().endsWith(".$ext")) return false
            return true
        }
        fun walk(f: File, depth: Int) {
            if (truncated) return
            if (System.currentTimeMillis() > deadline) { truncated = true; reason = "timeout"; return }
            val kids = f.listFiles() ?: return
            for (k in kids) {
                if (truncated) return
                visited++
                if (visited > q.maxEntries) { truncated = true; reason = "max_entries"; return }
                val mod = k.lastModified()
                val after = q.modifiedAfter
                val before = q.modifiedBefore
                val timeOk = (after == null || mod >= after) && (before == null || mod <= before)
                if ((!k.isDirectory || q.includeDirectories) && timeOk && matches(k.name)) {
                    out.add(DeviceFileEntry(k.name, k.path, k.isDirectory, k.length().takeIf { !k.isDirectory }, mod.takeIf { it > 0 }))
                }
                if (k.isDirectory && depth < q.maxDepth) walk(k, depth + 1)
            }
        }
        // Follow symlinks only when the resolved target stays inside shared storage.
        val start = File(q.path).let { if (com.wangzan101.mika.files.ExternalStorage.contains(it.path)) it else null }
            ?: throw failure("not_found", "Directory not found.")
        if (start.isDirectory) walk(start, 0)
        return DeviceFileSearchResult(out, visited, truncated, reason)
    }

    companion object {
        /** Remove any leftover staging directory left by builds that used staged hard links. */
        suspend fun cleanupStaging(dirs: SandboxDirs) = withContext(Dispatchers.IO) {
            File(dirs.root.parentFile, "device-import-staging").takeIf { it.exists() }?.deleteRecursively()
        }
    }

    private fun requireOk(response: Bundle) {
        val status = response.getString("status") ?: "helper_error"
        if (status != "ok") throw failure(status, "Could not access the device file ($status).")
    }

    private inline fun <T> callHelper(block: () -> T): T = try {
        block()
    } catch (e: Exception) {
        throw failure("helper_unavailable", "Phone helper is unavailable. Reconnect it and try again.")
    }

    private fun failure(code: String, message: String) = SandboxError(code, message, recoverable = true)
}
