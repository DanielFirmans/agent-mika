package com.wangzan101.mika.core.general

import com.wangzan101.mika.core.assembly.toolDispatcher
import com.wangzan101.mika.core.model.Part
import com.wangzan101.mika.core.tool.ActionPass
import com.wangzan101.mika.core.tool.FakeScreen
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ObsidianNotesTest {
    @Test fun addTodoQuickCaptureListSearchSyncAndStatusWork() = runTest {
        val todos = mutableListOf<String>()
        val notes = mutableListOf<String>()
        val port = object : ObsidianPort {
            override suspend fun addTodo(text: String, tag: String): ObsidianWriteResult {
                todos += "- [ ] $text #$tag"
                return ObsidianWriteResult(true, "2026-12-13.md")
            }

            override suspend fun quickCapture(text: String, tag: String): ObsidianWriteResult {
                notes += "- $text #$tag"
                return ObsidianWriteResult(true, "2026-12-13.md")
            }

            override fun listTodos(limit: Int): List<String> = todos.take(limit)

            override fun search(query: String, maxChars: Int): String? =
                (todos + notes).filter { it.contains(query, ignoreCase = true) }.joinToString("\n").ifBlank { null }

            override suspend fun sync(): ObsidianSyncResult = ObsidianSyncResult(true, written = todos.size + notes.size)

            override fun status(): ObsidianVaultStatus = ObsidianVaultStatus(true, "Vault/Mika")
        }

        val d = toolDispatcher(FakeScreen(), obsidian = port)
        assertTrue(d.offeredNow().any { it.name == "obsidian_notes" })

        val add = d.execute(Part.ToolCall("c1", "obsidian_notes", """{"op":"add_todo","text":"PR Kalkulus Bab 3","tag":"pr"}"""), ActionPass()).content
        assertEquals("true", add["ok"]?.jsonPrimitive?.content)
        assertEquals("2026-12-13.md", add["fileName"]?.jsonPrimitive?.content)

        val cap = d.execute(Part.ToolCall("c2", "obsidian_notes", """{"op":"quick_capture","text":"Bawa laptop besok","tag":"note"}"""), ActionPass()).content
        assertEquals("true", cap["ok"]?.jsonPrimitive?.content)

        val list = d.execute(Part.ToolCall("c3", "obsidian_notes", """{"op":"list_todos","limit":10}"""), ActionPass()).content
        assertEquals(1, list["todos"]?.jsonArray?.size)

        val found = d.execute(Part.ToolCall("c4", "obsidian_notes", """{"op":"search","query":"Kalkulus"}"""), ActionPass()).content
        assertEquals("true", found["found"]?.jsonPrimitive?.content)
        assertTrue(found["matches"]?.jsonPrimitive?.content.orEmpty().contains("PR Kalkulus Bab 3"))

        val sync = d.execute(Part.ToolCall("c5", "obsidian_notes", """{"op":"sync"}"""), ActionPass()).content
        assertEquals("true", sync["ok"]?.jsonPrimitive?.content)
        assertEquals("2", sync["written"]?.jsonPrimitive?.content)

        val status = d.execute(Part.ToolCall("c6", "obsidian_notes", """{"op":"status"}"""), ActionPass()).content
        assertEquals("true", status["enabled"]?.jsonPrimitive?.content)
        assertEquals("Vault/Mika", status["folderLabel"]?.jsonPrimitive?.content)
    }
}
