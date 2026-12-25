package com.wangzan101.mika.chat.ui

import com.wangzan101.mika.core.agent.GoalChecklist
import com.wangzan101.mika.core.agent.QuoteMessage
import com.wangzan101.mika.core.agent.AttachedPage
import com.wangzan101.mika.core.run.record.RunEvent
import com.wangzan101.mika.ui.components.DirectionalIcon
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.wangzan101.mika.R
import com.wangzan101.mika.cap.web.KeptPage
import com.wangzan101.mika.takeover.Takeover
import com.wangzan101.mika.task.SteerNote
import com.wangzan101.mika.task.SteerState
import com.wangzan101.mika.task.unconsumed
import com.wangzan101.mika.ui.components.floatShadow
import com.wangzan101.mika.ui.theme.MikaIcons
import com.wangzan101.mika.ui.theme.MikaShapes
import com.wangzan101.mika.ui.theme.MikaTheme
import com.wangzan101.mika.ui.theme.MikaType
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.wangzan101.mika.browser.ui.SentPage
import com.wangzan101.mika.settings.ui.StatusCopy
import com.wangzan101.mika.ui.MarkdownModel
import com.wangzan101.mika.ui.MarkdownText

/** cl0udly-style thin centered divider shown for `/compact` turns instead of a verbose bubble. */
@Composable
private fun CompactedDivider(active: Boolean) {
    val c = MikaTheme.colors
    Row(
        Modifier.fillMaxWidth().padding(vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.weight(1f).height(1.dp).background(c.hair))
        Text(
            if (active) stringResource(R.string.chat_compacted_divider) + "…" else stringResource(R.string.chat_compacted_divider),
            style = DoneText,
            color = c.ink3,
            maxLines = 1,
        )
        Box(Modifier.weight(1f).height(1.dp).background(c.hair))
    }
}

/** 跳转目标行的短暂高亮:一条全宽淡色底,约 1.8 秒后渐隐。 */
@Composable
internal fun JumpHighlight(active: Boolean, reduceMotion: Boolean, content: @Composable () -> Unit) {
    val c = MikaTheme.colors
    val alpha by animateFloatAsState(if (active) 1f else 0f, if (reduceMotion) snap() else tween(260), label = "jump-highlight")
    Box(
        Modifier.fillMaxWidth()
            .background(c.accent.copy(alpha = 0.12f * alpha), MikaShapes.Card),
    ) { content() }
}

internal fun LazyListScope.exchange(
    index: Int, ex: Exchange, conversationId: String?, stage: Takeover.Stage, vm: ChatViewModel, reduceMotion: Boolean, backgroundNote: Boolean,
    openRun: (String) -> Unit,
    kept: KeptPage? = null,
    /** 从搜索或文件库跳过来时要高亮的行 key。 */
    highlightKey: String? = null,
    /** 终态后的两个新运行入口:true 从摘要断点继续,false 按原目标重新开始。 */
    recover: (Boolean) -> Unit = {},
    /** 前台回的话紧接在上一条前台回话下面(Mika 连发):左上角收小、和上一条靠近。 */
    joinedAbove: Boolean = false,
    /** 下一条前台回话紧接在这条下面。 */
    joinedBelow: Boolean = false,
) {
    // 前台的一轮:用户的话、前台回的话;不走任务那套步骤和状态卡
    if (ex.deskReply != null) {
        deskExchange(index, ex, conversationId, reduceMotion, highlightKey, joinedAbove, joinedBelow, vm, openRun)
        return
    }
    val isCompactTurn = ex.goal.startsWith("[COMPACT_USER:")
    if (isCompactTurn) {
        val active = ex.status.isActive()
        item("u$index") { CompactedDivider(active) }
        item("r$index") {
            if (ex.status is ExchangeStatus.Failed) {
                StatusCard(ex.status, stage, vm, ex.recordedRun, "r$index", conversationId = conversationId, recover = recover)
            }
        }
        return
    }
    if (ex.goal.isNotEmpty()) item("u$index") {
        JumpHighlight(highlightKey == "u$index", reduceMotion) {
            UserBubble(displayUserBubbleText(ex.goal), conversationId, key = "u$index", edited = ex.edited, editHistory = ex.editHistory, turnIndex = index)
        }
    }
    // Thought lives inside CommandGroupCard; avoid rendering a duplicate ThoughtBlocks pill outside.
    val paused = ex.status is ExchangeStatus.Paused || ex.status is ExchangeStatus.WaitingUnlock ||
        ex.status is ExchangeStatus.NeedsTakeover || ex.status is ExchangeStatus.NeedsConfirmation ||
        ex.status is ExchangeStatus.NeedsInput || ex.status is ExchangeStatus.Queued
    val active = ex.status.isActive()
    val answering = ex.status == ExchangeStatus.Working && !ex.draft.isNullOrBlank()
    // 插话:干活中作为右侧一步插进步骤里(见 [StepLine]);没在跑步骤(结束了、或在写总结)时收成紧跟
    // 用户消息下面的一条弱化小字,和前面的主对话区分主从。撤回的插话不显示。
    val steers = ex.steers.filterNot { it.state == SteerState.Withdrawn }
    val effEx = ex.withHydratedRun()
    val hasLiveTimeline = effEx.activities.any(::isCardActivity) || effEx.activities.any { it.kind == "plan" } ||
        effEx.thoughts.isNotEmpty() || effEx.stepActions.isNotEmpty()
    if (active && (!answering || hasLiveTimeline)) {
        item("s$index") { WorkBlock(effEx, steers.map { it.text }, reduceMotion, backgroundNote, vm::openConversation, openRun) }
    } else {
        steers.forEach { n ->
            item("m$index-${n.id}") {
                JumpHighlight(highlightKey == "m$index-${n.id}", reduceMotion) { SteerSupplement(n.text) }
            }
        }
        val hasWork = effEx.steps.isNotEmpty() || effEx.activities.isNotEmpty() || effEx.thoughts.isNotEmpty()
        if (!active && hasWork) {
            item("s$index") { WorkedSummary(effEx, openRun) }
        }
    }
    ex.draft?.takeIf(String::isNotBlank)?.let { draft -> item("d$index") { DraftText(draft, ex.waitingForModel) } }
    item("r$index") {
        val ctx = LocalContext.current
        val markVer by MessageMarksStore.version.collectAsState()
        val hidden = remember(conversationId, markVer, index) {
            MessageMarksStore.get(ctx, conversationId, "r$index").hidden
        }
        if (!hidden) {
            JumpHighlight(highlightKey == "r$index", reduceMotion) {
                StatusCard(ex.status, stage, vm, ex.recordedRun, "r$index", conversationId = conversationId, recover = recover)
            }
        }
    }
    // 这一轮结束后留在后台运行的那一页:还开着是绿色一行(能关),关了是一句原因
    keptPageRow(index, ex, kept, vm::closeKeptPage)
    if (ex.audios.isNotEmpty()) item("au$index") { GeneratedAudioCards(ex.audios, vm) }
    if (ex.photos.isNotEmpty()) item("p$index") {
        Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) { GeneratedPhotos(ex.photos, conversationId, 292.dp) }
    }
    if (ex.videos.isNotEmpty()) item("vi$index") { GeneratedVideoCards(ex.videos, vm) }
    if (ex.miniapps.isNotEmpty()) item("ma$index") { com.wangzan101.mika.miniapp.ui.MiniAppCards(ex.miniapps) }
    if (ex.files.isNotEmpty()) item("f$index") {
        JumpHighlight(highlightKey == "f$index", reduceMotion) { FileCards(ex.files) }
    }
    learningNotes(index, ex, vm)
}

/**
 * 插话分成两段:第一句还没交给模型的([SteerState.unconsumed])之前的,和它连同之后的。
 * 正在长出来的回答排在两段中间。
 */
internal fun steersAroundDraft(steers: List<SteerNote>): Pair<List<SteerNote>, List<SteerNote>> {
    val visible = steers.filterNot { it.state == SteerState.Withdrawn }
    val first = visible.indexOfFirst { it.state.unconsumed }.let { if (it < 0) visible.size else it }
    return visible.take(first) to visible.drop(first)
}

/**
 * 长按的 [key] 是进行中那一问一答里、模型还没取走的手机插话时给出它,菜单据此提供撤回和编辑(编辑另看 [editableSteer])。
 * 电脑追加的([SteerNote.remote])不给:编辑会把只归当前任务的话变成手机插话、可能转成下一件事;撤不撤由电脑定。
 */
internal fun withdrawableSteer(exchanges: List<Exchange>, key: String): SteerNote? = exchanges.mapIndexedNotNull { i, ex ->
    if (ex.status.isActive()) ex.steers.firstOrNull { key == "m$i-${it.id}" && it.state.unconsumed && !it.remote } else null
}.firstOrNull()

internal fun ExchangeStatus.isActive() =
    this !is ExchangeStatus.Done && this !is ExchangeStatus.Failed && this !is ExchangeStatus.Cancelled

/**
 * 用户的话:淡蓝底气泡(深字),圆角 20、右下尾角 6,最宽八成。[note] 是插话的去向。
 * 带着用户此刻的屏幕时上面是截图缩略图和「你此刻的屏幕 · App · 时刻」,附言在下面的气泡里(见 [UserMessage])。
 * 带着附件时上面是照片格子和文件卡片(见 [SentAttachments]),点开在 App 里的查看页看;写的话在下面另起一个气泡,路径那几行不显示。
 * 引用了前面的消息时最上面是引的那条(见 [SentQuote])。长按气泡弹出复制 / 引用 / 选择文字([key] 认是哪一条,见 [MessageArea])。
 * 在浏览器页上对着一页问的,最上面是「网页 · 网站」和选中的字(见 [SentPage]),页面说明那几行不显示。
 */
@Composable
internal fun UserBubble(
    text: String,
    conversationId: String?,
    note: String? = null,
    key: String = "",
    edited: Boolean = false,
    editHistory: List<String> = emptyList(),
    turnIndex: Int = -1,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val paged = remember(text) { AttachedPage.parse(text) }
    val quoted = remember(text) { QuoteMessage.parse(paged.words) }
    val attached = remember(text) { AttachmentMessage.parse(quoted.words) }
    var showEdits by remember(key, editHistory.size) { mutableStateOf(false) }
    val maxHistoryHeight = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp.dp * 0.28f
    BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 14.dp), contentAlignment = Alignment.CenterEnd) {
        val max = maxWidth * 0.8f
        Column(horizontalAlignment = Alignment.End) {
            // 改过(还没重发,或重发后留着改前版本)就标「已编辑」,有改前版本时点开看
            val hasHistory = editHistory.isNotEmpty()
            if (edited || hasHistory) {
                Text(
                    stringResource(if (showEdits && hasHistory) R.string.chat_hide_edits else R.string.chat_edited_badge),
                    Modifier
                        .padding(bottom = 3.dp, end = 4.dp)
                        .then(
                            if (hasHistory) {
                                Modifier.clickable { showEdits = !showEdits }.testTag("user-edited-history-$turnIndex")
                            } else Modifier,
                        ),
                    style = MikaType.Hint,
                    color = if (hasHistory) MikaTheme.colors.accent else MikaTheme.colors.ink3,
                )
                if (showEdits && hasHistory) {
                    val colors = MikaTheme.colors
                    Column(
                        Modifier
                            .padding(bottom = 4.dp)
                            .widthIn(max = max)
                            .heightIn(max = maxHistoryHeight)
                            .verticalScroll(rememberScrollState()),
                        horizontalAlignment = Alignment.End,
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        editHistory.forEachIndexed { idx, rawPrev ->
                            val age = editHistory.size - idx
                            val alpha = (0.72f - (age - 1) * 0.08f).coerceAtLeast(0.42f)
                            val words = EditableMessageParts.parse(rawPrev).words.ifBlank { rawPrev }
                            Box(
                                Modifier
                                    .widthIn(max = max)
                                    .background(colors.userBubble.copy(alpha = alpha), MikaShapes.UserBubble)
                                    .clip(MikaShapes.UserBubble)
                                    .clickable { copyMessage(context, words) },
                            ) {
                                Text(
                                    words,
                                    Modifier.padding(horizontal = 13.dp, vertical = 8.dp),
                                    style = BubbleText,
                                    color = colors.ink.copy(alpha = alpha),
                                )
                            }
                        }
                    }
                }
            }
            paged.page?.let { SentPage(it, max) }
            quoted.quote?.let { SentQuote(it, max) }
            if (attached.hasAttachments) {
                SentAttachments(attached, conversationId, max) { item ->
                    val id = conversationId ?: return@SentAttachments
                    scope.launch { if (!AttachFiles.openSent(context, id, item.path)) Toast.makeText(context, AttachCopy.GONE, Toast.LENGTH_SHORT).show() }
                }
            }
            if (attached.hasAttachments && attached.words.isNotEmpty()) Spacer(Modifier.size(6.dp))
            if ((!attached.hasAttachments || attached.words.isNotEmpty()) && (paged.page == null || quoted.words.isNotEmpty())) UserMessage(conversationId, attached.words.takeIf { attached.hasAttachments } ?: quoted.words, ChatThumbWidth) { words ->
                // 用户气泡是实色淡强调色 + 深字:选中的底色用稍浓一点的强调色,把手仍是强调色(画在气泡外面)
                val colors = MikaTheme.colors
                val bubble = colors.userBubble
                CompositionLocalProvider(LocalTextSelectionColors provides TextSelectionColors(colors.accent, colors.accent.copy(alpha = 0.3f))) {
                    MessageArea(
                        key, QuoteMessage.From.You, words, "selectable-user",
                        Modifier.widthIn(max = max).background(bubble, MikaShapes.UserBubble),
                        lifted = { LiftedMessage(MikaShapes.UserBubble, bubble) { UserBubbleText(words) } },
                    ) { UserBubbleText(words) }
                }
            }
            note?.let { Text(it, Modifier.padding(top = 3.dp, end = 4.dp), style = MikaType.Hint, color = MikaTheme.colors.ink3) }
            if (edited) {
                val c = MikaTheme.colors
                val onResend = LocalResendEditedTurn.current
                if (onResend != null && turnIndex >= 0) {
                    Row(
                        Modifier
                            .padding(top = 4.dp, end = 4.dp)
                            .clickable { onResend(turnIndex) }
                            .testTag("user-edited-resend-$turnIndex"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(MikaIcons.Refresh, null, Modifier.size(12.dp), tint = c.accent)
                        Text(stringResource(R.string.chat_edited_resend), style = MikaType.Hint, color = c.accent)
                    }
                }
            }
        }
    }
}

@Composable
private fun UserBubbleText(words: String) {
    Text(displayUserBubbleText(words), Modifier.padding(horizontal = 13.dp, vertical = 9.dp), style = BubbleText, color = MikaTheme.colors.ink)
}

/** 长按抬起的那条消息:[color] 底、带阴影;太长时(最高半屏)只露开头,下面裁掉。 */
@Composable
private fun LiftedMessage(shape: Shape, color: Color, content: @Composable () -> Unit) {
    Box(
        Modifier.floatShadow(MikaTheme.colors, shape).background(color, shape).clip(shape)
            .wrapContentHeight(Alignment.Top, unbounded = true),
    ) { content() }
}

/** 对话页里截图缩略图的宽。 */
private val ChatThumbWidth = 110.dp

/** 正在生成的回答:和完成后的回答一样直接排在背景上;streaming 时末尾附带 cl0udly 同款 `>_` 闪动光标。 */
@Composable
private fun DraftText(text: String, generating: Boolean) {
    Column(Modifier.padding(bottom = ReplyGap).answerPlain()) {
        MarkdownText(text, AnswerText.copy(color = MikaTheme.colors.ink), streaming = generating)
        if (generating) {
            TerminalCursorBlink(Modifier.padding(top = 4.dp).size(18.dp), color = MikaTheme.colors.accent)
        }
    }
}

/** 结束后插话收成的弱化小字:右对齐、比正文淡一点点,紧跟用户消息下面,和主回答区分主从。 */
@Composable
private fun SteerSupplement(text: String) {
    Box(
        Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 6.dp),
        contentAlignment = Alignment.CenterEnd,
    ) {
        Text(text, Modifier.padding(horizontal = 4.dp), style = SupplementText, color = MikaTheme.colors.inkSoft)
    }
}

/** 干活中插话作为「右侧插入的一步」:淡蓝胶囊、右对齐,和左边的模型步骤区分开。 */
@Composable
private fun SteerStepPill(text: String) {
    val c = MikaTheme.colors
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), horizontalArrangement = Arrangement.End) {
        Text(
            text,
            Modifier.background(c.accentSoft, SteerPillShape).clip(SteerPillShape).padding(horizontal = 12.dp, vertical = 6.dp),
            style = StepText, color = c.ink, maxLines = 2, overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Mika 的一段回答:长按弹出复制 / 引用 / 选择文字(见 [MessageArea]),复制、引用的是去掉 Markdown 符号的纯文字;
 * [modifier] 是回答的底,抬起的那张是同样的字放在白卡上。选择文字时选区的把手在单独的弹出窗口里,拖把手不会带出侧栏。
 */
@Composable
internal fun AnswerArea(key: String, answer: String, modifier: Modifier, content: @Composable () -> Unit) {
    val plain = remember(answer) { MarkdownModel.toPlainText(answer) }
    Column(Modifier.fillMaxWidth()) {
        MessageArea(
            key, QuoteMessage.From.Mika, plain, "selectable-answer", modifier,
            lifted = {
                LiftedMessage(MikaShapes.AnswerBubble, MikaTheme.colors.surface) {
                    MarkdownText(answer, AnswerText.copy(color = MikaTheme.colors.ink), Modifier.padding(horizontal = 14.dp, vertical = 12.dp), streaming = false)
                }
            },
        ) { content() }
        if (plain.isNotBlank()) {
            MessageActionBar(markdown = answer, plainText = plain, msgKey = key)
        }
    }
}

/** 同一句话下面几条回复之间的距离。 */
internal val ReplyGap = 8.dp

/**
 * Mika 回答的底:浅色下是浅灰实色,深色下是亮一级的实色;不叠透明、不加阴影。左下尾角。
 * 短的贴着字宽,长的铺满;前台回话、汇报、旧式回答都用这一种。
 */
@Composable
internal fun Modifier.answerSurface(joinedAbove: Boolean = false): Modifier =
    background(MikaTheme.colors.answer, if (joinedAbove) MikaShapes.AnswerBubbleJoined else MikaShapes.AnswerBubble)
        .padding(horizontal = 13.dp, vertical = 10.dp)

/** 回答不再套灰底:直接排在对话背景上,只留一点点左右内边距。 */
@Composable
internal fun Modifier.answerPlain(): Modifier = padding(horizontal = 2.dp, vertical = 2.dp)

internal data class HydratedRun(
    val activities: List<RunEvent.Activity>,
    val elapsedMs: Long?,
    val runId: String? = null,
)

private val hydratedRuns = mutableStateMapOf<String, HydratedRun>()

internal fun hasHydratedRun(runId: String): Boolean = hydratedRuns.containsKey(runId)

internal fun getHydratedRun(runId: String): HydratedRun? = hydratedRuns[runId]

internal fun putHydratedRuns(entries: Map<String, HydratedRun>) {
    hydratedRuns.putAll(entries)
}

internal fun Exchange.withHydratedRun(): Exchange {
    val rid = recordedRun ?: return this
    if (activities.isNotEmpty()) return this
    val h = hydratedRuns[rid] ?: return this
    if (h.activities.isEmpty() && h.elapsedMs == null) return this
    return copy(
        activities = h.activities,
        elapsedMs = elapsedMs ?: h.elapsedMs,
    )
}

internal fun isCardActivity(a: RunEvent.Activity): Boolean =
    a.kind == "thought" || a.command != null || a.kind == "browse" || a.kind == "search"

internal fun hostOfUrl(raw: String): String {
    val stripped = raw.trim()
        .removePrefix("https://")
        .removePrefix("http://")
        .substringBefore('/')
        .substringBefore('?')
        .substringBefore('#')
        .removePrefix("www.")
    return stripped.ifBlank { raw.trim() }
}

internal fun buildActivityGroupSummary(
    thoughtCount: Int,
    cmdCount: Int,
    failedCount: Int,
    browseCount: Int,
    searchCount: Int,
): String = buildString {
    if (thoughtCount > 0) append("Thought")
    if (browseCount > 0) {
        if (isNotEmpty()) append(", ")
        val first = isEmpty()
        append(
            when (browseCount) {
                1 -> if (first) "Browsed a page" else "browsed a page"
                else -> if (first) "Browsed $browseCount pages" else "browsed $browseCount pages"
            },
        )
    }
    if (searchCount > 0) {
        if (isNotEmpty()) append(", ")
        append(if (isEmpty()) "Searched the web" else "searched the web")
    }
    if (cmdCount > 0) {
        if (isNotEmpty()) append(", ")
        val first = isEmpty()
        append(
            when {
                cmdCount == 1 && failedCount == 1 -> if (first) "Ran a command, failed" else "ran a command, failed"
                cmdCount == 1 -> if (first) "Ran a command" else "ran a command"
                failedCount > 0 -> if (first) "Ran $cmdCount commands, $failedCount failed" else "ran $cmdCount commands, $failedCount failed"
                else -> if (first) "Ran $cmdCount commands" else "ran $cmdCount commands"
            },
        )
    }
    if (isEmpty()) append("Working")
}

/**
 * After completion: keeps the collapsible cl0udly `CommandGroupCard` and replaces the inline
 * vertical timeline with a single `Worked for 0:49 · 4 steps ›` row that opens `How it went`.
 */
@Composable
private fun WorkedSummary(ex: Exchange, openRun: (String) -> Unit) {
    val c = MikaTheme.colors
    val steps = remember(ex.activities, ex.steps) {
        if (ex.activities.isNotEmpty()) ex.activities.map { it.step }.distinct().size
        else ex.steps.map { it.step }.distinct().size
    }
    val elapsed = ex.elapsedMs?.let { ChatCopy.clock(it) }
    val label = if (elapsed != null) pluralStringResource(R.plurals.chat_worked_summary, steps, elapsed, steps)
        else pluralStringResource(R.plurals.chat_steps_only, steps, steps)
    val cmdActions = remember(ex.stepActions) { ex.stepActions.values.flatten().filter { it.command != null } }
    val timelineItems = remember(ex.activities) { dedupActivities(ex.activities.filter(::isCardActivity)) }
    val latestPlan = remember(ex.activities) { ex.activities.lastOrNull { it.kind == "plan" && !it.output.isNullOrBlank() } }
    val runId = ex.recordedRun
    Column(Modifier.fillMaxWidth().padding(bottom = 6.dp)) {
        if (timelineItems.isNotEmpty() || cmdActions.isNotEmpty() || ex.thoughts.isNotEmpty()) {
            CommandGroupCard(
                commands = cmdActions,
                thoughts = ex.thoughts,
                activities = timelineItems,
                active = false,
                stopped = ex.status is ExchangeStatus.Cancelled,
                runId = ex.runId,
                modifier = Modifier.padding(bottom = 4.dp),
            )
        }
        latestPlan?.let { planAct ->
            PlanCard(planAct, active = false, runId = ex.runId, modifier = Modifier.padding(bottom = 6.dp))
        }
        if (steps > 0) {
            Row(
                Modifier
                    .clip(MikaShapes.Pill)
                    .then(if (runId != null) Modifier.clickable(role = Role.Button) { openRun(runId) } else Modifier)
                    .padding(vertical = 4.dp)
                    .testTag("worked-summary"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(label, style = DoneText, color = c.ink3)
                if (runId != null) DirectionalIcon(MikaIcons.Chevron, null, Modifier.size(12.dp), tint = c.ink3)
            }
        }
    }
}

/** Mika 连发时两条回话之间的距离。 */
internal val JoinedReplyGap = 3.dp

/**
 * 第 [i] 轮前台回的话是否紧接在上一轮前台回话下面:这一轮没有用户的话,上一轮的回话画出来了,
 * 中间也没有时间线、通话线隔开。
 */
internal fun replyJoinsAbove(exchanges: List<Exchange>, i: Int, calls: CallMarks): Boolean {
    if (i <= 0 || i > exchanges.lastIndex) return false
    val ex = exchanges[i]
    val prev = exchanges[i - 1]
    if (ex.deskReply == null || ex.goal.isNotEmpty() || !deskReplyShown(ex) || !deskReplyShown(prev)) return false
    return calls.before(i).isEmpty() && timeMarkAt(exchanges, i, calls) == null
}

// ---------- 进度 ----------

/**
 * 进行中:一行状态(呼吸点 + 此刻的进展 + 用时),下面一条竖线步骤(做完的灰点、当前的蓝点;停下来等你时当前步是橙点)。
 * 在后台操作手机时最下面一行小字。
 */
@Composable
internal fun WorkBlock(
    ex: Exchange, steers: List<String>, reduceMotion: Boolean, backgroundNote: Boolean,
    openConversation: (String) -> Unit = {}, openRun: (String) -> Unit,
) {
    val c = MikaTheme.colors
    val paused = ChatCopy.paused(ex.status)
    val elapsed = rememberElapsed(ex.startedAt)
    Column(Modifier.fillMaxWidth().padding(bottom = 6.dp)) {
        if (!paused) {
            Thinking(reduceMotion)
            if (elapsed != null) {
                Text(ChatCopy.clock(elapsed), style = ClockText, color = c.ink3, modifier = Modifier.padding(top = 4.dp))
            }
        } else {
            Row(
                Modifier.fillMaxWidth().heightIn(min = 24.dp),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                BreathingDot(paused, reduceMotion)
                Text(
                    ChatCopy.progressLine(ex),
                    // 等手机座位时点这一行去占着手机的那个对话
                    Modifier.weight(1f).then(ex.seatHolder?.let { id -> Modifier.clickable(role = Role.Button) { openConversation(id) } } ?: Modifier),
                    style = NowText, color = c.ink,
                    maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
                if (elapsed != null) Text(ChatCopy.clock(elapsed), style = ClockText, color = c.ink3)
            }
        }
        ex.goals?.let { GoalChecklistRow(it, ex.runId) }
        val liveCmds = remember(ex.stepActions) { ex.stepActions.values.flatten().filter { it.command != null } }
        val liveTimeline = remember(ex.activities) { dedupActivities(ex.activities.filter(::isCardActivity)) }
        val livePlan = remember(ex.activities) { ex.activities.lastOrNull { it.kind == "plan" && !it.output.isNullOrBlank() } }
        if (liveTimeline.isNotEmpty() || liveCmds.isNotEmpty() || ex.thoughts.isNotEmpty()) {
            CommandGroupCard(
                commands = liveCmds,
                thoughts = ex.thoughts,
                activities = liveTimeline,
                active = true,
                stopped = false,
                runId = ex.runId,
                modifier = Modifier.padding(top = 6.dp, bottom = 2.dp),
            )
        }
        livePlan?.let { planAct ->
            PlanCard(planAct, active = true, runId = ex.runId, modifier = Modifier.padding(top = 4.dp, bottom = 2.dp))
        }
        // Keep only user steering pills inline; the vertical StepLine is hidden in favor of CommandGroupCard + `See how it went`.
        if (steers.isNotEmpty()) {
            Column(Modifier.padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                steers.forEach { SteerStepPill(it) }
            }
        }
        // 跑的时候就能进运行过程(页面按秒接着长);结束后收进「做了 N 步 · 查看过程」那一行
        ex.recordedRun?.let { id ->
            Row(
                Modifier.padding(top = 2.dp).clip(MikaShapes.Pill).clickable(role = Role.Button) { openRun(id) }
                    .padding(horizontal = 4.dp, vertical = 4.dp).testTag("work-view-process"),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(stringResource(R.string.chat_view_process), style = DoneText, color = c.ink3)
                DirectionalIcon(MikaIcons.Chevron, null, Modifier.size(12.dp), tint = c.ink3)
            }
        }
        if (backgroundNote) {
            Row(
                Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(MikaIcons.Eye, null, Modifier.size(15.dp), tint = c.ink3)
                Text(ChatCopy.BACKGROUND_NOTE, style = NoteText, color = c.ink3)
            }
        }
    }
}

@Composable
private fun GoalChecklistRow(goals: GoalChecklist, runId: String?) {
    val c = MikaTheme.colors
    var expanded by rememberSaveable(runId) { mutableStateOf(false) }
    Column {
        Row(
            Modifier.clickable(role = Role.Button) { expanded = !expanded }.padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(StatusCopy.goals(goals), style = NoteText, color = c.ink2)
            Icon(MikaIcons.Chevron, null, Modifier.size(16.dp).rotate(if (expanded) -90f else 90f), tint = c.ink3)
        }
        if (expanded) goals.items.forEachIndexed { i, goal ->
            Text("${if (i + 1 in goals.confirmed) "✓" else "○"}  $goal", style = NoteText, color = c.ink2)
        }
    }
}

/**
 * 可收起的思考块:一行「在想 · 箭头」;点开把模型随回复给出的思考块(运行事件里的 Thinking,按到手先后)
 * 显示成左侧竖线的正文,排在用户的话下面。
 */
@Composable
private fun ThoughtBlocks(thoughts: List<String>, runId: String?) {
    val c = MikaTheme.colors
    var expanded by rememberSaveable(runId) { mutableStateOf(false) }
    Column(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp)
            .clip(androidx.compose.foundation.shape.RoundedCornerShape(14.dp))
            .background(c.surface)
            .border(1.dp, c.hair, androidx.compose.foundation.shape.RoundedCornerShape(14.dp))
            .testTag("thought-blocks"),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .clickable(role = Role.Button) { expanded = !expanded }
                .padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text("Thought", style = DoneText, color = c.ink2, fontWeight = FontWeight.Medium)
            Icon(
                MikaIcons.Chevron,
                null,
                Modifier.size(12.dp).rotate(if (expanded) 90f else 0f),
                tint = c.ink3,
            )
        }
        if (expanded) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 12.dp, bottom = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                thoughts.forEach { text ->
                    MarkdownText(text, MikaType.Caption.copy(color = c.ink3))
                }
            }
        }
    }
}

/** 从 [startedAt] 起的用时,每秒更新;不知道开始时刻(为 0)时为 null。 */
@Composable
private fun rememberElapsed(startedAt: Long): Long? {
    if (startedAt <= 0L) return null
    val now by produceState(System.currentTimeMillis(), startedAt) {
        while (true) {
            value = System.currentTimeMillis()
            delay(1_000L - value % 1_000L)
        }
    }
    return (now - startedAt).coerceAtLeast(0L)
}

private enum class Dot { Done, Current, Paused, Dim }

/**
 * 竖线步骤。[live] 时最后一步按任务此刻的状态标蓝点或橙点;在跑时只列最近 [ChatCopy.VISIBLE_STEPS] 步,
 * 前面的收成一行,点开看全部。
 */
@Composable
private fun StepLine(steps: List<StepRow>, actions: Map<Int, List<StepAction>>, steers: List<String>, live: Boolean, paused: Boolean) {
    val c = MikaTheme.colors
    var all by rememberSaveable { mutableStateOf(!live) }
    // 哪几步点开了:按这一屏里的序号记,列表变长也不乱
    val expanded = remember { mutableStateMapOf<Int, Boolean>() }
    // 步数多到值得收起来(超过这一屏列出的最近几步)时,才给「展开/收起」的开关
    val collapsible = steps.size > ChatCopy.VISIBLE_STEPS
    val hidden = if (all) 0 else (steps.size - ChatCopy.VISIBLE_STEPS).coerceAtLeast(0)
    Column(
        Modifier.padding(top = 6.dp).fillMaxWidth().drawBehind {
            val x = StepRail.toPx()
            drawLine(c.hair, Offset(x, 0f), Offset(x, size.height), strokeWidth = 1.dp.toPx())
        },
    ) {
        // 顶部开关:折叠时「前面还有 N 步」,展开时「收起」,点一下来回切
        if (collapsible) {
            val label = if (all) stringResource(R.string.collapse) else ChatCopy.earlierSteps(hidden)
            StepItem(label, "", Dot.Dim, current = false, link = true, onClick = { all = !all })
        }
        val visible = steps.drop(hidden)
        visible.forEachIndexed { i, row ->
            val key = hidden + i
            val isLast = key == steps.lastIndex
            // 用户插话:右侧一步,插在完成的步骤和当前步之间
            if (isLast) steers.forEach { SteerStepPill(it) }
            val dot = when {
                live && isLast && paused -> Dot.Paused
                live && isLast && row.state == StepState.Run -> Dot.Current
                row.state == StepState.Dim -> Dot.Dim
                else -> Dot.Done
            }
            val open = expanded[key] == true
            val detail = actions[row.step].orEmpty()
            StepItem(
                row.text, row.subtitle, dot, current = dot == Dot.Current || dot == Dot.Paused,
                actions = detail, open = open,
                // 有具体动作才点得开:点开看这一步实际做了什么、对什么、结果如何
                onClick = if (detail.isEmpty()) null else ({ expanded[key] = !open }),
            )
        }
        // 还没有任何步骤时(刚把插话交给任务)只显示插话这一步
        if (visible.isEmpty()) steers.forEach { SteerStepPill(it) }
        // 底部「收起」:展开后步数一多,滑到最下面不用再爬回去也能收
        if (all && collapsible) {
            StepItem(stringResource(R.string.collapse), "", Dot.Dim, current = false, link = true, onClick = { all = false })
        }
    }
}

@Composable
private fun StepItem(
    text: String, subtitle: String, dot: Dot, current: Boolean, link: Boolean = false, onClick: (() -> Unit)? = null,
    actions: List<StepAction> = emptyList(), open: Boolean = false,
) {
    val c = MikaTheme.colors
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Row(
        Modifier.fillMaxWidth()
            .then(
                if (onClick != null) {
                    Modifier.clickable(onClickLabel = stringResource(if (open) R.string.collapse else R.string.chat_expand_steps), onClick = onClick)
                } else Modifier,
            )
            .heightIn(min = 28.dp).padding(vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(StepRail * 2), contentAlignment = Alignment.Center) { StepDot(dot) }
        Spacer(Modifier.width(9.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text, style = if (current) StepCurrentText else StepText,
                color = when {
                    link -> c.accent
                    current -> c.ink
                    else -> c.ink2
                },
                maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            if (subtitle.isNotEmpty()) Text(subtitle, style = MikaType.Hint, color = c.ink3, maxLines = 2, overflow = TextOverflow.Ellipsis)
            // 点开:这一步实际做的几件事;终端命令画成 `$ 命令` + 输出的小卡片,其余一件一行「做了什么 · 对什么 · 结果」
            if (open) actions.forEach { a ->
                if (a.command != null) {
                    TerminalAction(a, Modifier.padding(top = 6.dp))
                } else {
                    Text(
                        ChatCopy.actionLine(a), Modifier.padding(top = 2.dp),
                        style = MikaType.Hint, color = if (a.failed) c.bad else c.ink3, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        // 能点开的只有有动作的那些:右边一个小箭头,点开时朝下
        if (actions.isNotEmpty()) DirectionalIcon(
            MikaIcons.Chevron, null,
            Modifier.padding(start = 6.dp).size(12.dp).graphicsLayer { rotationZ = if (open) if (rtl) -90f else 90f else 0f },
            tint = c.ink3,
        )
    }
}

/** 等宽字:终端命令卡片里的 `$ 命令` 和输出。 */
private val TerminalText = MikaType.Hint.copy(fontFamily = FontFamily.Monospace)

/** cl0udly `PulsingLogo`: blinking `>_` terminal cursor rendered while generating or running commands. */
@Composable
internal fun TerminalCursorBlink(modifier: Modifier = Modifier, color: Color = MikaTheme.colors.accent) {
    val reduce = MikaTheme.reduceMotion
    val blink = if (reduce) {
        1f
    } else {
        androidx.compose.animation.core.rememberInfiniteTransition(label = "term-cursor").animateFloat(
            initialValue = 0.12f,
            targetValue = 1f,
            animationSpec = androidx.compose.animation.core.infiniteRepeatable(
                animation = androidx.compose.animation.core.tween(520),
                repeatMode = androidx.compose.animation.core.RepeatMode.Reverse,
            ),
            label = "term-blink",
        ).value
    }
    androidx.compose.foundation.Canvas(modifier) {
        val s = size.minDimension
        val w = s * 0.13f
        val p = androidx.compose.ui.graphics.Path().apply {
            moveTo(s * 0.18f, s * 0.25f)
            lineTo(s * 0.48f, s * 0.50f)
            lineTo(s * 0.18f, s * 0.75f)
        }
        drawPath(
            p,
            color,
            style = androidx.compose.ui.graphics.drawscope.Stroke(
                width = w,
                cap = androidx.compose.ui.graphics.StrokeCap.Round,
                join = androidx.compose.ui.graphics.StrokeJoin.Round,
            ),
        )
        drawLine(
            color = color.copy(alpha = blink),
            start = Offset(s * 0.58f, s * 0.78f),
            end = Offset(s * 0.86f, s * 0.78f),
            strokeWidth = w,
            cap = androidx.compose.ui.graphics.StrokeCap.Round,
        )
    }
}

/** Red warning triangle matching cl0udly's failed/cancelled command indicator. */
@Composable
private fun WarningTriangleIcon(modifier: Modifier = Modifier, color: Color = MikaTheme.colors.bad) {
    androidx.compose.foundation.Canvas(modifier) {
        val w = size.width
        val h = size.height
        val stroke = w * 0.11f
        val p = androidx.compose.ui.graphics.Path().apply {
            moveTo(w * 0.5f, h * 0.12f)
            lineTo(w * 0.90f, h * 0.86f)
            lineTo(w * 0.10f, h * 0.86f)
            close()
        }
        drawPath(
            p,
            color,
            style = androidx.compose.ui.graphics.drawscope.Stroke(
                width = stroke,
                join = androidx.compose.ui.graphics.StrokeJoin.Round,
            ),
        )
        drawLine(color, Offset(w * 0.5f, h * 0.36f), Offset(w * 0.5f, h * 0.62f), strokeWidth = stroke, cap = androidx.compose.ui.graphics.StrokeCap.Round)
        drawCircle(color, radius = stroke * 0.55f, center = Offset(w * 0.5f, h * 0.74f))
    }
}

/** Collapsible `Plan X/Y` card matching cl0udly's `todowrite` card. */
@Composable
private fun PlanCard(
    act: RunEvent.Activity,
    active: Boolean,
    runId: String?,
    modifier: Modifier = Modifier,
) {
    val c = MikaTheme.colors
    val items = remember(act.output) {
        runCatching {
            val arr = kotlinx.serialization.json.Json.parseToJsonElement(act.output.orEmpty()) as? kotlinx.serialization.json.JsonArray
            arr?.mapNotNull { el ->
                val o = el as? kotlinx.serialization.json.JsonObject ?: return@mapNotNull null
                val content = (o["content"] as? kotlinx.serialization.json.JsonPrimitive)?.content?.trim().orEmpty()
                val status = (o["status"] as? kotlinx.serialization.json.JsonPrimitive)?.content?.trim().orEmpty()
                if (content.isEmpty() || status == "cancelled") null else status to content
            }.orEmpty()
        }.getOrDefault(emptyList())
    }
    if (items.isEmpty()) return
    val done = items.count { it.first == "completed" }
    val allDone = done == items.size
    var open by rememberSaveable(runId, "plan-card") { mutableStateOf(true) }
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp)
    Column(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(c.surface)
            .border(1.dp, c.hair, shape),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .clickable(role = Role.Button) { open = !open }
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(MikaIcons.ListChecks, null, Modifier.size(18.dp), tint = c.ink3)
            Text("Plan $done/${items.size}", style = DoneText.copy(fontWeight = FontWeight.Medium, fontSize = 14.sp), color = c.ink, modifier = Modifier.weight(1f))
            Icon(MikaIcons.ChevronDown, null, Modifier.size(16.dp).rotate(if (open) 0f else -90f), tint = c.ink3)
            if (allDone || !active) {
                Icon(MikaIcons.Check, null, Modifier.size(16.dp), tint = c.ok)
            } else {
                TerminalCursorBlink(Modifier.size(14.dp), color = c.accent)
            }
        }
        if (open) {
            Column(
                Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(9.dp),
            ) {
                items.forEach { (status, text) ->
                    val completed = status == "completed"
                    Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(
                            Modifier
                                .padding(top = 2.dp)
                                .size(16.dp)
                                .clip(CircleShape)
                                .background(if (completed) c.ink3.copy(alpha = 0.7f) else Color.Transparent)
                                .border(if (completed) 0.dp else 1.5.dp, if (completed) Color.Transparent else c.ink3, CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (completed) Icon(MikaIcons.Check, null, Modifier.size(10.dp), tint = c.bg)
                        }
                        Text(
                            text,
                            style = MikaType.Caption.copy(fontSize = 13.5.sp, lineHeight = 19.sp),
                            color = if (completed) c.ink2 else c.ink,
                        )
                    }
                }
            }
        }
    }
}

/**
 * 3-level collapsible command group matching cl0udly:
 * Level 1: `Thought, ran N commands, M failed ⌄`
 * Level 2: chronological list of thoughts & commands (`$cmd` truncated + `›` + red warning triangle when failed)
 * Level 3: `$ cmd` box + dark monospace output box + green/red status dot (`● exit 0, X.Xs` / `failed`).
 */
internal fun dedupActivities(list: List<RunEvent.Activity>): List<RunEvent.Activity> {
    if (list.isEmpty()) return list
    val out = ArrayList<RunEvent.Activity>(list.size)
    val indexByCall = HashMap<String, Int>()
    for (act in list) {
        val cid = act.callId
        val prev = if (cid != null) indexByCall[cid] else null
        if (prev != null) {
            out[prev] = act
        } else {
            if (cid != null) indexByCall[cid] = out.size
            out += act
        }
    }
    return out
}

@Composable
internal fun CommandGroupCard(
    commands: List<StepAction>,
    thoughts: List<String> = emptyList(),
    activities: List<RunEvent.Activity> = emptyList(),
    active: Boolean,
    stopped: Boolean,
    runId: String?,
    modifier: Modifier = Modifier,
) {
    val c = MikaTheme.colors
    val reduce = MikaTheme.reduceMotion
    val useChrono = activities.isNotEmpty()
    val thoughtCount = if (useChrono) activities.count { it.kind == "thought" } else thoughts.count { it.isNotBlank() }
    val browseCount = if (useChrono) activities.count { it.kind == "browse" } else 0
    val searchCount = if (useChrono) activities.count { it.kind == "search" } else 0
    val cmdCount = if (useChrono) activities.count { it.command != null } else commands.size
    val failedCount = if (useChrono) activities.count { it.command != null && it.failed } else commands.count { it.failed }
    var groupOpen by rememberSaveable(runId, "cmd-group") { mutableStateOf(active) }
    val groupArrow by animateFloatAsState(
        targetValue = if (groupOpen) 0f else -90f,
        animationSpec = if (reduce) snap() else tween(260, easing = FastOutSlowInEasing),
        label = "cmd-group-arrow",
    )
    val summary = buildActivityGroupSummary(thoughtCount, cmdCount, failedCount, browseCount, searchCount)
    val expandEnter = if (reduce) fadeIn(snap()) else expandVertically(tween(280, easing = FastOutSlowInEasing)) + fadeIn(tween(220))
    val expandExit = if (reduce) fadeOut(snap()) else shrinkVertically(tween(220, easing = FastOutSlowInEasing)) + fadeOut(tween(160))
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            Modifier
                .clip(MikaShapes.Pill)
                .clickable(role = Role.Button) { groupOpen = !groupOpen }
                .padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (active) TerminalCursorBlink(Modifier.size(16.dp), color = c.accent)
            Text(summary, style = DoneText, color = c.ink2, fontWeight = FontWeight.Medium)
            Icon(
                MikaIcons.ChevronDown,
                null,
                Modifier.size(14.dp).rotate(groupArrow),
                tint = c.ink3,
            )
        }
        AnimatedVisibility(visible = groupOpen, enter = expandEnter, exit = expandExit) {
            val shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp)
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(shape)
                    .background(c.surface)
                    .border(1.dp, c.hair, shape)
                    .animateContentSize(
                        animationSpec = if (reduce) snap() else spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessMediumLow),
                    ),
            ) {
                if (useChrono) {
                    val latestCmdIdx = activities.indexOfLast { it.kind != "thought" && it.kind != "plan" }
                    activities.forEachIndexed { idx, act ->
                        if (idx > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(c.hair.copy(alpha = 0.6f)))
                        when {
                            act.kind == "thought" -> {
                                var thoughtOpen by rememberSaveable(runId, "cth-$idx") { mutableStateOf(false) }
                                val arrow by animateFloatAsState(
                                    if (thoughtOpen) 90f else 0f,
                                    if (reduce) snap() else tween(200, easing = FastOutSlowInEasing),
                                    label = "cth-arrow-$idx",
                                )
                                Column(Modifier.fillMaxWidth()) {
                                    Row(
                                        Modifier
                                            .fillMaxWidth()
                                            .clickable { thoughtOpen = !thoughtOpen }
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Text("Thought", style = DoneText.copy(fontWeight = FontWeight.Medium), color = c.ink2, modifier = Modifier.weight(1f))
                                        Icon(MikaIcons.Chevron, null, Modifier.size(12.dp).rotate(arrow), tint = c.ink3)
                                    }
                                    AnimatedVisibility(visible = thoughtOpen && !act.output.isNullOrBlank(), enter = expandEnter, exit = expandExit) {
                                        Text(
                                            act.output.orEmpty().trim(),
                                            style = MikaType.Caption.copy(lineHeight = 18.sp),
                                            color = c.ink3,
                                            modifier = Modifier.padding(start = 12.dp, end = 12.dp, bottom = 10.dp),
                                        )
                                    }
                                }
                            }
                            act.kind == "browse" || act.kind == "search" -> {
                                var itemOpen by rememberSaveable(runId, "cbr-$idx") { mutableStateOf(false) }
                                val arrow by animateFloatAsState(
                                    if (itemOpen) 90f else 0f,
                                    if (reduce) snap() else tween(200, easing = FastOutSlowInEasing),
                                    label = "cbr-arrow-$idx",
                                )
                                val isBrowse = act.kind == "browse"
                                val verb = if (isBrowse) "Opened " else "Searched "
                                val subject = if (isBrowse) hostOfUrl(act.target.orEmpty()) else act.target.orEmpty()
                                val running = active && act.effect == "running…"
                                val labelText = remember(verb, subject, c.ink, c.ink2) {
                                    buildAnnotatedString {
                                        withStyle(SpanStyle(color = c.ink2, fontWeight = FontWeight.Normal)) { append(verb) }
                                        withStyle(SpanStyle(color = c.ink, fontWeight = FontWeight.SemiBold)) { append(subject) }
                                    }
                                }
                                Column(Modifier.fillMaxWidth()) {
                                    Row(
                                        Modifier
                                            .fillMaxWidth()
                                            .clickable { itemOpen = !itemOpen }
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Text(
                                            labelText,
                                            style = DoneText,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        if (running) TerminalCursorBlink(Modifier.size(13.dp), color = c.accent)
                                        Icon(MikaIcons.Chevron, null, Modifier.size(12.dp).rotate(arrow), tint = c.ink3)
                                        Spacer(Modifier.weight(1f))
                                        if (act.failed) WarningTriangleIcon(Modifier.size(15.dp), color = c.bad)
                                    }
                                    AnimatedVisibility(visible = itemOpen, enter = expandEnter, exit = expandExit) {
                                        Column(
                                            Modifier.padding(start = 10.dp, end = 10.dp, bottom = 10.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            val out = act.output?.takeIf(String::isNotBlank)
                                            when {
                                                out != null -> Box(
                                                    Modifier
                                                        .fillMaxWidth()
                                                        .heightIn(max = 260.dp)
                                                        .clip(androidx.compose.foundation.shape.RoundedCornerShape(10.dp))
                                                        .background(if (c.isDark) Color(0xFF0A0A0C) else c.fill.copy(alpha = 0.6f))
                                                        .border(1.dp, c.hair.copy(alpha = 0.6f), androidx.compose.foundation.shape.RoundedCornerShape(10.dp))
                                                        .verticalScroll(rememberScrollState())
                                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                                                ) {
                                                    Text(out, style = TerminalText, color = if (act.failed) c.bad else c.ink2)
                                                }
                                                running -> Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                ) {
                                                    TerminalCursorBlink(Modifier.size(13.dp), color = c.accent)
                                                    Text("Running…", style = TerminalText, color = c.accent)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                            else -> {
                                val isLatestCmd = idx == latestCmdIdx
                                var cmdOpen by rememberSaveable(runId, "ccmd-$idx") { mutableStateOf(active && isLatestCmd) }
                                var userToggled by rememberSaveable(runId, "ccmd-ut-$idx") { mutableStateOf(false) }
                                // While live, shrink older windows to 1 line when a newer one arrives unless manually toggled.
                                LaunchedEffect(active, isLatestCmd) {
                                    if (active && !userToggled) cmdOpen = isLatestCmd
                                }
                                val arrow by animateFloatAsState(
                                    if (cmdOpen) 90f else 0f,
                                    if (reduce) snap() else tween(200, easing = FastOutSlowInEasing),
                                    label = "ccmd-arrow-$idx",
                                )
                                val sa = StepAction(
                                    label = act.label,
                                    target = act.target,
                                    effect = act.effect,
                                    failed = act.failed,
                                    command = act.command,
                                    output = act.output,
                                )
                                Column(Modifier.fillMaxWidth()) {
                                    Row(
                                        Modifier
                                            .fillMaxWidth()
                                            .clickable { userToggled = true; cmdOpen = !cmdOpen }
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Text(
                                            sa.command.orEmpty().replace('\n', ' '),
                                            style = TerminalText,
                                            color = c.ink,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f),
                                        )
                                        if (active && sa.effect == "running…") {
                                            TerminalCursorBlink(Modifier.size(13.dp), color = c.accent)
                                        }
                                        Icon(MikaIcons.Chevron, null, Modifier.size(12.dp).rotate(arrow), tint = c.ink3)
                                        if (sa.failed) WarningTriangleIcon(Modifier.size(15.dp), color = c.bad)
                                    }
                                    AnimatedVisibility(visible = cmdOpen, enter = expandEnter, exit = expandExit) {
                                        TerminalAction(sa, Modifier.padding(start = 10.dp, end = 10.dp, bottom = 10.dp), active = active)
                                    }
                                }
                            }
                        }
                    }
                } else {
                    var rowCount = 0
                    thoughts.filter { it.isNotBlank() }.forEachIndexed { tIdx, thought ->
                        var thoughtOpen by rememberSaveable(runId, "th-$tIdx") { mutableStateOf(false) }
                        val arrow by animateFloatAsState(
                            if (thoughtOpen) 90f else 0f,
                            if (reduce) snap() else tween(200, easing = FastOutSlowInEasing),
                            label = "th-arrow-$tIdx",
                        )
                        if (rowCount++ > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(c.hair.copy(alpha = 0.6f)))
                        Column(Modifier.fillMaxWidth()) {
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clickable { thoughtOpen = !thoughtOpen }
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text("Thought", style = DoneText.copy(fontWeight = FontWeight.Medium), color = c.ink2, modifier = Modifier.weight(1f))
                                Icon(MikaIcons.Chevron, null, Modifier.size(12.dp).rotate(arrow), tint = c.ink3)
                            }
                            AnimatedVisibility(visible = thoughtOpen, enter = expandEnter, exit = expandExit) {
                                Text(
                                    thought.trim(),
                                    style = MikaType.Caption.copy(lineHeight = 18.sp),
                                    color = c.ink3,
                                    modifier = Modifier.padding(start = 12.dp, end = 12.dp, bottom = 10.dp),
                                )
                            }
                        }
                    }
                    commands.forEachIndexed { idx, a ->
                        val isLatestCmd = idx == commands.lastIndex
                        var cmdOpen by rememberSaveable(runId, "cmd-$idx") { mutableStateOf(active && isLatestCmd) }
                        var userToggled by rememberSaveable(runId, "cmd-ut-$idx") { mutableStateOf(false) }
                        LaunchedEffect(active, isLatestCmd) {
                            if (active && !userToggled) cmdOpen = isLatestCmd
                        }
                        val arrow by animateFloatAsState(
                            if (cmdOpen) 90f else 0f,
                            if (reduce) snap() else tween(200, easing = FastOutSlowInEasing),
                            label = "cmd-arrow-$idx",
                        )
                        if (rowCount++ > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(c.hair.copy(alpha = 0.6f)))
                        Column(Modifier.fillMaxWidth()) {
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clickable { userToggled = true; cmdOpen = !cmdOpen }
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    a.command.orEmpty().replace('\n', ' '),
                                    style = TerminalText,
                                    color = c.ink,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                Icon(MikaIcons.Chevron, null, Modifier.size(12.dp).rotate(arrow), tint = c.ink3)
                                if (a.failed) WarningTriangleIcon(Modifier.size(15.dp), color = c.bad)
                            }
                            AnimatedVisibility(visible = cmdOpen, enter = expandEnter, exit = expandExit) {
                                TerminalAction(a, Modifier.padding(start = 10.dp, end = 10.dp, bottom = 10.dp), active = active)
                            }
                        }
                    }
                }
            }
        }
        if (stopped) {
            Row(
                Modifier.padding(start = 4.dp, top = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box(Modifier.size(8.dp).background(c.ink3, androidx.compose.foundation.shape.RoundedCornerShape(2.dp)))
                Text("Stopped", style = DoneText, color = c.ink3)
            }
        }
    }
}

/** cl0udly-style terminal command card: `$ command`, dark monospace output block, and exit status dot. */
@Composable
private fun TerminalAction(a: StepAction, modifier: Modifier = Modifier, active: Boolean = false) {
    val c = MikaTheme.colors
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp)
    val isRunning = active && a.effect == "running…"
    Column(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(c.surface)
            .border(1.dp, c.hair, shape)
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .clip(androidx.compose.foundation.shape.RoundedCornerShape(10.dp))
                .background(c.fill)
                .padding(horizontal = 10.dp, vertical = 7.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text("$", style = TerminalText, color = c.ink3)
            Text(a.command.orEmpty(), Modifier.weight(1f), style = TerminalText, color = c.ink)
        }
        val out = a.output?.takeIf(String::isNotBlank)
        when {
            out != null -> Box(
                Modifier
                    .fillMaxWidth()
                    .clip(androidx.compose.foundation.shape.RoundedCornerShape(10.dp))
                    .background(if (c.isDark) Color(0xFF0A0A0C) else c.fill.copy(alpha = 0.6f))
                    .border(1.dp, c.hair.copy(alpha = 0.6f), androidx.compose.foundation.shape.RoundedCornerShape(10.dp))
                    .padding(horizontal = 10.dp, vertical = 8.dp),
            ) {
                Text(out, style = TerminalText, color = if (a.failed) c.bad else c.ink2)
            }
            a.failed -> Text(ChatCopy.actionLine(a), style = TerminalText, color = c.bad)
            isRunning -> Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                TerminalCursorBlink(Modifier.size(13.dp), color = c.accent)
                Text("Running…", style = TerminalText, color = c.accent)
            }
        }
        if (a.effect != "running…") {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box(Modifier.size(6.dp).background(if (a.failed) c.bad else c.ok, CircleShape))
                val statusLabel = a.effect?.takeIf { it.startsWith("exit ") || it.startsWith("failed") || it.startsWith("done") || it == "stopped" }
                    ?: if (a.failed) "failed" else "exit 0"
                Text(
                    statusLabel,
                    style = TerminalText.copy(fontSize = 11.sp),
                    color = if (a.failed) c.bad else c.ink3,
                )
            }
        }
    }
}

/** 步骤点:6dp 实心;当前步外面一圈 3dp 的淡色光环。 */
@Composable
private fun StepDot(dot: Dot) {
    val c = MikaTheme.colors
    val (fill, ring) = when (dot) {
        Dot.Done -> c.ink3 to null
        Dot.Dim -> c.hair to null
        Dot.Current -> c.accent to c.accentSoft
        Dot.Paused -> c.warnSolid to c.warnSoft
    }
    // 底色先盖住竖线,点才是干净的
    val bg = c.bg
    Box(
        Modifier.size(12.dp).drawBehind {
            val center = Offset(size.width / 2, size.height / 2)
            if (ring != null) {
                drawCircle(bg, 6.dp.toPx(), center)
                drawCircle(ring, 6.dp.toPx(), center)
            }
            drawCircle(fill, 3.dp.toPx(), center)
        },
    )
}

/** 转圈:淡色圆环,顶上一段实色。[spinning] 为假(关了动画、停下来等你)时停在原处。 */
@Composable
internal fun Spinner(modifier: Modifier, spinning: Boolean, track: Color, head: Color) {
    val turn = if (!spinning) 0f else rememberInfiniteTransition(label = "spin").animateFloat(
        0f, 360f, infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Restart), label = "spin",
    ).value
    Box(
        modifier.graphicsLayer { rotationZ = turn }
            .border(2.dp, track, CircleShape)
            .border(
                2.dp,
                Brush.sweepGradient(0f to Color.Transparent, 0.62f to Color.Transparent, 0.63f to head, 0.88f to head, 0.89f to Color.Transparent),
                CircleShape,
            ),
    )
}

/** 干活那行「活着」的信号:一颗呼吸的小点(淡→实、微微放大);停下来等你时变橙、静止。 */
@Composable
private fun BreathingDot(paused: Boolean, reduceMotion: Boolean) {
    val c = MikaTheme.colors
    val active = !paused && !reduceMotion
    val breathe = if (active) rememberInfiniteTransition(label = "breathe").animateFloat(
        0f, 1f, infiniteRepeatable(tween(900, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "breathe",
    ).value else 1f
    val scale = if (active) 0.8f + 0.38f * breathe else 1f
    val alpha = if (active) 0.28f + 0.72f * breathe else 1f
    Box(
        Modifier.padding(top = 5.dp).size(9.dp).graphicsLayer { scaleX = scale; scaleY = scale; this.alpha = alpha }
            .background(if (paused) c.warnSolid else c.accent, CircleShape),
    )
}
