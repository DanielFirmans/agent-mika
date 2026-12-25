package com.wangzan101.mika.chat.ui

import com.wangzan101.mika.cap.sandbox.AttachmentFailure
import com.wangzan101.mika.cap.sandbox.AttachmentFailureReason
import com.wangzan101.mika.core.agent.QuoteMessage
import com.wangzan101.mika.ui.components.keepsKeyboard
import com.wangzan101.mika.ui.components.pageBackground
import android.widget.Toast
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import com.wangzan101.mika.opencode.OpenCodePermissionMode
import com.wangzan101.mika.R
import com.wangzan101.mika.settings.ChatInteractionMode
import com.wangzan101.mika.settings.FeatureFlags
import com.wangzan101.mika.settings.VoiceInputMode
import com.wangzan101.mika.ui.components.GlassBackdrop
import com.wangzan101.mika.ui.theme.MikaIcons
import com.wangzan101.mika.ui.theme.MikaSize
import com.wangzan101.mika.ui.theme.MikaTheme
import com.wangzan101.mika.ui.theme.MikaType
import com.wangzan101.mika.voice.HoldToTalk
import com.wangzan101.mika.voice.VoiceSource
import com.wangzan101.mika.i18n.trPlural
import com.wangzan101.mika.voice.ui.GeminiTapVoiceBar
import com.wangzan101.mika.voice.ui.VoiceBarCover
import com.wangzan101.mika.voice.ui.VoiceConverting
import com.wangzan101.mika.voice.ui.VoiceFloat
import com.wangzan101.mika.voice.ui.VoicePlaceholder
import com.wangzan101.mika.voice.ui.VoiceSheetHost
import com.wangzan101.mika.voice.ui.holdToTalk
import com.wangzan101.mika.voice.ui.rememberVoiceHold
import com.wangzan101.mika.voice.ui.voiceState
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

/**
 * 玻璃胶囊输入栏:左边「＋」,右边发送(没内容时灰);任务在跑时多一个停止,补充消息先排在输入栏上方。
 * 聊天走前台:前台在办的事在输入栏上方一条([DeskTray]),输入栏不因为后台任务变忙。
 * 「＋」打开功能面板([onPlus],对话页里是从底部升起的列表)。待发的附件在输入栏上方一排([PendingTray])。
 */
@Composable
internal fun Composer(
    modifier: Modifier,
    text: String,
    onText: (String) -> Unit,
    mode: ComposerMode,
    hasHistory: Boolean,
    onSend: () -> Unit,
    onStop: () -> Unit,
    /** 前台在回话或它派出的事还在跑:和 [ComposerMode.Busy] 一样,没字时右边是停止。 */
    working: Boolean = false,
    /** 这个对话明确排队、还没开始的下一件。 */
    queued: List<com.wangzan101.mika.task.QueuedFollowUp> = emptyList(),
    onQueueActions: (com.wangzan101.mika.task.QueuedFollowUp) -> Unit = {},
    onCancelQueued: (String) -> Unit = {},
    onEditQueued: (String) -> Unit = {},
    onStartQueued: () -> Unit = {},
    /** 沙箱就绪时就有「＋」;点开是功能面板。 */
    onPlus: (() -> Unit)? = null,
    /** 附件已启用但此刻不能加:「＋」还在,点了只给提示。 */
    attachBlocked: Boolean = false,
    attachments: List<PendingAttachment> = emptyList(),
    importing: Boolean = false,
    rejected: List<AttachmentFailure> = emptyList(),
    overLimit: Int = 0,
    onRemove: (String) -> Unit = {},
    onDismissRejected: () -> Unit = {},
    /** 输入框上方的本对话主模型入口。 */
    /** 要随下一句话发出去的引用;有时输入框上方一张小条,× 去掉。 */
    quote: QuoteMessage.Quote? = null,
    onRemoveQuote: () -> Unit = {},
    /** Active in-place message edit session, if any. */
    editing: EditingMessage? = null,
    onCancelEdit: () -> Unit = {},
    /** 这个对话单独选了模型时「＋」旁的小标签;用默认模型时不显示。 */
    mainModel: MainModelUi = MainModelUi(),
    onMainModel: () -> Unit = {},
    onResetMainModel: () -> Unit = {},
    editRequest: Int = 0,
    /** 输入栏后面那层内容的画面;为 null 时输入栏不做模糊、用不透明底。 */
    backdrop: GlassBackdrop? = null,
    reduceMotion: Boolean = false,
    /** 输入框聚焦状态变化:空对话的星云和示例跟它同步进退,不等收键盘的动画放完。 */
    onFieldFocusChanged: (Boolean) -> Unit = {},
    /** 按住说话从这里开会话;null 时输入框只能打字。 */
    voice: VoiceSource? = null,
    /** 说完的字;调用方把它接在已有的字后面,不自动发送。 */
    onVoiceText: (String) -> Unit = {},
    /** 松开在「在听」卡片里(「松开 发送」)说完的字:调用方接上已有的字直接发出。没给时没有「松开 发送」。 */
    onVoiceSend: ((String) -> Unit)? = null,
    /** 「还不能语音输入」里的「去选」:到设置里选转文字。 */
    onPickSpeech: () -> Unit = {},
    /** 「还不能语音输入」里的「下载离线语音包」:到离线语音包那一页。 */
    onOpenVoicePacks: () -> Unit = {},
    /** 听筒按钮:进语音通话;为 null 时不显示。 */
    /** 任务在跑时说的话交给谁:卡片顶上写「插话给『…』」。 */
    steerTarget: String? = null,
    /** 按着说话时为 true:对话内容跟着虚化。 */
    onVoiceHolding: (Boolean) -> Unit = {},
    sendFromIme: Boolean = false,
    draftKey: String? = null,
    /** 这条会话前台派过的任务:有在办的就在输入栏上方一条进度条。 */
    deskTasks: List<com.wangzan101.mika.core.frontdesk.DeskTaskView> = emptyList(),
    /** 进度条里一件的「停止」。 */
    onStopTask: (String) -> Unit = {},
    /** 进度条里一件的「查看详细过程」。 */
    onTaskDetail: (String) -> Unit = {},
    /** 进度条里等手机座位的那一行:跳到占着手机的对话。 */
    onTaskJump: (String) -> Unit = {},
    isOpenCode: Boolean = false,
    localPermMode: OpenCodePermissionMode = OpenCodePermissionMode.Default,
    globalPermMode: OpenCodePermissionMode = OpenCodePermissionMode.Default,
    onSelectLocalPerm: (OpenCodePermissionMode) -> Unit = {},
    onCardHeight: (Int) -> Unit = {},
) {
    val c = MikaTheme.colors
    var fieldFocused by remember { mutableStateOf(false) }
    // 底部从页面底色淡出到透明,输入栏是浮在上面的玻璃
    val fade = remember(c) { Brush.verticalGradient(0f to c.bg.copy(alpha = 0f), 0.25f to c.bg, 1f to c.bg) }
    val busy = mode == ComposerMode.Busy
    val context = LocalContext.current
    // 附件功能开着就保留「＋」;此刻不能加时只提示,不展开面板
    val showAttach = (onPlus != null || attachBlocked) && editing == null
    val density = LocalDensity.current
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val field = remember { FocusRequester() }
    val ime = WindowInsets.ime
    val nav = WindowInsets.navigationBars
    // 「松开 发送」和发送键一样直接发出
    val flags = remember(context) { FeatureFlags.get(context) }
    val voiceInputMode by remember(flags) { flags.voiceInputModeChanges() }.collectAsState(flags.voiceInputMode())
    val chatMode by remember(flags) { flags.chatInteractionModeChanges() }.collectAsState(flags.chatInteractionMode())
    val tapToTalk = voiceInputMode == VoiceInputMode.Tap
    val vh = androidx.compose.runtime.key(draftKey) { rememberVoiceHold(voice, onVoiceText, onVoiceSend?.let { send -> { text -> send(text) } }) }
    val vState = voiceState(vh)
    val voiceHolding = vh?.holding == true && vh.tapActive == false
    LaunchedEffect(voiceHolding) { onVoiceHolding(voiceHolding) }
    LaunchedEffect(editRequest) {
        if (editRequest > 0) {
            field.requestFocus()
            keyboard?.show()
        }
    }
    // 输入框聚焦时长按留给系统的选字、粘贴(悬浮、分体、实体键盘也一样);没聚焦时输入框上盖一层按住说话的手势
    val voiceGesture = vh != null && !tapToTalk && (!fieldFocused || voiceHolding)
    // 键盘从弹着到收起(返回键、键盘自己的收起键):输入框跟着失焦,又能按住说话。只看键盘的变化,实体键盘(从不弹出)不受影响
    LaunchedEffect(ime, density, vh != null) {
        if (vh == null) return@LaunchedEffect
        var wasUp = false
        // 有的输入法在动画、切候选栏时会短暂报 0 高度：马上失焦会把正在打的字框收掉，收起要持续一会儿才算
        snapshotFlow { ime.getBottom(density) > 0 }.collectLatest { up ->
            val dropped = wasUp && !up
            wasUp = up
            if (dropped) {
                delay(IME_HIDE_SETTLE_MS)
                if (ime.getBottom(density) <= 0 && fieldFocused) focus.clearFocus()
            }
        }
    }
    // 输入框外面的字一变(说完填进来、点了示例),光标放到末尾,接着说或接着打都在后面
    var fieldValue by remember { mutableStateOf(TextFieldValue(text, TextRange(text.length))) }
    val shownValue = if (fieldValue.text == text) fieldValue else TextFieldValue(text, TextRange(text.length))
    Box(
        modifier.fillMaxWidth()
            .pageBackground(c.bg, fade)
            .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime))
            .padding(start = ComposerInset, end = ComposerInset, top = 10.dp, bottom = 6.dp),
    ) {
        Column(Modifier.fillMaxWidth().onSizeChanged { onCardHeight(it.height) }) {
            DeskTray(deskTasks, reduceMotion, backdrop, onStopTask, onTaskDetail, onTaskJump)
            FollowUpTray(
                queued, active = mode != ComposerMode.Idle,
                onEdit = onEditQueued, onCancel = onCancelQueued, onStartNow = onStartQueued, onActions = onQueueActions,
            )
            editing?.let { EditMessageBanner(it, onCancelEdit, Modifier.padding(bottom = 6.dp)) }
            quote?.let { QuoteChip(it, onRemoveQuote, Modifier.padding(bottom = 6.dp)) }
            if (attachments.isNotEmpty()) PendingTray(attachments, onRemove, Modifier.padding(bottom = 2.dp))
            if (importing || rejected.isNotEmpty() || overLimit > 0) {
                Column(Modifier.fillMaxWidth().padding(start = 4.dp, bottom = 6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (importing) Text(AttachCopy.IMPORTING, style = MikaType.Caption, color = c.ink3)
                    if (rejected.isNotEmpty() || overLimit > 0) {
                        // 超限提示写当前档位,不再硬编码 200 MiB
                        val ctx = LocalContext.current
                        val attachmentLimitLabel = remember(ctx) {
                            trPlural(R.plurals.settings_attachment_file_limit_mb_n, com.wangzan101.mika.settings.FeatureFlags.get(ctx).attachmentMaxMb())
                        }
                        val why = listOfNotNull(
                            rejected.takeIf { it.isNotEmpty() }?.map { failure ->
                                when (failure.reason) {
                                    AttachmentFailureReason.TOO_LARGE -> stringResource(R.string.chat_attach_too_large, failure.name, attachmentLimitLabel)
                                    AttachmentFailureReason.LOW_DEVICE_SPACE -> stringResource(R.string.chat_attach_low_device_space, failure.name)
                                    AttachmentFailureReason.WORKSPACE_LIMIT -> stringResource(R.string.chat_attach_workspace_limit, failure.name)
                                    AttachmentFailureReason.IO_ERROR -> stringResource(R.string.chat_attach_io_error, failure.name)
                                }
                            }?.joinToString("\n"),
                            overLimit.takeIf { it > 0 }?.let(AttachCopy::overLimit),
                        ).joinToString("\n")
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(why, Modifier.weight(1f), style = MikaType.Caption, color = c.warn)
                            TextLink(stringResource(R.string.ok_got_it), onDismissRejected)
                        }
                    }
                }
            }
            if (vh != null && !vh.tapActive) {
                val title = if (busy && !steerTarget.isNullOrBlank()) stringResource(R.string.voice_steer_to, steerTarget)
                else stringResource(R.string.voice_listening)
                VoiceFloat(vh, vState, title, backdrop, reduceMotion)
            }
            SlashCommandPopup(
                text = text,
                isOpenCode = isOpenCode,
                onPick = { cmd ->
                    val range = findActiveSlashRange(text, availableSlashCommands(isOpenCode))
                    val before = if (range != null) text.substring(0, range.first) else ""
                    val after = if (range != null) text.substring(range.last + 1).trimStart() else ""
                    val insert = if (cmd.immediate && cmd.argsHint.isEmpty() && after.isEmpty() && before.isEmpty()) "/${cmd.name}" else "/${cmd.name} "
                    val next = before + insert + after
                    fieldValue = TextFieldValue(next, TextRange((before + insert).length))
                    onText(next)
                },
                onPickSkill = { skillName ->
                    val replaceStart = text.lastIndexOf("/skill", ignoreCase = true).coerceAtLeast(0)
                    val before = text.substring(0, replaceStart)
                    val insert = "/skill $skillName "
                    val next = before + insert
                    fieldValue = TextFieldValue(next, TextRange(next.length))
                    onText(next)
                },
            )
            Box(Modifier.fillMaxWidth()) {
            val composerShape = RoundedCornerShape(22.dp)
            val cardBorder = if (fieldFocused) Color(0xFF4C5B8F) else c.edge
            val listeningState = if (vh != null && vh.tapActive) vState as? HoldToTalk.State.Listening else null
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(composerShape)
                    .background(c.surface)
                    .border(1.dp, cardBorder, composerShape)
                    .keepsKeyboard(),
                verticalAlignment = Alignment.Bottom,
            ) {
                if (listeningState != null) {
                    GeminiTapVoiceBar(
                        level = listeningState.level,
                        stable = listeningState.stable,
                        tail = listeningState.tail,
                        reduceMotion = reduceMotion,
                        canSendNow = onVoiceSend != null,
                        onCancel = { vh!!.cancelTap() },
                        onStopFill = { vh!!.stopTap(send = false) },
                        onSendNow = { vh!!.stopTap(send = true) },
                        modifier = Modifier.weight(1f),
                    )
                } else {
                val canSend = if (editing != null) EditableMessageParts.canSave(editing.originalGoal, text)
                else AttachTray.canSend(text, attachments, importing)
                // Antigravity two-row prompt card: spacious text input on top, action & model bar on bottom.
                Column(Modifier.weight(1f)) {
                    Box(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 10.dp)) {
                        val converting = vState is HoldToTalk.State.Converting
                        if (text.isEmpty() && !converting) {
                            if (vh != null && !tapToTalk) VoicePlaceholder(mode)
                            else {
                                val hint = if (chatMode == ChatInteractionMode.Chat && mode == ComposerMode.Idle && !hasHistory) {
                                    stringResource(R.string.chat_mode_placeholder)
                                } else ChatCopy.placeholder(mode, hasHistory)
                                Text(hint, style = MikaType.Body, color = c.ink3, maxLines = 1)
                            }
                        }
                        BasicTextField(
                            shownValue,
                            { v -> fieldValue = v; if (v.text != text) onText(v.text) },
                            Modifier.fillMaxWidth().testTag("composer-field").focusRequester(field)
                                .alpha(if (converting) 0f else 1f)
                                .onFocusChanged { fieldFocused = it.isFocused; onFieldFocusChanged(it.isFocused) },
                            textStyle = MikaType.Body.copy(
                                color = c.ink,
                                fontFamily = MikaTheme.fontFamily,
                                textDirection = TextDirection.Content,
                            ),
                            cursorBrush = SolidColor(c.accent),
                            maxLines = 5,
                            keyboardOptions = if (sendFromIme) KeyboardOptions(imeAction = ImeAction.Send) else KeyboardOptions.Default,
                            keyboardActions = if (sendFromIme) KeyboardActions(onSend = {
                                val ready = if (editing != null) EditableMessageParts.canSave(editing.originalGoal, text)
                                else AttachTray.canSend(text, attachments, importing)
                                if (ready) onSend()
                            }) else KeyboardActions.Default,
                        )
                        // 服务商松开后在转:输入框里转圈,转好的字填进来
                        if (converting) VoiceConverting(Modifier.align(Alignment.CenterStart))
                        if (voiceGesture && vh != null) {
                            Box(Modifier.matchParentSize().holdToTalk(vh) { field.requestFocus(); keyboard?.show() })
                        }
                    }
                    Row(
                        Modifier.fillMaxWidth().padding(start = 10.dp, end = 10.dp, bottom = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (showAttach) {
                            val label = AttachCopy.ADD
                            val blockedHint = stringResource(R.string.attach_blocked_running)
                            Box(
                                Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(c.fill)
                                    .border(1.dp, c.edge, CircleShape)
                                    .clickable(enabled = !importing, onClickLabel = label, onClick = {
                                        if (attachBlocked) {
                                            Toast.makeText(context, blockedHint, Toast.LENGTH_SHORT).show()
                                        } else onPlus?.invoke()
                                    }),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(MikaIcons.Plus, label, Modifier.size(18.dp), tint = c.ink)
                            }
                        }
                        Row(
                            Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                                MainModelChip(mainModel, onClick = onMainModel, onReset = onResetMainModel)
                            }
                            if (isOpenCode) {
                                LocalPermissionsChip(
                                    selected = localPermMode,
                                    globalMode = globalPermMode,
                                    onSelect = onSelectLocalPerm,
                                )
                            } else {
                                ChatTaskModeSwitch(
                                    mode = chatMode,
                                    reduceMotion = reduceMotion,
                                    onSelect = { selected ->
                                        if (chatMode != selected) flags.setChatInteractionMode(selected)
                                    },
                                )
                            }
                        }
                        // 话筒常驻:按住才听(或Tap模式单击),键盘出来以后长按输入框留给系统选字
                        if (vh != null) {
                            if (tapToTalk) {
                                val tapLabel = stringResource(R.string.voice_input_mode_tap)
                                Box(
                                    Modifier.size(36.dp).clip(CircleShape).testTag("composer-mic")
                                        .clickable(onClickLabel = tapLabel) {
                                            if (vh.engineUsable) vh.startTap() else vh.explainUnavailable()
                                        },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(MikaIcons.Mic, tapLabel, Modifier.size(MikaSize.Icon), tint = c.ink2)
                                }
                            } else {
                                val hint = stringResource(R.string.voice_hold_to_talk)
                                Box(
                                    Modifier.size(36.dp).testTag("composer-mic").holdToTalk(vh) { if (vh.engineUsable) vh.toast = hint else vh.explainUnavailable() },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(MikaIcons.Mic, hint, Modifier.size(MikaSize.Icon), tint = c.ink2)
                                }
                            }
                        }
                        // 在干活时(任务在跑、Mika 在回话或派出的事在跑)没字就停止;写了字停止让位给发送,发出去的话交给 Mika
                        if ((busy || working) && !canSend) {
                            Box(
                                Modifier.size(36.dp).clip(CircleShape)
                                    .background(c.fill)
                                    .border(1.dp, c.edge, CircleShape)
                                    .clickable(onClickLabel = stringResource(R.string.chat_stop), onClick = onStop),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(MikaIcons.Stop, stringResource(R.string.chat_stop), Modifier.size(20.dp), tint = c.ink)
                            }
                        }
                        if (!(busy || working) || canSend) {
                            Box(
                                Modifier.size(36.dp)
                                    .clip(CircleShape)
                                    .background(if (canSend) c.ink else c.fill)
                                    .then(if (canSend) Modifier else Modifier.border(1.dp, c.edge, CircleShape))
                                    .clickable(enabled = canSend, onClickLabel = stringResource(R.string.chat_send)) { onSend() },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(MikaIcons.Up, stringResource(R.string.chat_send), Modifier.size(18.dp), tint = if (canSend) c.bg else c.ink3)
                            }
                        }
                    }
                }
                }
            }
            if (vh != null && !vh.tapActive) VoiceBarCover(vh, vState, reduceMotion, Modifier.matchParentSize())
            }
            if (vh != null) VoiceSheetHost(vh, onPickSpeech, onOpenVoicePacks)
        }
    }
}

/** 键盘高度报 0 之后要持续这么久才当作用户真的收起了键盘。 */
private const val IME_HIDE_SETTLE_MS = 450L

@Composable
private fun ChatTaskModeSwitch(
    mode: ChatInteractionMode,
    reduceMotion: Boolean,
    onSelect: (ChatInteractionMode) -> Unit,
) {
    val c = MikaTheme.colors
    Row(
        Modifier
            .height(34.dp)
            .clip(CircleShape)
            .background(c.fill)
            .border(1.dp, c.edge, CircleShape)
            .padding(3.dp)
            .testTag("composer-interaction-mode"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        ModeSegment(
            label = stringResource(R.string.chat_mode_chat),
            selected = mode == ChatInteractionMode.Chat,
            accentStyle = false,
            reduceMotion = reduceMotion,
            tag = "composer-mode-chat",
            onClick = { onSelect(ChatInteractionMode.Chat) },
        )
        ModeSegment(
            label = stringResource(R.string.chat_mode_task),
            selected = mode == ChatInteractionMode.Task,
            accentStyle = true,
            reduceMotion = reduceMotion,
            tag = "composer-mode-task",
            onClick = { onSelect(ChatInteractionMode.Task) },
        )
    }
}

@Composable
private fun ModeSegment(
    label: String,
    selected: Boolean,
    accentStyle: Boolean,
    reduceMotion: Boolean,
    tag: String,
    onClick: () -> Unit,
) {
    val c = MikaTheme.colors
    val targetBg = when {
        selected && accentStyle -> c.accentSoft
        selected -> c.surface
        else -> Color.Transparent
    }
    val targetFg = when {
        selected && accentStyle -> c.accent
        selected -> c.ink
        else -> c.ink3
    }
    val bg by animateColorAsState(targetBg, if (reduceMotion) snap() else tween(140), label = "mode-bg-$tag")
    val fg by animateColorAsState(targetFg, if (reduceMotion) snap() else tween(140), label = "mode-fg-$tag")
    Box(
        Modifier
            .height(26.dp)
            .clip(CircleShape)
            .background(bg, CircleShape)
            .then(
                if (selected) Modifier.border(0.75.dp, if (accentStyle) c.accent.copy(alpha = 0.45f) else c.edge, CircleShape)
                else Modifier,
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 9.dp)
            .testTag(tag),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MikaType.Caption.copy(fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium),
            color = fg,
            maxLines = 1,
            softWrap = false,
        )
    }
}

/** Antigravity-styled Local Permissions selector shown in OpenCode engine mode next to the mic button. */
@Composable
private fun LocalPermissionsChip(
    selected: OpenCodePermissionMode,
    globalMode: OpenCodePermissionMode,
    onSelect: (OpenCodePermissionMode) -> Unit,
) {
    val c = MikaTheme.colors
    val density = LocalDensity.current
    val screenW = LocalConfiguration.current.screenWidthDp.dp
    val popupW = (screenW * 0.80f).coerceIn(256.dp, 360.dp)
    var open by remember { mutableStateOf(false) }
    val chipLabel = when (selected) {
        OpenCodePermissionMode.RequestReview -> stringResource(R.string.opencode_perm_review_short)
        else -> stringResource(selected.labelRes())
    }
    Box {
        Row(
            Modifier
                .height(34.dp)
                .clip(CircleShape)
                .background(c.fill)
                .border(1.dp, c.edge, CircleShape)
                .clickable { open = !open }
                .padding(horizontal = 10.dp)
                .testTag("composer-local-permissions"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Icon(MikaIcons.Lock, contentDescription = stringResource(R.string.opencode_local_permissions), modifier = Modifier.size(13.dp), tint = c.ink2)
            Text(
                chipLabel,
                style = MikaType.Caption.copy(fontWeight = FontWeight.Medium),
                color = c.ink,
                maxLines = 1,
                softWrap = false,
            )
            Icon(MikaIcons.ChevronDown, contentDescription = null, modifier = Modifier.size(13.dp), tint = c.ink3)
        }
        if (open) {
            val offsetY = -with(density) { 42.dp.roundToPx() }
            Popup(
                alignment = Alignment.BottomEnd,
                offset = IntOffset(0, offsetY),
                onDismissRequest = { open = false },
                properties = PopupProperties(focusable = true),
            ) {
                val shape = RoundedCornerShape(18.dp)
                Column(
                    Modifier
                        .width(popupW)
                        .shadow(18.dp, shape)
                        .clip(shape)
                        .background(Color(0xFF17171B))
                        .border(1.dp, Color.White.copy(alpha = 0.08f), shape)
                        .padding(vertical = 8.dp)
                        .testTag("local-permissions-popup"),
                ) {
                    Text(
                        stringResource(R.string.opencode_local_permissions),
                        Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        style = MikaType.Caption.copy(fontWeight = FontWeight.Medium, fontSize = 12.sp),
                        color = Color(0xFF9A9AA6),
                        maxLines = 1,
                    )
                    val resolvedGlobal = stringResource(OpenCodePermissionMode.resolve(null, globalMode).labelRes())
                    OpenCodePermissionMode.entries.forEach { mode ->
                        val isSelected = selected == mode
                        val icon = when (mode) {
                            OpenCodePermissionMode.RequestReview -> MikaIcons.Shield
                            OpenCodePermissionMode.Default -> MikaIcons.Lock
                            OpenCodePermissionMode.Auto -> MikaIcons.Spark
                            OpenCodePermissionMode.Turbo -> MikaIcons.Bolt
                        }
                        val sub = when (mode) {
                            OpenCodePermissionMode.Default -> stringResource(R.string.opencode_uses_settings, resolvedGlobal)
                            else -> stringResource(mode.summaryRes())
                        }
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .background(if (isSelected) Color.White.copy(alpha = 0.06f) else Color.Transparent)
                                .clickable {
                                    onSelect(mode)
                                    open = false
                                }
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp), tint = if (isSelected) Color.White else Color(0xFFA0A0AC))
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(
                                        stringResource(mode.labelRes()),
                                        style = MikaType.BodyStrong.copy(fontSize = 14.sp),
                                        color = Color(0xFFF2F2F7),
                                        maxLines = 1,
                                    )
                                    if (mode == OpenCodePermissionMode.Default) {
                                        Box(
                                            Modifier
                                                .clip(RoundedCornerShape(6.dp))
                                                .background(Color.White.copy(alpha = 0.09f))
                                                .padding(horizontal = 6.dp, vertical = 2.dp),
                                        ) {
                                            Text(
                                                stringResource(R.string.opencode_from_settings),
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Medium,
                                                color = Color(0xFFB4B4C0),
                                                maxLines = 1,
                                            )
                                        }
                                    }
                                }
                                Text(
                                    sub,
                                    style = MikaType.Hint.copy(fontSize = 11.5.sp),
                                    color = Color(0xFF8E8E9A),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            if (isSelected) {
                                Icon(MikaIcons.Check, contentDescription = null, modifier = Modifier.size(16.dp), tint = c.accent)
                            } else {
                                Spacer(Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}
