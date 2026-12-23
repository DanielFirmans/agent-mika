package com.wangzan101.mika.opencode

import com.wangzan101.mika.MikaApp
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import java.io.File

/**
 * 对话编号 → OpenCode 会话编号(files/opencode/sessions.json):一个对话一直用同一个会话,
 * 多轮的历史留在 server 那边,下一轮接着聊。
 */
class OpenCodeSessionRegistry(private val app: MikaApp) {
    private val file: File get() = File(app.filesDir, "opencode/sessions.json")

    @Synchronized
    fun get(conversationId: String): String? = read()[conversationId]

    @Synchronized
    fun put(conversationId: String, sessionId: String) {
        val o = read().toMutableMap()
        o[conversationId] = sessionId
        write(o)
    }

    @Synchronized
    fun remove(conversationId: String) {
        val o = read().toMutableMap()
        if (o.remove(conversationId) != null) write(o)
    }

    private fun read(): Map<String, String> = runCatching {
        val f = file
        if (!f.isFile) return emptyMap()
        val o = Json.parseToJsonElement(f.readText()) as? JsonObject ?: return emptyMap()
        o.mapNotNull { (k, v) -> (v as? JsonPrimitive)?.contentOrNull?.let { k to it } }.toMap()
    }.getOrDefault(emptyMap())

    private fun write(map: Map<String, String>) {
        runCatching {
            file.parentFile?.mkdirs()
            file.writeText(buildJsonObject { map.forEach { (k, v) -> put(k, v) } }.toString())
        }
    }
}