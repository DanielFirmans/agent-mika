package com.wangzan101.mika.chat.ui

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.wangzan101.mika.R
import com.wangzan101.mika.ui.MarkdownText
import com.wangzan101.mika.ui.components.DirectionalIcon
import com.wangzan101.mika.ui.components.ThinkingGlyph
import com.wangzan101.mika.ui.components.rememberThinkingFrame
import com.wangzan101.mika.ui.theme.MikaIcons
import com.wangzan101.mika.ui.theme.MikaShapes
import com.wangzan101.mika.ui.theme.MikaTheme
import com.wangzan101.mika.ui.theme.MikaType
import kotlinx.coroutines.launch

/**
 * 前台的一轮在对话里的几行(按原型):用户的话(汇报那一轮没有)、前台回的话(和别的回答一样的浅灰块,顶上可带一个工具小标签)。
 * 前台派出去的任务不在对话里画卡片,看输入框上方的进度条;要你处理时对话末尾一张问题卡;汇报带着任务导出的文件时下面一行文件卡片。
 * 行 key 与 [chatItemKeys] 一致。
 */
internal fun LazyListScope.deskExchange(
    index: Int, ex: Exchange, conversationId: String?, reduceMotion: Boolean, highlightKey: String?,
    joinedAbove: Boolean, joinedBelow: Boolean, vm: ChatViewModel,
    openRun: (String) -> Unit = {},
) {
    if (ex.goal.isNotEmpty()) item("u$index") {
        JumpHighlight(highlightKey == "u$index", reduceMotion) {
            UserBubble(displayUserBubbleText(ex.goal), conversationId, key = "u$index", edited = ex.edited, editHistory = ex.editHistory, turnIndex = index)
        }
    }
    if (ex.deskTasks.isNotEmpty()) item("dt$index") {
        val ctx = LocalContext.current
        val app = ctx.applicationContext as? com.wangzan101.mika.MikaApp
        val taskId = ex.deskTasks.first()
        val runsState = app?.taskState?.runs?.collectAsState()
        val liveRun = runsState?.value?.firstOrNull { it.conversationId == taskId }
        if (liveRun != null) {
            val acts by liveRun.activities.collectAsState()
            val liveRunId by liveRun.runId.collectAsState()
            val items = dedupActivities(acts.filter(::isCardActivity))
            if (items.isNotEmpty()) {
                CommandGroupCard(
                    commands = emptyList(),
                    activities = items,
                    active = true,
                    stopped = false,
                    runId = liveRunId,
                    modifier = Modifier.padding(bottom = 6.dp),
                )
            }
        } else {
            val hydrated = getHydratedRun(taskId) ?: ex.recordedRun?.let { getHydratedRun(it) }
            val items = remember(hydrated) {
                dedupActivities(hydrated?.activities.orEmpty().filter(::isCardActivity))
            }
            val steps = remember(hydrated) {
                hydrated?.activities.orEmpty().map { it.step }.distinct().size
            }
            val rid = hydrated?.runId ?: ex.recordedRun
            if (items.isNotEmpty() || steps > 0) {
                val c = MikaTheme.colors
                Column(Modifier.fillMaxWidth().padding(bottom = 6.dp)) {
                    if (items.isNotEmpty()) {
                        CommandGroupCard(
                            commands = emptyList(),
                            activities = items,
                            active = false,
                            stopped = false,
                            runId = rid,
                            modifier = Modifier.padding(bottom = 4.dp),
                        )
                    }
                    if (steps > 0) {
                        val elapsed = hydrated?.elapsedMs?.let { ChatCopy.clock(it) }
                        val label = if (elapsed != null) pluralStringResource(R.plurals.chat_worked_summary, steps, elapsed, steps)
                        else pluralStringResource(R.plurals.chat_steps_only, steps, steps)
                        Row(
                            Modifier
                                .clip(MikaShapes.Pill)
                                .then(if (rid != null) Modifier.clickable(role = Role.Button) { openRun(rid) } else Modifier)
                                .padding(vertical = 4.dp)
                                .testTag("worked-summary"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(label, style = DoneText, color = c.ink3)
                            if (rid != null) DirectionalIcon(MikaIcons.Chevron, null, Modifier.size(12.dp), tint = c.ink3)
                        }
                    }
                }
            }
        }
    }
    item("r$index") {
        val ctx = LocalContext.current
        val markVer by MessageMarksStore.version.collectAsState()
        val hidden = remember(conversationId, markVer, index) {
            MessageMarksStore.get(ctx, conversationId, "r$index").hidden
        }
        if (!hidden) {
            JumpHighlight(highlightKey == "r$index", reduceMotion) { DeskReply(ex, "r$index", conversationId, reduceMotion, joinedAbove, joinedBelow) }
        }
    }
    // 汇报那一行带着后台任务导出的文件(存到「下载/Mika」的),和任务卡片下面一样出文件卡片
    // 汇报那一行带着后台任务建的、写进的小应用：和任务卡片下面一样出小应用卡片和「已记进… · 撤销」
    // 汇报那一行带着后台任务这一轮生成的图和视频(记在汇报那一轮里):和普通一轮一样出照片格子、视频卡片;
    // 文件在任务子会话的工作区里,按它去读;回话正文里已经引用了的(上面已画出)不再画一遍
    val owner = ex.deskRef ?: conversationId
    val photos = ex.deskPhotos
    val videos = ex.deskVideos
    if (photos.isNotEmpty()) item("p$index") {
        Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) { GeneratedPhotos(photos, owner, 292.dp) }
    }
    if (videos.isNotEmpty()) item("vi$index") { GeneratedVideoCards(videos, vm, owner) }
    if (ex.miniapps.isNotEmpty()) item("ma$index") { com.wangzan101.mika.miniapp.ui.MiniAppCards(ex.miniapps) }
    if (ex.files.isNotEmpty()) item("f$index") {
        JumpHighlight(highlightKey == "f$index", reduceMotion) { FileCards(ex.files) }
    }
}

/**
 * 前台回的话:浅灰块,短的贴字宽、长的铺满;在想时块里三个点加「在想」,边说边长(末尾带光标);
 * 说完后回话里引用的 `/workspace/...` 图和文件(画的图、做的表)排在块下面,和任务卡片的回答一样;
 * 汇报那一轮(没有用户的话)是后台任务的结果原文,文件在那个任务子会话的工作区里,按它去读。
 * 没说出话就收尾的那一轮(只派了单)整行不画。
 */
@Composable
private fun DeskReply(ex: Exchange, key: String, conversationId: String?, reduceMotion: Boolean, joinedAbove: Boolean, joinedBelow: Boolean) {
    if (!deskReplyShown(ex)) return
    val c = MikaTheme.colors
    val text = ex.deskReply.orEmpty()
    val working = ex.status == ExchangeStatus.Working
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    Column(Modifier.fillMaxWidth().padding(bottom = if (joinedBelow) JoinedReplyGap else ReplyGap).testTag("desk-reply")) {
        ex.deskTool?.let { tool ->
            Text(
                tool, Modifier.padding(bottom = 4.dp).background(c.fill, MikaShapes.Chip).padding(horizontal = 8.dp, vertical = 1.dp),
                style = MikaType.Micro, color = c.ink3, maxLines = 1,
            )
        }
        val (cleanText, learnMode, quizzes) = remember(text, working) {
            if (!working && (text.contains("[LEARN_QUIZ]", ignoreCase = true) || text.contains("[LEARN_MODE]", ignoreCase = true))) {
                extractLearnBlocks(text)
            } else Triple(text, null, emptyList())
        }
        when {
            text.isNotBlank() && working -> MarkdownText(text, AnswerText.copy(color = c.ink), Modifier.answerPlain(), streaming = true)
            cleanText.isNotBlank() -> AnswerArea(key, cleanText, Modifier.answerPlain()) { MarkdownText(cleanText, AnswerText.copy(color = c.ink)) }
            learnMode == null && quizzes.isEmpty() && working -> Thinking(reduceMotion)
        }
        if (learnMode != null) {
            LearnModeCard(learnMode, Modifier.padding(top = 8.dp))
        }
        if (quizzes.isNotEmpty()) {
            LearnQuizDeckCard(quizzes, Modifier.padding(top = 8.dp))
        }
        if (!working && remember(text) { outputRefsParsed(text).hasAttachments }) Box(Modifier.padding(top = 6.dp)) {
            val owner = ex.deskRef ?: conversationId
            OutputRefs(text, owner) { item ->
                val id = owner ?: return@OutputRefs
                scope.launch { if (!AttachFiles.openSent(context, id, item.path)) Toast.makeText(context, AttachCopy.GONE, Toast.LENGTH_SHORT).show() }
            }
        }
        if (ex.status is ExchangeStatus.Failed) {
            Text(stringResource(R.string.desk_reply_failed), Modifier.padding(top = 2.dp), style = MikaType.Caption, color = c.ink3)
        }
    }
}

/** Optional callback provided by the host to open the waiting mini-game (Chess). */
val LocalPlayWhileWaiting = staticCompositionLocalOf<(() -> Unit)?> { null }

/** 还没开口:小云抬眼看着上面飘起的想法泡泡,旁边「在想」后面的点依次变多。 */
@Composable
internal fun Thinking(reduceMotion: Boolean) {
    val c = MikaTheme.colors
    val dots = if (reduceMotion) 1 else rememberThinkingFrame(420, enabled = true).value % 4
    val onPlay = LocalPlayWhileWaiting.current
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.answerSurface(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ThinkingGlyph(reduceMotion, Modifier.size(width = 30.dp, height = 22.dp))
            Text(stringResource(R.string.desk_thinking) + ".".repeat(dots), style = MikaType.Caption, color = c.ink3, maxLines = 1)
        }
        if (onPlay != null) {
            val nickname = rememberAssistantNickname()
            Text(
                "Play with $nickname while you wait ›",
                style = MikaType.Caption,
                color = c.ink3,
                modifier = Modifier
                    .clip(MikaShapes.Chip)
                    .clickable(onClick = onPlay)
                    .padding(horizontal = 4.dp, vertical = 4.dp),
            )
        }
    }
}

/** 前台那一行下面画的图、视频:这一轮记着的,去掉回话正文里已经以 `/workspace/...` 引用过的(那些已在回话下面画出)。 */
internal val Exchange.deskPhotos: List<com.wangzan101.mika.core.agent.GeneratedPhoto> get() = notInReply(photos, deskReply) { it.path }
internal val Exchange.deskVideos: List<com.wangzan101.mika.core.agent.GeneratedVideo> get() = notInReply(videos, deskReply) { it.path }

private fun <T> notInReply(items: List<T>, reply: String?, path: (T) -> String): List<T> {
    if (items.isEmpty() || reply.isNullOrBlank()) return items
    val refs = com.wangzan101.mika.ui.MarkdownModel.workspaceRefs(reply)
        .mapNotNull { com.wangzan101.mika.core.workspace.SandboxPaths.normalize(it) }.toSet()
    if (refs.isEmpty()) return items
    return items.filterNot { (com.wangzan101.mika.core.workspace.SandboxPaths.normalize(path(it)) ?: path(it)) in refs }
}
