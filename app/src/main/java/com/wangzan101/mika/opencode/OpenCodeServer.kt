package com.wangzan101.mika.opencode

import com.wangzan101.mika.MikaApp
import com.wangzan101.mika.cap.sandbox.AndroidSandbox
import com.wangzan101.mika.cap.sandbox.SandboxDirs
import com.wangzan101.mika.cap.sandbox.SandboxState
import com.wangzan101.mika.core.cap.sandbox.SandboxProcess
import com.wangzan101.mika.diag.MikaLog
import com.wangzan101.mika.settings.ProviderConfig
import com.wangzan101.mika.settings.ProviderStore
import com.wangzan101.mika.settings.activeApiKey
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

enum class OpenCodeServerState { Stopped, Starting, Running, Error }

data class OpenCodeServerUi(
    val state: OpenCodeServerState = OpenCodeServerState.Stopped,
    val version: String? = null,
    val error: String? = null,
)

/**
 * OpenCode server 的起停:`opencode serve` 跑在沙箱里(常驻进程,不限时),App 这头按 127.0.0.1 连它
 * (沙箱和 App 共用网络命名空间,llama-server 就是这么连的)。
 *
 * 进程跟着 App 走:App 被杀、沙箱重置,server 一起停(启动器的 PDEATHSIG/租约机制);这里只管起、停、健康检查。
 */
class OpenCodeServer(private val app: MikaApp, private val runtime: OpenCodeRuntime, private val api: OpenCodeApi) {
    companion object {
        private const val TAG = "OpenCodeServer"
        private const val START_TIMEOUT_MS = 120_000L
        private const val HOST = "127.0.0.1"
    }

    private val settings = OpenCodeSettings(app)
    private val dirs by lazy { SandboxDirs(app) }
    private val sandbox by lazy { AndroidSandbox(app, SandboxState.get(app)) }
    private val startMutex = Mutex()

    @Volatile private var process: SandboxProcess? = null
    @Volatile private var lastConfigHash: Int? = null
    @Volatile private var watchdogStarted = false
    @Volatile private var manualStop = false

    private val _status = MutableStateFlow(OpenCodeServerUi())
    val status: StateFlow<OpenCodeServerUi> = _status.asStateFlow()

    /** Start lightweight 30s health watchdog when "Keep server alive" is enabled. */
    fun startWatchdog() {
        if (watchdogStarted) return
        watchdogStarted = true
        app.appScope.launch(Dispatchers.IO) {
            while (true) {
                if (settings.keepServerAlive && !manualStop && runtime.install.value.state == OpenCodeInstallState.Ready) {
                    val healthy = runCatching { api.healthVersion() != null }.getOrDefault(false)
                    if (!healthy) runCatching { ensureServerRunning() }
                }
                delay(30_000L)
            }
        }
    }

    /** server 在跑且健康时返回 true;如果 Mika provider 配置变了或 [forceRestart] 为 true,会自动重启加载新配置。 */
    suspend fun ensureServerRunning(forceRestart: Boolean = false): Boolean = startMutex.withLock {
        manualStop = false
        val desiredConfig = buildProvidersConfigJson()
        val storageGranted = com.wangzan101.mika.files.ExternalStorage.isGranted(app)
        val ghToken = app.github.account?.token?.takeIf { it.isNotBlank() }
        val desiredHash = listOf(
            desiredConfig.orEmpty(),
            storageGranted.toString(),
            ghToken.orEmpty().hashCode().toString(),
        ).joinToString("|").hashCode()
        val configChanged = lastConfigHash != null && desiredHash != lastConfigHash
        if (!forceRestart && !configChanged && _status.value.state == OpenCodeServerState.Running && api.healthVersion() != null) {
            withContext(Dispatchers.IO) {
                runCatching { com.wangzan101.mika.settings.GitHubSandbox.sync(dirs, app.github.account) }
            }
            return@withLock true
        }
        if (forceRestart || configChanged) stopProcessLocked()
        if (runtime.install.value.state != OpenCodeInstallState.Ready) {
            runCatching { runtime.install() }.onFailure { e ->
                _status.update { it.copy(state = OpenCodeServerState.Error, error = e.message) }
                return@withLock false
            }
        }
        return@withLock withContext(Dispatchers.IO) {
            // Reuse an already-healthy server only if config hasn't changed and caller didn't force restart.
            if (!forceRestart && !configChanged) {
                api.healthVersion()?.let { ver ->
                    _status.update { it.copy(state = OpenCodeServerState.Running, version = ver, error = null) }
                    if (lastConfigHash == null) lastConfigHash = desiredHash
                    return@withContext true
                }
            }
            _status.update { it.copy(state = OpenCodeServerState.Starting, error = null) }
            try {
                // 工作区根目录先建出来:挂载的宿主侧目录得存在
                dirs.work.mkdirs()
                runCatching { com.wangzan101.mika.settings.GitHubSandbox.sync(dirs, app.github.account) }
                var port = settings.port
                // Detect port collision (e.g. legacy com.wangzan101.mika still holding 4517) before launching.
                if (isLocalPortBusy(port) && api.healthVersion() == null) {
                    val free = findFreeLocalPort()
                    if (free != null) {
                        MikaLog.w(TAG, "OpenCode port $port busy; switching to free port $free")
                        settings.port = free
                        port = free
                    }
                }
                val logFile = java.io.File(dirs.work, ".opencode-serve.log")
                // Never leave API keys inside /workspaces or process env; keep them only in owner-readable /root/.config/opencode/opencode.json.
                runCatching { java.io.File(dirs.work, ".mika-opencode-config.json").delete() }
                runCatching { dirs.ensureHome() }
                val ocCfgDir = java.io.File(dirs.home, ".config/opencode")
                val ocCfgFile = java.io.File(ocCfgDir, "opencode.json")
                if (desiredConfig != null) {
                    runCatching {
                        ocCfgDir.mkdirs()
                        ocCfgFile.writeText(desiredConfig)
                        ocCfgFile.setReadable(false, false)
                        ocCfgFile.setReadable(true, true)
                        ocCfgFile.setWritable(false, false)
                        ocCfgFile.setWritable(true, true)
                    }
                } else {
                    runCatching { ocCfgFile.delete() }
                }
                runCatching { logFile.writeText("") }
                val env = buildMap<String, String> {
                    put("OPENCODE_SERVER_PASSWORD", settings.password)
                    put("OPENCODE_DISABLE_AUTOUPDATE", "true")
                    put("GIT_CONFIG_NOSYSTEM", "1")
                    put("GIT_TERMINAL_PROMPT", "0")
                    if (ghToken != null) {
                        put("GH_TOKEN", ghToken)
                        put("GITHUB_TOKEN", ghToken)
                    }
                }
                val chmodCfgCmd = if (desiredConfig != null) "chmod 600 /root/.config/opencode/opencode.json 2>/dev/null || true; " else ""
                // Never use `pkill -f` here: it matches this very `/bin/sh -c` command line and kills itself (exit 0).
                val cmd = chmodCfgCmd +
                    "if [ -f /workspaces/.opencode-serve.pid ]; then " +
                    "old=\$(cat /workspaces/.opencode-serve.pid 2>/dev/null); " +
                    "if [ -n \"\$old\" ] && [ \"\$old\" != \"\$\$\" ]; then kill \"\$old\" >/dev/null 2>&1 || true; sleep 0.2; fi; " +
                    "fi; " +
                    "echo \$\$ > /workspaces/.opencode-serve.pid; " +
                    "exec ${OpenCodeRuntime.GUEST_BIN} serve --hostname $HOST --port $port >/workspaces/.opencode-serve.log 2>&1"
                val proc = sandbox.openProcess(
                    workspace = OpenCodeRuntime.SERVER_WORKSPACE,
                    argv = listOf("/bin/sh", "-c", cmd),
                    cwd = null,
                    environment = env,
                    timeoutSec = 0,
                    // 整个工作区根目录挂进去:会话的 directory(/workspaces/<工作区名>)才够得着各对话的工作区
                    extraBinds = listOf("-b", "${dirs.work.path}:/workspaces"),
                )
                process = proc
                val deadline = System.currentTimeMillis() + START_TIMEOUT_MS
                var version: String? = null
                var errMsg: String? = null
                while (System.currentTimeMillis() < deadline) {
                    val code = proc.awaitExit(50)
                    if (code != null) {
                        val lines = runCatching {
                            logFile.readLines().map { it.trim() }.filter { it.isNotEmpty() }.takeLast(5)
                        }.getOrDefault(emptyList())
                        val tail = lines.joinToString(" | ").take(360).ifBlank { null }
                        errMsg = tail?.let { "opencode serve exited ($code): $it" } ?: "opencode serve exited ($code)"
                        break
                    }
                    val ver = api.healthVersion()
                    if (ver != null) {
                        version = ver
                        break
                    }
                    delay(400)
                }
                if (version == null) {
                    stopProcessLocked()
                    _status.update {
                        it.copy(
                            state = OpenCodeServerState.Error,
                            error = errMsg ?: "The server did not answer within ${START_TIMEOUT_MS / 1000}s",
                        )
                    }
                    false
                } else {
                    lastConfigHash = desiredHash
                    _status.update { it.copy(state = OpenCodeServerState.Running, version = version, error = null) }
                    true
                }
            } catch (e: Exception) {
                MikaLog.w(TAG, "OpenCode server start failed", e)
                stopProcessLocked()
                _status.update { it.copy(state = OpenCodeServerState.Error, error = e.message ?: "Start failed") }
                false
            }
        }
    }

    /** 用户手动停:关掉进程树,状态回 Stopped。不挂起调用方,放到 App 的 scope 里异步做。 */
    fun stopServer() {
        manualStop = true
        app.appScope.launch {
            startMutex.withLock {
                stopProcessLocked()
                _status.update { OpenCodeServerUi() }
            }
        }
    }

    private fun stopProcessLocked() {
        runCatching { process?.close() }
        process = null
    }

    private fun isLocalPortBusy(port: Int): Boolean = runCatching {
        java.net.ServerSocket().use { s ->
            s.reuseAddress = true
            s.bind(java.net.InetSocketAddress(HOST, port), 1)
        }
        false
    }.getOrDefault(true)

    private fun findFreeLocalPort(): Int? = runCatching {
        java.net.ServerSocket(0, 1, java.net.InetAddress.getByName(HOST)).use { it.localPort }
    }.getOrNull()

    /** Export Mika's API-key/local providers (including custom endpoints) into OpenCode's config JSON. */
    private fun buildProvidersConfigJson(): String? = runCatching {
        val store = ProviderStore.get(app)
        val providers = store.providers.value
        val configs = store.configs.value
        val mainCfg = store.roles.value.main?.let { mid -> configs.firstOrNull { it.id == mid } }
        var defaultModelRef: String? = null
        val entries = providers.mapNotNull { p ->
            val npm = when (p.kind) {
                ProviderConfig.Kind.OpenAiCompat -> "@ai-sdk/openai-compatible"
                ProviderConfig.Kind.Anthropic -> "@ai-sdk/anthropic"
                ProviderConfig.Kind.Gemini -> "@ai-sdk/google"
                ProviderConfig.Kind.OpenAiResponses -> "@ai-sdk/openai"
                ProviderConfig.Kind.ChatGpt, ProviderConfig.Kind.Xai, ProviderConfig.Kind.Antigravity -> return@mapNotNull null
            }
            val apiKey = store.activeApiKey(p.id)?.trim().orEmpty()
            val baseUrl = p.baseUrl.trim().trimEnd('/')
            if (baseUrl.isEmpty() && apiKey.isEmpty()) return@mapNotNull null
            val modelMap = linkedMapOf<String, String>()
            p.models.orEmpty().forEach { modelMap[it.id] = p.modelAliases[it.id]?.takeIf { a -> a.isNotBlank() } ?: it.id }
            configs.filter { it.providerId == p.id }.forEach { modelMap.putIfAbsent(it.model, p.modelAliases[it.model]?.takeIf { a -> a.isNotBlank() } ?: it.model) }
            p.verifiedModels.forEach { modelMap.putIfAbsent(it, p.modelAliases[it]?.takeIf { a -> a.isNotBlank() } ?: it) }
            p.typedModels.forEach { modelMap.putIfAbsent(it, p.modelAliases[it]?.takeIf { a -> a.isNotBlank() } ?: it) }
            if (modelMap.isEmpty()) return@mapNotNull null
            val id = "mika-" + p.id.lowercase().replace(Regex("[^a-z0-9_-]"), "-")
            if (mainCfg != null && mainCfg.providerId == p.id && mainCfg.model in modelMap) {
                defaultModelRef = "$id/${mainCfg.model}"
            } else if (defaultModelRef == null) {
                defaultModelRef = "$id/${modelMap.keys.first()}"
            }
            Triple(id, Triple(npm, p.name.ifBlank { p.id }, baseUrl to apiKey), modelMap)
        }
        if (entries.isEmpty()) return null
        val useAutoDefault = (settings.modelProvider.isNullOrBlank() || settings.modelId.isNullOrBlank()) && defaultModelRef != null
        buildJsonObject {
            put("\$schema", "https://opencode.ai/config.json")
            if (useAutoDefault) put("model", defaultModelRef)
            putJsonObject("provider") {
                entries.forEach { (id, meta, models) ->
                    val (npm, name, conn) = meta
                    val (baseUrl, apiKey) = conn
                    putJsonObject(id) {
                        put("npm", npm)
                        put("name", name)
                        putJsonObject("options") {
                            if (baseUrl.isNotEmpty()) put("baseURL", baseUrl)
                            if (apiKey.isNotEmpty()) put("apiKey", apiKey)
                        }
                        putJsonObject("models") {
                            models.forEach { (mid, mname) ->
                                putJsonObject(mid) { put("name", mname) }
                            }
                        }
                    }
                }
            }
        }.toString()
    }.onFailure { MikaLog.w(TAG, "Failed to serialize Mika providers for OpenCode", it) }.getOrNull()
}