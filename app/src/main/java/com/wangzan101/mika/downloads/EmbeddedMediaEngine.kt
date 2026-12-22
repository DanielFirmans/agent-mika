package com.wangzan101.mika.downloads

import android.content.Context
import android.os.Build
import com.yausername.aria2c.Aria2c
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Embedded zero-Sandbox media & torrent download engine powered directly inside the APK by
 * `youtubedl-android` (`yt-dlp`), `FFmpeg`, and `aria2c`.
 */
object EmbeddedMediaEngine {
    @Volatile
    private var initialized = false
    private val initLock = Any()

    private val MEDIA_HOST_MARKERS = listOf(
        "youtube.com",
        "youtu.be",
        "music.youtube.com",
        "instagram.com",
        "tiktok.com",
        "vt.tiktok.com",
        "vm.tiktok.com",
        "x.com",
        "twitter.com",
        "facebook.com",
        "fb.watch",
        "reddit.com",
        "v.redd.it",
        "bilibili.com",
        "b23.tv",
        "vimeo.com",
        "twitch.tv",
        "soundcloud.com",
        "dailymotion.com",
        "threads.net",
        "pinterest.com",
        "douyin.com",
    )

    fun isMagnetOrTorrentOrFtp(rawUrl: String): Boolean {
        val u = rawUrl.trim().lowercase(Locale.ROOT)
        return u.startsWith("magnet:") ||
            u.startsWith("ftp://") ||
            u.startsWith("ftps://") ||
            u.endsWith(".torrent") ||
            ".torrent?" in u
    }

    fun isMediaSiteUrl(rawUrl: String): Boolean {
        val u = rawUrl.trim().lowercase(Locale.ROOT)
        if (!u.startsWith("http://") && !u.startsWith("https://")) return false
        return MEDIA_HOST_MARKERS.any { marker -> marker in u }
    }

    fun supportsArm64OrLegacyNative(): Boolean =
        Build.SUPPORTED_ABIS.any { it.contains("arm", ignoreCase = true) || it.contains("x86", ignoreCase = true) }

    fun ensureInitialized(context: Context) {
        if (initialized) return
        synchronized(initLock) {
            if (initialized) return
            val appCtx = context.applicationContext
            YoutubeDL.getInstance().init(appCtx)
            runCatching { FFmpeg.getInstance().init(appCtx) }
            runCatching { Aria2c.getInstance().init(appCtx) }
            initialized = true
        }
    }

    suspend fun updateYoutubeDl(context: Context): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            ensureInitialized(context)
            val status = YoutubeDL.getInstance().updateYoutubeDL(context.applicationContext)
            status?.name ?: "OK"
        }
    }

    data class MediaProgress(
        val downloadedBytes: Long,
        val totalBytes: Long,
        val speedBytesPerSec: Long,
        val etaSeconds: Long?,
        val progressPct: Float,
    )

    private val YT_PCT_RX = Regex("""(\d+(?:\.\d+)?)%""")
    private val YT_TOTAL_RX = Regex("""of\s+~?\s*([\d.]+)\s*(GiB|MiB|KiB|GB|MB|KB|B)""", RegexOption.IGNORE_CASE)
    private val YT_SPEED_RX = Regex("""at\s+([\d.]+)\s*(GiB|MiB|KiB|GB|MB|KB|B)/s""", RegexOption.IGNORE_CASE)
    private val YT_ETA_RX = Regex("""ETA\s+(\d+):(\d+)(?::(\d+))?""", RegexOption.IGNORE_CASE)
    private val ARIA_SIZE_RX = Regex("""([\d.]+)(GiB|MiB|KiB|GB|MB|KB|B)/([\d.]+)(GiB|MiB|KiB|GB|MB|KB|B)""", RegexOption.IGNORE_CASE)
    private val ARIA_SPEED_RX = Regex("""DL:([\d.]+)(GiB|MiB|KiB|GB|MB|KB|B)""", RegexOption.IGNORE_CASE)
    private val ARIA_ETA_RX = Regex("""ETA:(?:(\d+)h)?(?:(\d+)m)?(?:(\d+)s)?""", RegexOption.IGNORE_CASE)

    internal fun parseByteUnit(value: Double, unit: String): Long = when (unit.lowercase(Locale.ROOT)) {
        "gib" -> (value * 1024.0 * 1024.0 * 1024.0).toLong()
        "gb" -> (value * 1_000_000_000.0).toLong()
        "mib" -> (value * 1024.0 * 1024.0).toLong()
        "mb" -> (value * 1_000_000.0).toLong()
        "kib" -> (value * 1024.0).toLong()
        "kb" -> (value * 1_000.0).toLong()
        else -> value.toLong()
    }.coerceAtLeast(0L)

    internal fun parseYtDlpProgressLine(line: String, fallbackPct: Float, fallbackEtaSec: Long): MediaProgress {
        val pct = YT_PCT_RX.find(line)?.groupValues?.get(1)?.toFloatOrNull() ?: fallbackPct.coerceAtLeast(0f)
        val total = YT_TOTAL_RX.find(line)?.let { m ->
            val v = m.groupValues[1].toDoubleOrNull() ?: return@let 0L
            parseByteUnit(v, m.groupValues[2])
        } ?: 0L
        val speed = YT_SPEED_RX.find(line)?.let { m ->
            val v = m.groupValues[1].toDoubleOrNull() ?: return@let 0L
            parseByteUnit(v, m.groupValues[2])
        } ?: 0L
        val eta = YT_ETA_RX.find(line)?.let { m ->
            val a = m.groupValues[1].toLongOrNull() ?: 0L
            val b = m.groupValues[2].toLongOrNull() ?: 0L
            val c = m.groupValues.getOrNull(3)?.takeIf { it.isNotEmpty() }?.toLongOrNull()
            if (c != null) a * 3600L + b * 60L + c else a * 60L + b
        } ?: fallbackEtaSec.takeIf { it >= 0L }
        val dl = if (total > 0L) ((pct.coerceIn(0f, 100f) / 100.0) * total).toLong().coerceIn(0L, total) else 0L
        return MediaProgress(
            downloadedBytes = dl,
            totalBytes = total,
            speedBytesPerSec = speed,
            etaSeconds = eta,
            progressPct = pct.coerceIn(0f, 100f),
        )
    }

    internal fun parseAriaProgressLine(line: String, fallbackPct: Float): MediaProgress {
        val sizeMatch = ARIA_SIZE_RX.find(line)
        val dl = sizeMatch?.let { m ->
            m.groupValues[1].toDoubleOrNull()?.let { parseByteUnit(it, m.groupValues[2]) }
        } ?: 0L
        val total = sizeMatch?.let { m ->
            m.groupValues[3].toDoubleOrNull()?.let { parseByteUnit(it, m.groupValues[4]) }
        } ?: 0L
        val speed = ARIA_SPEED_RX.find(line)?.let { m ->
            m.groupValues[1].toDoubleOrNull()?.let { parseByteUnit(it, m.groupValues[2]) }
        } ?: 0L
        val eta = ARIA_ETA_RX.find(line)?.let { m ->
            val h = m.groupValues.getOrNull(1)?.takeIf { it.isNotEmpty() }?.toLongOrNull() ?: 0L
            val min = m.groupValues.getOrNull(2)?.takeIf { it.isNotEmpty() }?.toLongOrNull() ?: 0L
            val s = m.groupValues.getOrNull(3)?.takeIf { it.isNotEmpty() }?.toLongOrNull() ?: 0L
            val sum = h * 3600L + min * 60L + s
            sum.takeIf { it > 0L }
        }
        return MediaProgress(dl, total, speed, eta, fallbackPct.coerceIn(0f, 100f))
    }

    suspend fun downloadWithYoutubeDl(
        context: Context,
        rawUrl: String,
        preferredName: String?,
        audioOnly: Boolean,
        processId: String,
        workDir: File,
        onProgress: (MediaProgress) -> Unit,
    ): File = withContext(Dispatchers.IO) {
        ensureInitialized(context)
        if (!workDir.exists()) workDir.mkdirs()
        workDir.listFiles()?.forEach { it.deleteRecursively() }

        val template = if (!preferredName.isNullOrBlank()) {
            val base = UniversalMediaExtractor.sanitizeFileName(preferredName).substringBeforeLast('.')
            File(workDir, "$base.%(ext)s").absolutePath
        } else {
            File(workDir, "%(title).90s.%(ext)s").absolutePath
        }

        val cleanUrl = rawUrl.trim()
        val req = YoutubeDLRequest(cleanUrl).apply {
            addOption("-o", template)
            addOption("--no-playlist")
            addOption("--no-mtime")
            addOption(
                "--user-agent",
                "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36",
            )
            if (cleanUrl.contains("tiktok.com", ignoreCase = true)) {
                addOption("--add-header", "Referer:https://www.tiktok.com/")
            }
            if (audioOnly) {
                addOption("-x")
                addOption("--audio-format", "mp3")
                addOption("--audio-quality", "0")
            } else {
                addOption("-f", "bestvideo[ext=mp4]+bestaudio[ext=m4a]/best[ext=mp4]/best")
                addOption("--merge-output-format", "mp4")
            }
        }

        var lastSampleMs = System.currentTimeMillis()
        var lastDiskBytes = 0L
        var lastTotalBytes = 0L
        var lastSpeed = 0L
        YoutubeDL.getInstance().execute(req, processId) { progress, etaInSeconds, line ->
            val parsed = parseYtDlpProgressLine(line.orEmpty(), progress, etaInSeconds)
            val now = System.currentTimeMillis()
            val dt = now - lastSampleMs
            val diskBytes = workDir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
            val total = if (parsed.totalBytes > 0L) parsed.totalBytes else lastTotalBytes
            val downloaded = when {
                parsed.downloadedBytes > 0L -> maxOf(parsed.downloadedBytes, diskBytes.coerceAtMost(if (total > 0L) total else Long.MAX_VALUE))
                diskBytes > 0L -> diskBytes
                else -> 0L
            }
            val speed = when {
                parsed.speedBytesPerSec > 0L -> parsed.speedBytesPerSec
                dt >= 500L && diskBytes > lastDiskBytes -> ((diskBytes - lastDiskBytes) * 1000L) / dt
                else -> lastSpeed
            }
            if (dt >= 500L) {
                lastSampleMs = now
                lastDiskBytes = diskBytes
            }
            if (total > 0L) lastTotalBytes = total
            if (speed > 0L) lastSpeed = speed
            val eta = parsed.etaSeconds ?: DownloadTelemetryCalc.computeEtaSeconds(downloaded, total, speed)
            if (progress >= 0f || downloaded > 0L || total > 0L || speed > 0L) {
                onProgress(MediaProgress(downloaded, total, speed, eta, parsed.progressPct))
            }
        }

        val outFile = workDir.walkTopDown()
            .filter { it.isFile && !it.name.endsWith(".part") && !it.name.endsWith(".ytdl") }
            .maxByOrNull { it.length() }
            ?: throw IllegalStateException("yt-dlp finished without output file")
        outFile
    }

    suspend fun downloadWithAria2(
        context: Context,
        rawUrl: String,
        workDir: File,
        onProgress: (MediaProgress) -> Unit,
    ): File = withContext(Dispatchers.IO) {
        ensureInitialized(context)
        if (!workDir.exists()) workDir.mkdirs()
        workDir.listFiles()?.forEach { it.deleteRecursively() }

        val appCtx = context.applicationContext
        val ariaBin = findAria2Binary(appCtx)
            ?: throw IllegalStateException("Embedded aria2c binary unavailable on this ABI")
        val libDir = File(appCtx.applicationInfo.nativeLibraryDir)

        val pb = ProcessBuilder(
            ariaBin.absolutePath,
            "--dir=${workDir.absolutePath}",
            "--allow-overwrite=true",
            "--seed-time=0",
            "--bt-stop-timeout=90",
            "--max-connection-per-server=8",
            "--split=8",
            "--summary-interval=1",
            "--check-certificate=false",
            rawUrl.trim(),
        ).apply {
            redirectErrorStream(true)
            val prevLd = environment()["LD_LIBRARY_PATH"].orEmpty()
            environment()["LD_LIBRARY_PATH"] = listOf(libDir.absolutePath, ariaBin.parentFile?.absolutePath.orEmpty(), prevLd)
                .filter { it.isNotBlank() }
                .joinToString(":")
        }

        val proc = pb.start()
        val pctRx = Regex("""\((\d{1,3})%\)""")
        proc.inputStream.bufferedReader().useLines { lines ->
            lines.forEach { line ->
                val pct = pctRx.find(line)?.groupValues?.get(1)?.toFloatOrNull()
                if (pct != null || line.contains("DL:")) {
                    onProgress(parseAriaProgressLine(line, pct ?: 0f))
                }
            }
        }
        val code = proc.waitFor()
        if (code != 0) throw IllegalStateException("aria2c exited with code $code")

        val files = workDir.walkTopDown()
            .filter { it.isFile && !it.name.endsWith(".aria2") }
            .toList()
        when {
            files.isEmpty() -> throw IllegalStateException("aria2c produced no files")
            files.size == 1 -> files.first()
            else -> {
                val bundle = File(workDir, "torrent_bundle_${System.currentTimeMillis()}.zip")
                ZipOutputStream(bundle.outputStream().buffered()).use { zos ->
                    files.forEach { f ->
                        val rel = f.relativeTo(workDir).invariantSeparatorsPath
                        zos.putNextEntry(ZipEntry(rel))
                        f.inputStream().use { it.copyTo(zos) }
                        zos.closeEntry()
                    }
                }
                bundle
            }
        }
    }

    fun cancelProcess(processId: String) {
        runCatching { YoutubeDL.getInstance().destroyProcessById(processId) }
    }

    private fun findAria2Binary(appCtx: Context): File? {
        val candidates = listOf(
            File(appCtx.applicationInfo.nativeLibraryDir, "libaria2c.so"),
            File(appCtx.noBackupFilesDir, "youtubedl-android/packages/aria2c/libaria2c.so"),
            File(appCtx.noBackupFilesDir, "youtubedl-android"),
            File(appCtx.filesDir, "youtubedl-android"),
        )
        for (c in candidates) {
            if (c.isFile) return c
            if (c.isDirectory) {
                val hit = c.walkTopDown().firstOrNull { it.isFile && (it.name == "aria2c" || it.name == "libaria2c.so") }
                if (hit != null) return hit
            }
        }
        return null
    }
}
