package com.wangzan101.mika.downloads

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.wangzan101.mika.MikaApp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Coordinates universal downloads (TikTok/social videos, direct web links, APKs, documents, archives, AI files)
 * using [UniversalMediaExtractor], [PrismDownloadEngine], and [DownloadDestination].
 */
class UniversalDownloadManager(private val app: MikaApp) {
    val store = DownloadStore(File(app.filesDir, "settings"))
    val state: StateFlow<DownloadPersistedState> = store.state

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(25, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }
    private val engine by lazy { PrismDownloadEngine(client, app.cacheDir) }
    private val _telemetry = MutableStateFlow<Map<String, DownloadLiveTelemetry>>(emptyMap())
    val telemetry: StateFlow<Map<String, DownloadLiveTelemetry>> = _telemetry.asStateFlow()
    private val activeJobs = ConcurrentHashMap<String, Job>()
    private val pausedIds = ConcurrentHashMap.newKeySet<String>()
    private val cancelledIds = ConcurrentHashMap.newKeySet<String>()

    fun setSpeedLimit(enabled: Boolean, bytesPerSec: Long? = null) {
        store.setSpeedLimit(enabled, bytesPerSec)
    }

    fun enqueue(
        rawUrl: String,
        preferredName: String? = null,
        subfolder: String? = null,
        audioOnly: Boolean = false,
    ): DownloadItem {
        val cfg = store.current().config
        val id = "dl_${UUID.randomUUID().toString().replace("-", "").take(10)}"
        val initialName = preferredName?.trim()?.takeIf { it.isNotEmpty() }
            ?: UniversalMediaExtractor.guessFileName(rawUrl, null, null)
        val item = DownloadItem(
            id = id,
            originalUrl = rawUrl.trim(),
            fileName = UniversalMediaExtractor.sanitizeFileName(initialName),
            status = DownloadStatus.Resolving,
            segments = cfg.parallelSegments,
            folderLabel = buildFolderLabel(cfg, subfolder),
            folderUri = cfg.customFolderUri,
        )
        store.upsertItem(item)
        startWorker(item, preferredName, subfolder, resuming = false, audioOnly = audioOnly)
        return item
    }

    fun pause(id: String): Boolean {
        val item = store.current().items.firstOrNull { it.id == id } ?: return false
        if (!item.isActive) return false
        pausedIds += id
        EmbeddedMediaEngine.cancelProcess(id)
        activeJobs.remove(id)?.cancel()
        store.updateItem(id) {
            it.copy(status = DownloadStatus.Paused, speedBytesPerSec = 0L)
        }
        return true
    }

    fun resume(id: String): Boolean {
        val item = store.current().items.firstOrNull { it.id == id } ?: return false
        if (item.status != DownloadStatus.Paused && item.status != DownloadStatus.Failed) return false
        pausedIds.remove(id)
        cancelledIds.remove(id)
        val canResumePartial = item.status == DownloadStatus.Paused && engine.partFileFor(id).let { it.isFile && it.length() > 0L }
        store.updateItem(id) { it.copy(status = DownloadStatus.Resolving, error = null) }
        startWorker(item, preferredName = item.fileName, subfolder = null, resuming = canResumePartial, audioOnly = false)
        return true
    }

    fun cancel(id: String): Boolean {
        val item = store.current().items.firstOrNull { it.id == id } ?: return false
        cancelledIds += id
        pausedIds.remove(id)
        EmbeddedMediaEngine.cancelProcess(id)
        activeJobs.remove(id)?.cancel()
        engine.deletePartFile(id)
        store.updateItem(id) {
            it.copy(status = DownloadStatus.Cancelled, speedBytesPerSec = 0L)
        }
        return true
    }

    fun remove(id: String, deleteFile: Boolean = false) {
        val item = store.current().items.firstOrNull { it.id == id }
        cancel(id)
        if (deleteFile && item != null) {
            runCatching { DownloadDestination.deleteFile(app, item) }
        }
        store.removeItem(id)
    }

    private fun startWorker(
        seed: DownloadItem,
        preferredName: String?,
        subfolder: String?,
        resuming: Boolean,
        audioOnly: Boolean = false,
    ) {
        val job = app.appScope.launch(Dispatchers.IO) {
            val id = seed.id
            val workDir = File(app.cacheDir, "dl_embedded/$id")
            try {
                val cfg = store.current().config
                if (cfg.wifiOnly && !isUnmeteredWifi()) {
                    throw IllegalStateException("Wi-Fi only mode is enabled")
                }

                if (EmbeddedMediaEngine.isMagnetOrTorrentOrFtp(seed.originalUrl)) {
                    store.updateItem(id) {
                        it.copy(sourceKind = "Aria2/Torrent", status = DownloadStatus.Downloading, totalBytes = 0L, downloadedBytes = 0L, speedBytesPerSec = 0L)
                    }
                    val out = EmbeddedMediaEngine.downloadWithAria2(app, seed.originalUrl, workDir) { mp ->
                        applyMediaProgress(id, mp, segments = 8)
                    }
                    val mime = if (out.extension.equals("zip", true)) "application/zip" else "application/octet-stream"
                    val cat = UniversalMediaExtractor.categoryOf(out.name, mime)
                    val committed = DownloadDestination.commitFile(
                        context = app,
                        partFile = out,
                        desiredName = out.name,
                        mimeType = mime,
                        customFolderUri = cfg.customFolderUri,
                        customFolderLabel = cfg.customFolderLabel,
                        subfolder = subfolder,
                    )
                    val fSize = out.length()
                    store.updateItem(id) {
                        it.copy(
                            fileName = out.name,
                            category = cat,
                            status = DownloadStatus.Completed,
                            downloadedBytes = fSize,
                            totalBytes = fSize,
                            speedBytesPerSec = 0L,
                            contentUri = committed.contentUri,
                            savedPath = committed.savedPath,
                            folderLabel = committed.folderLabel,
                            error = null,
                        )
                    }
                    workDir.deleteRecursively()
                    store.current().items.firstOrNull { it.id == id }?.let { DownloadNotifier.notifyCompleted(app, it) }
                    return@launch
                }

                if (cfg.extractSocialVideo && EmbeddedMediaEngine.isMediaSiteUrl(seed.originalUrl)) {
                    val ytdlpResult = runCatching {
                        store.updateItem(id) {
                            it.copy(sourceKind = "yt-dlp+FFmpeg", status = DownloadStatus.Downloading, totalBytes = 0L, downloadedBytes = 0L, speedBytesPerSec = 0L)
                        }
                        val targetUrl = seed.originalUrl.trim().let { raw ->
                            val parsed = runCatching { okhttp3.HttpUrl.Companion.run { raw.toHttpUrlOrNull() } }.getOrNull()
                            if (parsed != null && UniversalMediaExtractor.isShortRedirectUrl(parsed)) {
                                UniversalMediaExtractor.expandRedirectUrl(client, raw)
                            } else raw
                        }
                        EmbeddedMediaEngine.downloadWithYoutubeDl(
                            context = app,
                            rawUrl = targetUrl,
                            preferredName = preferredName,
                            audioOnly = audioOnly,
                            processId = id,
                            workDir = workDir,
                        ) { mp ->
                            applyMediaProgress(id, mp, segments = cfg.parallelSegments.coerceIn(1, 8))
                        }
                    }
                    ytdlpResult.getOrNull()?.let { out ->
                        val cat = if (audioOnly) DownloadCategory.Audio else UniversalMediaExtractor.categoryOf(out.name, "video/mp4")
                        val mime = if (audioOnly) "audio/mpeg" else "video/mp4"
                        val committed = DownloadDestination.commitFile(
                            context = app,
                            partFile = out,
                            desiredName = out.name,
                            mimeType = mime,
                            customFolderUri = cfg.customFolderUri,
                            customFolderLabel = cfg.customFolderLabel,
                            subfolder = subfolder,
                        )
                        val fSize = out.length()
                        store.updateItem(id) {
                            it.copy(
                                fileName = out.name,
                                mimeType = mime,
                                category = cat,
                                status = DownloadStatus.Completed,
                                downloadedBytes = fSize,
                                totalBytes = fSize,
                                speedBytesPerSec = 0L,
                                contentUri = committed.contentUri,
                                savedPath = committed.savedPath,
                                folderLabel = committed.folderLabel,
                                error = null,
                            )
                        }
                        workDir.deleteRecursively()
                        store.current().items.firstOrNull { it.id == id }?.let { DownloadNotifier.notifyCompleted(app, it) }
                        return@launch
                    }
                }

                val resolved = UniversalMediaExtractor.resolve(
                    client = client,
                    rawUrl = seed.originalUrl,
                    preferredName = preferredName,
                    extractSocialVideo = cfg.extractSocialVideo,
                )
                val cat = UniversalMediaExtractor.categoryOf(resolved.fileName, resolved.mimeType)
                store.updateItem(id) { cur ->
                    cur.copy(
                        resolvedUrl = resolved.resolvedUrl,
                        fileName = resolved.fileName,
                        mimeType = resolved.mimeType,
                        category = cat,
                        sourceKind = resolved.sourceKind,
                        totalBytes = resolved.totalBytes,
                        etag = resolved.etag,
                        acceptsRanges = resolved.acceptsRanges,
                        status = DownloadStatus.Downloading,
                        error = null,
                    )
                }

                val partFile = engine.download(
                    id = id,
                    source = resolved,
                    parallelSegments = cfg.parallelSegments,
                    resuming = resuming,
                    speedLimitProvider = {
                        val c = store.current().config
                        if (c.speedLimitEnabled) c.speedLimitBytesPerSec else 0L
                    },
                    onTelemetry = { t ->
                        val prev = _telemetry.value[id]
                        val merged = if (t.speedHistory.isEmpty() && prev != null) {
                            t.copy(
                                avgSpeedBytesPerSec = prev.avgSpeedBytesPerSec,
                                peakSpeedBytesPerSec = prev.peakSpeedBytesPerSec,
                                speedHistory = prev.speedHistory,
                            )
                        } else t
                        _telemetry.value = _telemetry.value + (id to merged)
                    },
                ) { bytes, total, speed, activeSegs ->
                    store.updateItem(id, persist = false) { cur ->
                        cur.copy(
                            downloadedBytes = bytes,
                            totalBytes = if (total > 0L) total else cur.totalBytes,
                            speedBytesPerSec = speed,
                            segments = activeSegs,
                        )
                    }
                }

                val partLen = partFile.length()
                val committed = DownloadDestination.commitFile(
                    context = app,
                    partFile = partFile,
                    desiredName = resolved.fileName,
                    mimeType = resolved.mimeType,
                    customFolderUri = cfg.customFolderUri,
                    customFolderLabel = cfg.customFolderLabel,
                    subfolder = subfolder,
                )
                engine.deletePartFile(id)
                val finalSize = partLen.takeIf { it > 0L } ?: resolved.totalBytes.coerceAtLeast(0L)
                store.updateItem(id) { cur ->
                    cur.copy(
                        status = DownloadStatus.Completed,
                        downloadedBytes = finalSize,
                        totalBytes = finalSize,
                        speedBytesPerSec = 0L,
                        contentUri = committed.contentUri,
                        savedPath = committed.savedPath,
                        folderLabel = committed.folderLabel,
                        error = null,
                    )
                }
                store.current().items.firstOrNull { it.id == id }?.let {
                    DownloadNotifier.notifyCompleted(app, it)
                }
            } catch (ce: CancellationException) {
                when {
                    id in cancelledIds -> Unit
                    id in pausedIds -> store.updateItem(id) {
                        it.copy(status = DownloadStatus.Paused, speedBytesPerSec = 0L)
                    }
                    else -> store.updateItem(id) {
                        it.copy(status = DownloadStatus.Paused, speedBytesPerSec = 0L)
                    }
                }
                throw ce
            } catch (e: Exception) {
                val msg = e.message?.take(180) ?: "Download failed"
                store.updateItem(id) { cur ->
                    cur.copy(
                        status = DownloadStatus.Failed,
                        speedBytesPerSec = 0L,
                        error = msg,
                    )
                }
                store.current().items.firstOrNull { it.id == id }?.let {
                    DownloadNotifier.notifyFailed(app, it)
                }
            } finally {
                activeJobs.remove(id)
                pausedIds.remove(id)
                cancelledIds.remove(id)
            }
        }
        activeJobs[seed.id] = job
    }

    private fun buildFolderLabel(cfg: DownloadConfig, subfolder: String?): String {
        val base = cfg.activeFolderLabel
        val sub = subfolder?.trim()?.trim('/', '\\')?.takeIf { it.isNotEmpty() }
        return if (sub != null) "$base/$sub" else base
    }

    private fun applyMediaProgress(id: String, mp: EmbeddedMediaEngine.MediaProgress, segments: Int) {
        val segCount = segments.coerceAtLeast(1)
        store.updateItem(id, persist = false) { cur ->
            val nextTotal = if (mp.totalBytes > 0L) mp.totalBytes else cur.totalBytes
            val nextDl = if (mp.downloadedBytes > 0L) mp.downloadedBytes else cur.downloadedBytes
            val nextSpeed = if (mp.speedBytesPerSec > 0L) mp.speedBytesPerSec else cur.speedBytesPerSec
            cur.copy(
                downloadedBytes = nextDl,
                totalBytes = nextTotal,
                speedBytesPerSec = nextSpeed,
                segments = segCount,
            )
        }
        val curItem = store.current().items.firstOrNull { it.id == id }
        val total = curItem?.totalBytes ?: mp.totalBytes
        val dl = curItem?.downloadedBytes ?: mp.downloadedBytes
        val speed = mp.speedBytesPerSec
        val prev = _telemetry.value[id]
        val history = DownloadTelemetryCalc.trimSpeedHistory(prev?.speedHistory.orEmpty(), speed)
        val nonZero = history.filter { it > 0L }
        val avg = if (nonZero.isNotEmpty()) nonZero.sum() / nonZero.size else 0L
        val peak = maxOf(prev?.peakSpeedBytesPerSec ?: 0L, speed)
        val eta = mp.etaSeconds ?: DownloadTelemetryCalc.computeEtaSeconds(dl, total, speed)
        val frac = if (total > 0L) (dl.toFloat() / total.toFloat()).coerceIn(0f, 1f) else (mp.progressPct / 100f).coerceIn(0f, 1f)
        val segList = (0 until segCount).map { idx ->
            val segStart = if (total > 0L) (total * idx) / segCount else 0L
            val segEnd = if (total > 0L) ((total * (idx + 1)) / segCount - 1L).coerceAtLeast(segStart) else 0L
            val segSize = (segEnd - segStart + 1L).coerceAtLeast(1L)
            val segDoneBytes = (frac * segSize).toLong().coerceIn(0L, segSize)
            SegmentTelemetry(
                index = idx + 1,
                startByte = segStart,
                endByte = segEnd,
                downloadedBytes = segDoneBytes,
                speedBytesPerSec = if (speed > 0L) speed / segCount else 0L,
                active = frac < 1f,
                done = frac >= 1f,
            )
        }
        _telemetry.value = _telemetry.value + (
            id to DownloadLiveTelemetry(
                itemId = id,
                resumable = false,
                activeConnections = if (frac < 1f) segCount else 0,
                totalConnections = segCount,
                currentSpeedBytesPerSec = speed,
                avgSpeedBytesPerSec = avg,
                peakSpeedBytesPerSec = peak,
                etaSeconds = eta,
                segments = segList,
                speedHistory = history,
            )
        )
    }

    private fun isUnmeteredWifi(): Boolean {
        val cm = app.getSystemService(ConnectivityManager::class.java) ?: return true
        val net = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(net) ?: return false
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
    }

    fun openFile(context: Context, item: DownloadItem): Boolean = DownloadDestination.openFile(context, item)

    fun shareFile(context: Context, item: DownloadItem): Boolean = DownloadDestination.shareFile(context, item)
}
