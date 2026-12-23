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

    @Test fun humanizeOpenCodeErrorStripsStackAndUuid() {
        val raw = "ProviderModelNotFoundError: Model not found: mika-ab7edaf8-6a81-41a1-94e3-6ac861668231/nvidia/nemotron-3.5-lightning-30b-a3b.\n" +
            "at <anonymous> (/\$bunfs/root/chunk-rsyg7fmm.js:2:64514)\n" +
            "at SessionPrompt.getModel (/\$bunfs/root/chunk-sbpdmbhg.js:50:11031)"
        val clean = com.wangzan101.mika.task.humanizeOpenCodeError(raw)
        assertTrue(!clean.contains("bunfs"))
        assertTrue(!clean.contains("ab7edaf8"))
        assertTrue(clean.contains("nvidia/nemotron-3.5-lightning-30b-a3b"))
    }

    @Test fun displayUserBubbleTextHidesCompactAndDeeperThinking() {
        assertEquals("/compact", displayUserBubbleText(buildCompactPrompt()))
        assertEquals("haloo", displayUserBubbleText("haloo\n\n(Pikirkan lebih mendalam dan jelaskan langkah demi langkah.)"))
        assertEquals("/learn math", displayUserBubbleText("[LEARN_USER:/learn math]\nMode belajar..."))
    }

    @Test fun normalizeSlashInputSupportsTwoWayDownload() {
        assertEquals(
            "/download Test https://vt.tiktok.com/ZSGc5y6Wu/",
            normalizeSlashInput("https://vt.tiktok.com/ZSGc5y6Wu/ /download Test"),
        )
        assertEquals(
            "/download audio lagu https://youtu.be/abc",
            normalizeSlashInput("https://youtu.be/abc /download audio lagu"),
        )
        assertEquals(
            "/download https://youtu.be/abc",
            normalizeSlashInput("https://youtu.be/abc /download"),
        )
        assertEquals(
            "/download Test https://youtu.be/abc",
            normalizeSlashInput("/download Test https://youtu.be/abc"),
        )
        assertEquals(
            "halo biasa",
            normalizeSlashInput("halo biasa"),
        )
    }

    @Test fun findActiveSlashRangeHandlesUrlsAndInlineSlash() {
        assertEquals(null, findActiveSlashRange("https://vt.tiktok.com/ZSGc5y6Wu/"))
        assertEquals(null, findActiveSlashRange("https://vt.tiktok.com/ZSGc5y6Wu/ /download Test"))
        val inline = "https://vt.tiktok.com/ZSGc5y6Wu/ /do"
        assertEquals(33 until 36, findActiveSlashRange(inline))
        assertEquals(0 until 4, findActiveSlashRange("/mem"))
    }

    @Test fun embeddedMediaEngineParsesRealBytesSpeedAndEta() {
        val yt = com.wangzan101.mika.downloads.EmbeddedMediaEngine.parseYtDlpProgressLine(
            "[download]  48.0% of  605.90MiB at    4.21MiB/s ETA 01:12",
            48f,
            -1L,
        )
        assertTrue(yt.totalBytes > 600_000_000L)
        assertTrue(yt.downloadedBytes in 280_000_000L..320_000_000L)
        assertTrue(yt.speedBytesPerSec > 4_000_000L)
        assertEquals(72L, yt.etaSeconds)

        val aria = com.wangzan101.mika.downloads.EmbeddedMediaEngine.parseAriaProgressLine(
            "[#1a2b3c 12MiB/100MiB(12%) CN:8 DL:3.2MiB ETA:27s]",
            12f,
        )
        assertEquals(12L * 1024L * 1024L, aria.downloadedBytes)
        assertEquals(100L * 1024L * 1024L, aria.totalBytes)
        assertTrue(aria.speedBytesPerSec > 3_000_000L)
        assertEquals(27L, aria.etaSeconds)
    }

    @Test fun activityGroupSummaryAndHostOfUrlMatchCl0udly() {
        assertEquals("github.com", hostOfUrl("https://github.com/tt-a1i/archify"))
        assertEquals("google.com", hostOfUrl("https://www.google.com/search?q=mika"))
        assertEquals(
            "Thought, browsed a page",
            buildActivityGroupSummary(thoughtCount = 2, cmdCount = 0, failedCount = 0, browseCount = 1, searchCount = 0),
        )
        assertEquals(
            "Thought, browsed 2 pages, ran a command, failed",
            buildActivityGroupSummary(thoughtCount = 1, cmdCount = 1, failedCount = 1, browseCount = 2, searchCount = 0),
        )
        assertEquals(
            "Searched the web, ran 3 commands",
            buildActivityGroupSummary(thoughtCount = 0, cmdCount = 3, failedCount = 0, browseCount = 0, searchCount = 1),
        )
    }

    @Test fun chatReduceRowsDeduplicatesRunningAndCompletedByCallId() {
        val run = RunEvent.Activity(1L, 1, "command", "bash", "ls", "running…", callId = "p1", failed = false, command = "ls", output = null)
        val done = RunEvent.Activity(2L, 1, "command", "bash", "ls", "exit 0, 0.2s", callId = "p1", failed = false, command = "ls", output = "ok")
        val ex = Exchange("check", emptyList(), ExchangeStatus.Working, live = true, activities = listOf(run, done))
        val rows = ChatReduce.rows(ex, { it }, { it })
        assertEquals(1, rows.size)
        assertEquals("bash · ls", rows[0].title)
    }

    @Test fun openCodeTotalInputPreventsOver100PercentCacheHitRate() {
        val tokIn = 28_700
        val tokCached = 394_500
        val usage = com.wangzan101.mika.core.model.Usage(
            inputTokens = tokIn + tokCached,
            outputTokens = 2_900,
            cachedInputTokens = tokCached,
            cacheReported = true,
        )
        val cu = com.wangzan101.mika.core.model.usage.ConversationUsage().add(usage, attempts = 1)
        val rate = cu.cacheRate ?: 0.0
        assertTrue("cacheRate should be ~93.2%, was $rate", rate in 0.90..0.96)
    }
}
