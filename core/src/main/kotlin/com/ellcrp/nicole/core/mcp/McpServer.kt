package com.ellcrp.nicole.core.mcp

import com.ellcrp.nicole.core.action.ActionExecutor
import com.ellcrp.nicole.core.action.ActionRecorder
import com.ellcrp.nicole.core.action.ApprovalSettings
import com.ellcrp.nicole.core.action.Origin
import com.ellcrp.nicole.core.action.execution
import com.ellcrp.nicole.core.safety.guard.OperationGuards
import com.ellcrp.nicole.core.model.Part
import com.ellcrp.nicole.core.run.record.RunEvent
import com.ellcrp.nicole.core.run.Attendance
import com.ellcrp.nicole.core.run.MemoryRunStore
import com.ellcrp.nicole.core.run.RunEventBus
import com.ellcrp.nicole.core.run.RunId
import com.ellcrp.nicole.core.run.RunOrigin
import com.ellcrp.nicole.core.run.RunPhase
import com.ellcrp.nicole.core.run.RunProvenance
import com.ellcrp.nicole.core.run.RunSpec
import com.ellcrp.nicole.core.run.RunStore
import com.ellcrp.nicole.core.run.StoredRun
import com.ellcrp.nicole.core.tool.ToolDispatcher
import java.util.UUID
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** 传输层桩实现这个接口，外部连接只能拿到 ID 和事件流。 */
fun interface McpTaskHost {
    fun submit(spec: RunSpec): McpTaskLink
}

class McpTaskLink(val id: RunId, val events: RunEventBus, val cancel: () -> Unit = {})

/** 一个无模型的会话型 Run。目录开局冻结，所有工具都经过 ActionExecutor。 */
class McpToolSession internal constructor(
    val spec: RunSpec,
    private val tools: ToolDispatcher,
    private val store: RunStore,
    approvals: ApprovalSettings,
    private val clock: () -> Long,
) {
    val events = RunEventBus()
    private val lock = Mutex()
    private var step = 0
    private var closed = false
    private val offered = tools.definitions().map { it.name }.toSet()
    private val executor = ActionExecutor(tools, OperationGuards(), null, gate = {},
        recorder = ActionRecorder(events, clock), offScreen = tools.offScreenGuard(), approvals = approvals,
        provenance = spec.provenance, autonomous = true)

    init {
        store.save(StoredRun(spec.id, spec.threadId, spec.goal, RunPhase.Running, roundInProgress = true))
        events.event(RunEvent.State(clock(), "mcp_session_started", spec.id.value))
    }

    fun tools() = tools.definitions()

    suspend fun call(name: String, argumentsJson: String): JsonObject = lock.withLock {
        if (closed) return@withLock error("session_closed")
        if (name !in offered) return@withLock error("unknown_tool")
        step++
        val outcome = executor.run(Part.ToolCall("mcp_$step", name, argumentsJson), Origin.McpTool(step))
        val content = outcome.execution().content
        events.event(RunEvent.ToolResult(clock(), step, name, content.toString(), null, null, 0, callId = "mcp_$step"))
        content
    }

    suspend fun close() = lock.withLock {
        if (closed) return@withLock
        closed = true
        store.get(spec.id)?.let { store.save(it.copy(phase = RunPhase.Ended, roundInProgress = false)) }
        events.event(RunEvent.State(clock(), "mcp_session_ended", spec.id.value))
    }

    private fun error(code: String) = buildJsonObject { put("ok", false); put("error", code) }
}

/** 本机传输桩的核心入口；真正的 socket/授权层只需映射到这三个操作。 */
class McpServer(
    private val assemble: (RunSpec) -> ToolDispatcher,
    private val tasks: McpTaskHost,
    private val store: RunStore = MemoryRunStore(),
    private val approvals: ApprovalSettings = ApprovalSettings.ASK,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    fun openToolSession(threadId: String, attendance: Attendance = Attendance.Unattended): McpToolSession {
        val spec = RunSpec(RunId(UUID.randomUUID().toString()), "MCP tool session", threadId,
            provenance = RunProvenance(RunOrigin.Mcp, attendance))
        return McpToolSession(spec, assemble(spec), store, approvals, clock)
    }

    fun submitTask(goal: String, threadId: String, attendance: Attendance = Attendance.Unattended): McpTaskLink {
        val spec = RunSpec(RunId(UUID.randomUUID().toString()), goal, threadId,
            provenance = RunProvenance(RunOrigin.Mcp, attendance))
        return tasks.submit(spec)
    }
}
