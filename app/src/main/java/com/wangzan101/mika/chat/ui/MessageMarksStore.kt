package com.wangzan101.mika.chat.ui

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class MessageMeta(
    val atMs: Long = 0L,
    val model: String? = null,
    val chapterTitle: String? = null,
    val keepId: String? = null,
    val remindedId: String? = null,
    val memoryId: String? = null,
    val hidden: Boolean = false,
)

/**
 * Lightweight persistent per-message state for cl0udly's message ⋮ actions:
 * original reply timestamp/model, pinned chapters, Keep/Reminded/Memory toggle IDs, and hidden messages.
 */
object MessageMarksStore {
    private const val PREFS = "message_marks"
    private val json = Json { ignoreUnknownKeys = true }
    private val lock = Any()
    private val cache = HashMap<String, MessageMeta>()
    private var loaded = false

    private val _version = MutableStateFlow(0L)
    val version: StateFlow<Long> = _version.asStateFlow()

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun k(cid: String, msgKey: String) = "$cid::$msgKey"

    private fun ensureLoaded(context: Context) {
        if (loaded) return
        val sp = prefs(context)
        sp.all.forEach { (key, value) ->
            val raw = value as? String ?: return@forEach
            runCatching { json.decodeFromString(MessageMeta.serializer(), raw) }
                .getOrNull()?.let { cache[key] = it }
        }
        loaded = true
    }

    fun get(context: Context, cid: String?, msgKey: String): MessageMeta {
        if (cid.isNullOrBlank()) return MessageMeta()
        synchronized(lock) {
            ensureLoaded(context)
            return cache[k(cid, msgKey)] ?: MessageMeta()
        }
    }

    fun update(context: Context, cid: String?, msgKey: String, transform: (MessageMeta) -> MessageMeta): MessageMeta {
        if (cid.isNullOrBlank()) return MessageMeta()
        val key = k(cid, msgKey)
        val next = synchronized(lock) {
            ensureLoaded(context)
            val updated = transform(cache[key] ?: MessageMeta())
            cache[key] = updated
            prefs(context).edit().putString(key, json.encodeToString(MessageMeta.serializer(), updated)).apply()
            updated
        }
        _version.value = _version.value + 1L
        return next
    }

    fun ensureMeta(context: Context, cid: String?, msgKey: String, atMs: Long, model: String?): MessageMeta {
        if (cid.isNullOrBlank()) return MessageMeta(atMs = atMs, model = model)
        val cur = get(context, cid, msgKey)
        if (cur.atMs > 0L && (!cur.model.isNullOrBlank() || model.isNullOrBlank())) return cur
        return update(context, cid, msgKey) {
            it.copy(
                atMs = if (it.atMs > 0L) it.atMs else atMs,
                model = it.model?.takeIf { m -> m.isNotBlank() } ?: model,
            )
        }
    }

    fun chapters(context: Context, cid: String?): List<Pair<String, String>> {
        if (cid.isNullOrBlank()) return emptyList()
        val prefix = "$cid::"
        synchronized(lock) {
            ensureLoaded(context)
            return cache.entries
                .filter { it.key.startsWith(prefix) && !it.value.hidden && !it.value.chapterTitle.isNullOrBlank() }
                .sortedBy { it.value.atMs }
                .map { it.key.removePrefix(prefix) to it.value.chapterTitle.orEmpty() }
        }
    }
}
