package com.wangzan101.mika.teach

import android.os.Handler
import android.os.Looper
import android.view.Gravity
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wangzan101.mika.R
import com.wangzan101.mika.cap.phone.a11y.OverlayPlacement
import com.wangzan101.mika.cap.phone.a11y.OverlayWindow
import com.wangzan101.mika.cap.phone.a11y.ScreenAccessibility
import com.wangzan101.mika.core.learn.teach.TeachPhase
import com.wangzan101.mika.ui.theme.MikaTheme
import com.wangzan101.mika.ui.theme.MikaType
import com.wangzan101.mika.ui.theme.MikaRadius
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * 采集和暂停时贴在屏幕上方的一条。用的是无障碍浮层，和悬浮胶囊同一类窗口，不申请通知权限，也不申请「显示在其他应用上层」。
 * 加不上就返回 false。这条属于 Mika 自己的界面，轨迹里会丢掉。
 */
class TeachChip(
    private val onPause: () -> Unit,
    private val onResume: () -> Unit,
    private val onEnd: () -> Unit,
) {
    private val main = Handler(Looper.getMainLooper())
    private val phase = MutableStateFlow(TeachPhase.Paused)
    private var window: OverlayWindow? = null

    fun visible(): Boolean = window?.isOpen == true

    /** 必须在主线程调用。已经显示时只换文案。 */
    fun show(target: TeachPhase): Boolean {
        if (Looper.myLooper() != Looper.getMainLooper()) return false
        if (target != TeachPhase.Recording && target != TeachPhase.Paused) {
            hideOnMain()
            return false
        }
        phase.value = target
        if (window?.isOpen == true) return true
        val service = ScreenAccessibility.instance.value ?: return false
        val top = service.overlays().area().insetTop + (8 * service.resources.displayMetrics.density).toInt()
        val opened = service.overlays().open(OverlayPlacement(Gravity.TOP or Gravity.CENTER_HORIZONTAL, y = top)) {
            TeachChipBar(phase, onPause, onResume, onEnd)
        } ?: return false
        window = opened
        return opened.isOpen
    }

    fun hide() {
        if (Looper.myLooper() == Looper.getMainLooper()) hideOnMain() else main.post { hideOnMain() }
    }

    private fun hideOnMain() {
        window?.close()
        window = null
    }
}

@Composable
private fun TeachChipBar(
    phase: MutableStateFlow<TeachPhase>,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onEnd: () -> Unit,
) {
    val current by phase.collectAsState()
    val recording = current == TeachPhase.Recording
    MikaTheme {
        val c = MikaTheme.colors
        val pill = RoundedCornerShape(999.dp)
        val finishFg = if (c.accent.luminance() > 0.55f) Color(0xFF111114) else c.onAccent
        Row(
            Modifier
                .padding(horizontal = 8.dp, vertical = 4.dp)
                .shadow(10.dp, pill, clip = false, ambientColor = c.floatShadow.copy(alpha = 0.28f), spotColor = c.floatShadow.copy(alpha = 0.34f))
                .testTag("teach-chip")
                .clip(pill)
                .background(c.surface.copy(alpha = 0.98f))
                .border(1.dp, c.glassEdge.copy(alpha = 0.9f), pill)
                .padding(start = 12.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box(
                    Modifier
                        .size(8.dp)
                        .background(if (recording) c.accent else c.warnSolid, CircleShape),
                )
                Text(
                    stringResource(if (recording) R.string.teach_learning else R.string.teach_paused),
                    style = MikaType.Caption.copy(fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold),
                    color = c.ink,
                    maxLines = 1,
                )
            }
            Box(Modifier.width(1.dp).height(18.dp).background(c.hair))
            ChipPillButton(
                label = stringResource(if (recording) R.string.teach_pause else R.string.teach_resume),
                bg = c.fill,
                fg = c.ink,
                borderColor = c.hair,
                onClick = { if (recording) onPause() else onResume() },
            )
            ChipPillButton(
                label = stringResource(R.string.teach_end),
                bg = c.accent,
                fg = finishFg,
                borderColor = null,
                onClick = onEnd,
            )
        }
    }
}

@Composable
private fun ChipPillButton(label: String, bg: Color, fg: Color, borderColor: Color?, onClick: () -> Unit) {
    val pill = RoundedCornerShape(999.dp)
    Box(
        Modifier
            .clip(pill)
            .background(bg)
            .then(if (borderColor != null) Modifier.border(0.75.dp, borderColor, pill) else Modifier)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            style = MikaType.Caption.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
            color = fg,
            maxLines = 1,
        )
    }
}
