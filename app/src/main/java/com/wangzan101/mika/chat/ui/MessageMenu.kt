package com.wangzan101.mika.chat.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import com.wangzan101.mika.R
import com.wangzan101.mika.core.agent.QuoteMessage
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.clearAndSetSemantics
import com.wangzan101.mika.ui.components.GlassBlurSupported
import com.wangzan101.mika.ui.components.cardSurface
import com.wangzan101.mika.ui.theme.MikaIcons
import com.wangzan101.mika.ui.theme.MikaTheme
import com.wangzan101.mika.ui.theme.MikaType
import com.wangzan101.mika.ui.theme.MikaRadius
import com.wangzan101.mika.ui.theme.MikaShapes
import com.wangzan101.mika.settings.ui.models.edit
import com.wangzan101.mika.ui.Route

/**
 * 对话页里长按的一条消息:[key] 认是哪一条(「选择文字」记的就是它),[from] 是谁说的,[text] 是复制、引用用的纯文字
 * (回答去掉了 Markdown 符号,用户的话去掉了附件、屏幕、引用那几行),[bounds] 是它在窗口里的位置和大小,[lifted] 画抬起的那一张。
 */
internal class MessageTarget(
    val key: String,
    val from: QuoteMessage.From,
    val text: String,
    val bounds: Rect,
    val lifted: @Composable () -> Unit,
)

/** 对话页给消息的长按菜单:[selecting] 是此刻处在「选择文字」里的那一条,[open] 弹出菜单。 */
internal class MessageMenuHost(val selecting: String?, val open: (MessageTarget) -> Unit)

/** 没有时(单独测某个部件)消息照旧长按就选中文字。 */
internal val LocalMessageMenu = compositionLocalOf<MessageMenuHost?> { null }

/** Callback when the user taps the Resend action under an edited user message bubble. */
internal val LocalResendEditedTurn = compositionLocalOf<((Int) -> Unit)?> { null }

/**
 * 一条消息的文字部分:长按(振一下)弹出复制 / 引用 / 选择文字的菜单;选了「选择文字」的那条换回系统的长按选中([selectTag] 标在选区上)。
 * 文字里的链接照旧点开(点击由里面的文字先处理)。文件卡片、「查看过程」不包在里面。[text] 为空时不弹菜单。
 * [modifier] 是这条消息自己的底(背景、宽度、内边距),抬起的那张按它的位置和大小摆;外边距放在外面。
 */
@Composable
internal fun MessageArea(
    key: String,
    from: QuoteMessage.From,
    text: String,
    selectTag: String,
    modifier: Modifier = Modifier,
    lifted: @Composable () -> Unit,
    content: @Composable () -> Unit,
) {
    val host = LocalMessageMenu.current
    if (host == null || host.selecting == key || text.isBlank()) {
        SelectionContainer(modifier.testTag(selectTag)) { content() }
        return
    }
    val haptic = LocalHapticFeedback.current
    val label = stringResource(R.string.chat_message_actions)
    // 在窗口里的位置和大小(不裁掉滚出列表的部分);只在回调里读,不引起重组
    val bounds = remember { mutableStateOf(Rect.Zero) }
    // 手势一直用最新的这一份(流式回答时会不停重组),不因重组重启、丢掉按到一半的长按
    val open by rememberUpdatedState({ host.open(MessageTarget(key, from, text, bounds.value, lifted)) })
    Box(
        Modifier
            .onGloballyPositioned { bounds.value = Rect(it.positionInWindow(), it.size.toSize()) }
            .then(modifier)
            .pointerInput(Unit) {
                detectTapGestures(onLongPress = {
                    // 和系统里长按一样振一下
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    open()
                })
            }
            .semantics { onLongClick(label) { open(); true } }
            .testTag("message-$key"),
    ) { content() }
}

/**
 * 长按一条消息后的菜单(和侧栏里长按对话同一个样子,见 [LongPressMenu]):那条消息抬起,下面是复制、引用、选择文字;
 * 一条已答完的回答还能「从这里分支」,用户自己的话能「从这里重新问」(见 [onBranch]、[onBranchRetry])。用户自己的话靠右,菜单也靠右。
 */
@Composable
internal fun MessageMenu(
    target: MessageTarget,
    progress: () -> Float,
    onCopy: () -> Unit,
    onQuote: () -> Unit,
    onSelect: () -> Unit,
    onDismiss: () -> Unit,
    onEdit: (() -> Unit)? = null,
    onWithdraw: (() -> Unit)? = null,
    onBranch: (() -> Unit)? = null,
    onBranchRetry: (() -> Unit)? = null,
    onSaveTask: (() -> Unit)? = null,
    onSaveChecklist: (() -> Unit)? = null,
    onKeep: (() -> Unit)? = null,
    onReminded: (() -> Unit)? = null,
) {
    var pickingRemind by remember(target.key) { mutableStateOf(false) }
    val isUser = target.from == QuoteMessage.From.You
    LongPressMenu(
        target.bounds, progress, pane = stringResource(R.string.chat_message_actions), tag = "message-menu",
        entries = if (isUser) {
            // Exact cl0udly long-press menu for user messages: Copy, Select text, Edit
            buildList {
                add(MenuEntry(stringResource(R.string.chat_copy), MikaIcons.Copy, "message-menu-copy", onClick = onCopy))
                add(MenuEntry(stringResource(R.string.chat_select_text), MikaIcons.SelectText, "message-menu-select", onClick = onSelect))
                onEdit?.let { add(MenuEntry(stringResource(R.string.chat_edit_message), MikaIcons.Edit, "message-menu-edit", onClick = it)) }
            }
        } else if (pickingRemind) {
            buildList {
                onKeep?.let { add(MenuEntry("Keep (Save note)", MikaIcons.Book, "message-menu-keep", onClick = it)) }
                onReminded?.let { add(MenuEntry("Reminded (Save task)", MikaIcons.ListChecks, "message-menu-reminded", onClick = it)) }
                add(MenuEntry("‹ Back", MikaIcons.Back, "message-menu-remind-back", onClick = { pickingRemind = false }))
            }
        } else {
            buildList {
                add(MenuEntry(stringResource(R.string.chat_copy), MikaIcons.Copy, "message-menu-copy", onClick = onCopy))
                add(MenuEntry(stringResource(R.string.chat_quote), MikaIcons.Quote, "message-menu-quote", onClick = onQuote))
                add(MenuEntry(stringResource(R.string.chat_select_text), MikaIcons.SelectText, "message-menu-select", onClick = onSelect))
                onSaveChecklist?.let { add(MenuEntry(stringResource(R.string.checklist_save_reply), MikaIcons.ListChecks, "message-menu-checklist", onClick = it)) }
                onSaveTask?.let { add(MenuEntry(stringResource(R.string.saved_task_save), MikaIcons.Star, "message-menu-save-task", onClick = it)) }
                onBranch?.let { add(MenuEntry(stringResource(R.string.chat_branch), MikaIcons.Route, "message-menu-branch", onClick = it)) }
                if (onKeep != null || onReminded != null) {
                    add(MenuEntry("Keep / Reminded ›", MikaIcons.Book, "message-menu-keep-reminded", onClick = { pickingRemind = true }))
                }
                onBranchRetry?.let { add(MenuEntry(stringResource(R.string.chat_branch_retry), MikaIcons.Route, "message-menu-branch-retry", onClick = it)) }
                onEdit?.let { add(MenuEntry(stringResource(R.string.chat_edit_message), MikaIcons.Edit, "message-menu-edit", onClick = it)) }
                onWithdraw?.let { add(MenuEntry(stringResource(R.string.chat_withdraw_message), MikaIcons.Close, "message-menu-withdraw", onClick = it)) }
            }
        },
        onDismiss = onDismiss,
        alignEnd = isUser,
        showPanel = isUser,
        lifted = target.lifted,
    )
}

/** System TextToSpeech toggle matching cl0udly's Speaker helper (always works even with no voice model configured). */
internal object ReplySpeaker {
    private var tts: android.speech.tts.TextToSpeech? = null
    private var ready = false
    @Volatile var speaking = false
        private set

    fun toggle(context: Context, text: String) {
        if (speaking) {
            runCatching { tts?.stop() }
            speaking = false
            return
        }
        val clean = text.replace(Regex("[`*#>_]"), " ").trim()
        if (clean.isEmpty()) return
        val go = {
            runCatching {
                tts?.speak(clean, android.speech.tts.TextToSpeech.QUEUE_FLUSH, null, "mika-reply")
                speaking = true
            }
        }
        if (ready && tts != null) {
            go()
        } else {
            tts = android.speech.tts.TextToSpeech(context.applicationContext) { st ->
                if (st == android.speech.tts.TextToSpeech.SUCCESS) {
                    ready = true
                    tts?.setOnUtteranceProgressListener(object : android.speech.tts.UtteranceProgressListener() {
                        override fun onStart(id: String?) {}
                        override fun onDone(id: String?) { speaking = false }
                        @Deprecated("api") override fun onError(id: String?) { speaking = false }
                    })
                    go()
                }
            }
        }
    }
}

/** cl0udly-style horizontal action bar rendered below each assistant reply: Copy · Share · Sound · ⋮ (large cl0udly menu). */
@Composable
internal fun MessageActionBar(
    markdown: String,
    plainText: String,
    msgKey: String = "",
    modifier: Modifier = Modifier,
) {
    val c = MikaTheme.colors
    val context = androidx.compose.ui.platform.LocalContext.current
    val app = context.applicationContext as? com.wangzan101.mika.MikaApp
    val host = LocalSlashHost.current
    val scope = rememberCoroutineScope()
    var moreOpen by remember { mutableStateOf(false) }
    var remindSub by remember { mutableStateOf(false) }
    var showSelect by remember { mutableStateOf(false) }
    val chatUi = app?.chat?.ui?.collectAsState()?.value
    val ocSelection = app?.openCode?.settings?.modelSelection?.collectAsState()?.value
    val cid = chatUi?.conversationId
    val markVer by MessageMarksStore.version.collectAsState()
    val turnIdx = remember(msgKey) { msgKey.removePrefix("r").toIntOrNull() }
    val turnExchange = remember(chatUi, turnIdx, moreOpen) {
        if (turnIdx != null) chatUi?.exchanges?.getOrNull(turnIdx) else null
    }
    val currentActiveModel = remember(chatUi, ocSelection, cid) {
        val oc = ocSelection?.second
        val isOc = app?.let {
            val per = cid?.let { id -> com.wangzan101.mika.chat.ConversationStore.shared(context).runEngine(id) }
            val eng = if (per != null) com.wangzan101.mika.settings.ExecutionEngine.parse(per)
            else com.wangzan101.mika.settings.FeatureFlags.get(context).executionEngine()
            eng == com.wangzan101.mika.settings.ExecutionEngine.OpenCode
        } == true
        if (isOc && !oc.isNullOrBlank()) oc else chatUi?.mainModel?.rawLabel ?: chatUi?.mainModel?.globalRawLabel
    }
    // Persist each reply's original timestamp & model name once so switching models never rewrites older headers.
    LaunchedEffect(cid, msgKey) {
        if (!cid.isNullOrBlank() && msgKey.isNotBlank()) {
            val origAt = turnExchange?.atMs?.takeIf { it > 0L }
                ?: turnExchange?.startedAt?.takeIf { it > 0L }
                ?: System.currentTimeMillis()
            MessageMarksStore.ensureMeta(context, cid, msgKey, origAt, currentActiveModel)
        }
    }
    val meta = remember(cid, msgKey, markVer, moreOpen) { MessageMarksStore.get(context, cid, msgKey) }
    val headerTime = remember(meta.atMs, turnExchange?.atMs) {
        val ms = meta.atMs.takeIf { it > 0L } ?: turnExchange?.atMs?.takeIf { it > 0L } ?: System.currentTimeMillis()
        val time = java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(java.util.Date(ms))
        val today = java.util.Calendar.getInstance()
        val day = java.util.Calendar.getInstance().apply { timeInMillis = ms }
        val sameDay = today.get(java.util.Calendar.YEAR) == day.get(java.util.Calendar.YEAR) &&
            today.get(java.util.Calendar.DAY_OF_YEAR) == day.get(java.util.Calendar.DAY_OF_YEAR)
        if (sameDay) "Today, $time"
        else java.text.SimpleDateFormat("d MMM, HH:mm", java.util.Locale.getDefault()).format(java.util.Date(ms))
    }
    val modelLabel = meta.model?.takeIf { it.isNotBlank() } ?: currentActiveModel
    val shareText = {
        runCatching {
            val intent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(android.content.Intent.EXTRA_TEXT, markdown)
            }
            context.startActivity(android.content.Intent.createChooser(intent, "Share"))
        }
    }
    val panelBg = if (c.isDark) androidx.compose.ui.graphics.Color(0xFF141518) else c.surface
    val panelEdge = if (c.isDark) androidx.compose.ui.graphics.Color.White.copy(alpha = 0.12f) else c.hair

    Row(
        modifier.padding(top = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(4.dp),
    ) {
        ActionBarIcon(MikaIcons.Copy, "Copy") { copyMessage(context, plainText) }
        ActionBarIcon(MikaIcons.Share, "Share") { shareText() }
        ActionBarIcon(MikaIcons.Sound, "Read aloud") { ReplySpeaker.toggle(context, plainText) }
        Box {
            ActionBarIcon(MikaIcons.MoreVertical, "More") { remindSub = false; moreOpen = true }
            androidx.compose.material3.DropdownMenu(
                expanded = moreOpen,
                onDismissRequest = { moreOpen = false },
                shape = RoundedCornerShape(18.dp),
                containerColor = panelBg,
                tonalElevation = 0.dp,
                shadowElevation = 14.dp,
                border = androidx.compose.foundation.BorderStroke(0.9.dp, panelEdge),
                modifier = Modifier.widthIn(min = 240.dp, max = 280.dp),
            ) {
                androidx.compose.foundation.layout.Column(Modifier.padding(horizontal = 6.dp, vertical = 4.dp)) {
                    // Header: original timestamp + original model name
                    androidx.compose.foundation.layout.Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp)) {
                        Text(headerTime, fontSize = androidx.compose.ui.unit.TextUnit(13f, androidx.compose.ui.unit.TextUnitType.Sp), color = c.ink3)
                        if (!modelLabel.isNullOrBlank()) {
                            Text(modelLabel, fontSize = androidx.compose.ui.unit.TextUnit(13f, androidx.compose.ui.unit.TextUnitType.Sp), color = c.ink3, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    Box(Modifier.fillMaxWidth().padding(horizontal = 8.dp).padding(bottom = 4.dp).height(0.8.dp).background(panelEdge))

                    if (remindSub) {
                        val isKept = !meta.keepId.isNullOrBlank()
                        val isRem = !meta.remindedId.isNullOrBlank()
                        MsgMenuRow(if (isKept) "Unkeep (Remove note)" else "Keep (Save note)", MikaIcons.Book, tint = if (isKept) c.accent else null) {
                            moreOpen = false
                            if (isKept) {
                                app?.remind?.delete(meta.keepId!!)
                                MessageMarksStore.update(context, cid, msgKey) { it.copy(keepId = null) }
                                Toast.makeText(context, "Removed from Keep", Toast.LENGTH_SHORT).show()
                            } else {
                                val created = app?.remind?.add(com.wangzan101.mika.obsidian.RemindKind.Keep, markdown)
                                if (created != null) {
                                    MessageMarksStore.update(context, cid, msgKey) { it.copy(keepId = created.id) }
                                }
                                Toast.makeText(context, "Saved to Keep", Toast.LENGTH_SHORT).show()
                            }
                        }
                        MsgMenuRow(if (isRem) "Remove from Reminded" else "Reminded (Save task)", MikaIcons.ListChecks, tint = if (isRem) c.accent else null) {
                            moreOpen = false
                            if (isRem) {
                                app?.remind?.delete(meta.remindedId!!)
                                MessageMarksStore.update(context, cid, msgKey) { it.copy(remindedId = null) }
                                Toast.makeText(context, "Removed from Reminded", Toast.LENGTH_SHORT).show()
                            } else {
                                val created = app?.remind?.add(com.wangzan101.mika.obsidian.RemindKind.Reminded, markdown)
                                if (created != null) {
                                    MessageMarksStore.update(context, cid, msgKey) { it.copy(remindedId = created.id) }
                                }
                                Toast.makeText(context, "Saved to Reminded", Toast.LENGTH_SHORT).show()
                            }
                        }
                        Box(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp).height(0.8.dp).background(panelEdge))
                        MsgMenuRow("‹ Back", MikaIcons.Back) { remindSub = false }
                    } else {
                        val isPinnedChapter = !meta.chapterTitle.isNullOrBlank()
                        val isSavedMemory = !meta.memoryId.isNullOrBlank()
                        MsgMenuRow("Copy", MikaIcons.Copy) { moreOpen = false; copyMessage(context, plainText) }
                        MsgMenuRow("Copy as Markdown", MikaIcons.Code) { moreOpen = false; copyMessage(context, markdown) }
                        MsgMenuRow("Select text", MikaIcons.SelectText) { moreOpen = false; showSelect = true }
                        MsgMenuRow("Attach as context", MikaIcons.MenuLeft) {
                            moreOpen = false
                            app?.chat?.quote(QuoteMessage.From.Mika, plainText.take(400))
                        }
                        MsgMenuRow(if (isPinnedChapter) "Remove chapter" else "Pin as chapter", MikaIcons.Pin, tint = if (isPinnedChapter) c.accent else null) {
                            moreOpen = false
                            if (isPinnedChapter) {
                                MessageMarksStore.update(context, cid, msgKey) { it.copy(chapterTitle = null) }
                                Toast.makeText(context, "Chapter removed", Toast.LENGTH_SHORT).show()
                            } else {
                                val chTitle = plainText.lineSequence().firstOrNull { it.isNotBlank() }?.take(60) ?: "Chapter"
                                MessageMarksStore.update(context, cid, msgKey) { it.copy(chapterTitle = chTitle) }
                                Toast.makeText(context, "Pinned as chapter", Toast.LENGTH_SHORT).show()
                            }
                        }
                        MsgMenuRow("Retry", MikaIcons.Refresh) {
                            moreOpen = false
                            val goal = turnExchange?.goal?.takeIf { it.isNotBlank() }
                                ?: app?.chat?.ui?.value?.exchanges?.lastOrNull { it.goal.isNotBlank() }?.goal
                            host.sendPrompt(goal ?: "Ulangi jawaban terakhir dengan lebih jelas.")
                        }
                        MsgMenuRow("Retry deeper thinking", MikaIcons.Snowflake) {
                            moreOpen = false
                            val goal = turnExchange?.goal?.takeIf { it.isNotBlank() }
                                ?: app?.chat?.ui?.value?.exchanges?.lastOrNull { it.goal.isNotBlank() }?.goal
                            host.sendPrompt("${goal ?: "Ulangi jawaban terakhir"}\n\n(Pikirkan lebih mendalam dan jelaskan langkah demi langkah.)")
                        }
                        MsgMenuRow("Undo from here", MikaIcons.Undo) {
                            moreOpen = false
                            val goal = turnExchange?.goal?.takeIf { it.isNotBlank() }
                                ?: app?.chat?.ui?.value?.exchanges?.lastOrNull { it.goal.isNotBlank() }?.goal
                            if (!goal.isNullOrBlank()) app?.chat?.input(displayUserBubbleText(goal))
                            if (!cid.isNullOrBlank() && msgKey.isNotBlank()) {
                                MessageMarksStore.update(context, cid, msgKey) { it.copy(hidden = true) }
                            }
                            Toast.makeText(context, "Restored prompt to composer", Toast.LENGTH_SHORT).show()
                        }
                        MsgMenuRow("Fork from here", MikaIcons.Branch) {
                            moreOpen = false
                            val vm = app?.chat
                            val exactTurn = vm?.branchTurn(msgKey) ?: turnIdx
                            if (vm != null && exactTurn != null && exactTurn >= 0) {
                                scope.launch {
                                    val forked = vm.branchFrom(exactTurn)
                                    if (forked != null) {
                                        vm.openConversation(forked)
                                        Toast.makeText(context, "Forked from this message", Toast.LENGTH_SHORT).show()
                                    } else {
                                        Toast.makeText(context, "Could not fork from this message", Toast.LENGTH_SHORT).show()
                                    }
                                }
                            }
                        }
                        MsgMenuRow("Keep / Reminded ›", MikaIcons.Book) { remindSub = true }
                        MsgMenuRow(if (isSavedMemory) "Unsave from Memory" else "Save to Memory", MikaIcons.Spark, tint = if (isSavedMemory) c.accent else null) {
                            moreOpen = false
                            if (isSavedMemory) {
                                val res = app?.memory?.store()?.forget(meta.memoryId!!)
                                MessageMarksStore.update(context, cid, msgKey) { it.copy(memoryId = null) }
                                Toast.makeText(
                                    context,
                                    if (res?.isSuccess == true) "Removed from Memory" else "Removed link from message",
                                    Toast.LENGTH_SHORT,
                                ).show()
                            } else {
                                val cleanText = plainText.replace(Regex("\\s+"), " ").trim()
                                    .take(com.wangzan101.mika.core.learn.memory.MemoryStore.MAX_CONTENT)
                                val scopeTag = cid?.let {
                                    com.wangzan101.mika.memory.MemoryScope.parse(
                                        com.wangzan101.mika.chat.ConversationStore.shared(context).settings(it).memoryScope,
                                    )
                                } ?: com.wangzan101.mika.memory.MemoryScope.Global
                                val res = app?.memory?.store()?.add(
                                    kind = com.wangzan101.mika.core.learn.memory.MemoryKind.fact,
                                    content = cleanText,
                                    keywords = com.wangzan101.mika.memory.MemoryScope.withScope(emptyList(), scopeTag),
                                    source = com.wangzan101.mika.core.learn.memory.MemorySource("manual", atMs = System.currentTimeMillis()),
                                )
                                val savedId = res?.getOrNull()?.item?.id
                                if (savedId != null) {
                                    MessageMarksStore.update(context, cid, msgKey) { it.copy(memoryId = savedId) }
                                    Toast.makeText(context, "Saved to Memory", Toast.LENGTH_SHORT).show()
                                } else {
                                    val reason = res?.exceptionOrNull()?.message ?: "Could not save"
                                    Toast.makeText(context, "Memory not saved: $reason", Toast.LENGTH_SHORT).show()
                                }
                            }
                        }
                        MsgMenuRow("Share", MikaIcons.Share) { moreOpen = false; shareText() }
                        MsgMenuRow("Delete message", MikaIcons.Trash, tint = c.bad) {
                            moreOpen = false
                            MessageMarksStore.update(context, cid, msgKey) { it.copy(hidden = true) }
                            Toast.makeText(context, "Message removed", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            }
        }
    }
    if (showSelect) {
        SelectTextSheet(plainText, onDismiss = { showSelect = false })
    }
}

@Composable
private fun MsgMenuRow(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    tint: androidx.compose.ui.graphics.Color? = null,
    onClick: () -> Unit,
) {
    val c = MikaTheme.colors
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(14.dp),
    ) {
        Icon(icon, null, Modifier.size(19.dp), tint = tint ?: c.ink2)
        Text(label, fontSize = androidx.compose.ui.unit.TextUnit(15f, androidx.compose.ui.unit.TextUnitType.Sp), color = tint ?: c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun ActionBarIcon(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit,
) {
    val c = MikaTheme.colors
    Box(
        Modifier
            .size(34.dp)
            .clip(CircleShape)
            .clickable(role = Role.Button, onClickLabel = label, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, label, Modifier.size(18.dp), tint = c.ink3)
    }
}

/** 菜单开着时后面那层:安卓 12 起按出现的进度模糊([MenuBlur]),无障碍也只读菜单。菜单没开时什么也不加。 */
internal fun Modifier.behindMenu(open: Boolean, progress: () -> Float): Modifier =
    if (!open) this else this
        .then(
            if (GlassBlurSupported) Modifier.graphicsLayer {
                val r = MenuBlur.toPx() * progress()
                renderEffect = if (r >= 0.5f) BlurEffect(r, r, TileMode.Clamp) else null
            } else Modifier,
        )
        .clearAndSetSemantics {}

/** 把消息的纯文字放进剪贴板,提示一句「已复制」。 */
internal fun copyMessage(context: Context, text: String) {
    context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Mika", text))
    Toast.makeText(context, context.getString(R.string.chat_copied), Toast.LENGTH_SHORT).show()
}

/** 引用怎么念给读屏:「引用 Mika:……」「引用你的话:……」。 */
@Composable
private fun quoteDescription(q: QuoteMessage.Quote): String =
    stringResource(if (q.from == QuoteMessage.From.Mika) R.string.chat_quoting_mika else R.string.chat_quoting_you, q.text)

/** 输入框上方待发的引用:左边一道竖线,引的内容最多两行,右边 × 去掉。 */
@Composable
internal fun QuoteChip(quote: QuoteMessage.Quote, onRemove: () -> Unit, modifier: Modifier = Modifier) {
    val c = MikaTheme.colors
    val remove = stringResource(R.string.chat_quote_remove)
    val said = quoteDescription(quote)
    Row(
        modifier.fillMaxWidth().testTag("quote-chip").cardSurface(c, QuoteShape).padding(start = 12.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(3.dp).height(30.dp).background(c.accent, CircleShape))
        Text(
            quote.text, Modifier.weight(1f).padding(start = 10.dp).semantics { contentDescription = said },
            style = MikaType.Caption, color = c.ink2, maxLines = 2, overflow = TextOverflow.Ellipsis,
        )
        Box(
            Modifier.size(40.dp).clip(CircleShape)
                .clickable(role = Role.Button, onClickLabel = remove, onClick = onRemove)
                .semantics { contentDescription = remove }
                .testTag("quote-remove"),
            contentAlignment = Alignment.Center,
        ) {
            Icon(MikaIcons.Close, null, Modifier.size(14.dp), tint = c.ink3)
        }
    }
}

/** 用户的话里引的那条:气泡上方一小块淡色,最多两行。 */
@Composable
internal fun SentQuote(quote: QuoteMessage.Quote, maxWidth: Dp) {
    val c = MikaTheme.colors
    val said = quoteDescription(quote)
    Row(
        Modifier.padding(bottom = 4.dp).widthIn(max = maxWidth).background(c.ink.copy(alpha = 0.05f), QuoteShape)
            .padding(horizontal = 10.dp, vertical = 6.dp)
            .semantics(mergeDescendants = true) { contentDescription = said }
            .testTag("sent-quote"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(2.dp).height(16.dp).background(c.ink3, CircleShape))
        Text(quote.text, Modifier.padding(start = 8.dp), style = MikaType.Caption, color = c.ink2, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
internal fun EditMessageBanner(editing: EditingMessage, onCancel: () -> Unit, modifier: Modifier = Modifier) {
    val c = MikaTheme.colors
    val cancelLabel = stringResource(R.string.chat_edit_cancel)
    val title = stringResource(R.string.chat_editing_message)
    Row(
        modifier.fillMaxWidth().testTag("composer-edit-banner").cardSurface(c, QuoteShape).padding(start = 12.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(3.dp).height(30.dp).background(c.accent, CircleShape))
        Icon(MikaIcons.Edit, null, Modifier.padding(start = 10.dp).size(15.dp), tint = c.accent)
        androidx.compose.foundation.layout.Column(Modifier.weight(1f).padding(start = 8.dp)) {
            Text(title, style = MikaType.Caption, color = c.accent, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (editing.previewText.isNotEmpty()) {
                Text(editing.previewText, style = MikaType.Hint, color = c.ink3, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Box(
            Modifier.size(40.dp).clip(CircleShape)
                .clickable(role = Role.Button, onClickLabel = cancelLabel, onClick = onCancel)
                .semantics { contentDescription = cancelLabel }
                .testTag("composer-edit-cancel"),
            contentAlignment = Alignment.Center,
        ) {
            Icon(MikaIcons.Close, null, Modifier.size(14.dp), tint = c.ink3)
        }
    }
}

private val QuoteShape = MikaShapes.Chip
