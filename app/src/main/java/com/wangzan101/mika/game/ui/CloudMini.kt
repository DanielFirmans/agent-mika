package com.wangzan101.mika.game.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wangzan101.mika.MikaApp
import com.wangzan101.mika.ui.theme.MikaTheme
import kotlin.math.roundToInt

internal const val CW = 748f
internal const val CH = 428f
internal val CLOUD_WHITE = Color(0xFFFFFFFF)
internal val CLOUD_GREY = Color(0xFFBABABC)
internal val CLOUD_INK = Color(0xFF18181A)
internal val CLOUD_LILAC = Color(0xFF9F9DF2)

internal enum class CloudMood { Idle, Happy, Angry, Sleep, Love, Wink, Surprised, Dizzy, Drowsy }

/**
 * Exact pixel-cloud mascot renderer from cl0udly-mobile (`CloudUi.kt`).
 * Drawn in a box [w] wide (height by proportion), top-left at ([x], [y]).
 */
internal fun DrawScope.drawIconCloud(
    x: Float,
    y: Float,
    w: Float,
    mood: CloudMood,
    eyeDx: Float,
    blink: Float,
    eye: Color,
    eyeDy: Float = 0f,
    outline: Color? = null,
    body: Color = CLOUD_WHITE,
    shade: Color = CLOUD_GREY,
) {
    val k = w / CW
    val x0r = x.roundToInt()
    val y0r = y.roundToInt()
    fun sx(v: Float) = (x0r + (v * k).roundToInt()).toFloat()
    fun sy(v: Float) = (y0r + (v * k).roundToInt()).toFloat()
    fun r(x0: Float, y0: Float, x1: Float, y1: Float, col: Color) =
        drawRect(col, Offset(sx(x0), sy(y0)), Size(sx(x1) - sx(x0), sy(y1) - sy(y0)))

    fun shape(o: Float, col: Color) = drawPath(
        Path().apply {
            moveTo(sx(-o), sy(113f - o))
            lineTo(sx(152f - o), sy(113f - o))
            lineTo(sx(152f - o), sy(-o))
            lineTo(sx(635f + o), sy(-o))
            lineTo(sx(635f + o), sy(113f - o))
            lineTo(sx(CW + o), sy(113f - o))
            lineTo(sx(CW + o), sy(CH + o))
            lineTo(sx(-o), sy(CH + o))
            close()
        },
        col,
    )
    if (outline != null) shape(22f, outline)
    shape(0f, body)
    r(565f, 0f, 635f, 113f, shade)
    r(635f, 113f, 704f, 193f, shade)
    r(0f, 213f, 62f, CH, shade)
    r(62f, 333f, 127f, CH, shade)

    val ew = 68f
    val eh = 198f
    val top = 110f + eyeDy * CW
    val dx = eyeDx * CW
    listOf(245f, 430f).forEachIndexed { i, ex0 ->
        val ex = ex0 + if (mood == CloudMood.Idle || mood == CloudMood.Wink || mood == CloudMood.Surprised) dx else 0f
        when (mood) {
            CloudMood.Idle -> {
                val h = (eh * (1f - blink)).coerceAtLeast(26f)
                r(ex, top + eh - h, ex + ew, top + eh, eye)
            }
            CloudMood.Happy -> {
                r(ex - 34f, top + 120f, ex + 4f, top + 158f, eye)
                r(ex + 4f, top + 82f, ex + ew - 4f, top + 120f, eye)
                r(ex + ew - 4f, top + 120f, ex + ew + 34f, top + 158f, eye)
            }
            CloudMood.Angry -> {
                r(ex, top + 80f, ex + ew, top + eh, eye)
                val inner = if (i == 0) ex + ew - 34f else ex
                r(inner, top + 40f, inner + 34f, top + 80f, eye)
                r(if (i == 0) ex else ex + 34f, top + 80f, if (i == 0) ex + 34f else ex + ew, top + 110f, body)
            }
            CloudMood.Sleep -> r(ex - 10f, top + eh - 34f, ex + ew + 10f, top + eh, eye)
            CloudMood.Love -> {
                r(ex - 34f, top + 120f, ex + 4f, top + 158f, eye)
                r(ex + 4f, top + 82f, ex + ew - 4f, top + 120f, eye)
                r(ex + ew - 4f, top + 120f, ex + ew + 34f, top + 158f, eye)
                val cx = if (i == 0) ex - 70f else ex + ew + 10f
                r(cx, top + eh - 6f, cx + 60f, top + eh + 30f, CLOUD_LILAC)
            }
            CloudMood.Wink -> if (i == 0) {
                r(ex - 34f, top + 120f, ex + 4f, top + 158f, eye)
                r(ex + 4f, top + 82f, ex + ew - 4f, top + 120f, eye)
                r(ex + ew - 4f, top + 120f, ex + ew + 34f, top + 158f, eye)
            } else {
                r(ex, top, ex + ew, top + eh, eye)
            }
            CloudMood.Surprised -> r(ex - 14f, top - 34f, ex + ew + 14f, top + eh, eye)
            CloudMood.Dizzy -> {
                val b = 36f
                val gx = ex + ew / 2 - b * 1.5f
                val gy = top + 50f
                listOf(0 to 0, 2 to 0, 1 to 1, 0 to 2, 2 to 2).forEach { (a, bb) ->
                    r(gx + a * b, gy + bb * b, gx + (a + 1) * b, gy + (bb + 1) * b, eye)
                }
            }
            CloudMood.Drowsy -> r(ex + dx, top + eh * 0.55f, ex + dx + ew, top + eh, eye)
        }
    }
}

/** Banner matching cl0udly's game room: shown while any Mika/OpenCode/front-desk task is running. */
@Composable
internal fun RunningTaskBanner(onBackToChat: () -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext as? MikaApp ?: return
    val runs by app.taskState.runs.collectAsState()
    val busy by app.taskState.busy.collectAsState()
    val chatUi by app.chat.ui.collectAsState()
    val working = runs.isNotEmpty() || busy ||
        chatUi.exchanges.any { it.status is com.wangzan101.mika.chat.ui.ExchangeStatus.Working || it.waitingForModel }
    if (!working) return
    val c = MikaTheme.colors
    Row(
        Modifier
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(c.surface)
            .border(1.dp, c.hair, RoundedCornerShape(14.dp))
            .clickable(onClick = onBackToChat)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 1.8.dp, color = c.ink)
        Spacer(Modifier.width(10.dp))
        Text("Your task is running", fontSize = 14.sp, color = c.ink3, modifier = Modifier.weight(1f))
        Text("Back to chat", fontSize = 14.sp, color = c.ink, fontWeight = FontWeight.Medium)
    }
}
