package com.wangzan101.mika.opencode

import android.content.Context
import android.content.SharedPreferences
import java.security.SecureRandom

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

    /** 引擎默认模型的服务商 id;null 跟随 server 自己的默认配置。 */
    var modelProvider: String?
        get() = sp.getString(KEY_MODEL_PROVIDER, null)?.takeIf { it.isNotEmpty() }
        set(v) {
            sp.edit().putString(KEY_MODEL_PROVIDER, v).apply()
        }

    /** 引擎默认模型的 id;和服务商一起用,任一为 null 都跟随 server 默认。 */
    var modelId: String?
        get() = sp.getString(KEY_MODEL, null)?.takeIf { it.isNotEmpty() }
        set(v) {
            sp.edit().putString(KEY_MODEL, v).apply()
        }

    companion object {
        const val FILE = "opencode_engine"
        const val DEFAULT_PORT = 4517
        const val MIN_PORT = 1024
        const val MAX_PORT = 65535
        const val PASSWORD_LENGTH = 32
        private const val KEY_PORT = "port"
        private const val KEY_PASSWORD = "password"
        private const val KEY_VERSION = "installed_version"
        private const val KEY_MODEL_PROVIDER = "model_provider"
        private const val KEY_MODEL = "model"
    }
}