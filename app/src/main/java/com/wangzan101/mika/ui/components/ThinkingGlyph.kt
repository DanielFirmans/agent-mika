package com.wangzan101.mika.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.lerp
import com.wangzan101.mika.ui.theme.MikaTheme
import kotlinx.coroutines.delay
import kotlin.math.floor
import kotlin.random.Random

/** 像素小云朵(12 × 7 格):W 云身,G 灰边,E 眼睛。 */
private val MiniCloud = listOf(
    "..WWWWWWWG..",
    "..WWWWWWWG..",
    "WWWWEWWEWWGW",
    "GWWWEWWEWWWW",
    "GWWWEWWEWWWW",
    "GGWWWWWWWWWW",
    "GGWWWWWWWWWW",
)

/** 小云用的几档颜色:云身、灰边、眼睛(挖空成所在底色)、强调色和淡一档的强调色。 */
private class MiniInk(val body: Color, val grey: Color, val eye: Color, val accent: Color, val soft: Color)

/**
 * 按固定节拍跳的帧计数:只在绘制里读,跳帧只重画,不重组合别的东西。
 * 关了动画([enabled] 为 false)时循环不跑,停在 0。
 */
@Composable
internal fun rememberThinkingFrame(periodMs: Long, enabled: Boolean): State<Int> {
    val n = remember { mutableIntStateOf(0) }
    if (enabled) LaunchedEffect(periodMs) {
        while (true) {
            delay(periodMs)
            n.intValue++
        }
    }
    return n
}

/**
 * 在想的像素小云:云朵抬眼往上看,旁边想法泡泡一格一格飘起来。
 * 格子按固定节拍跳,不是每帧补间;关了动画时停在一帧看得清「在想」的静态图上。
 */
@Composable
fun ThinkingGlyph(reduceMotion: Boolean, modifier: Modifier = Modifier) {
    val c = MikaTheme.colors
    val ink = remember(c.ink, c.ink3, c.answer, c.accent) {
        MiniInk(body = c.ink, grey = c.ink3, eye = c.answer, accent = c.accent, soft = lerp(c.accent, c.ink, 0.45f))
    }
    val frame = rememberThinkingFrame(150, enabled = !reduceMotion)
    // 「在想」每次都稍微不一样:泡泡飘到哪一格、眼睛往不往旁边瞟
    val variant = remember { Random.nextInt(2) }
    Canvas(modifier) {
        val f = if (reduceMotion) 5 else frame.value
        val px = floor(size.height / 12f).coerceAtLeast(1f)
        val eyeDx = if (variant == 0) 0 else (f / 8) % 2
        drawMiniCloud(ink, gx = 0, gy = 4, px = px, eyeDx = eyeDx, eyes = 2, eyesUp = true)
        val s = f % 8
        if (s >= 1) miniCell(12, 3, px, ink.accent)
        if (s >= 3) miniCell(13, 1, px, ink.accent, w = 2, h = 2)
        if (s >= 5 && variant == 1) miniCell(14, 0, px, ink.soft)
    }
}

/**
 * 在格子画布上画小云:[gx]、[gy] 是左上角格, [px] 是一格多大。
 * 眼睛另外画,好挪动、眯起或抬起([eyesUp] 时从第 2 行起画,只露上面几格)。
 */
private fun DrawScope.drawMiniCloud(ink: MiniInk, gx: Int, gy: Int, px: Float, eyeDx: Int = 0, eyes: Int = 3, eyesUp: Boolean = false) {
    for (y in MiniCloud.indices) for (x in MiniCloud[y].indices) {
        val ch = MiniCloud[y][x]
        if (ch == '.') continue
        val col = if (ch == 'G') ink.grey else ink.body
        drawRect(col, Offset((gx + x) * px, (gy + y) * px), Size(px, px))
    }
    for (ex in intArrayOf(4, 7)) for (k in 0 until eyes) {
        val y = if (eyesUp) 2 + k else 4 - k
        drawRect(ink.eye, Offset((gx + ex + eyeDx) * px, (gy + y) * px), Size(px, px))
    }
}

private fun DrawScope.miniCell(x: Int, y: Int, px: Float, col: Color, w: Int = 1, h: Int = 1) =
    drawRect(col, Offset(x * px, y * px), Size(w * px, h * px))
