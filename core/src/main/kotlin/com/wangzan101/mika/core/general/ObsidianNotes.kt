package com.wangzan101.mika.core.general

import com.wangzan101.mika.core.agent.Prompts
import com.wangzan101.mika.core.safety.ActionRisk
import com.wangzan101.mika.core.safety.ApprovalRisk
import com.wangzan101.mika.core.tool.AgentTool
import com.wangzan101.mika.core.tool.Risk
import com.wangzan101.mika.core.tool.ToolContext
import com.wangzan101.mika.core.tool.ToolDef
import com.wangzan101.mika.core.tool.ToolResult
import com.wangzan101.mika.core.tool.Verb
import com.wangzan101.mika.core.tool.int
import com.wangzan101.mika.core.tool.okObj
import com.wangzan101.mika.core.tool.str
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Primary notes and To-Do storage tool backed by Mika's Obsidian vault & daily Markdown notes.
 */
internal object ObsidianNotes : AgentTool {
    override val verb = Verb.ObsidianNotes
    override val risk = Risk.External
    override val approvalRisk = ApprovalRisk(ActionRisk.External)
    override val offScreen = true
    override val logged = true
    override val def = ToolDef(
        "obsidian_notes",
        Prompts.tool("obsidian_notes"),
        mapOf(
            "op" to str(
                "add_todo, quick_capture, list_todos, search, sync, or status.",
                listOf("add_todo", "quick_capture", "list_todos", "search", "sync", "status"),
            ),
            "text" to str("Note, task, or PR item text (for op=add_todo or quick_capture)."),
            "tag" to str("Optional Markdown tag such as todo, pr, tugas, or note (without #)."),
            "query" to str("Keywords to search across Obsidian vault & daily Markdown notes (for op=search)."),
            "limit" to int("Maximum unchecked To-Dos to return (for op=list_todos, default 20)."),
        ),
    )

    override suspend fun call(args: kotlinx.serialization.json.JsonObject, ctx: ToolContext): ToolResult {
        val port = ctx.obsidian ?: return okObj {
            put("ok", false)
            put("error", "obsidian_unavailable")
        }
        val op = args.str("op").ifBlank { "list_todos" }
        return when (op) {
            "add_todo", "quick_capture" -> {
                val text = args.str("text").trim()
                if (text.isBlank()) return okObj {
                    put("ok", false)
                    put("error", "missing_text")
                }
                val defaultTag = if (op == "add_todo") "todo" else "note"
                val tag = args.str("tag").trim().ifBlank { defaultTag }
                val res = if (op == "add_todo") port.addTodo(text, tag) else port.quickCapture(text, tag)
                okObj {
                    put("ok", res.ok)
                    res.fileName?.let { put("fileName", it) }
                    res.error?.let { put("error", it) }
                }
            }
            "list_todos" -> {
                val limit = (args.int("limit") ?: 20).coerceIn(1, 50)
                val items = port.listTodos(limit)
                okObj {
                    put("ok", true)
                    put("count", items.size)
                    put("todos", buildJsonArray { items.forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) } })
                }
            }
            "search" -> {
                val query = args.str("query").trim()
                if (query.isBlank()) return okObj {
                    put("ok", false)
                    put("error", "missing_query")
                }
                val hits = port.search(query)
                okObj {
                    put("ok", true)
                    put("found", !hits.isNullOrBlank())
                    put("matches", hits.orEmpty())
                }
            }
            "sync" -> {
                val res = port.sync()
                okObj {
                    put("ok", res.ok)
                    put("written", res.written)
                    res.error?.let { put("error", it) }
                }
            }
            "status" -> {
                val st = port.status()
                okObj {
                    put("ok", true)
                    put("enabled", st.enabled)
                    st.folderLabel?.let { put("folderLabel", it) }
                }
            }
            else -> okObj {
                put("ok", false)
                put("error", "unknown_op")
            }
        }
    }
}
