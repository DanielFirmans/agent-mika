package com.wangzan101.mika.game.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wangzan101.mika.chat.ui.rememberAssistantNickname
import com.wangzan101.mika.game.ChessGame
import com.wangzan101.mika.game.ChessStore
import com.wangzan101.mika.ui.theme.MikaIcons
import com.wangzan101.mika.ui.theme.MikaTheme
import java.io.File

private val ROOM_LINES = listOf(
    "You came to visit!",
    "Want a quick game while you wait?",
    "I've been practising chess on clouds.",
    "Care for a ping-pong rally?",
)

/**
 * Mini game hub ported verbatim from cl0udly-mobile (`MascotRoom.kt`):
 * "Mini game" header, live "Your task is running | Back to chat" banner,
 * mascot speech bubble + pixel cloud, big Chess showcase card, and Ping-pong row.
 */
@Composable
fun GameRoomScreen(
    onBack: () -> Unit,
    onOpenChess: () -> Unit,
    onOpenChessHistory: () -> Unit,
    onOpenPong: () -> Unit,
    onNewChess: () -> Unit = onOpenChess,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val c = MikaTheme.colors
    val nickname = rememberAssistantNickname()
    remember(context) {
        ChessGame.start(scope, ChessStore(File(context.filesDir, "chess-game.json")))
        0
    }
    var line by remember { mutableStateOf(ROOM_LINES.first()) }
    var mood by remember { mutableStateOf(CloudMood.Idle) }
    val v = ChessGame.version
    val board = remember(v, ChessGame.current) { ChessGame.pos.board.copyOf() }
    val going = ChessGame.hasGame && !ChessGame.finished
    val primaryBg = if (c.isDark) Color(0xFFF1EFE9) else Color(0xFF18181A)
    val primaryFg = if (c.isDark) Color(0xFF141414) else Color(0xFFFFFFFF)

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
            Text("Mini game", fontSize = 26.sp, fontWeight = FontWeight.Bold, color = c.ink)
        }
        RunningTaskBanner(onBackToChat = onBack)

        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(8.dp))
            AnimatedContent(
                line,
                label = "room-say",
                transitionSpec = { (fadeIn(tween(140)) + scaleIn(tween(180), initialScale = 0.92f)) togetherWith fadeOut(tween(100)) },
            ) { t ->
                Box(
                    Modifier
                        .padding(horizontal = 16.dp)
                        .widthIn(max = 300.dp)
                        .heightIn(min = 44.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(c.surface)
                        .border(1.dp, c.hair, RoundedCornerShape(16.dp))
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(t, fontSize = 15.sp, color = c.ink, textAlign = TextAlign.Center, lineHeight = 21.sp)
                }
            }
            Spacer(Modifier.height(18.dp))
            Box(
                Modifier
                    .size(width = 196.dp, height = 114.dp)
                    .clickable {
                        line = ROOM_LINES.random()
                        mood = if (mood == CloudMood.Happy) CloudMood.Wink else CloudMood.Happy
                    },
                contentAlignment = Alignment.Center,
            ) {
                Canvas(Modifier.fillMaxSize()) {
                    drawIconCloud(0f, 0f, size.width, mood, 0f, 0f, CLOUD_INK, outline = if (c.isDark) null else CLOUD_INK)
                }
            }
            Spacer(Modifier.height(22.dp))

            // Chess showcase card
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(c.surface)
                    .border(1.dp, c.hair, RoundedCornerShape(22.dp))
                    .padding(12.dp),
            ) {
                Box(
                    Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(12.dp)).clickable(onClick = onOpenChess),
                ) {
                    Canvas(Modifier.fillMaxSize()) {
                        drawGameMiniBoard(context, board, ChessGame.hasGame && ChessGame.youBlack)
                    }
                }
                Spacer(Modifier.height(14.dp))
                Column(Modifier.padding(horizontal = 4.dp)) {
                    Text("Chess", fontSize = 24.sp, fontWeight = FontWeight.SemiBold, color = c.ink)
                    val sub = if (ChessGame.hasGame) {
                        if (ChessGame.twoPlayer) "Friend (1v1), ${(ChessGame.moves.size + 1) / 2} moves"
                        else "$nickname, ${chessLevelName(ChessGame.level).lowercase()}, ${(ChessGame.moves.size + 1) / 2} moves"
                    } else {
                        "Play against $nickname or a friend"
                    }
                    Text(sub, fontSize = 13.sp, color = c.ink3, maxLines = 1)
                }
                Spacer(Modifier.height(12.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(
                        Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(14.dp))
                            .background(primaryBg)
                            .clickable(onClick = onOpenChess)
                            .padding(horizontal = 8.dp, vertical = 13.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(if (going) "Continue" else "Play", fontSize = 14.sp, color = primaryFg, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    }
                    Box(
                        Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(14.dp))
                            .background(c.fill)
                            .border(1.dp, c.hair, RoundedCornerShape(14.dp))
                            .clickable(onClick = onNewChess)
                            .padding(horizontal = 8.dp, vertical = 13.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("New game", fontSize = 14.sp, color = c.ink, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    }
                    Row(
                        Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(14.dp))
                            .border(1.dp, c.hair, RoundedCornerShape(14.dp))
                            .clickable(onClick = onOpenChessHistory)
                            .padding(horizontal = 8.dp, vertical = 13.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        Icon(MikaIcons.Clock, contentDescription = null, tint = c.ink, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("History", fontSize = 14.sp, color = c.ink, maxLines = 1)
                    }
                }
            }

            Spacer(Modifier.height(14.dp))

            // Ping-pong row
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(c.surface)
                    .border(1.dp, c.hair, RoundedCornerShape(16.dp))
                    .clickable(onClick = onOpenPong)
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier.size(width = 56.dp, height = 44.dp).clip(RoundedCornerShape(10.dp)).background(c.fill),
                    contentAlignment = Alignment.Center,
                ) {
                    Canvas(Modifier.fillMaxSize()) {
                        val w = size.width
                        val h = size.height
                        val u = 1.dp.toPx()
                        var x = 0f
                        while (x < w) {
                            drawLine(c.ink3.copy(alpha = 0.35f), Offset(x, h / 2), Offset(x + 6 * u, h / 2), 1.5f * u)
                            x += 12 * u
                        }
                        drawRoundRect(c.ink, Offset(w * 0.3f, h * 0.2f), Size(w * 0.2f, 5 * u), CornerRadius(3 * u))
                        drawRoundRect(c.ink, Offset(w * 0.5f, h * 0.78f - 5 * u), Size(w * 0.2f, 5 * u), CornerRadius(3 * u))
                        drawCircle(CLOUD_LILAC, 4.5f * u, Offset(w * 0.6f, h * 0.42f))
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Ping-pong", fontSize = 15.sp, fontWeight = FontWeight.Medium, color = c.ink)
                    Text("Rally against $nickname or 1v1", fontSize = 12.sp, color = c.ink3, maxLines = 1)
                }
                Icon(MikaIcons.Chevron, contentDescription = null, tint = c.ink3, modifier = Modifier.size(16.dp))
            }
        }
    }
}
