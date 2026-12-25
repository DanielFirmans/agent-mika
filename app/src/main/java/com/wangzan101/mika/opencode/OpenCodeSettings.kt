package com.wangzan101.mika.opencode

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.security.SecureRandom

enum class OpenCodePermissionMode(val id: String, val label: String, val summary: String) {
    RequestReview("request_review", "Request Review", "Always ask before running commands or editing files"),
    Default("default", "Default", "Follow the permission mode from Settings"),
    Auto("auto", "Auto", "Allow read-only tools automatically, ask for edits/commands"),
    Turbo("turbo", "Turbo", "Auto-approve all permissions without stopping");

    fun labelRes(): Int = when (this) {
        RequestReview -> com.wangzan101.mika.R.string.opencode_perm_request_review
        Default -> com.wangzan101.mika.R.string.opencode_perm_default
        Auto -> com.wangzan101.mika.R.string.opencode_perm_auto
        Turbo -> com.wangzan101.mika.R.string.opencode_perm_turbo
    }

    fun summaryRes(): Int = when (this) {
        RequestReview -> com.wangzan101.mika.R.string.opencode_perm_request_review_sub
        Default -> com.wangzan101.mika.R.string.opencode_perm_default_sub
        Auto -> com.wangzan101.mika.R.string.opencode_perm_auto_sub
        Turbo -> com.wangzan101.mika.R.string.opencode_perm_turbo_sub
    }

    companion object {
        fun parse(id: String?): OpenCodePermissionMode = when (id?.lowercase()) {
            "ask", "request_review" -> RequestReview
            "default" -> Default
            "auto" -> Auto
            "turbo" -> Turbo
            else -> Default
        }

        /** Resolve per-conversation override against global setting; Default safely resolves to Auto. */
        fun resolve(overrideId: String?, global: OpenCodePermissionMode): OpenCodePermissionMode {
            val chosen = overrideId?.takeIf { it.isNotBlank() }?.let(::parse)?.takeIf { it != Default } ?: global
            return if (chosen == Default) Auto else chosen
        }
    }
}

/**
 * OpenCode 引擎的本地设置(SharedPreferences):监听端口、server 密码、已安装的版本。
 * 密码第一次用时生成、之后一直用同一个:server 起的时候带着它,客户端按它认证(和 cl0udly 同一套做法)。
 */
class OpenCodeSettings(private val sp: SharedPreferences) {
    constructor(context: Context) : this(context.getSharedPreferences(FILE, Context.MODE_PRIVATE))

    /** server 监听的端口;只能在 1024–65535 之间,越界的写回时收进范围。 */
    var port: Int
        get() = sp.getInt(KEY_PORT, DEFAULT_PORT).coerceIn(MIN_PORT, MAX_PORT)
        set(v) {
            sp.edit().putInt(KEY_PORT, v.coerceIn(MIN_PORT, MAX_PORT)).apply()
        }

    /** server 密码:第一次读时随机生成 32 位并记下;之后一直返回同一个。 */
    val password: String
        get() {
            sp.getString(KEY_PASSWORD, null)?.takeIf { it.isNotEmpty() }?.let { return it }
            val chars = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789"
            val r = SecureRandom()
            val p = (1..PASSWORD_LENGTH).map { chars[r.nextInt(chars.length)] }.joinToString("")
            sp.edit().putString(KEY_PASSWORD, p).apply()
            return p
        }

    /** 已安装的 OpenCode 版本(装好才记);没装过为 null。 */
    var installedVersion: String?
        get() = sp.getString(KEY_VERSION, null)?.takeIf { it.isNotEmpty() }
        set(v) {
            sp.edit().putString(KEY_VERSION, v).apply()
        }

    private val _modelSelection = MutableStateFlow(
        sp.getString(KEY_MODEL_PROVIDER, null)?.takeIf { it.isNotEmpty() } to
            sp.getString(KEY_MODEL, null)?.takeIf { it.isNotEmpty() },
    )
    /** Reactive (providerId, modelId) pair so chat model chip & picker update immediately. */
    val modelSelection: StateFlow<Pair<String?, String?>> = _modelSelection.asStateFlow()

    private val _permissionState = MutableStateFlow(OpenCodePermissionMode.parse(sp.getString(KEY_PERMISSION_MODE, null)))
    val permissionState: StateFlow<OpenCodePermissionMode> = _permissionState.asStateFlow()

    /** Permission handling mode for OpenCode `permission.asked` events. */
    var permissionMode: OpenCodePermissionMode
        get() = _permissionState.value
        set(v) {
            sp.edit().putString(KEY_PERMISSION_MODE, v.id).apply()
            _permissionState.value = v
        }

    /** 引擎默认模型的服务商 id;null 跟随 server 自己的默认配置。 */
    var modelProvider: String?
        get() = sp.getString(KEY_MODEL_PROVIDER, null)?.takeIf { it.isNotEmpty() }
        set(v) {
            sp.edit().putString(KEY_MODEL_PROVIDER, v).apply()
            _modelSelection.value = v?.takeIf { it.isNotEmpty() } to _modelSelection.value.second
        }

    /** 引擎默认模型的 id;和服务商一起用,任一为 null 都跟随 server 默认。 */
    var modelId: String?
        get() = sp.getString(KEY_MODEL, null)?.takeIf { it.isNotEmpty() }
        set(v) {
            sp.edit().putString(KEY_MODEL, v).apply()
            _modelSelection.value = _modelSelection.value.first to v?.takeIf { it.isNotEmpty() }
        }

    private val _keepAliveState = MutableStateFlow(sp.getBoolean(KEY_KEEP_ALIVE, false))
    val keepAliveState: StateFlow<Boolean> = _keepAliveState.asStateFlow()

    /** Keep `opencode serve` running with auto-start on launch and 30s health watchdog. */
    var keepServerAlive: Boolean
        get() = _keepAliveState.value
        set(v) {
            sp.edit().putBoolean(KEY_KEEP_ALIVE, v).apply()
            _keepAliveState.value = v
        }

    fun setModel(providerId: String?, model: String?) {
        val p = providerId?.takeIf { it.isNotEmpty() }
        val m = model?.takeIf { it.isNotEmpty() }
        sp.edit().putString(KEY_MODEL_PROVIDER, p).putString(KEY_MODEL, m).apply()
        _modelSelection.value = p to m
    }

    companion object {
        const val FILE = "opencode_engine"
        const val DEFAULT_PORT = 4517
        const val MIN_PORT = 1024
        const val MAX_PORT = 65535
        const val PASSWORD_LENGTH = 32
        private const val KEY_PORT = "port"
        private const val KEY_PASSWORD = "password"
        private const val KEY_PERMISSION_MODE = "permission_mode"
        private const val KEY_KEEP_ALIVE = "keep_server_alive"
        private const val KEY_VERSION = "installed_version"
        private const val KEY_MODEL_PROVIDER = "model_provider"
        private const val KEY_MODEL = "model"
    }
}