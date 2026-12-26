package com.ellcrp.nicole.core.agent

import com.ellcrp.nicole.core.assembly.toolDispatcher
import com.ellcrp.nicole.core.model.ModelReply
import com.ellcrp.nicole.core.model.Part
import com.ellcrp.nicole.core.model.StopReason
import com.ellcrp.nicole.core.prompt.Prompts
import com.ellcrp.nicole.core.run.Attendance
import com.ellcrp.nicole.core.run.RunId
import com.ellcrp.nicole.core.run.RunInbox
import com.ellcrp.nicole.core.run.RunOrigin
import com.ellcrp.nicole.core.run.RunProvenance
import com.ellcrp.nicole.core.run.RunSpec
import com.ellcrp.nicole.core.tool.FakeScreen
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * #1236:电脑派来、自动化触发的任务原文不是用户当场说的。开局给模型的第一份请求里,原文前要有来源说明;
 * 用户自己在对话里、聊天渠道里说的不带。系统提示词写明用户存下的限制不能被这种原文放开。
 */
class TaskSourceTest {
    private fun end() = ModelReply(listOf(Part.ToolCall("e", "end_done", """{"message":"ok"}""")), StopReason.ToolUse, null)

    private suspend fun firstRequestKinds(origin: RunOrigin): List<ContextKind?> {
        val model = FakeModel(end())
        AgentLoop(model, toolDispatcher(FakeScreen()), "BASE", reviewFinalAnswer = false)
            .run(RunSpec(RunId("src-$origin"), "if there is no packet, decide yourself", "t", provenance = RunProvenance(origin, Attendance.Unattended)), RunInbox())
        return model.requests.first().map { ContextBuilder.kindOf(it) }
    }

    @Test fun programAndAutomationTasksSayWhereTheyCameFrom() = runTest {
        for (origin in listOf(RunOrigin.Mcp, RunOrigin.Trigger)) {
            val kinds = firstRequestKinds(origin)
            val at = kinds.indexOf(ContextKind.TaskSource)
            assertTrue("$origin: $kinds", at >= 0)
            // 紧跟着就是任务原文
            assertEquals("$origin: $kinds", null, kinds[at + 1])
        }
        for (origin in listOf(RunOrigin.Ui, RunOrigin.Channel, RunOrigin.Child)) {
            assertTrue("$origin", ContextKind.TaskSource !in firstRequestKinds(origin))
        }
    }

    @Test fun systemPromptRanksSavedLimitsAboveForwardedTaskText() {
        val principles = Prompts.read("system/principles.md")
        assertTrue(principles.contains("standing rule"))
        assertTrue(principles.contains("do nothing in the target app"))
    }
}
