package com.ellcrp.nicole.files

import android.content.Context
import android.media.MediaScannerConnection
import android.os.Environment
import java.io.File

/**
 * Single source of truth for Nicole's user-visible shared storage layout under
 * `/storage/emulated/0/Nicole Agent Data/` when All Files Access is granted.
 * Falls back cleanly to standard MediaStore folders (`Download/Nicole Agent Data/...`)
 * when All Files Access has not been granted yet.
 */
object NicoleStorage {
    const val ROOT_NAME = "Nicole Agent Data"
    const val SUB_DOWNLOADS = "Downloads"
    const val SUB_BROWSER = "Browser"
    const val SUB_MODELS = "Models"
    const val SUB_SHARE = "Share"
    const val SUB_IMAGES = "Images"
    const val SUB_VIDEOS = "Videos"
    const val SUB_AUDIO = "Audio"
    const val SUB_BACKUPS = "Backups"

    val ALL_SUBFOLDERS = listOf(
        SUB_DOWNLOADS,
        SUB_BROWSER,
        SUB_MODELS,
        SUB_SHARE,
        SUB_IMAGES,
        SUB_VIDEOS,
        SUB_AUDIO,
        SUB_BACKUPS,
    )

    /** Returns `/storage/emulated/0/Nicole Agent Data` when All Files Access is granted, else null. */
    fun rootDir(context: Context): File? {
        if (!ExternalStorage.isGranted(context)) return null
        val ext = ExternalStorage.root() ?: return null
        return File(ext, ROOT_NAME)
    }

    /** Creates the root folder and all standard subfolders when All Files Access is granted. */
    fun ensureFolders(context: Context): File? {
        val root = rootDir(context) ?: return null
        return runCatching {
            if (!root.exists()) root.mkdirs()
            for (sub in ALL_SUBFOLDERS) {
                val dir = File(root, sub)
                if (!dir.exists()) dir.mkdirs()
            }
            root.takeIf { it.isDirectory }
        }.getOrNull()
    }

    /** Returns (and creates) a subfolder under `/storage/emulated/0/Nicole Agent Data/` when granted. */
    fun subfolder(context: Context, sub: String, nested: String? = null): File? {
        val root = rootDir(context) ?: return null
        val cleanNested = nested?.trim()?.trim('/', '\\')?.takeIf { it.isNotEmpty() }
        val target = if (cleanNested != null) File(File(root, sub), cleanNested) else File(root, sub)
        return runCatching {
            if (!target.exists()) target.mkdirs()
            target.takeIf { it.isDirectory }
        }.getOrNull()
    }

    /** Human-readable relative folder path for downloads (adapts to permission state). */
    fun mediaStoreRelative(sub: String, baseEnvDir: String = Environment.DIRECTORY_DOWNLOADS): String =
        "$baseEnvDir/$ROOT_NAME/$sub"

    /** Triggers MediaStore indexing so files under `Nicole Agent Data` appear in Gallery/Music/Files. */
    fun scanFile(context: Context, file: File, mimeType: String? = null) {
        runCatching {
            MediaScannerConnection.scanFile(
                context.applicationContext,
                arrayOf(file.absolutePath),
                mimeType?.let { arrayOf(it) },
                null,
            )
        }
    }

    /** Picks a non-colliding file name inside [dir]. */
    fun uniqueFile(dir: File, desiredName: String): File {
        val initial = File(dir, desiredName)
        if (!initial.exists()) return initial
        val dot = desiredName.lastIndexOf('.')
        val stem = if (dot > 0) desiredName.substring(0, dot) else desiredName
        val ext = if (dot > 0) desiredName.substring(dot) else ""
        var i = 1
        while (i < 10_000) {
            val candidate = File(dir, "$stem ($i)$ext")
            if (!candidate.exists()) return candidate
            i++
        }
        return File(dir, "$stem-${System.currentTimeMillis()}$ext")
    }
}
