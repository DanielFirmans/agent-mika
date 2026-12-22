package com.wangzan101.mika.chat.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.wangzan101.mika.chat.ConversationStore
import com.wangzan101.mika.core.model.usage.ConversationUsage
import com.wangzan101.mika.core.model.usage.RequestComposition
import com.wangzan101.mika.ui.theme.MikaMotion
import com.wangzan101.mika.ui.theme.MikaTheme

/** 最近一次请求占了窗口的多少:总 token ÷ 窗口;还没请求过或窗口未知时为 null。 */
internal fun usageFraction(latest: RequestComposition?): Float? =
    latest?.takeIf { it.window > 0 }?.let { (it.total.toFloat() / it.window).coerceIn(0f, 1f) }

/** 环的颜色:快满了用警示色,其余用强调色。 */
@Composable
internal fun usageRingColor(fraction: Float): Color {
    val c = MikaTheme.colors
    return when {
        fraction >= 0.9f -> c.bad
        fraction >= 0.7f -> c.warn
        else -> c.accent
    }
}

/**
 * 上下文用量的细圆环:底轨一圈,已用部分从 12 点顺时针画到 [fraction];[fraction] 为 null 时只画底轨。
 * 数字变时平滑转过去,系统关了动画时直接到位。
 */
@Composable
internal fun UsageRing(fraction: Float?, modifier: Modifier = Modifier, stroke: Dp = 2.5.dp, color: Color? = null) {
    val c = MikaTheme.colors
    val target = fraction ?: 0f
    val shown by animateFloatAsState(
        target.coerceIn(0f, 1f),
        if (MikaTheme.reduceMotion) snap() else tween(400, easing = MikaMotion.Decelerate),
        label = "usage-ring",
    )
    val arc = color ?: usageRingColor(target)
    Canvas(modifier) {
        val w = stroke.toPx()
        val d = size.minDimension - w
        val topLeft = Offset((size.width - d) / 2f, (size.height - d) / 2f)
        val arcSize = Size(d, d)
        drawArc(c.hair, 0f, 360f, false, topLeft, arcSize, style = Stroke(w))
        if (shown > 0.004f) {
            drawArc(arc, -90f, 360f * shown, false, topLeft, arcSize, style = Stroke(w, cap = StrokeCap.Round))
        }
    }
}

/** 顶栏标题旁的用量环:跟着这条对话最近一次请求的上下文占用变;新对话(id 为空)不画。 */
@Composable
internal fun ChatUsageRing(conversationId: String?, size: Dp = 20.dp, stroke: Dp = 2.5.dp) {
    if (conversationId == null) return
    val context = LocalContext.current
    val store = remember(context) { ConversationStore.shared(context) }
    val usage by remember(store, conversationId) { store.observeUsage(conversationId) }
        .collectAsState(initial = ConversationUsage())
    UsageRing(usageFraction(usage.latest), Modifier.size(size), stroke)
}
