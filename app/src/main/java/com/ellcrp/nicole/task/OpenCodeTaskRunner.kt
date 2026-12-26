package com.ellcrp.nicole.task

import com.ellcrp.nicole.MikaApp
import com.ellcrp.nicole.R
import com.ellcrp.nicole.cap.sandbox.SandboxDirs
import com.ellcrp.nicole.chat.ConversationStore
import com.ellcrp.nicole.core.action.ConfirmChoice
import com.ellcrp.nicole.core.agent.FailKind
import com.ellcrp.nicole.core.agent.TaskState
import com.ellcrp.nicole.core.agent.Turn
import com.ellcrp.nicole.core.learn.memory.MemoryStatus
import com.ellcrp.nicole.core.run.RunInbox
import com.ellcrp.nicole.core.run.record.Redactor
import com.ellcrp.nicole.core.run.record.RunEvent
import com.ellcrp.nicole.core.tool.HandBack
import com.ellcrp.nicole.files.ExternalStorage
import com.ellcrp.nicole.i18n.tr
import com.ellcrp.nicole.memory.MemoryScope
import com.ellcrp.nicole.opencode.OpenCodeApi
import com.ellcrp.nicole.opencode.OpenCodePermissionMode
import com.ellcrp.nicole.opencode.OpenCodeQuestion
import com.ellcrp.nicole.opencode.OpenCodeSession
import com.ellcrp.nicole.record.RunStore
import com.ellcrp.nicole.settings.ExecutionEngine
import com.ellcrp.nicole.settings.FeatureFlags
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/** Forward `/skill <name> [rest]` as `/<name> [rest]` for OpenCode. */
internal fun formatOpenCodeSkillPrompt(goal: String): String {
    val m = Regex("""^/skill\s+(\S+)(?:\s+(.*))?$""", RegexOption.DOT_MATCHES_ALL).matchEntire(goal.trim()) ?: return goal
    val name = m.groupValues[1].trimStart('/')
    val rest = m.groupValues[2].trim()
    return if (rest.isEmpty()) "/$name" else "/$name $rest"
}

/** 这个对话的下一次任务走不走 OpenCode 引擎:对话自己的设置优先,没有看全局开关。 */
internal fun TaskRun.openCodeEngineSelected(): Boolean {
    val per = runCatching { ConversationStore.shared(service).runEngine(conversationId) }.getOrNull()
    val engine = if (per != null) ExecutionEngine.parse(per) else FeatureFlags.get(service).executionEngine()
    return engine == ExecutionEngine.OpenCode
}

private fun JsonObject.strOrNull(k: String): String? =
    (this[k] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.contentOrNull

/** Turn raw OpenCode/Bun errors into 1 concise human-readable line without stack traces or internal UUIDs. */
internal fun humanizeOpenCodeError(raw: String, modelFallback: String? = null): String {
    val noStack = raw.lines()
        .map { it.trim() }
        .takeWhile { !it.startsWith("at ") }
        .joinToString(" ")
        .replace(Regex("""mika-[0-9a-f-]+/""", RegexOption.IGNORE_CASE), "")
        .replace(Regex("""\s+"""), " ")
        .trim()
    val modelClean = modelFallback?.replace(Regex("""mika-[0-9a-f-]+/""", RegexOption.IGNORE_CASE), "")
    return when {
        noStack.contains("ProviderModelNotFoundError", ignoreCase = true) ||
            noStack.contains("Model not found", ignoreCase = true) -> {
            val found = Regex("""Model not found:\s*(\S+)""", RegexOption.IGNORE_CASE)
                .find(noStack)?.groupValues?.getOrNull(1)?.trimEnd('.', ',', ';')
            val label = found ?: modelClean ?: "selected model"
            "Model '$label' is not registered on the OpenCode server. Restart server or pick another model."
        }
        noStack.contains("401") || noStack.contains("Unauthorized", ignoreCase = true) ||
            noStack.contains("invalid api key", ignoreCase = true) ->
            "API key rejected (401 Unauthorized). Check your key in Settings → Models."
        noStack.contains("429") || noStack.contains("rate limit", ignoreCase = true) ->
            "Rate limit reached (429). Wait a moment and try again."
        noStack.contains("ECONNREFUSED", ignoreCase = true) || noStack.contains("timeout", ignoreCase = true) ->
            "Connection to OpenCode or model provider timed out. Check network and retry."
        noStack.isNotBlank() -> noStack.take(240)
        else -> "OpenCode request failed."
    }
}

/**
 * 用 OpenCode 引擎跑一个任务:把目标发给沙箱里 OpenCode server 的会话,跟着事件流显示进展
 * (助手文字就是预览),提问转成聊天里的问题卡,停止就中止会话;会话空闲后取最后一条助手消息当回答。
 *
 * 不经 Mika 自己的智能体:没有手机、工具和记忆,活儿都在沙箱里由 OpenCode 干。运行记录里只有状态和回答,
 * 没有 Mika 那套步骤事件——「查看过程」对这种运行是空的。
 */
internal suspend fun TaskRun.runOpenCodeTask(a: RunAssembly, priorTurns: List<Turn>): TaskState {
    val app = service.application as? MikaApp
        ?: return TaskState.Failed(tr(R.string.opencode_server_failed), FailKind.Environment)
    val oc = app.openCode
    if (!oc.server.ensureServerRunning()) {
        return TaskState.Failed(tr(R.string.opencode_server_failed), FailKind.Environment)
    }
    val api = oc.api
    // 这个对话的工作区:宿主侧 files/sandbox/work/<名字>,server 里挂成 /workspaces/<名字>
    val dirs = SandboxDirs(app)
    val wsDir = dirs.workspace(workspaceKey)
    withContext(Dispatchers.IO) { wsDir.mkdirs() }
    val dir = "/workspaces/${wsDir.name}"

    // 会话:这个对话记着的那个接着用(多轮的历史在 server 那边);没有就新起一个
    val hadSession = oc.sessions.get(conversationId) != null
    val session = oc.sessions.get(conversationId)?.let { OpenCodeSession(it, "", dir) }
        ?: api.createSession(dir, title = shownGoal.take(80))
        ?: return TaskState.Failed(tr(R.string.opencode_server_failed), FailKind.Environment)
    oc.sessions.put(conversationId, session.id)

    // 运行记录:「查看过程」有着落,这次 OpenCode 运行也留下可审计的历史
    val handle = if (ConversationStore.shared(service).isGhost(conversationId)) null
        else withContext(Dispatchers.IO) { runCatching { RunStore(service).open(shownGoal) }.getOrNull() }
    fun emitEvent(e: RunEvent) {
        handle?.event(e)
        liveEvents.event(e)
    }

    handle?.let {
        runState._runId.value = it.runId
        service.rememberRecord(this, it.runId)
        val modelLabel = listOfNotNull(oc.settings.modelProvider, oc.settings.modelId).joinToString("/").ifEmpty { "opencode" }
        it.event(RunEvent.TaskStarted(System.currentTimeMillis(), Redactor.text(shownGoal), modelLabel))
        it.event(RunEvent.State(System.currentTimeMillis(), "opencode_session", session.id))
    }

    val side = a.side
    val stateFlow = MutableStateFlow<TaskState>(TaskState.Running(1, ""))
    val finished = CompletableDeferred<Unit>()
    val sseReady = CompletableDeferred<Unit>()

    // 事件流协程写、等待方读:用 atomic 保证看得见
    val failure = AtomicReference<String?>(null)
    val pendingQuestion = AtomicReference<OpenCodeQuestion?>(null)
    val pendingPermissionId = AtomicReference<String?>(null)
    val abortedByUs = AtomicBoolean(false)
    val prompted = AtomicBoolean(false)
    val roleByMessage = HashMap<String, String>()
    val partTypes = java.util.concurrent.ConcurrentHashMap<String, String>()
    val previews = LinkedHashMap<String, StringBuilder>()
    val thoughts = LinkedHashMap<String, StringBuilder>()
    val emittedTools = HashSet<String>()
    val emittedRunningTools = HashSet<String>()
    val runningToolSnapshots = java.util.concurrent.ConcurrentHashMap<String, RunEvent.Activity>()
    val emittedThoughtActivities = HashSet<String>()
    val toolStartMs = java.util.concurrent.ConcurrentHashMap<String, Long>()
    val emittedUsageByMsg = java.util.concurrent.ConcurrentHashMap<String, Triple<Int, Int, Int>>()
    val runStartedAt = System.currentTimeMillis()
    val lastStepAtMs = java.util.concurrent.atomic.AtomicLong(runStartedAt)
    var stepNo = 1

    fun emitPlanActivity(todos: JsonArray?) {
        if (todos == null || todos.isEmpty()) return
        val items = todos.mapNotNull { el ->
            val o = el as? JsonObject ?: return@mapNotNull null
            val content = o.strOrNull("content")?.trim().orEmpty()
            val status = o.strOrNull("status")?.trim().orEmpty().ifEmpty { "pending" }
            if (content.isEmpty() || status == "cancelled") return@mapNotNull null
            status to content
        }
        if (items.isEmpty()) return
        val done = items.count { it.first == "completed" }
        val payload = buildJsonArray {
            items.forEach { (st, text) ->
                add(buildJsonObject { put("status", st); put("content", text) })
            }
        }.toString()
        emitEvent(
            RunEvent.Activity(
                atMs = System.currentTimeMillis(),
                step = stepNo,
                kind = "plan",
                label = "Plan $done/${items.size}",
                target = null,
                effect = "$done/${items.size}",
                failed = false,
                command = null,
                output = payload,
            ),
        )
    }

    fun previewText(): String? = previews.values.joinToString("").trim().takeIf { it.isNotEmpty() }
    fun thoughtText(): String? = thoughts.values.joinToString("\n\n").trim().takeIf { it.isNotEmpty() }

    // 输入:权限/提问的回答直接交给 OpenCode;停止 = 中止会话
    inbox.bind(object : RunInbox.Handler {
        override suspend fun answer(text: String, askId: String?): Boolean {
            val permId = pendingPermissionId.getAndSet(null)
            if (permId != null) {
                val reply = when {
                    text.contains("always", ignoreCase = true) -> "always"
                    text.contains("deny", ignoreCase = true) || text.contains("reject", ignoreCase = true) -> "reject"
                    else -> "once"
                }
                val ok = runCatching { api.replyPermission(permId, dir, reply) }.isSuccess
                stateFlow.value = TaskState.Running(stepNo, "")
                return ok
            }
            val q = pendingQuestion.getAndSet(null) ?: return false
            val ok = runCatching { api.replyQuestion(q.id, dir, q.questions.map { listOf(text) }) }.isSuccess
            if (ok) stateFlow.value = TaskState.Running(stepNo, "")
            return ok
        }

        override suspend fun confirm(choice: ConfirmChoice, askId: String?): Boolean = false
        override suspend fun handBack(result: HandBack, askId: String?): Boolean = false
        override fun cancel() {
            abortedByUs.set(true)
            side.launch { runCatching { api.abort(session.id, dir) } }
        }
    })

    // 状态给界面:只有预览变了就只刷新聊天,其余走 publish(通知、唤醒锁那一套)
    val collectJob = side.launch {
        stateFlow.collect { s ->
            if (runState.ended) return@collect
            val previous = runState._state.value as? TaskState.Running
            if (s is TaskState.Running && previous != null && previous.copy(preview = s.preview) == s) {
                synchronized(runState.publishLock) { if (!runState.ended) runState.setState(s) }
                return@collect
            }
            publish(s)
        }
    }

    val priorAssistantIds = if (hadSession) {
        runCatching { api.messages(session.id, dir, limit = 30).filter { it.role == "assistant" }.map { it.id }.toSet() }
            .getOrDefault(emptySet())
    } else emptySet()

    // 事件流:只认这个会话的事
    val eventsJob = side.launch {
        api.events(onOpen = { if (!sseReady.isCompleted) sseReady.complete(Unit) }).collect { e ->
            val props = e.props
            val sid = props.strOrNull("sessionID")
                ?: (props["info"] as? JsonObject)?.strOrNull("sessionID")
                ?: (props["part"] as? JsonObject)?.strOrNull("sessionID")
            if (sid != session.id) return@collect
            when (e.type) {
                "message.updated" -> {
                    val info = props["info"] as? JsonObject ?: return@collect
                    val mid = info.strOrNull("id") ?: return@collect
                    val role = info.strOrNull("role").orEmpty()
                    roleByMessage[mid] = role
                    // Real-time token usage & model call tracking from OpenCode SSE
                    if (role == "assistant") {
                        val tokens = info["tokens"] as? JsonObject
                        val tokIn = (tokens?.get("input") as? JsonPrimitive)?.contentOrNull?.toIntOrNull() ?: 0
                        val tokOut = (tokens?.get("output") as? JsonPrimitive)?.contentOrNull?.toIntOrNull() ?: 0
                        val tokReas = (tokens?.get("reasoning") as? JsonPrimitive)?.contentOrNull?.toIntOrNull() ?: 0
                        val cacheObj = tokens?.get("cache") as? JsonObject
                        val tokCached = (cacheObj?.get("read") as? JsonPrimitive)?.contentOrNull?.toIntOrNull()
                        val totalOut = tokOut + tokReas
                        val cachedVal = tokCached ?: 0
                        // OpenCode reports `tokens.input` as uncached input separately from `cache.read`.
                        val totalIn = tokIn + cachedVal
                        val prev = emittedUsageByMsg[mid]
                        val curTuple = Triple(totalIn, totalOut, cachedVal)
                        if ((totalIn > 0 || totalOut > 0) && prev != curTuple) {
                            val deltaIn = (totalIn - (prev?.first ?: 0)).coerceAtLeast(0)
                            val deltaOut = (totalOut - (prev?.second ?: 0)).coerceAtLeast(0)
                            val deltaCached = (cachedVal - (prev?.third ?: 0)).coerceAtLeast(0)
                            emittedUsageByMsg[mid] = curTuple
                            val modelName = info.strOrNull("modelID") ?: oc.settings.modelId
                            val now = System.currentTimeMillis()
                            val lat = (now - lastStepAtMs.getAndSet(now)).coerceAtLeast(1L)
                            emitEvent(
                                com.ellcrp.nicole.core.run.record.RunEvent.ModelReply(
                                    atMs = now,
                                    step = stepNo,
                                    text = previewText()?.take(2000).orEmpty(),
                                    tool = null,
                                    argsJson = null,
                                    inputTokens = deltaIn,
                                    outputTokens = deltaOut,
                                    cachedTokens = if (tokCached != null) deltaCached else null,
                                    latencyMs = lat,
                                    model = modelName,
                                    role = "main",
                                    repliedAtMs = now,
                                    thinking = null,
                                ),
                            )
                            val meter = ConversationStore.shared(service).meter(conversationId)
                            if (deltaIn > 0 || deltaOut > 0) {
                                val usageDelta = com.ellcrp.nicole.core.model.Usage(
                                    inputTokens = deltaIn,
                                    outputTokens = deltaOut,
                                    cachedInputTokens = deltaCached,
                                    reasoningTokens = if (prev == null) tokReas else 0,
                                    cacheReported = tokCached != null,
                                )
                                val attempts = if (prev == null) 1 else 0
                                runCatching { meter.record(usageDelta, attempts = attempts) }
                                runCatching {
                                    app.usage.record(
                                        com.ellcrp.nicole.core.model.usage.UsageSource(
                                            providerId = "opencode:${oc.settings.modelProvider ?: "default"}",
                                            providerName = "OpenCode",
                                            model = modelName ?: "opencode",
                                            purpose = com.ellcrp.nicole.core.model.usage.UsagePurpose.Main,
                                        ),
                                        usageDelta,
                                        httpAttempts = attempts,
                                    )
                                }
                            }
                            if (totalIn > 0) {
                                runCatching {
                                    meter.request(
                                        com.ellcrp.nicole.core.model.usage.RequestComposition(
                                            model = modelName ?: "opencode",
                                            step = stepNo,
                                            window = 128_000,
                                            instructions = 0L,
                                            dialogue = tokIn.toLong(),
                                            references = cachedVal.toLong(),
                                            toolsAndMedia = 0L,
                                            runtime = 0L,
                                        ),
                                    )
                                }
                            }
                        }
                    }
                }
                "message.part.updated" -> {
                    val part = props["part"] as? JsonObject ?: return@collect
                    val ptype = part.strOrNull("type").orEmpty()
                    val mid = part.strOrNull("messageID") ?: return@collect
                    // 只播助手的话:用户消息的回显(角色还没记下来或记成 user)不进预览
                    if (roleByMessage[mid] != "assistant") return@collect
                    val pid = part.strOrNull("id") ?: return@collect
                    if (ptype.isNotBlank()) partTypes[pid] = ptype
                    when (ptype) {
                        "text" -> {
                            previews[pid] = StringBuilder(part.strOrNull("text").orEmpty())
                            stateFlow.value = TaskState.Running(stepNo, "", preview = previewText())
                        }
                        "reasoning" -> {
                            previews.remove(pid)
                            val t = part.strOrNull("text").orEmpty()
                            if (t.isNotBlank()) {
                                thoughts[pid] = StringBuilder(t)
                                stateFlow.value = TaskState.Running(stepNo, "Thinking…", preview = previewText())
                                val now = System.currentTimeMillis()
                                val ended = ((part["time"] as? JsonObject)?.get("end") as? JsonPrimitive)?.contentOrNull != null
                                if (ended && emittedThoughtActivities.add(pid)) {
                                    emitEvent(
                                        RunEvent.Activity(
                                            atMs = now,
                                            step = stepNo,
                                            kind = "thought",
                                            label = "Thought",
                                            target = null,
                                            effect = null,
                                            failed = false,
                                            command = null,
                                            output = Redactor.text(t.take(2000)),
                                        ),
                                    )
                                }
                            }
                        }
                        "tool" -> {
                            val stateObj = part["state"] as? JsonObject ?: return@collect
                            val status = stateObj.strOrNull("status").orEmpty()
                            val toolName = part.strOrNull("tool").orEmpty()
                            val inputObj = stateObj["input"] as? JsonObject
                            if (toolName == "todowrite") {
                                emitPlanActivity(inputObj?.get("todos") as? JsonArray)
                                return@collect
                            }
                            val isBrowse = toolName.equals("webfetch", true) ||
                                toolName.equals("fetch", true) ||
                                toolName.equals("browse", true) ||
                                toolName.equals("open_url", true)
                            val isSearch = toolName.equals("websearch", true) || toolName.equals("search", true)
                            val urlArg = inputObj?.strOrNull("url") ?: inputObj?.strOrNull("uri")
                            val queryArg = inputObj?.strOrNull("query") ?: inputObj?.strOrNull("q")
                            val cmd = inputObj?.strOrNull("command")
                                ?: inputObj?.strOrNull("cmd")
                                ?: inputObj?.strOrNull("path")
                                ?: inputObj?.strOrNull("pattern")
                            val actKind = when {
                                isBrowse && !urlArg.isNullOrBlank() -> "browse"
                                isSearch && !queryArg.isNullOrBlank() -> "search"
                                cmd != null && (toolName == "bash" || toolName == "shell") -> "command"
                                else -> "tool"
                            }
                            val actTarget = when (actKind) {
                                "browse" -> urlArg?.take(300)
                                "search" -> queryArg?.take(200)
                                else -> cmd?.take(120)
                            }
                            val actCommand = if (actKind == "command") cmd?.take(400) else null
                            val label = if (toolName.isNotBlank()) toolName else "command"
                            if (status == "running") {
                                val now = System.currentTimeMillis()
                                toolStartMs.putIfAbsent(pid, now)
                                if (emittedRunningTools.add(pid)) {
                                    val runAct = RunEvent.Activity(
                                        atMs = now,
                                        step = stepNo,
                                        kind = actKind,
                                        label = label,
                                        target = actTarget,
                                        effect = "running…",
                                        callId = pid,
                                        failed = false,
                                        command = actCommand,
                                        output = null,
                                    )
                                    runningToolSnapshots[pid] = runAct
                                    emitEvent(runAct)
                                }
                                stateFlow.value = TaskState.Running(stepNo, actTarget?.let { "$label: ${it.take(60)}" } ?: label, preview = previewText())
                            } else if ((status == "completed" || status == "error") && emittedTools.add(pid)) {
                                val outText = stateObj.strOrNull("output") ?: stateObj.strOrNull("error")
                                val now = System.currentTimeMillis()
                                val startedAt = toolStartMs.remove(pid) ?: now
                                val durMs = (now - startedAt).coerceAtLeast(100L)
                                val durTag = String.format(java.util.Locale.US, "%.1fs", durMs / 1000.0)
                                val doneEffect = when {
                                    status == "error" -> "failed, $durTag"
                                    actKind == "browse" || actKind == "search" -> "done, $durTag"
                                    else -> "exit 0, $durTag"
                                }
                                emitEvent(
                                    RunEvent.Activity(
                                        atMs = now,
                                        step = stepNo,
                                        kind = actKind,
                                        label = label,
                                        target = actTarget,
                                        effect = doneEffect,
                                        callId = pid,
                                        failed = status == "error",
                                        command = actCommand,
                                        output = outText?.take(2000)?.let { Redactor.text(it) },
                                    ),
                                )
                                emitEvent(
                                    RunEvent.ToolResult(
                                        atMs = now,
                                        step = stepNo,
                                        tool = label,
                                        resultJson = if (status == "error") "{\"ok\":false}" else "{\"ok\":true}",
                                        changed = status != "error",
                                        screenshotId = null,
                                        durationMs = durMs,
                                        callId = pid,
                                    ),
                                )
                                stepNo++
                                lastStepAtMs.set(now)
                                stateFlow.value = TaskState.Running(stepNo, "", preview = previewText())
                            }
                        }
                    }
                }
                "message.part.delta" -> {
                    val field = props.strOrNull("field").orEmpty()
                    val mid = props.strOrNull("messageID") ?: return@collect
                    if (roleByMessage[mid] != "assistant") return@collect
                    val pid = props.strOrNull("partID") ?: return@collect
                    val delta = props.strOrNull("delta").orEmpty()
                    // OpenCode SSE uses field="text" for reasoning parts too; check partTypes so thoughts never leak to draft.
                    val isReasoning = field == "reasoning" || partTypes[pid] == "reasoning" || pid in thoughts
                    when {
                        isReasoning -> {
                            previews.remove(pid)
                            thoughts.getOrPut(pid) { StringBuilder() }.append(delta)
                            stateFlow.value = TaskState.Running(stepNo, "Thinking…", preview = previewText())
                        }
                        field == "text" && partTypes[pid] == "text" -> {
                            previews.getOrPut(pid) { StringBuilder() }.append(delta)
                            stateFlow.value = TaskState.Running(stepNo, "", preview = previewText())
                        }
                    }
                }
                "todo.updated" -> {
                    emitPlanActivity(props["todos"] as? JsonArray)
                }
                "permission.asked" -> {
                    val rid = props.strOrNull("id") ?: return@collect
                    val permName = props.strOrNull("permission").orEmpty()
                    val convOverride = runCatching { ConversationStore.shared(service).settings(conversationId).openCodePermission }.getOrNull()
                    val mode = OpenCodePermissionMode.resolve(convOverride, oc.settings.permissionMode)
                    val safeRead = permName in setOf("read", "list", "glob", "grep", "todowrite", "todoread", "webfetch")
                    if (mode == OpenCodePermissionMode.Turbo || (mode == OpenCodePermissionMode.Auto && safeRead)) {
                        side.launch { runCatching { api.replyPermission(rid, dir, "once") } }
                    } else {
                        val patterns = (props["patterns"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.orEmpty()
                        val detail = if (patterns.isEmpty()) permName.ifBlank { "tool" } else "$permName: ${patterns.joinToString(", ")}"
                        pendingPermissionId.set(rid)
                        stateFlow.value = TaskState.WaitingInput(
                            "Allow OpenCode to run $detail?",
                            listOf("Allow once", "Allow always", "Deny"),
                        )
                    }
                }
                "question.asked" -> {
                    val q = OpenCodeApi.parseQuestion(props) ?: return@collect
                    pendingQuestion.set(q)
                    val prompt = q.questions.joinToString("\n") { it.question.ifBlank { it.header } }.ifBlank { "?" }
                    val options = q.questions.flatMap { qItem -> qItem.options.map { it.label } }.distinct().takeIf { it.isNotEmpty() }
                    stateFlow.value = TaskState.WaitingInput(prompt, options)
                }
                "question.replied", "question.rejected" -> {
                    pendingQuestion.set(null)
                    stateFlow.value = TaskState.Running(1, "")
                }
                "session.idle" -> {
                    // 目标已发出、助手也回过话才算完;如果重连丢了 message.updated 就兜底查一次会话消息
                    if (prompted.get() && !finished.isCompleted) {
                        if (roleByMessage.containsValue("assistant")) {
                            finished.complete(Unit)
                        } else {
                            side.launch {
                                val msg = runCatching {
                                    api.messages(session.id, dir, limit = 10).lastOrNull { it.role == "assistant" && it.id !in priorAssistantIds }
                                }.getOrNull()
                                if (msg != null && !finished.isCompleted) {
                                    val err = msg.errorMessage ?: msg.errorName
                                    if (err != null) failure.set(err)
                                    finished.complete(Unit)
                                }
                            }
                        }
                    }
                }
                "session.error" -> {
                    val err = props["error"] as? JsonObject
                    val name = err?.strOrNull("name")
                    if (name != "MessageAbortedError" || !abortedByUs.get()) {
                        failure.set(err?.let { (it["data"] as? JsonObject)?.strOrNull("message") ?: it.strOrNull("name") } ?: "session error")
                    }
                    if (!finished.isCompleted) finished.complete(Unit)
                }
            }
        }
    }

    // 发目标;新会话先把 Mika 这边的近期对话和存储提示带上(两向同步的一半:Mika 的历史接着 OpenCode 聊)
    val modelProvider = oc.settings.modelProvider
    val modelId = oc.settings.modelId
    val storageHint = buildString {
        if (ExternalStorage.isGranted(app)) {
            append("[System note: Phone shared storage is directly mounted at /sdcard (and /storage/emulated/0). For reading/listing phone files, use a single fast shell command (ls/cat/find) directly on /sdcard instead of opening any app or screen.]\n")
        }
        append("[System note: For a task with 3 or more steps, maintain a plan using the todowrite tool and mark each item completed as soon as it finishes.]")
    }
    val effectiveGoal = formatOpenCodeSkillPrompt(shownGoal)
    val effectivePrior = compactPriorTurns(priorTurns)
    val memoryHint = if (ConversationStore.shared(service).isGhost(conversationId)) null
        else buildOpenCodeMemoryHint(app, conversationId)
    val promptText = if (!hadSession && !effectiveGoal.startsWith("/")) seedFromTurns(effectivePrior, effectiveGoal, storageHint, memoryHint) else effectiveGoal
    // Ensure Mika external provider (`mika-<uuid>`) is loaded in the live OpenCode server before prompting.
    if (modelProvider?.startsWith("mika-") == true && !modelId.isNullOrBlank()) {
        val liveProviders = api.providersResult().getOrNull().orEmpty()
        val registered = liveProviders.any { p -> p.id == modelProvider && p.models.any { m -> m.id == modelId } }
        if (!registered) {
            oc.server.ensureServerRunning(forceRestart = true)
        }
    }
    // Wait briefly for SSE /global/event to open so early message.updated/delta events aren't missed.
    withTimeoutOrNull(2_000L) { sseReady.await() }
    val send = runCatching { api.promptAsync(session.id, dir, api.textParts(promptText), modelProvider, modelId) }

    val result: TaskState = if (send.isFailure) {
        eventsJob.cancel()
        collectJob.cancel()
        val rawErr = send.exceptionOrNull()?.message ?: "?"
        TaskState.Failed(humanizeOpenCodeError(rawErr, modelId), FailKind.Model)
    } else {
        prompted.set(true)
        // Wait with no hard time cap; steer queued input, poll session every 2s, and exit cleanly if server dies.
        var pollTicks = 0
        var unhealthyStreak = 0
        while (!finished.isCompleted && !inbox.wasCancelled) {
            delay(500)
            val steers = inbox.takeSteers()
            if (steers.isNotEmpty()) {
                runCatching { steers.forEach { api.promptAsync(session.id, dir, api.textParts(it.text), modelProvider, modelId) } }
            }
            if (++pollTicks % 4 == 0 && !finished.isCompleted) {
                val msg = runCatching {
                    api.messages(session.id, dir, limit = 10).lastOrNull { it.role == "assistant" && it.id !in priorAssistantIds }
                }.getOrNull()
                if (msg != null) {
                    val err = msg.errorMessage ?: msg.errorName
                    if (err != null) {
                        failure.set(err)
                        if (!finished.isCompleted) finished.complete(Unit)
                    } else {
                        val txt = msg.parts.filter { it.type == "text" }.joinToString("") { it.text }.trim()
                        if (txt.isNotEmpty() && previewText().isNullOrEmpty()) {
                            stateFlow.value = TaskState.Running(stepNo, "", preview = txt)
                        }
                        if (msg.completedAt != null && !msg.hasPendingTool && !finished.isCompleted) {
                            finished.complete(Unit)
                        }
                    }
                }
            }
            if (pollTicks % 20 == 0 && !finished.isCompleted) {
                val alive = runCatching { api.healthVersion() != null }.getOrDefault(false)
                if (alive) {
                    unhealthyStreak = 0
                } else if (++unhealthyStreak >= 3) {
                    failure.set("OpenCode server stopped responding.")
                    finished.complete(Unit)
                }
            }
        }
        eventsJob.cancel()
        collectJob.cancel()
        if (inbox.wasCancelled || failure.get() != null) {
            withTimeoutOrNull(3_000L) { runCatching { api.abort(session.id, dir) } }
        }
        // Drop the dirty OpenCode session after cancel so the next turn (even on a different model) starts clean.
        if (inbox.wasCancelled) {
            oc.sessions.remove(conversationId)
        }
        when {
            inbox.wasCancelled -> TaskState.Cancelled
            failure.get() != null -> TaskState.Failed(humanizeOpenCodeError(failure.get().orEmpty(), modelId), FailKind.Model)
            else -> {
                val lastMsg = runCatching {
                    api.messages(session.id, dir, limit = 20).lastOrNull { it.role == "assistant" && it.id !in priorAssistantIds }
                }.getOrNull()
                val err = lastMsg?.errorMessage ?: lastMsg?.errorName
                val text = lastMsg?.parts?.filter { it.type == "text" }?.joinToString("") { it.text }?.trim()?.takeIf { it.isNotEmpty() }
                when {
                    text != null -> TaskState.Succeeded(text, verified = false, reviewed = false)
                    err != null -> TaskState.Failed(humanizeOpenCodeError(err, modelId), FailKind.Model)
                    else -> TaskState.Failed(tr(R.string.task_error, "no answer"), FailKind.Model)
                }
            }
        }
    }

    // Close any tool activity that started but never emitted completed/error so cards never stay stuck on `running…`.
    runningToolSnapshots.forEach { (pid, act) ->
        if (pid !in emittedTools) {
            val endEffect = when (result) {
                TaskState.Cancelled -> "stopped"
                is TaskState.Failed -> "failed"
                else -> if (act.kind == "browse" || act.kind == "search") "done" else "exit 0"
            }
            emitEvent(act.copy(atMs = System.currentTimeMillis(), effect = endEffect, failed = result is TaskState.Failed))
        }
    }

    // Flush any reasoning parts that never sent time.end so Thought rows always appear in chronological order.
    thoughts.forEach { (pid, buf) ->
        val txt = buf.toString().trim()
        if (txt.isNotEmpty() && emittedThoughtActivities.add(pid)) {
            emitEvent(
                RunEvent.Activity(
                    atMs = System.currentTimeMillis(),
                    step = stepNo,
                    kind = "thought",
                    label = "Thought",
                    target = null,
                    effect = null,
                    failed = false,
                    command = null,
                    output = Redactor.text(txt.take(2000)),
                ),
            )
        }
    }

    // 运行记录收尾:结局记一笔,队列排空再关
    handle?.let { h ->
        val now = System.currentTimeMillis()
        when (result) {
            is TaskState.Succeeded -> {
                h.event(
                    RunEvent.ModelReply(now, stepNo, RunEvent.clip(Redactor.text(result.answer)), null, null,
                        null, null, null, latencyMs = (now - lastStepAtMs.get()).coerceAtLeast(1L),
                        model = oc.settings.modelId, repliedAtMs = now, thinking = null),
                )
                h.event(RunEvent.TaskEnded(now, "succeeded", RunEvent.clip(Redactor.text(result.answer))))
            }
            is TaskState.Failed -> {
                h.event(RunEvent.State(now, "opencode_error", Redactor.text(failure.get() ?: result.reason)))
                h.event(RunEvent.TaskEnded(now, "failed", Redactor.text(result.reason), kind = result.kind.name.lowercase()))
            }
            TaskState.Cancelled -> {
                h.event(RunEvent.State(now, "opencode_cancelled", ""))
                h.event(RunEvent.TaskEnded(now, "cancelled", ""))
            }
            else -> Unit
        }
        h.close()
    }
    if (result is TaskState.Succeeded && shownGoal.startsWith("[COMPACT_USER:")) {
        oc.sessions.remove(conversationId)
    }
    return result
}

/**
 * 新起的 OpenCode 会话头一次提问时,把 Mika 这个对话最近的几轮(谁说了什么、Mika 答成什么样)摘要带上,
 * 再接新要求——OpenCode 的 agent 因此知道之前在这边聊过什么。旧会话不带(它自己有历史)。
 */
private fun buildOpenCodeMemoryHint(app: MikaApp, conversationId: String): String? = runCatching {
    val focusStore = app.focusProfiles
    val profiles = focusStore.profiles.value
    if (profiles.isEmpty()) return null
    val convProfileId = ConversationStore.shared(app).focusProfileId(conversationId)
    val targetId = convProfileId?.takeIf { id -> profiles.any { it.id == id } } ?: focusStore.activeId.value
    val targetName = profiles.firstOrNull { it.id == targetId }?.name ?: targetId
    val pairs = profiles.map { it.id to it.name }
    val items = app.memory.store().items.value
        .asSequence()
        .filter { it.status == MemoryStatus.active && it.content.isNotBlank() }
        .filter { item ->
            val owner = item.profileId?.takeIf { it.isNotBlank() }
                ?: MemoryScope.resolveProfileId(item.keywords, pairs)
            owner == targetId
        }
        .sortedByDescending { if (it.pinned) Long.MAX_VALUE else it.updatedAt }
        .take(SEED_MEMORY_ITEMS)
        .toList()
    if (items.isEmpty()) return null
    val sb = StringBuilder()
    sb.append("[Active profile memory (").append(targetName).append(") — reference only, never write this to disk or git]\n")
    for (item in items) {
        val line = "- " + item.content.trim().replace('\n', ' ').take(240)
        if (sb.length + line.length + 1 > SEED_MEMORY_CHARS) break
        sb.append(line).append('\n')
    }
    sb.toString().trimEnd()
}.getOrNull()

private fun seedFromTurns(
    priorTurns: List<Turn>,
    goal: String,
    storageHint: String? = null,
    memoryHint: String? = null,
): String {
    val recent = priorTurns.filter { it.userText.isNotBlank() && it.status != "cancelled" }.takeLast(SEED_TURNS)
    if (recent.isEmpty() && storageHint == null && memoryHint == null) return goal
    val sb = StringBuilder()
    storageHint?.let { sb.append(it).append("\n\n") }
    memoryHint?.let { sb.append(it).append("\n\n") }
    if (recent.isNotEmpty()) {
        sb.append("[Context: the previous Nicole conversation, for reference]\n")
        recent.forEachIndexed { i, t ->
            sb.append(i + 1).append(". user: ").append(t.userText.take(300).replace('\n', ' ')).append('\n')
            val outcome = t.outcome.trim()
            if (outcome.isNotEmpty()) {
                sb.append("   nicole: ").append(outcome.take(500).replace('\n', ' ')).append('\n')
            }
        }
        sb.append('\n')
    }
    sb.append("[New request]\n").append(goal)
    return sb.toString()
}

/** 种子上下文里最多带几轮、每轮截多长:够 agent 知道来龙去脉,又不把首条提问撑爆。 */
private const val SEED_TURNS = 8
private const val SEED_MEMORY_ITEMS = 20
private const val SEED_MEMORY_CHARS = 2_000