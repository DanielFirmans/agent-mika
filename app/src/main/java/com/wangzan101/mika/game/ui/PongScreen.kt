package com.wangzan101.mika.game.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wangzan101.mika.ui.theme.MikaIcons
import com.wangzan101.mika.ui.theme.MikaTheme
import kotlinx.coroutines.delay

private val PONG_WON_LINES = listOf("Point for me!", "Too fast?", "Nice try.")
private val PONG_LOST_LINES = listOf("Hey! Good shot.", "Okay, okay...", "Rematch!")

/**
 * Ping-pong ported verbatim from cl0udly-mobile (`MascotRoom.kt`):
 * pixel cloud paddle opponent with tracking eyes & moods, Easy/Normal/Hard pills,
 * left score column, right rally counter, dashed net, square lilac ball.
 */
@Composable
fun PongScreen(onBack: () -> Unit) {
    val c = MikaTheme.colors
    Column(Modifier.fillMaxSize().background(c.bg).statusBarsPadding().navigationBarsPadding()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.size(40.dp).clip(CircleShape).background(c.surface).border(1.dp, c.hair, CircleShape).clickable(onClick = onBack),
                contentAlignment = Alignment.Center,
            ) {
                Icon(MikaIcons.Back, contentDescription = "Back", tint = c.ink, modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.width(12.dp))
            Text("Ping-pong", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = c.ink)
        }
        RunningTaskBanner(onBackToChat = onBack)
        Box(Modifier.weight(1f).fillMaxWidth()) {
            PongField()
        }
    }
}

@Composable
private fun PongField() {
    val c = MikaTheme.colors
    val haptic = LocalHapticFeedback.current
    val d = LocalDensity.current
    var w by remember { mutableFloatStateOf(0f) }
    var h by remember { mutableFloatStateOf(0f) }
    var bx by remember { mutableFloatStateOf(0f) }
    var by by remember { mutableFloatStateOf(0f) }
    var vx by remember { mutableFloatStateOf(0f) }
    var vy by remember { mutableFloatStateOf(0f) }
    var me by remember { mutableFloatStateOf(0.5f) }
    var cloud by remember { mutableFloatStateOf(0.5f) }
    var you by remember { mutableIntStateOf(0) }
    var him by remember { mutableIntStateOf(0) }
    var rally by remember { mutableIntStateOf(0) }
    var level by remember { mutableStateOf("normal") }
    var mood by remember { mutableStateOf(CloudMood.Idle) }
    var line by remember { mutableStateOf("Ready? Drag to move.") }
    LaunchedEffect(mood) { if (mood != CloudMood.Idle) { delay(900); mood = CloudMood.Idle } }
    var serveAt by remember { mutableLongStateOf(System.currentTimeMillis() + 900) }
    val ball = with(d) { 12.dp.toPx() }
    val padH = with(d) { 14.dp.toPx() }
    val bottomGap = with(d) { 72.dp.toPx() }
    val topGap = with(d) { 16.dp.toPx() }

    fun serve(down: Boolean) {
        bx = w / 2
        by = h * 0.45f
        val speed = h * when (level) { "easy" -> 0.42f; "hard" -> 0.66f; else -> 0.55f }
        vx = speed * (if (Math.random() < 0.5) -0.45f else 0.45f)
        vy = if (down) speed else -speed
    }

    LaunchedEffect(w, h) {
        if (w == 0f) return@LaunchedEffect
        serve(true)
        vx = 0f
        vy = 0f
        var last = 0L
        while (true) {
            val t = withFrameNanos { it }
            val dt = if (last == 0L) 0f else ((t - last) / 1e9f).coerceAtMost(0.033f)
            last = t
            val now = System.currentTimeMillis()
            if (vx == 0f && vy == 0f) {
                if (now >= serveAt) serve(true) else continue
            }
            val target = (bx / w).coerceIn(0.16f, 0.84f)
            if (level != "1v1") {
                val lv = when (level) { "easy" -> 0.5f; "hard" -> 1.3f; else -> 1f }
                val maxStep = ((0.7f + rally * 0.03f).coerceAtMost(1.15f) * lv) * dt
                cloud += (target - cloud).coerceIn(-maxStep, maxStep)
            }
            bx += vx * dt
            by += vy * dt
            if (bx < 0) { bx = 0f; vx = -vx }
            if (bx > w - ball) { bx = w - ball; vx = -vx }
            val cw = w * 0.28f
            val ch = cw * CH / CW
            val cloudBottom = if (level == "1v1") topGap + 48f + padH else topGap + ch
            val padTop = h - bottomGap
            val padW = w * 0.26f
            if (vy < 0 && by <= cloudBottom && by > cloudBottom - ball * 2 && bx + ball > cloud * w - cw / 2 && bx < cloud * w + cw / 2) {
                by = cloudBottom
                vy = -vy * 1.05f
                vx += ((bx + ball / 2) / w - cloud) * w * 2.2f
                rally++
                if (level == "1v1") haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                mood = CloudMood.Happy
            }
            if (vy > 0 && by + ball >= padTop && by + ball < padTop + padH * 2 && bx + ball > me * w - padW / 2 && bx < me * w + padW / 2) {
                by = padTop - ball
                vy = -vy * 1.06f
                vx += ((bx + ball / 2) / w - me) * w * 2.6f
                rally++
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                mood = CloudMood.Surprised
            }
            vx = vx.coerceIn(-w * 1.4f, w * 1.4f)
            if (by > h || by < -ball * 2) {
                val cloudScored = by > h
                if (cloudScored) {
                    him++
                    mood = CloudMood.Happy
                    line = PONG_WON_LINES.random()
                } else {
                    you++
                    mood = CloudMood.Angry
                    line = PONG_LOST_LINES.random()
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                }
                rally = 0
                vx = 0f
                vy = 0f
                bx = w / 2
                by = h * 0.45f
                serveAt = now + 900
            }
        }
    }

    Box(Modifier.fillMaxSize()) {
        Canvas(
            Modifier.fillMaxSize()
                .onSizeChanged { w = it.width.toFloat(); h = it.height.toFloat() }
                .pointerInput(level) {
                    awaitPointerEventScope {
                        while (true) {
                            val ev = awaitPointerEvent()
                            ev.changes.filter { it.pressed }.forEach { ch ->
                                val nx = (ch.position.x / size.width).coerceIn(0.13f, 0.87f)
                                if (level == "1v1" && ch.position.y < size.height * 0.5f) {
                                    cloud = nx
                                } else {
                                    me = nx
                                }
                                ch.consume()
                            }
                        }
                    }
                },
        ) {
            if (w == 0f) return@Canvas
            var x = 0f
            while (x < size.width) {
                drawRect(c.hair, Offset(x, size.height * 0.5f), Size(ball, 2f))
                x += ball * 2
            }
            val padW = size.width * 0.26f
            if (level == "1v1") {
                drawRect(c.ink, Offset(cloud * size.width - padW / 2, topGap + 48f), Size(padW, padH))
            } else {
                val cw = size.width * 0.28f
                drawIconCloud(
                    cloud * size.width - cw / 2,
                    topGap,
                    cw,
                    mood,
                    (((bx / size.width) - cloud) * 0.08f).coerceIn(-0.035f, 0.035f),
                    0f,
                    if (c.isDark) c.bg else CLOUD_INK,
                    eyeDy = 0.05f,
                    outline = if (c.isDark) null else CLOUD_INK,
                )
            }
            drawRect(c.ink, Offset(me * size.width - padW / 2, size.height - bottomGap), Size(padW, padH))
            drawRect(CLOUD_LILAC, Offset(bx, by), Size(ball, ball))
        }
        Column(Modifier.align(Alignment.CenterStart).padding(start = 20.dp)) {
            Text("$him", fontSize = 28.sp, color = c.ink3, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(40.dp))
            Text("$you", fontSize = 28.sp, color = c.ink, fontWeight = FontWeight.SemiBold)
        }
        Column(Modifier.align(Alignment.CenterEnd).padding(end = 20.dp), horizontalAlignment = Alignment.End) {
            Text("rally $rally", fontSize = 13.sp, color = c.ink3)
        }
        Row(Modifier.align(Alignment.TopEnd).padding(top = 8.dp, end = 12.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            listOf("easy" to "Easy", "normal" to "Normal", "hard" to "Hard", "1v1" to "1v1").forEach { (k, label) ->
                val on = level == k
                Text(
                    label,
                    Modifier
                        .clip(CircleShape)
                        .then(if (on) Modifier.background(c.ink.copy(alpha = 0.1f)) else Modifier)
                        .clickable {
                            level = k
                            you = 0
                            him = 0
                            rally = 0
                            line = if (k == "1v1") "2 players! Top & bottom." else "Ready? Drag to move."
                        }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    fontSize = 13.sp,
                    color = if (on) c.ink else c.ink3,
                    fontWeight = if (on) FontWeight.Medium else FontWeight.Normal,
                )
            }
        }
        AnimatedContent(
            line,
            label = "pong-say",
            modifier = Modifier.align(Alignment.Center).padding(top = 120.dp),
            transitionSpec = { fadeIn(tween(120)) togetherWith fadeOut(tween(120)) },
        ) { t ->
            Text(t, fontSize = 15.sp, color = c.ink3)
        }
    }
}
