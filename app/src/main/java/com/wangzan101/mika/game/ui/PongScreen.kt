package com.wangzan101.mika.game.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitPointerEvent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wangzan101.mika.ui.components.PageScaffold
import com.wangzan101.mika.ui.theme.MikaTheme
import com.wangzan101.mika.ui.theme.MikaType

private val BallColor = Color(0xFFFFB300)

@Composable
fun PongScreen(onBack: () -> Unit) {
    PageScaffold("Ping-pong", onBack) {
        Box(Modifier.fillMaxWidth().aspectRatio(0.75f)) { PongField() }
    }
}

@Composable
private fun PongField() {
    val c = MikaTheme.colors
    val density = LocalDensity.current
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
    var serveAt by remember { mutableLongStateOf(System.currentTimeMillis() + 900) }

    val ball = with(density) { 12.dp.toPx() }
    val padH = with(density) { 12.dp.toPx() }
    val bottomGap = with(density) { 56.dp.toPx() }
    val topGap = with(density) { 14.dp.toPx() }

    fun serve() {
        bx = w / 2; by = h * 0.45f
        val s = h * when (level) { "easy" -> 0.42f; "hard" -> 0.66f; else -> 0.55f }
        vx = s * (if (Math.random() < 0.5) -0.45f else 0.45f)
        vy = s
    }

    fun resetScore() {
        you = 0; him = 0; rally = 0
        bx = w / 2; by = h * 0.45f; vx = 0f; vy = 0f
        serveAt = System.currentTimeMillis() + 600
    }

    LaunchedEffect(w, h) {
        if (w == 0f) return@LaunchedEffect
        bx = w / 2; by = h * 0.45f; vx = 0f; vy = 0f
        var last = 0L
        while (true) {
            val t = withFrameNanos { it }
            val dt = if (last == 0L) 0f else ((t - last) / 1e9f).coerceAtMost(0.033f)
            last = t
            val now = System.currentTimeMillis()
            if (vx == 0f && vy == 0f) { if (now >= serveAt) serve() else continue }
            val target = (bx / w).coerceIn(0.16f, 0.84f)
            val lv = when (level) { "easy" -> 0.5f; "hard" -> 1.3f; else -> 1f }
            val maxStep = ((0.7f + rally * 0.03f).coerceAtMost(1.15f) * lv) * dt
            cloud += (target - cloud).coerceIn(-maxStep, maxStep)
            bx += vx * dt; by += vy * dt
            if (bx < 0) { bx = 0f; vx = -vx }
            if (bx > w - ball) { bx = w - ball; vx = -vx }
            val cw = w * 0.28f
            val padW = w * 0.26f
            val cloudBottom = topGap + padH
            val padTop = h - bottomGap
            if (vy < 0 && by <= cloudBottom && by > cloudBottom - ball * 2 && bx + ball > cloud * w - cw / 2 && bx < cloud * w + cw / 2) {
                by = cloudBottom; vy = -vy * 1.05f; vx += ((bx + ball / 2) / w - cloud) * w * 2.2f; rally++
            }
            if (vy > 0 && by + ball >= padTop && by + ball < padTop + padH * 2 && bx + ball > me * w - padW / 2 && bx < me * w + padW / 2) {
                by = padTop - ball; vy = -vy * 1.06f; vx += ((bx + ball / 2) / w - me) * w * 2.6f; rally++
            }
            vx = vx.coerceIn(-w * 1.4f, w * 1.4f)
            if (by > h || by < -ball * 2) {
                if (by > h) him++ else you++
                rally = 0
                vx = 0f; vy = 0f; bx = w / 2; by = h * 0.45f
                serveAt = now + 900
            }
        }
    }

    Box(Modifier.fillMaxSize().clip(RoundedCornerShape(16.dp))) {
        Canvas(
            Modifier.fillMaxSize()
                .onSizeChanged { w = it.width.toFloat(); h = it.height.toFloat() }
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val first = awaitFirstDown()
                        me = (first.position.x / size.width).coerceIn(0.13f, 0.87f)
                        while (true) {
                            val ev = awaitPointerEvent()
                            val ch = ev.changes.firstOrNull() ?: break
                            if (!ch.pressed) break
                            ch.consume()
                            me = (ch.position.x / size.width).coerceIn(0.13f, 0.87f)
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
            val cw = size.width * 0.28f
            val cx = cloud * size.width - cw / 2
            drawRoundRect(c.accent, Offset(cx, topGap), Size(cw, padH), CornerRadius(padH / 2))
            drawCircle(c.accent, padH * 0.55f, Offset(cx + cw * 0.3f, topGap))
            drawCircle(c.accent, padH * 0.45f, Offset(cx + cw * 0.7f, topGap))
            val padW = size.width * 0.26f
            drawRoundRect(c.ink, Offset(me * size.width - padW / 2, size.height - bottomGap), Size(padW, padH), CornerRadius(padH / 2))
            drawCircle(BallColor, ball / 2, Offset(bx + ball / 2, by + ball / 2))
        }
        Column(Modifier.align(Alignment.CenterStart).padding(start = 16.dp)) {
            Text("$him", fontSize = 26.sp, color = c.ink3, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.padding(top = 30.dp))
            Text("$you", fontSize = 26.sp, color = c.ink, fontWeight = FontWeight.SemiBold)
        }
        Text("rally $rally", Modifier.align(Alignment.CenterEnd).padding(end = 16.dp), style = MikaType.Hint, color = c.ink3)
        Row(
            Modifier.align(Alignment.TopCenter).padding(top = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            listOf("easy" to "Easy", "normal" to "Normal", "hard" to "Hard").forEach { (k, label) ->
                val on = level == k
                Text(
                    label,
                    Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (on) c.accentSoft else Color.Transparent, RoundedCornerShape(10.dp))
                        .clickable { level = k; resetScore() }
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                    style = MikaType.Micro,
                    color = if (on) c.accent else c.ink3,
                    fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                )
            }
        }
    }
}
