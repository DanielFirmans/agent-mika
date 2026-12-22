package com.wangzan101.mika.opencode

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.job
import kotlinx.coroutines.withContext
import com.wangzan101.mika.diag.MikaLog
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import okhttp3.Credentials
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

class OpenCodeApiException(val code: Int, message: String) : IOException(message)

/** 服务商下的一个模型。 */
data class OpenCodeProviderModel(val id: String, val name: String)

/** 一个 OpenCode 服务商和它连上的模型(设置页的模型选择用)。 */
data class OpenCodeProvider(
    val id: String,
    val name: String,
    val modelCount: Int,
    val models: List<OpenCodeProviderModel> = emptyList(),
)

/** 一个 OpenCode 会话。 */
data class OpenCodeSession(
    val id: String,
    val title: String,
    val directory: String,
)

/** 会话里的一条消息(只要 id/角色/部件;其余 OpenCode 字段用不上)。 */
data class OpenCodeMessage(
    val id: String,
    val role: String,
    val parts: List<OpenCodePart>,
    val errorName: String?,
    val errorMessage: String?,
    val completedAt: Long? = null,
    val hasPendingTool: Boolean = false,
)

/** 消息的一个部件:原文留着(OpenCode 一直在加新部件类型,严格模型会被撑爆)。 */
data class OpenCodePart(val type: String, val text: String, val raw: JsonObject)

/** 一次要用户点头的权限请求。 */
data class OpenCodePermission(
    val id: String,
    val sessionID: String,
    val permission: String,
    val patterns: List<String>,
    val metadata: JsonObject,
)

/** 一次要用户回答的提问。 */
data class OpenCodeQuestion(
    val id: String,
    val sessionID: String,
    val questions: List<OpenCodeQuestionItem>,
)

data class OpenCodeQuestionItem(
    val question: String,
    val header: String,
    val options: List<OpenCodeOption>,
    val multiple: Boolean,
)

data class OpenCodeOption(val label: String, val description: String)

/** `/global/event` 流里的一件事:类型加它的 properties。 */
data class OpenCodeEvent(val directory: String?, val type: String, val props: JsonObject)

/**
 * OpenCode server 的 HTTP 客户端:健康检查、服务商、会话、提问(prompt_async)、权限/问答、全局事件流(SSE)。
 * 认证和 cl0udly 同一套:HTTP Basic,用户名固定 `opencode`,密码是 [OpenCodeSettings.password]。
 * JSON 一律当 JsonObject 手工读(不定义严格的 @Serializable 模型):OpenCode 的字段一直在变,松着读才不会被新版本撑爆。
 */
class OpenCodeApi(private val settings: OpenCodeSettings) {
    val baseUrl: String get() = "http://127.0.0.1:${settings.port}"

    private val jsonType = "application/json".toMediaType()

    private val http = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    /** 健康检查专用:超时短,卡住的请求不拖住下一次轮询。 */
    private val healthHttp by lazy { http.newBuilder().callTimeout(3, TimeUnit.SECONDS).build() }

    /** Provider/model lookup timeout: never hang the UI for 60s. */
    private val providersHttp by lazy { http.newBuilder().callTimeout(8, TimeUnit.SECONDS).build() }

    @Volatile var cachedProviders: List<OpenCodeProvider> = emptyList()
        private set

    /** 事件流专用:server 每 10 秒一个心跳,30 秒没动静就当断线重连。 */
    private val streamHttp by lazy { http.newBuilder().readTimeout(30, TimeUnit.SECONDS).build() }

    private fun request(path: String, query: Map<String, String?> = emptyMap()): Request.Builder {
        val parsed = "$baseUrl$path".toHttpUrl().newBuilder()
        query.forEach { (k, v) -> if (v != null) parsed.addQueryParameter(k, v) }
        return Request.Builder()
            .url(parsed.build())
            .header("Authorization", Credentials.basic("opencode", settings.password))
    }

    private suspend fun call(
        method: String,
        path: String,
        query: Map<String, String?> = emptyMap(),
        body: JsonElement? = null,
    ): JsonElement? = withContext(Dispatchers.IO) {
        val rb = body?.let { it.toString().toRequestBody(jsonType) }
            ?: if (method == "GET" || method == "DELETE") null else "{}".toRequestBody(jsonType)
        http.newCall(request(path, query).method(method, rb).build()).execute().use { r ->
            val text = r.body?.string().orEmpty()
            if (!r.isSuccessful) throw OpenCodeApiException(r.code, errorText(text, r.code))
            runCatching { Json.parseToJsonElement(text) }.getOrNull()
        }
    }

    private fun errorText(body: String, code: Int): String {
        val o = runCatching { Json.parseToJsonElement(body) as? JsonObject }.getOrNull()
        val msg = o?.str("message") ?: o?.obj("data")?.str("message")
        return msg ?: "HTTP $code" + body.take(200).let { if (it.isBlank()) "" else ": $it" }
    }

    private fun dir(d: String?) = mapOf("directory" to d)

    // ---------- server ----------

    /** server 健康且密码对时返回版本号;不健康、没起或密码不对为 null。 */
    suspend fun healthVersion(): String? = withContext(Dispatchers.IO) {
        runCatching {
            healthHttp.newCall(request("/global/health").build()).execute().use { r ->
                if (!r.isSuccessful) return@use null
                val o = Json.parseToJsonElement(r.body?.string().orEmpty()) as? JsonObject
                o?.takeIf { (it["healthy"] as? JsonPrimitive)?.contentOrNull == "true" }
                    ?.let { (it["version"] as? JsonPrimitive)?.contentOrNull }
            }
        }.getOrNull()
    }

    /** Fetches providers with short timeout, tries `/config/providers` then `/provider`, caches on success, and surfaces real errors. */
    suspend fun providersResult(): Result<List<OpenCodeProvider>> = withContext(Dispatchers.IO) {
        runCatching {
            val primary = runCatching { fetchJson(providersHttp, "/config/providers") }.getOrNull()
            var list = parseProviders(primary)
            if (list.isEmpty()) {
                val alt = fetchJson(providersHttp, "/provider")
                list = parseProviders(alt)
            }
            if (list.isNotEmpty()) cachedProviders = list
            list
        }
    }

    /** 已连上的服务商(有 key 或订阅的)和它们的模型;server 没起或没配过时返回最近缓存或空列表。 */
    suspend fun providers(): List<OpenCodeProvider> =
        providersResult().getOrElse { cachedProviders }

    private fun fetchJson(client: OkHttpClient, path: String): JsonElement? =
        client.newCall(request(path).get().build()).execute().use { r ->
            val text = r.body?.string().orEmpty()
            if (!r.isSuccessful) throw OpenCodeApiException(r.code, errorText(text, r.code))
            runCatching { Json.parseToJsonElement(text) }.getOrNull()
        }

    private fun parseProviders(el: JsonElement?): List<OpenCodeProvider> {
        val o = el as? JsonObject ?: return emptyList()
        val arr = (o["providers"] as? JsonArray)
            ?: (o["all"] as? JsonArray)?.let { all ->
                val connected = (o["connected"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }?.toSet()
                if (connected.isNullOrEmpty()) all
                else JsonArray(all.filter { ((it as? JsonObject)?.str("id")) in connected })
            }
            ?: return emptyList()
        return arr.mapNotNull { e ->
            val p = e as? JsonObject ?: return@mapNotNull null
            val id = p.str("id") ?: return@mapNotNull null
            val models = (p["models"] as? JsonObject).orEmpty().mapNotNull { (modelId, info) ->
                val name = (info as? JsonObject)?.str("name") ?: modelId
                OpenCodeProviderModel(modelId, name)
            }
            if (models.isEmpty()) return@mapNotNull null
            OpenCodeProvider(
                id = id,
                name = p.str("name") ?: id,
                modelCount = models.size,
                models = models,
            )
        }
    }

    // ---------- sessions ----------

    suspend fun listSessions(directory: String?, limit: Int = 100): List<OpenCodeSession> =
        (call("GET", "/session", dir(directory) + mapOf("limit" to limit.toString())) as? JsonArray).orEmpty()
            .mapNotNull { e ->
                val o = e as? JsonObject ?: return@mapNotNull null
                OpenCodeSession(
                    id = o.str("id") ?: return@mapNotNull null,
                    title = o.str("title").orEmpty(),
                    directory = o.str("directory").orEmpty(),
                )
            }

    suspend fun createSession(directory: String, title: String? = null): OpenCodeSession? {
        val body = buildJsonObject {
            title?.let { put("title", it) }
        }
        val o = call("POST", "/session", dir(directory), body) as? JsonObject ?: return null
        return OpenCodeSession(
            id = o.str("id") ?: return null,
            title = o.str("title").orEmpty(),
            directory = o.str("directory").orEmpty(),
        )
    }

    /** 这一会话最后一条用户消息之后的助手回答拼起来(回答的正文都在 text 部件里)。 */
    suspend fun lastAssistantText(id: String, directory: String?): String? = withContext(Dispatchers.IO) {
        runCatching {
            val msgs = messages(id, directory, limit = 50)
            msgs.lastOrNull { it.role == "assistant" }
                ?.parts?.filter { it.type == "text" }?.joinToString("") { it.text }
                ?.trim()?.takeIf { it.isNotEmpty() }
        }.getOrNull()
    }

    suspend fun messages(id: String, directory: String?, limit: Int = 100): List<OpenCodeMessage> =
        (call("GET", "/session/$id/message", dir(directory) + mapOf("limit" to limit.toString())) as? JsonArray).orEmpty()
            .mapNotNull { e ->
                val o = e as? JsonObject ?: return@mapNotNull null
                val info = o["info"] as? JsonObject ?: return@mapNotNull null
                val error = info["error"] as? JsonObject
                val parts = (o["parts"] as? JsonArray).orEmpty().mapNotNull { p ->
                    val po = p as? JsonObject ?: return@mapNotNull null
                    OpenCodePart(
                        type = po.str("type").orEmpty(),
                        text = po.str("text").orEmpty(),
                        raw = po,
                    )
                }
                val completedAt = ((info["time"] as? JsonObject)?.get("completed") as? JsonPrimitive)
                    ?.contentOrNull?.toLongOrNull()
                val hasPendingTool = parts.any { part ->
                    part.type == "tool" &&
                        ((part.raw["state"] as? JsonObject)?.str("status") in setOf("pending", "running"))
                }
                OpenCodeMessage(
                    id = info.str("id") ?: return@mapNotNull null,
                    role = info.str("role").orEmpty(),
                    parts = parts,
                    errorName = error?.str("name"),
                    errorMessage = error?.let { it.obj("data")?.str("message") ?: it.str("message") },
                    completedAt = completedAt,
                    hasPendingTool = hasPendingTool,
                )
            }

    suspend fun abort(id: String, directory: String?) {
        call("POST", "/session/$id/abort", dir(directory))
    }

    /** 把一句话发给会话(异步:发完就回,进展走事件流)。[parts] 是现成的部件 JSON。 */
    suspend fun promptAsync(
        id: String,
        directory: String?,
        parts: JsonArray,
        providerID: String? = null,
        modelID: String? = null,
    ) {
        val body = buildJsonObject {
            if (!providerID.isNullOrBlank() && !modelID.isNullOrBlank()) {
                put("model", buildJsonObject { put("providerID", providerID); put("modelID", modelID) })
            }
            put("parts", parts)
        }
        call("POST", "/session/$id/prompt_async", dir(directory), body)
    }

    /** 一条纯文字的话。 */
    fun textParts(text: String): JsonArray = JsonArray(listOf(buildJsonObject { put("type", "text"); put("text", text) }))

    // ---------- permissions and questions ----------

    suspend fun permissions(directory: String?): List<OpenCodePermission> =
        (call("GET", "/permission", dir(directory)) as? JsonArray).orEmpty().mapNotNull { e ->
            val o = e as? JsonObject ?: return@mapNotNull null
            OpenCodePermission(
                id = o.str("id") ?: return@mapNotNull null,
                sessionID = o.str("sessionID").orEmpty(),
                permission = o.str("permission").orEmpty(),
                patterns = o["patterns"]?.jsonArray?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.orEmpty(),
                metadata = o["metadata"] as? JsonObject ?: JsonObject(emptyMap()),
            )
        }

    /** [reply]:once / always / reject。 */
    suspend fun replyPermission(requestId: String, directory: String?, reply: String) {
        call("POST", "/permission/$requestId/reply", dir(directory), buildJsonObject { put("reply", reply) })
    }

    suspend fun questions(directory: String?): List<OpenCodeQuestion> =
        (call("GET", "/question", dir(directory)) as? JsonArray).orEmpty().mapNotNull { e ->
            (e as? JsonObject)?.let(::parseQuestion)
        }

    /** [answers]:每题一组选中的 label;不答的题给空组。 */
    suspend fun replyQuestion(requestId: String, directory: String?, answers: List<List<String>>) {
        val body = buildJsonObject {
            put("answers", JsonArray(answers.map { a -> JsonArray(a.map { JsonPrimitive(it) }) }))
        }
        call("POST", "/question/$requestId/reply", dir(directory), body)
    }

    suspend fun rejectQuestion(requestId: String, directory: String?) {
        call("POST", "/question/$requestId/reject", dir(directory))
    }

    // ---------- events ----------

    /**
     * `/global/event` 的全局事件流(SSE):所有会话的事都在里面,按 [OpenCodeEvent.type] 分。
     * 断了自动按退避重连;调用方取消协程即停。
     */
    fun events(onOpen: (() -> Unit)? = null): Flow<OpenCodeEvent> = flow {
        var backoff = 500L
        while (currentCoroutineContext().isActive) {
            var opened = false
            try {
                val req = request("/global/event").header("Accept", "text/event-stream").build()
                val job = currentCoroutineContext().job
                val call = streamHttp.newCall(req)
                val reg = job.invokeOnCompletion { call.cancel() }
                try {
                    call.execute().use { r ->
                        if (!r.isSuccessful) {
                            MikaLog.w("OpenCodeApi", "SSE /global/event HTTP ${r.code}")
                            return@use
                        }
                        opened = true
                        backoff = 500L
                        onOpen?.invoke()
                        val src = r.body?.source() ?: return@use
                        val data = StringBuilder()
                        while (currentCoroutineContext().isActive) {
                            val line = src.readUtf8Line() ?: break
                            when {
                                line.isEmpty() -> if (data.isNotEmpty()) {
                                    parseEvent(data.toString())?.let { emit(it) }
                                    data.setLength(0)
                                }
                                line.startsWith("data:") -> data.append(line.removePrefix("data:").removePrefix(" "))
                            }
                        }
                    }
                } finally {
                    reg.dispose()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                MikaLog.w("OpenCodeApi", "SSE /global/event error", e)
            }
            delay(if (opened) 250L else backoff)
            if (!opened) backoff = (backoff * 2).coerceAtMost(8_000L)
        }
    }.flowOn(Dispatchers.IO)

    companion object {
        /** 一条提问请求(列表接口和 `question.asked` 事件的 properties 是同一个形状)。 */
        internal fun parseQuestion(o: JsonObject): OpenCodeQuestion? {
            val id = o.str("id") ?: return null
            return OpenCodeQuestion(
                id = id,
                sessionID = o.str("sessionID").orEmpty(),
                questions = o["questions"]?.jsonArray?.mapNotNull { qe ->
                    val q = qe as? JsonObject ?: return@mapNotNull null
                    OpenCodeQuestionItem(
                        question = q.str("question").orEmpty(),
                        header = q.str("header").orEmpty(),
                        options = q["options"]?.jsonArray?.mapNotNull { oe ->
                            val oo = oe as? JsonObject ?: return@mapNotNull null
                            OpenCodeOption(oo.str("label").orEmpty(), oo.str("description").orEmpty())
                        }.orEmpty(),
                        multiple = (q["multiple"] as? JsonPrimitive)?.contentOrNull == "true",
                    )
                }.orEmpty(),
            )
        }

        /** 事件 JSON:`{"directory":…,"payload":{"type":…,"properties":{…}}}`;payload 也可能直接在顶层。 */
        internal fun parseEvent(json: String): OpenCodeEvent? {
            val o = runCatching { Json.parseToJsonElement(json) as? JsonObject }.getOrNull() ?: return null
            val payload = (o["payload"] as? JsonObject) ?: o
            val type = payload.str("type") ?: return null
            return OpenCodeEvent(
                directory = o.str("directory"),
                type = type,
                props = payload["properties"] as? JsonObject ?: JsonObject(emptyMap()),
            )
        }

        private fun JsonObject.str(k: String): String? =
            (this[k] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.contentOrNull

        private fun JsonObject.obj(k: String): JsonObject? = this[k] as? JsonObject

        private fun JsonArray?.orEmpty(): List<JsonObject> = this?.mapNotNull { it as? JsonObject } ?: emptyList()
    }
}