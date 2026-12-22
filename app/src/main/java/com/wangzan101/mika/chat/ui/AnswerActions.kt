package com.wangzan101.mika.chat.ui

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.wangzan101.mika.R
import com.wangzan101.mika.ui.MarkdownModel
import com.wangzan101.mika.ui.theme.MikaIcons
import com.wangzan101.mika.ui.theme.MikaTheme
import com.wangzan101.mika.voice.VoicePlayback

/**
 * 回答下面的一排小按钮:复制、分享、朗读/停止(配了声音模型时)。答案本身不再套灰底,和前台回话一样直接排在背景上。
 * 复制和分享的是去掉 Markdown 符号的纯文字。
 */
@Composable
internal fun AnswerActions(answer: String, key: String, vm: ChatViewModel, modifier: Modifier = Modifier) {
    if (answer.isBlank()) return
    val context = LocalContext.current
    val plain = remember(answer) { MarkdownModel.toPlainText(answer) }
    val canSpeak by vm.canSpeak.collectAsState()
    val playback by vm.voice.collectAsState()
    var speaking by remember(key) { mutableStateOf(false) }
    val busy = playback is VoicePlayback.Loading || playback is VoicePlayback.Playing
    // 播完、出错或被别的朗读顶掉后,这个按钮回到「朗读」
    LaunchedEffect(playback) { if (!busy) speaking = false }
    val active = speaking && busy
    Row(
        modifier.fillMaxWidth().padding(top = 2.dp, bottom = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AnswerActionIcon(MikaIcons.Copy, stringResource(R.string.chat_copy), "answer-copy-$key") {
            copyMessage(context, plain)
        }
        AnswerActionIcon(MikaIcons.Share, stringResource(R.string.chat_share), "answer-share-$key") {
            sharePlainText(context, plain)
        }
        if (canSpeak) {
            AnswerActionIcon(
                if (active) MikaIcons.Stop else MikaIcons.Sound,
                stringResource(if (active) R.string.chat_listen_stop else R.string.chat_listen),
                if (active) "answer-listen-stop-$key" else "answer-listen-$key",
            ) {
                if (active) {
                    speaking = false
                    vm.stopSpeaking()
                } else {
                    speaking = true
                    vm.speak(answer)
                }
            }
        }
    }
}

@Composable
private fun AnswerActionIcon(icon: ImageVector, label: String, tag: String, onClick: () -> Unit) {
    val c = MikaTheme.colors
    Icon(
        icon, label,
        Modifier.size(32.dp).clip(CircleShape).clickable(role = Role.Button, onClick = onClick).padding(8.dp).testTag(tag),
        tint = c.ink3,
    )
}

private fun sharePlainText(context: Context, text: String) {
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
    runCatching { context.startActivity(Intent.createChooser(send, context.getString(R.string.chat_share))) }
}
