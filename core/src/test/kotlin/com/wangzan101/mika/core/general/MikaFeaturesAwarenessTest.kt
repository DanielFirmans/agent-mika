package com.wangzan101.mika.core.general

import com.wangzan101.mika.core.agent.AgentLoop
import com.wangzan101.mika.core.agent.SystemPrompt
import com.wangzan101.mika.core.assembly.toolDispatcher
import com.wangzan101.mika.core.model.Capabilities
import com.wangzan101.mika.core.model.ChatModel
import com.wangzan101.mika.core.model.Message
import com.wangzan101.mika.core.model.ModelReply
import com.wangzan101.mika.core.model.Part
import com.wangzan101.mika.core.model.ToolSpec
import com.wangzan101.mika.core.self.SelfScreen
import com.wangzan101.mika.core.testing.answerReply
import com.wangzan101.mika.core.tool.ActionPass
import com.wangzan101.mika.core.tool.FakeScreen
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MikaFeaturesAwarenessTest {

    private class CaptureModel : ChatModel {
        override val capabilities = Capabilities(toolCalls = true, vision = false, contextTokens = 128_000, reasoning = false)
        var system: String? = null
        override suspend fun complete(system: String, messages: List<Message>, tools: List<ToolSpec>): ModelReply {
            if (this.system == null) this.system = system
            return answerReply("ok")
        }
    }

    @Test
    fun obsidianNotesDispatchesAndPromptsRequireObsidianFirst() = runTest {
        val fake = object : ObsidianPort {
            override suspend fun addTodo(text: String, tag: String) = ObsidianWriteResult(true, "Mika/Daily/2026-12-13.md")
            override suspend fun quickCapture(text: String, tag: String) = ObsidianWriteResult(true, "Mika/Daily/2026-12-13.md")
            override fun listTodos(limit: Int) = listOf("- [ ] PR Matematika #pr")
            override fun search(query: String, maxChars: Int) = "[2026-12-13.md]\n- [ ] PR Matematika #pr"
            override suspend fun sync() = ObsidianSyncResult(true, written = 1)
            override fun status() = ObsidianVaultStatus(true, "Obsidian/Mika")
        }
        val d = toolDispatcher(FakeScreen(), obsidian = fake)
        assertTrue(d.offeredNow().any { it.name == "obsidian_notes" })

        val added = d.execute(Part.ToolCall("t1", "obsidian_notes", """{"op":"add_todo","text":"PR Matematika","tag":"pr"}"""), ActionPass()).content
        assertEquals("true", added["ok"]?.jsonPrimitive?.content)

        val listed = d.execute(Part.ToolCall("t2", "obsidian_notes", """{"op":"list_todos"}"""), ActionPass()).content
        assertEquals("1", listed["count"]?.jsonPrimitive?.content)
    }

    @Test
    fun mikaFeaturesPromptSectionIsGatedByOfferedTools() = runTest {
        val mPlain = CaptureModel()
        AgentLoop(mPlain, toolDispatcher(FakeScreen()), SystemPrompt.identity()).run("hi", emptyList())
        assertFalse(mPlain.system!!.contains("Built-in Mika features"))

        val mObs = CaptureModel()
        val obsPort = object : ObsidianPort {
            override suspend fun addTodo(text: String, tag: String) = ObsidianWriteResult(true, "2026-12-13.md")
            override suspend fun quickCapture(text: String, tag: String) = ObsidianWriteResult(true, "2026-12-13.md")
            override fun listTodos(limit: Int) = emptyList<String>()
            override fun search(query: String, maxChars: Int): String? = null
            override suspend fun sync() = ObsidianSyncResult(true, 0)
            override fun status() = ObsidianVaultStatus(true, "Vault")
        }
        AgentLoop(mObs, toolDispatcher(FakeScreen(), obsidian = obsPort), SystemPrompt.identity()).run("cek pr", emptyList())
        val prompt = mObs.system!!
        assertTrue(prompt.contains("Built-in Mika features"))
        assertTrue(prompt.contains("obsidian_notes"))
        // Unoffered tools stay gated out cleanly
        assertFalse(prompt.contains("manage_download"))
    }

    @Test
    fun allRemainingSelfScreensAreExposed() {
        assertEquals(13, SelfScreen.entries.size)
        for (req in SelfScreen.entries) {
            assertEquals(req, SelfScreen.of(req.wire))
        }
    }
}
