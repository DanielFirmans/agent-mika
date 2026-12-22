package com.wangzan101.mika.opencode

import com.wangzan101.mika.MikaApp
import com.wangzan101.mika.cap.sandbox.AndroidSandbox
import com.wangzan101.mika.cap.sandbox.SandboxDirs
import com.wangzan101.mika.cap.sandbox.SandboxState
import com.wangzan101.mika.core.cap.sandbox.RootfsExtractor
import com.wangzan101.mika.core.cap.sandbox.SandboxStatus
import com.wangzan101.mika.diag.MikaLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPInputStream

enum class OpenCodeInstallState { NotInstalled, Installing, Ready, Error }

data class OpenCodeInstallUi(
    val state: OpenCodeInstallState = OpenCodeInstallState.NotInstalled,
    val version: String? = null,
    val step: String? = null,
    val fraction: Float? = null,
    val error: String? = null,
)

/**
 * OpenCode 引擎的安装:把 opencode 的 musl 版二进制装进沙箱家目录(`home/bin/opencode`,guest 里是 `/root/bin/opencode`)。
 *
 * 和 cl0udly 的 RuntimeController 同一套路子,只是不另装 Ubuntu:沙箱本来就是 Alpine(musl),
 * 官方发的 `opencode-linux-arm64-musl.tar.gz` 直接能跑,省掉一整个根文件系统。
 * 下载校验 SHA-256,解压用 core 里现成的 [RootfsExtractor],装完在沙箱里跑一次 `--version` 当体检。
 */
class OpenCodeRuntime(private val app: MikaApp) {
    companion object {
        /** 钉住测过的版本:客户端按它的 API 写。 */
        const val OC_VERSION = "1.19.4"
        const val OC_SHA = "aa32a91f62cfddfa4615ba4deffc2b13696e77cbee83551824e3f16e6770b37e"
        const val GUEST_BIN = "/root/bin/opencode"
        const val SERVER_WORKSPACE = "opencode-server"

        fun ocUrl(v: String) = "https://github.com/anomalyco/opencode/releases/download/v$v/opencode-linux-arm64-musl.tar.gz"

        private const val TAG = "OpenCodeRuntime"

        /** 下载(~78 MB)+ 解压(~300 MB)+ 余量:剩余空间不到这个数不装。 */
        private const val MIN_FREE_BYTES = 700L shl 20
    }

    private val dirs by lazy { SandboxDirs(app) }
    private val settings = OpenCodeSettings(app)
    private val sandbox by lazy { AndroidSandbox(app, SandboxState.get(app)) }
    private val installMutex = Mutex()
    private val http by lazy {
        OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(120, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    private val _install = MutableStateFlow(OpenCodeInstallUi())
    val install: StateFlow<OpenCodeInstallUi> = _install.asStateFlow()

    val hostBin: File get() = File(dirs.home, "bin/opencode")

    init {
        // 打开 App 时按已记的版本和二进制在不在,把状态摆出来(不下载、不跑体检)
        _install.update {
            val v = settings.installedVersion
            when {
                v == OC_VERSION && hostBin.isFile -> it.copy(state = OpenCodeInstallState.Ready, version = v)
                hostBin.isFile -> it.copy(state = OpenCodeInstallState.Ready, version = v)
                else -> it.copy(state = OpenCodeInstallState.NotInstalled)
            }
        }
    }

    /** 装(或重装)OpenCode:下载 → 校验 → 解压 → 放进家目录 → 沙箱里体检。返回装好的版本;失败抛异常并把原因记进状态。 */
    suspend fun install(): String = installMutex.withLock {
        _install.update { it.copy(state = OpenCodeInstallState.Installing, step = null, fraction = null, error = null) }
        try {
            val version = withContext(Dispatchers.IO) { installLocked() }
            settings.installedVersion = version
            _install.update { it.copy(state = OpenCodeInstallState.Ready, version = version, step = null, fraction = null, error = null) }
            version
        } catch (e: Exception) {
            MikaLog.w(TAG, "OpenCode install failed", e)
            _install.update { it.copy(state = OpenCodeInstallState.Error, step = null, fraction = null, error = e.message ?: e.javaClass.simpleName) }
            throw e
        }
    }

    private suspend fun installLocked(): String = withContext(Dispatchers.IO) {
        val free = dirs.root.takeIf { it.exists() }?.usableSpace ?: dirs.root.parentFile?.usableSpace ?: 0L
        if (free < MIN_FREE_BYTES) {
            error("Not enough free space to install OpenCode (${free / 1_000_000} MB free, needs ${MIN_FREE_BYTES / 1_000_000} MB)")
        }
        step("Preparing runtime", null)
        val ready = sandbox.awaitReady(180_000L)
        if (ready !is SandboxStatus.Ready) error("The compute runtime is not ready: $ready")

        if (!sameVersionInstalled()) {
            val tgz = File(app.cacheDir, "opencode-dl/opencode-$OC_VERSION.tar.gz")
            tgz.parentFile?.mkdirs()
            step("Downloading OpenCode $OC_VERSION", 0f)
            download(ocUrl(OC_VERSION), tgz) { d, t -> step("Downloading OpenCode $OC_VERSION", if (t > 0) (d.toFloat() / t).coerceIn(0f, 1f) else null) }
            step("Verifying download", null)
            val sha = sha256(tgz)
            if (sha != OC_SHA) {
                tgz.delete()
                error("Downloaded file does not match the expected checksum")
            }

            step("Installing OpenCode", null)
            val tmp = File(dirs.home, ".opencode-install-tmp")
            RootfsExtractor.deleteTree(tmp)
            tmp.mkdirs()
            try {
                GZIPInputStream(FileInputStream(tgz)).use { gz ->
                    RootfsExtractor.extractTar(gz, tmp, maxBytes = 1L shl 32, maxEntries = 2_000)
                }
            } finally {
                tgz.delete()
            }
            val bin = tmp.walkTopDown().firstOrNull { it.isFile && it.name == "opencode" } ?: error("No opencode binary in the archive")
            hostBin.parentFile?.mkdirs()
            hostBin.delete()
            bin.copyTo(hostBin, overwrite = true)
            hostBin.setExecutable(true, false)
            RootfsExtractor.deleteTree(tmp)
        }

        step("Checking startup", null)
        val out = StringBuilder()
        val result = sandbox.run(
            workspace = SERVER_WORKSPACE,
            argv = listOf(GUEST_BIN, "--version"),
            cwd = null,
            timeoutMs = 120_000L,
            onProgress = { out.appendLine(it) },
        )
        val text = result.output.ifBlank { out.toString() }
        if (result.exitCode != 0 || !Regex("\\d+\\.\\d+\\.\\d+").containsMatchIn(text)) {
            error("opencode does not start in the sandbox (code ${result.exitCode}): ${text.trim().takeLast(300)}")
        }
        OC_VERSION
    }

    /** 记着的版本和磁盘上的二进制都对得上时,不用再下载。 */
    private fun sameVersionInstalled(): Boolean = settings.installedVersion == OC_VERSION && hostBin.isFile

    private suspend fun download(url: String, dest: File, onProgress: (Long, Long) -> Unit) {
        val req = Request.Builder().url(url).build()
        http.newCall(req).execute().use { r ->
            if (!r.isSuccessful) error("Download failed: HTTP ${r.code}")
            val body = r.body ?: error("Download failed: empty body")
            val total = body.contentLength()
            dest.outputStream().use { out ->
                body.byteStream().use { input ->
                    val buf = ByteArray(64 * 1024)
                    var done = 0L
                    var lastReport = 0L
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        done += n
                        if (done - lastReport >= 2_000_000 || done == total) {
                            lastReport = done
                            onProgress(done, total)
                        }
                    }
                }
            }
        }
    }

    private fun sha256(f: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        FileInputStream(f).use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                md.update(buf, 0, n)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    private fun step(name: String, fraction: Float?) {
        _install.update { it.copy(state = OpenCodeInstallState.Installing, step = name, fraction = fraction) }
    }
}