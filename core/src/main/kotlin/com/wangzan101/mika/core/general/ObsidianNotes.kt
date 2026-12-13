package com.wangzan101.mika.core.general

import com.wangzan101.mika.core.action.ActionRisk
import com.wangzan101.mika.core.action.Risk as ApprovalRisk
import com.wangzan101.mika.core.prompt.Prompts
import com.wangzan101.mika.core.tool.AgentTool
import com.wangzan101.mika.core.tool.Args
import com.wangzan101.mika.core.tool.Risk
import com.wangzan101.mika.core.tool.ToolContext
import com.wangzan101.mika.core.tool.ToolDef
import com.wangzan101.mika.core.tool.ToolExecution
import com.wangzan101.mika.core.tool.Verb
import com.wangzan101.mika.core.tool.int
import com.wangzan101.mika.core.tool.okObj
import com.wangzan101.mika.core.tool.str
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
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
            "limit" to int("Maximum unchecked To-Dos to return (for op=list_todos, default 20).", 1, 50),
        ),
        emptyList(),
    )

    override fun available(ctx: ToolContext) = ctx.config.obsidian != null

    override suspend fun execute(a: Args, ctx: ToolContext): ToolExecution {
        val port = ctx.config.obsidian ?: return ToolExecution(okObj {
            put("ok", false)
            put("error", "obsidian_unavailable")
        })
        val op = a.str("op") ?: "list_todos"
        return when (op) {
            "add_todo", "quick_capture" -> {
                val text = a.str("text")?.trim().orEmpty()
                if (text.isBlank()) return ToolExecution(okObj {
                    put("ok", false)
                    put("error", "missing_text")
                })
                val defaultTag = if (op == "add_todo") "todo" else "note"
                val tag = a.str("tag")?.trim()?.takeIf { it.isNotEmpty() } ?: defaultTag
                val res = if (op == "add_todo") port.addTodo(text, tag) else port.quickCapture(text, tag)
                ToolExecution(
                    committed = res.ok,
                    content = okObj {
                        put("ok", res.ok)
                        res.fileName?.let { put("fileName", it) }
                        res.error?.let { put("error", it) }
                    },
                )
            }
            "list_todos" -> {
                val limit = (a.int("limit", 1, 50) ?: 20)
                val items = port.listTodos(limit)
                ToolExecution(okObj {
                    put("ok", true)
                    put("count", items.size)
                    put("todos", buildJsonArray { items.forEach { add(JsonPrimitive(it)) } })
                })
            }
            "search" -> {
                val query = a.str("query")?.trim().orEmpty()
                if (query.isBlank()) return ToolExecution(okObj {
                    put("ok", false)
                    put("error", "missing_query")
                })
                val hits = port.search(query)
                ToolExecution(okObj {
                    put("ok", true)
                    put("found", !hits.isNullOrBlank())
                    put("matches", hits.orEmpty())
                })
            }
            "sync" -> {
                val res = port.sync()
                ToolExecution(
                    committed = res.ok,
                    content = okObj {
                        put("ok", res.ok)
                        put("written", res.written)
                        res.error?.let { put("error", it) }
                    },
                )
            }
            "status" -> {
                val st = port.status()
                ToolExecution(okObj {
                    put("ok", true)
                    put("enabled", st.enabled)
                    st.folderLabel?.let { put("folderLabel", it) }
                })
            }
            else -> ToolExecution(okObj {
                put("ok", false)
                put("error", "unknown_op")
            })
        }
    }
}
