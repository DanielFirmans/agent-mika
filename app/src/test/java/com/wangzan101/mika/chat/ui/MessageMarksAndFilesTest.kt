package com.wangzan101.mika.chat.ui

import com.wangzan101.mika.core.run.record.RunEvent
import com.wangzan101.mika.settings.ExecutionEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MessageMarksAndFilesTest {
    @Test fun executionEngineParseIsCaseInsensitive() {
        assertEquals(ExecutionEngine.OpenCode, ExecutionEngine.parse("opencode"))
        assertEquals(ExecutionEngine.OpenCode, ExecutionEngine.parse("OPENCODE"))
        assertEquals(ExecutionEngine.OpenCode, ExecutionEngine.parse("OpenCode"))
        assertEquals(ExecutionEngine.Mika, ExecutionEngine.parse("mika"))
        assertEquals(ExecutionEngine.Mika, ExecutionEngine.parse(null))
    }

    @Test fun extractChatFilesFindsPathsFromActivitiesAndReplies() {
        val ex = Exchange(
            goal = "check files",
            steps = emptyList(),
            status = ExchangeStatus.Done("Updated app/src/main/java/ChatScreen.kt and /storage/emulated/0/Geminizzo/notes.md", null),
            live = false,
            activities = listOf(
                RunEvent.Activity(
                    atMs = 1L,
                    step = 1,
                    kind = "command",
                    label = "bash",
                    target = null,
                    effect = "exit 0",
                    failed = false,
                    command = "cat /workspaces/demo/OpenCodeApi.kt",
                    output = "ok",
                ),
            ),
        )
        val files = extractChatFiles(listOf(ex))
        assertTrue(files.any { it.endsWith("ChatScreen.kt") })
        assertTrue(files.any { it.endsWith("notes.md") })
        assertTrue(files.any { it.endsWith("OpenCodeApi.kt") })
    }

    @Test fun dedupActivitiesReplacesRunningCommandInPlace() {
        val running = RunEvent.Activity(1L, 1, "command", "bash", "ls", "running…", callId = "p1", failed = false, command = "ls", output = null)
        val thought = RunEvent.Activity(2L, 1, "thought", "Thought", null, null, callId = null, failed = false, command = null, output = "hmm")
        val done = RunEvent.Activity(3L, 1, "command", "bash", "ls", "exit 0, 0.2s", callId = "p1", failed = false, command = "ls", output = "README.md")
        val result = dedupActivities(listOf(running, thought, done))
        assertEquals(2, result.size)
        assertEquals("exit 0, 0.2s", result[0].effect)
        assertEquals("README.md", result[0].output)
        assertEquals("thought", result[1].kind)
    }
}
