package com.wangzan101.mika.opencode

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import okhttp3.Credentials
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit

/** 一个 OpenCode 服务商的简况(设置页显示用;模型选择后面接 picker 时再扩)。 */
data class OpenCodeProvider(
    val id: String,
    val name: String,
    val modelCount: Int,
)

class OpenCodeApiException(val code: Int, message: String) : IOException(message)

/**
 * OpenCode server 的 HTTP 客户端(最小版):健康检查和服务商列表。
 * 认证和 cl0udly 同一套:HTTP Basic,用户名固定 `opencode`,密码是 [OpenCodeSettings.password]。
 * 会话、提问、事件流等等接引擎路由(后面一步)时再加。
 */
class OpenCodeApi(private val settings: OpenCodeSettings) {
    val baseUrl: String get() = "http://127.0.0.1:${settings.port}"

    private val http = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    /** 健康检查专用:超时短,卡住的请求不拖住下一次轮询。 */
    private val healthHttp by lazy { http.newBuilder().callTimeout(3, TimeUnit.SECONDS).build() }

    private fun request(path: String): Request = Request.Builder()
        .url("$baseUrl$path")
        .header("Authorization", Credentials.basic("opencode", settings.password))
        .build()

    /** server 健康且密码对时返回版本号;不健康、没起或密码不对为 null。 */
    suspend fun healthVersion(): String? = withContext(Dispatchers.IO) {
        runCatching {
            healthHttp.newCall(request("/global/health")).execute().use { r ->
                if (!r.isSuccessful) return@use null
                val o = kotlinx.serialization.json.Json.parseToJsonElement(r.body?.string().orEmpty()) as? JsonObject
                o?.takeIf { (it["healthy"] as? JsonPrimitive)?.contentOrNull == "true" }
                    ?.let { (it["version"] as? JsonPrimitive)?.contentOrNull }
            }
        }.getOrNull()
    }

    /** 已连上的服务商(有 key 或订阅的);server 没起或没配过时为空列表。 */
    suspend fun providers(): List<OpenCodeProvider> = withContext(Dispatchers.IO) {
        runCatching {
            http.newCall(request("/config/providers")).execute().use { r ->
                if (!r.isSuccessful) throw OpenCodeApiException(r.code, "providers ${r.code}")
                val o = kotlinx.serialization.json.Json.parseToJsonElement(r.body?.string().orEmpty()) as? JsonObject
                    ?: return@use emptyList()
                o["providers"]?.jsonArray?.mapNotNull { e ->
                    val p = e.jsonObject
                    val id = (p["id"] as? JsonPrimitive)?.contentOrNull ?: return@mapNotNull null
                    OpenCodeProvider(
                        id = id,
                        name = (p["name"] as? JsonPrimitive)?.contentOrNull ?: id,
                        modelCount = p["models"]?.jsonObject?.size ?: 0,
                    )
                }.orEmpty()
            }
        }.getOrDefault(emptyList())
    }
}