package com.wangzan101.mika.opencode

import com.wangzan101.mika.MikaApp
import com.wangzan101.mika.cap.sandbox.AndroidSandbox
import com.wangzan101.mika.cap.sandbox.SandboxDirs
import com.wangzan101.mika.cap.sandbox.SandboxState
import com.wangzan101.mika.core.cap.sandbox.SandboxProcess
import com.wangzan101.mika.diag.MikaLog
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

    private val _status = MutableStateFlow(OpenCodeServerUi())
    val status: StateFlow<OpenCodeServerUi> = _status.asStateFlow()

    /** server 在跑且健康时返回 true;没装先装,起了之后轮询健康检查(最多 [START_TIMEOUT_MS])。 */
    suspend fun ensureServerRunning(): Boolean = startMutex.withLock {
        if (_status.value.state == OpenCodeServerState.Running && api.healthVersion() != null) return@withLock true
        stopProcessLocked()
        if (runtime.install.value.state != OpenCodeInstallState.Ready) {
            runCatching { runtime.install() }.onFailure { e ->
                _status.update { it.copy(state = OpenCodeServerState.Error, error = e.message) }
                return@withLock false
            }
        }
        return@withLock withContext(Dispatchers.IO) {
            _status.update { it.copy(state = OpenCodeServerState.Starting, error = null) }
            try {
                // 工作区根目录先建出来:挂载的宿主侧目录得存在
                dirs.work.mkdirs()
                val port = settings.port
                val proc = sandbox.openProcess(
                    workspace = OpenCodeRuntime.SERVER_WORKSPACE,
                    argv = listOf("/bin/sh", "-c", "exec ${OpenCodeRuntime.GUEST_BIN} serve --hostname $HOST --port $port"),
                    cwd = null,
                    environment = mapOf(
                        "OPENCODE_SERVER_PASSWORD" to settings.password,
                        "OPENCODE_DISABLE_AUTOUPDATE" to "true",
                    ),
                    timeoutSec = 0,
                    // 整个工作区根目录挂进去:会话的 directory(/workspaces/<工作区名>)才够得着各对话的工作区
                    extraBinds = listOf("-b", "${dirs.work.path}:/workspaces"),
                )
                process = proc
                val deadline = System.currentTimeMillis() + START_TIMEOUT_MS
                var version: String? = null
                while (System.currentTimeMillis() < deadline) {
                    val code = proc.awaitExit(50)
                    if (code != null) {
                        _status.update { it.copy(state = OpenCodeServerState.Error, error = "opencode serve exited ($code)") }
                        return@withContext false
                    }
                    version = api.healthVersion()
                    if (version != null) break
                    delay(400)
                }
                if (version == null) {
                    stopProcessLocked()
                    _status.update { it.copy(state = OpenCodeServerState.Error, error = "The server did not answer within ${START_TIMEOUT_MS / 1000}s") }
                    false
                } else {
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
}