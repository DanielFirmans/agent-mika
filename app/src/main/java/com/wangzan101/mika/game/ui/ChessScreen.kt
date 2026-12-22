package com.wangzan101.mika.game.ui

import android.content.Context
import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wangzan101.mika.chat.ui.rememberAssistantNickname
import com.wangzan101.mika.game.Chess
import com.wangzan101.mika.game.ChessEntry
import com.wangzan101.mika.game.ChessGame
import com.wangzan101.mika.game.ChessStore
import com.wangzan101.mika.ui.components.MikaSwitch
import com.wangzan101.mika.ui.theme.MikaIcons
import com.wangzan101.mika.ui.theme.MikaTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.Random
import kotlin.math.roundToInt

private val IconUndo: ImageVector = ImageVector.Builder("undo", 24.dp, 24.dp, 24f, 24f).apply {
    addPath(
        addPathNodes("M9 14 L4 9 l5 -5 M4 9 h10.5 a5.5 5.5 0 0 1 0 11 H11"),
        stroke = SolidColor(Color.Black),
        strokeLineWidth = 1.8f,
        strokeLineCap = StrokeCap.Round,
        strokeLineJoin = StrokeJoin.Round,
    )
}.build()

private val IconRedo: ImageVector = ImageVector.Builder("redo", 24.dp, 24.dp, 24f, 24f).apply {
    addPath(
        addPathNodes("M15 14 l5 -5 l-5 -5 M20 9 H9.5 a5.5 5.5 0 0 0 0 11 H13"),
        stroke = SolidColor(Color.Black),
        strokeLineWidth = 1.8f,
        strokeLineCap = StrokeCap.Round,
        strokeLineJoin = StrokeJoin.Round,
    )
}.build()

private val IconFlag: ImageVector = ImageVector.Builder("flag", 24.dp, 24.dp, 24f, 24f).apply {
    addPath(
        addPathNodes("M5 21 V4 h12 l-2.5 4.5 L17 13 H5"),
        stroke = SolidColor(Color.Black),
        strokeLineWidth = 1.8f,
        strokeLineCap = StrokeCap.Round,
        strokeLineJoin = StrokeJoin.Round,
    )
}.build()

private val IconChatOff: ImageVector = ImageVector.Builder("chat-off", 24.dp, 24.dp, 24f, 24f).apply {
    addPath(
        addPathNodes("M21 12 a8 8 0 0 1 -11.6 7.1 L4 20 l1 -4.6 A8 8 0 1 1 21 12 z M4 4 l16 16"),
        stroke = SolidColor(Color.Black),
        strokeLineWidth = 1.8f,
        strokeLineCap = StrokeCap.Round,
        strokeLineJoin = StrokeJoin.Round,
    )
}.build()

private val LEVELS = listOf(
    "Beginner" to "Makes lots of mistakes",
    "Casual" to "Plays like a hobbyist",
    "Club player" to "Spots simple traps",
    "Strong" to "Calculates a few moves ahead",
    "Max" to "No mercy",
)

/**
 * Chess screen ported verbatim from cl0udly-mobile (`ChessScreen.kt`):
 * celtic PNG pieces, slate/accent-tinted board, opening wave, capture pixel shards,
 * New game setup page, History page with mini-boards, and tipping-king Result page.
 */
@Composable
fun ChessScreen(onBack: () -> Unit, initialPage: String? = null) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val c = MikaTheme.colors
    remember(context) {
        ChessGame.start(scope, ChessStore(File(context.filesDir, "chess-game.json")))
        0
    }
    var page by remember(initialPage) { mutableStateOf(initialPage ?: if (ChessGame.hasGame) null else "new") }
    val endedBefore = remember { ChessGame.ended }
    var result by remember { mutableStateOf(false) }
    LaunchedEffect(ChessGame.ended) { if (ChessGame.ended != endedBefore) result = true }
    LaunchedEffect(ChessGame.current) { if (!ChessGame.finished) result = false }
    BackHandler(result && ChessGame.finished) { result = false }
    BackHandler(page != null && ChessGame.hasGame) { page = null }
    val v = ChessGame.version

    Box(Modifier.fillMaxSize().background(c.bg).statusBarsPadding()) {
        Column(Modifier.fillMaxSize().navigationBarsPadding().padding(bottom = 8.dp)) {
            ChessTopHeader(
                title = "Chess",
                onBack = {
                    if (page != null && ChessGame.hasGame) page = null
                    else onBack()
                },
            )
            RunningTaskBanner(onBackToChat = onBack)
            PlayerStrip(you = false)
            Box(Modifier.fillMaxWidth()) { Board(context) }
            PlayerStrip(you = true)
            MoveList(v)
            Spacer(Modifier.weight(1f))
            Controls(onNew = { page = "new" }, onHistory = { page = "history" })
        }
        AnimatedVisibility(result && ChessGame.finished, enter = fadeIn(tween(160)), exit = fadeOut(tween(120))) {
            ResultPage(context, onBoard = { result = false }, onNew = { result = false; page = "new" })
        }
        AnimatedVisibility(page == "history", enter = fadeIn(tween(140)) + slideInVertically(tween(160)) { it / 12 }, exit = fadeOut(tween(100))) {
            HistoryPage(context, onClose = { page = null }, onNew = { page = "new" })
        }
        AnimatedVisibility(page == "new", enter = fadeIn(tween(140)) + slideInVertically(tween(160)) { it / 12 }, exit = fadeOut(tween(100))) {
            NewGamePage(context, onClose = { page = null }) { result = false; page = null }
        }
    }
}

@Composable
private fun ChessTopHeader(title: String, onBack: () -> Unit) {
    val c = MikaTheme.colors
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
        Text(title, fontSize = 26.sp, fontWeight = FontWeight.Bold, color = c.ink)
    }
}

// ---------- board ----------

@Composable
private fun Board(context: Context) {
    val c = MikaTheme.colors
    val haptic = LocalHapticFeedback.current
    val measurer = rememberTextMeasurer()
    var selected by remember { mutableIntStateOf(-1) }
    var dragFrom by remember { mutableIntStateOf(-1) }
    var dragAt by remember { mutableStateOf(Offset.Zero) }
    var promo by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var dropped by remember { mutableStateOf(false) }
    val slide = remember { Animatable(1f) }
    val intro = remember { Animatable(0f) }
    LaunchedEffect(ChessGame.current) { intro.snapTo(0f); intro.animateTo(1f, tween(700, easing = LinearEasing)) }
    val shatter = remember { Animatable(1f) }
    var shard by remember { mutableIntStateOf(0) }
    var shardAt by remember { mutableIntStateOf(-1) }
    val capturesSeen = remember { intArrayOf(ChessGame.captures) }
    LaunchedEffect(ChessGame.captures) {
        if (ChessGame.captures == capturesSeen[0]) return@LaunchedEffect
        capturesSeen[0] = ChessGame.captures
        shard = ChessGame.captured
        shardAt = ChessGame.capturedAt
        shatter.snapTo(0f)
        shatter.animateTo(1f, tween(560, easing = LinearOutSlowInEasing))
    }
    var seen by remember { mutableIntStateOf(-1) }

    val v = ChessGame.version
    val flip = ChessGame.youBlack
    val legal = remember(v, ChessGame.thinking) { if (ChessGame.yourTurn) ChessGame.pos.legal() else emptyList() }
    val targets = remember(legal, selected) { legal.filter { Chess.from(it) == selected }.map { Chess.dest(it) }.toSet() }

    val count = ChessGame.moves.size
    LaunchedEffect(count) {
        val grew = seen >= 0 && count == seen + 1
        seen = count
        if (!grew || dropped) {
            dropped = false
            slide.snapTo(1f)
            return@LaunchedEffect
        }
        slide.snapTo(0f)
        slide.animateTo(1f, tween(140, easing = FastOutSlowInEasing))
    }
    LaunchedEffect(v) { if (!ChessGame.yourTurn) selected = -1 }

    // Slate board identical to cl0udly's dark/light look (neutral grey accent yields #6F7886 slate).
    val base = if (c.isDark) Color(0xFFDCDCD5) else Color(0xFFF0F0EA)
    val tint = Color(0xFF6F7886)
    val light = lerp(base, tint, 0.13f)
    val dark = lerp(base, tint, 0.56f).let { if (c.isDark) lerp(it, Color.Black, 0.08f) else it }
    val mark = Color(0xFFFFE066)
    val danger = c.bad

    fun squareAt(o: Offset, side: Float): Int {
        val col = (o.x / side).toInt()
        val row = (o.y / side).toInt()
        if (col !in 0..7 || row !in 0..7) return -1
        return if (flip) row * 8 + (7 - col) else (7 - row) * 8 + col
    }

    fun topLeft(sq: Int, side: Float): Offset {
        val col = if (flip) 7 - Chess.file(sq) else Chess.file(sq)
        val row = if (flip) Chess.rank(sq) else 7 - Chess.rank(sq)
        return Offset(col * side, row * side)
    }

    fun tryMove(from: Int, to: Int, byDrag: Boolean): Boolean {
        val now = if (ChessGame.yourTurn) ChessGame.pos.legal() else emptyList()
        val m = now.filter { Chess.from(it) == from && Chess.dest(it) == to }
        if (m.isEmpty()) return false
        selected = -1
        if (m.size > 1) {
            promo = from to to
            return true
        }
        dropped = byDrag
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        ChessGame.play(m.first())
        return true
    }

    Box(Modifier.fillMaxWidth().aspectRatio(1f)) {
        Canvas(
            Modifier.fillMaxSize().pointerInput(flip) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    val side = size.width / 8f
                    val sq = squareAt(down.position, side)
                    if (sq < 0 || promo != null) return@awaitEachGesture
                    val piece = ChessGame.pos.board[sq]
                    val mine = piece != 0 && (ChessGame.twoPlayer && Chess.isBlack(piece) == ChessGame.pos.black || !ChessGame.twoPlayer && Chess.isBlack(piece) == ChessGame.youBlack) && ChessGame.yourTurn
                    if (!mine) {
                        if (selected >= 0 && !tryMove(selected, sq, false)) selected = -1
                        return@awaitEachGesture
                    }
                    val again = selected == sq
                    selected = sq
                    dragAt = down.position
                    var moved = false
                    while (true) {
                        val e = awaitPointerEvent()
                        val ch = e.changes.firstOrNull { it.id == down.id } ?: break
                        if (!ch.pressed) break
                        if (!moved && (ch.position - down.position).getDistance() > viewConfiguration.touchSlop) {
                            moved = true
                            dragFrom = sq
                        }
                        if (moved) {
                            dragAt = ch.position
                            ch.consume()
                        }
                    }
                    dragFrom = -1
                    val to = squareAt(dragAt, side)
                    if (moved) {
                        if (to != sq) tryMove(sq, to, true)
                    } else if (again) {
                        selected = -1
                    }
                }
            },
        ) {
            ChessGame.version
            val side = size.width / 8f
            val pos = ChessGame.pos
            val last = ChessGame.lastMove()
            fun wave(sq: Int, lag: Float): Float {
                val tl = topLeft(sq, side)
                val d = (tl.x + tl.y) / side / 14f * 0.55f + lag
                val t = ((intro.value - d) / 0.4f).coerceIn(0f, 1f)
                return 1f - (1f - t) * (1f - t) * (1f - t)
            }
            for (sq in 0 until 64) {
                val tl = topLeft(sq, side)
                val isLight = (Chess.file(sq) + Chess.rank(sq)) % 2 == 1
                val w = wave(sq, 0f)
                val inset = (1f - w) * side * 0.3f
                drawRect((if (isLight) light else dark).copy(alpha = w), tl + Offset(inset, inset), Size(side - 2 * inset, side - 2 * inset))
                if (last != null && (sq == Chess.from(last) || sq == Chess.dest(last))) drawRect(mark.copy(alpha = 0.42f), tl, Size(side, side))
                if (sq == selected) drawRect(mark.copy(alpha = 0.6f), tl, Size(side, side))
            }
            if (pos.inCheck()) {
                val k = pos.king(pos.black)
                if (k >= 0) {
                    val tl = topLeft(k, side)
                    drawCircle(danger.copy(alpha = 0.55f), side * 0.48f, tl + Offset(side / 2, side / 2))
                }
            }
            val style = TextStyle(fontSize = (side * 0.16f / density).sp, fontWeight = FontWeight.SemiBold)
            for (i in 0 until 8) {
                val fileSq = if (flip) 63 - i else i
                val f = Chess.file(fileSq)
                val fileTl = Offset(i * side, 7 * side)
                val fileLight = (Chess.file(fileSq) + Chess.rank(fileSq)) % 2 == 1
                val t = measurer.measure("${'a' + f}", style.copy(color = if (fileLight) dark else light))
                drawText(t, topLeft = fileTl + Offset(side - t.size.width - side * 0.06f, side - t.size.height - side * 0.02f))
                val r = if (flip) i else 7 - i
                val leftSq = r * 8 + (if (flip) 7 else 0)
                val leftLight = (Chess.file(leftSq) + Chess.rank(leftSq)) % 2 == 1
                val tr = measurer.measure("${r + 1}", style.copy(color = if (leftLight) dark else light))
                drawText(tr, topLeft = Offset(side * 0.06f, i * side + side * 0.03f))
            }
            val sliding = if (last != null && slide.value < 1f) Chess.dest(last) else -1
            for (sq in 0 until 64) {
                val p = pos.board[sq]
                if (p == 0 || sq == dragFrom || sq == sliding) continue
                val w = wave(sq, 0.12f)
                drawPiece(context, p, topLeft(sq, side) - Offset(0f, (1f - w) * side * 0.7f), side, alpha = w)
            }
            if (shatter.value < 1f && shardAt >= 0) drawShards(context, shard, topLeft(shardAt, side), side, shatter.value, shardAt)
            for (t in targets) {
                val ctr = topLeft(t, side) + Offset(side / 2, side / 2)
                if (pos.board[t] != 0) drawCircle(Color.Black.copy(alpha = 0.16f), side * 0.44f, ctr, style = Stroke(side * 0.08f))
                else drawCircle(Color.Black.copy(alpha = 0.16f), side * 0.16f, ctr)
            }
            if (sliding >= 0 && last != null) {
                val a = topLeft(Chess.from(last), side)
                val b = topLeft(sliding, side)
                drawPiece(context, pos.board[sliding], a + (b - a) * slide.value, side)
            }
            if (dragFrom >= 0) {
                val p = pos.board[dragFrom]
                if (p != 0) {
                    val s = side * 1.15f
                    drawPiece(context, p, dragAt - Offset(s / 2, s * 0.75f), s)
                }
            }
        }
        promo?.let { (from, to) ->
            PromoPicker(context, ChessGame.youBlack, onPick = { kind ->
                promo = null
                ChessGame.pos.legal().firstOrNull { Chess.from(it) == from && Chess.dest(it) == to && Chess.promo(it) == kind }?.let {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    ChessGame.play(it)
                }
            }, onCancel = { promo = null })
        }
    }
}

@Composable
private fun PromoPicker(context: Context, black: Boolean, onPick: (Int) -> Unit, onCancel: () -> Unit) {
    val c = MikaTheme.colors
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)).clickable { onCancel() }, contentAlignment = Alignment.Center) {
        Row(
            Modifier.clip(RoundedCornerShape(16.dp)).background(c.surface).border(1.dp, c.hair, RoundedCornerShape(16.dp)).padding(8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            listOf(Chess.QUEEN, Chess.ROOK, Chess.BISHOP, Chess.KNIGHT).forEach { k ->
                Box(Modifier.size(60.dp).clip(RoundedCornerShape(12.dp)).background(c.fill).clickable { onPick(k) }) {
                    Canvas(Modifier.fillMaxSize()) { drawPiece(context, k or (if (black) Chess.BLACK else 0), Offset.Zero, size.width) }
                }
            }
        }
    }
}

// ---------- player strips & move list ----------

@Composable
private fun PlayerStrip(you: Boolean) {
    val c = MikaTheme.colors
    val context = LocalContext.current
    val nickname = rememberAssistantNickname()
    ChessGame.version
    val line = ChessGame.line
    var said by remember { mutableStateOf("") }
    if (!you) LaunchedEffect(line, ChessGame.talk) {
        if (!ChessGame.talk || line.isEmpty()) {
            said = ""
            return@LaunchedEffect
        }
        said = line
        delay(6000)
        said = ""
    }
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(40.dp).clip(RoundedCornerShape(8.dp)).background(c.fill),
            contentAlignment = Alignment.Center,
        ) {
            if (you) {
                Icon(MikaIcons.Person, contentDescription = null, tint = c.ink3, modifier = Modifier.size(22.dp))
            } else {
                val mood = when (ChessGame.mood) {
                    "happy" -> CloudMood.Happy
                    "angry" -> CloudMood.Angry
                    "surprised" -> CloudMood.Surprised
                    else -> if (ChessGame.thinking) CloudMood.Drowsy else CloudMood.Idle
                }
                Canvas(Modifier.size(width = 32.dp, height = 19.dp)) {
                    drawIconCloud(0f, 0f, size.width, mood, 0f, 0f, CLOUD_INK, outline = if (c.isDark) null else CLOUD_INK)
                }
            }
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    when {
                        ChessGame.twoPlayer && you -> "Player 1"
                        ChessGame.twoPlayer -> "Player 2"
                        you -> "You"
                        else -> nickname
                    },
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = c.ink,
                    maxLines = 1,
                )
                if (!you && !ChessGame.twoPlayer) {
                    Spacer(Modifier.width(6.dp))
                    Text(
                        LEVELS[(ChessGame.level - 1).coerceIn(0, 4)].first,
                        fontSize = 13.sp,
                        color = c.ink3,
                        maxLines = 1,
                    )
                }
            }
            AnimatedContent(said, label = "said", transitionSpec = { fadeIn(tween(120)) togetherWith fadeOut(tween(90)) }) { t ->
                if (t.isEmpty()) Captured(context, byYou = you)
                else Text(t, fontSize = 13.sp, lineHeight = 17.sp, maxLines = 2, color = c.ink2, modifier = Modifier.padding(top = 2.dp))
            }
        }
        if (!you && ChessGame.twoPlayer) {
            Icon(MikaIcons.Person, contentDescription = null, tint = c.ink3, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
        }
        if (!you && ChessGame.thinking) {
            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = c.ink3)
        }
        if (!ChessGame.finished && !(!you && ChessGame.thinking) && (ChessGame.pos.black == ChessGame.youBlack) == you) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(c.ink))
        }
    }
}

@Composable
private fun Captured(context: Context, byYou: Boolean) {
    val c = MikaTheme.colors
    ChessGame.version
    val board = ChessGame.pos.board
    val takenColor = if (byYou) !ChessGame.youBlack else ChessGame.youBlack
    val full = mapOf(Chess.PAWN to 8, Chess.KNIGHT to 2, Chess.BISHOP to 2, Chess.ROOK to 2, Chess.QUEEN to 1)
    fun left(black: Boolean, k: Int) = board.count { it != 0 && Chess.kind(it) == k && Chess.isBlack(it) == black }
    val taken = full.flatMap { (k, n) -> List((n - left(takenColor, k)).coerceAtLeast(0)) { k } }
    fun material(black: Boolean) = board.sumOf { if (it != 0 && Chess.isBlack(it) == black) Chess.worth(Chess.kind(it)) else 0 }
    val lead = material(!takenColor) - material(takenColor)
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (taken.isNotEmpty()) Canvas(Modifier.size(width = (taken.size * 11 + 8).dp, height = 18.dp)) {
            val s = size.height
            taken.forEachIndexed { i, k -> drawPiece(context, k or (if (takenColor) Chess.BLACK else 0), Offset(i * 11.dp.toPx(), 0f), s) }
        }
        if (lead > 0) Text("+$lead", fontSize = 12.sp, color = c.ink3, modifier = Modifier.padding(start = 4.dp))
    }
}

@Composable
private fun MoveList(v: Int) {
    val c = MikaTheme.colors
    val scroll = rememberScrollState()
    val sans = remember(v) { ChessGame.sans.toList() }
    LaunchedEffect(sans.size) { scroll.animateScrollTo(scroll.maxValue) }
    if (sans.isEmpty()) {
        Text(
            if (ChessGame.youBlack) "You play black" else "You play white",
            fontSize = 13.sp,
            color = c.ink3,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp),
        )
        return
    }
    Row(
        Modifier.fillMaxWidth().horizontalScroll(scroll).padding(horizontal = 14.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        sans.chunked(2).forEachIndexed { i, pair ->
            Text("${i + 1}.", fontSize = 13.sp, color = c.ink3)
            Spacer(Modifier.width(4.dp))
            pair.forEachIndexed { j, s ->
                val lastOne = i * 2 + j == sans.size - 1
                Text(
                    s,
                    fontSize = 13.sp,
                    color = if (lastOne) c.ink else c.ink2,
                    fontWeight = if (lastOne) FontWeight.SemiBold else FontWeight.Normal,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(if (lastOne) c.fill else Color.Transparent)
                        .padding(horizontal = 5.dp, vertical = 2.dp),
                )
            }
            Spacer(Modifier.width(10.dp))
        }
    }
}

@Composable
private fun Controls(onNew: () -> Unit, onHistory: () -> Unit) {
    ChessGame.version
    Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        ControlBtn(IconUndo, "Undo", enabled = ChessGame.moves.isNotEmpty(), modifier = Modifier.weight(1f)) { ChessGame.takeBack() }
        ControlBtn(IconRedo, "Redo", enabled = ChessGame.canRedo, modifier = Modifier.weight(1f)) { ChessGame.redo() }
        ControlBtn(IconFlag, "Resign", enabled = !ChessGame.finished && ChessGame.moves.isNotEmpty(), modifier = Modifier.weight(1f)) { ChessGame.resign() }
        ControlBtn(MikaIcons.Clock, "History", enabled = true, modifier = Modifier.weight(1f)) { onHistory() }
        ControlBtn(MikaIcons.Plus, "New game", enabled = true, primary = true, modifier = Modifier.weight(1f)) { onNew() }
    }
}

@Composable
private fun ControlBtn(
    icon: ImageVector,
    label: String,
    enabled: Boolean,
    modifier: Modifier,
    primary: Boolean = false,
    onClick: () -> Unit,
) {
    val c = MikaTheme.colors
    val primaryBg = if (c.isDark) Color(0xFFF1EFE9) else Color(0xFF18181A)
    val primaryFg = if (c.isDark) Color(0xFF141414) else Color(0xFFFFFFFF)
    val fg = when {
        primary -> primaryFg
        enabled -> c.ink
        else -> c.ink3.copy(alpha = 0.45f)
    }
    Column(
        modifier
            .clip(RoundedCornerShape(14.dp))
            .background(if (primary) primaryBg else c.surface)
            .border(1.dp, if (primary) primaryBg else c.hair, RoundedCornerShape(14.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 9.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, contentDescription = label, tint = fg, modifier = Modifier.size(20.dp))
        Spacer(Modifier.height(3.dp))
        Text(label, fontSize = 11.sp, color = fg, maxLines = 1, fontWeight = if (primary) FontWeight.SemiBold else FontWeight.Medium)
    }
}

// ---------- result page ----------

@Composable
private fun ResultPage(context: Context, onBoard: () -> Unit, onNew: () -> Unit) {
    val c = MikaTheme.colors
    val end = ChessGame.over
    val outcome = ChessGame.outcome()
    val (title, why) = when (outcome) {
        "win" -> "Victory" to "Checkmate"
        "loss" -> "Defeat" to "Checkmate"
        "resigned" -> "You resigned" to "The rival takes it"
        else -> "Draw" to when (end) {
            Chess.End.Stalemate -> "Stalemate"
            Chess.End.FiftyMoves -> "50 moves without a capture"
            Chess.End.Repetition -> "The same position three times"
            Chess.End.Material -> "Not enough pieces to mate"
            else -> "The game is over"
        }
    }
    val tip = remember { Animatable(0f) }
    val rise = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        launch { rise.animateTo(1f, tween(260, easing = FastOutSlowInEasing)) }
        delay(220)
        tip.animateTo(1f, tween(620, easing = CubicBezierEasing(0.5f, 0f, 0.9f, 0.6f)))
        tip.animateTo(0.95f, tween(90))
        tip.animateTo(1f, tween(110))
    }
    val yourKing = Chess.KING or (if (ChessGame.youBlack) Chess.BLACK else 0)
    val theirKing = Chess.KING or (if (ChessGame.youBlack) 0 else Chess.BLACK)
    val primaryBg = if (c.isDark) Color(0xFFF1EFE9) else Color(0xFF18181A)
    val primaryFg = if (c.isDark) Color(0xFF141414) else Color(0xFFFFFFFF)
    Column(
        Modifier.fillMaxSize().background(c.bg).clickable(enabled = false) {}.navigationBarsPadding().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Canvas(Modifier.size(width = 240.dp, height = 120.dp)) {
            val s = size.height * 0.9f
            val floor = size.height
            drawLine(c.hair, Offset(0f, floor - 1f), Offset(size.width, floor - 1f), 1.dp.toPx())
            if (outcome == "draw") {
                drawPiece(context, yourKing, Offset(size.width / 2 - s * 0.95f, floor - s), s)
                drawPiece(context, theirKing, Offset(size.width / 2 - s * 0.05f, floor - s), s)
            } else {
                val fallen = if (outcome == "win") theirKing else yourKing
                val x = size.width / 2 - s / 2 + s * 0.4f * tip.value
                rotate(-90f * tip.value, pivot = Offset(x + s * 0.2f, floor)) {
                    drawPiece(context, fallen, Offset(x, floor - s), s)
                }
            }
        }
        Spacer(Modifier.height(28.dp))
        Box(Modifier.graphicsLayer { alpha = rise.value; translationY = (1f - rise.value) * 24.dp.toPx() }) {
            Text(title, fontSize = 40.sp, fontWeight = FontWeight.SemiBold, color = c.ink, textAlign = TextAlign.Center)
        }
        Spacer(Modifier.height(4.dp))
        Text(why, fontSize = 15.sp, color = c.ink3, textAlign = TextAlign.Center)
        Spacer(Modifier.height(28.dp))

        val entry = ChessGame.games.firstOrNull { it.id == ChessGame.current }
        val minutes = entry?.let { ((it.updated - it.started) / 60_000).coerceAtLeast(1) } ?: 1
        val board = ChessGame.pos.board
        fun material(black: Boolean) = board.sumOf { if (it != 0 && Chess.isBlack(it) == black) Chess.worth(Chess.kind(it)) else 0 }
        val lead = material(ChessGame.youBlack) - material(!ChessGame.youBlack)
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).clip(RoundedCornerShape(16.dp)).border(1.dp, c.hair, RoundedCornerShape(16.dp))) {
            ResultStat("${(ChessGame.moves.size + 1) / 2}", "moves", Modifier.weight(1f))
            Box(Modifier.width(1.dp).fillMaxHeight().background(c.hair))
            ResultStat("$minutes", "minutes", Modifier.weight(1f))
            Box(Modifier.width(1.dp).fillMaxHeight().background(c.hair))
            ResultStat(if (lead > 0) "+$lead" else "$lead", "material", Modifier.weight(1f))
        }
        if (ChessGame.talk && ChessGame.line.isNotEmpty()) {
            Spacer(Modifier.height(14.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                val face = if (outcome == "win") CloudMood.Angry else if (outcome == "draw") CloudMood.Idle else CloudMood.Happy
                Canvas(Modifier.size(width = 34.dp, height = 20.dp)) {
                    drawIconCloud(0f, 0f, size.width, face, 0f, 0f, CLOUD_INK, outline = if (c.isDark) null else CLOUD_INK)
                }
                Spacer(Modifier.width(10.dp))
                Text(ChessGame.line, fontSize = 14.sp, color = c.ink3, maxLines = 2)
            }
        }
        Spacer(Modifier.height(28.dp))
        Box(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(primaryBg).clickable {
                ChessGame.newGame(ChessGame.youBlack, ChessGame.level, ChessGame.twoPlayer)
                onBoard()
            }.padding(vertical = 15.dp),
            contentAlignment = Alignment.Center,
        ) { Text("Rematch", fontSize = 16.sp, color = primaryFg, fontWeight = FontWeight.SemiBold) }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(
                Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).border(1.dp, c.hair, RoundedCornerShape(14.dp)).clickable(onClick = onNew).padding(vertical = 12.dp),
                contentAlignment = Alignment.Center,
            ) { Text("New game", fontSize = 14.sp, color = c.ink) }
            Box(
                Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).border(1.dp, c.hair, RoundedCornerShape(14.dp)).clickable(onClick = onBoard).padding(vertical = 12.dp),
                contentAlignment = Alignment.Center,
            ) { Text("Look at the board", fontSize = 14.sp, color = c.ink) }
        }
    }
}

@Composable
private fun ResultStat(value: String, label: String, modifier: Modifier) {
    val c = MikaTheme.colors
    Column(modifier.padding(vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, fontSize = 22.sp, fontWeight = FontWeight.SemiBold, color = c.ink)
        Text(label, fontSize = 12.sp, color = c.ink3)
    }
}

// ---------- history page ----------

@Composable
private fun HistoryPage(context: Context, onClose: () -> Unit, onNew: () -> Unit) {
    val c = MikaTheme.colors
    val games = ChessGame.games
    val primaryBg = if (c.isDark) Color(0xFFF1EFE9) else Color(0xFF18181A)
    val primaryFg = if (c.isDark) Color(0xFF141414) else Color(0xFFFFFFFF)
    Column(Modifier.fillMaxSize().background(c.bg).statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Games", fontSize = 24.sp, fontWeight = FontWeight.SemiBold, color = c.ink, modifier = Modifier.weight(1f))
            if (ChessGame.hasGame) {
                Box(Modifier.size(40.dp).clip(CircleShape).clickable(onClick = onClose), contentAlignment = Alignment.Center) {
                    Icon(MikaIcons.Close, contentDescription = "Close", tint = c.ink3, modifier = Modifier.size(22.dp))
                }
            }
        }
        if (games.isEmpty()) Text("No games yet", fontSize = 14.sp, color = c.ink3, modifier = Modifier.padding(horizontal = 16.dp))
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val leaving = remember { mutableStateListOf<String>() }
            val scope = rememberCoroutineScope()
            games.forEach { g ->
                key(g.id) {
                    AnimatedVisibility(g.id !in leaving, exit = fadeOut(tween(140)) + shrinkVertically(tween(200))) {
                        HistoryRow(context, g, g.id == ChessGame.current, { ChessGame.open(g.id); onClose() }) {
                            leaving += g.id
                            scope.launch {
                                delay(200)
                                ChessGame.delete(g.id)
                                leaving -= g.id
                            }
                        }
                    }
                }
            }
        }
        Box(
            Modifier.padding(16.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(primaryBg).clickable(onClick = onNew).padding(vertical = 15.dp),
            contentAlignment = Alignment.Center,
        ) { Text("New game", fontSize = 16.sp, color = primaryFg, fontWeight = FontWeight.SemiBold) }
    }
}

@Composable
private fun HistoryRow(context: Context, g: ChessEntry, now: Boolean, onOpen: () -> Unit, onDelete: () -> Unit) {
    val c = MikaTheme.colors
    val nickname = rememberAssistantNickname()
    var sure by remember { mutableStateOf(false) }
    LaunchedEffect(sure) { if (sure) { delay(3000); sure = false } }
    val board = remember(g.id, g.moves.size) {
        Chess.Position().also { p -> g.moves.forEach { u -> p.parse(u)?.let(p::play) } }.board.copyOf()
    }
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(if (now) c.fill else c.surface)
            .border(1.dp, c.hair, RoundedCornerShape(16.dp)).clickable(onClick = onOpen).padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Canvas(Modifier.size(64.dp).clip(RoundedCornerShape(8.dp))) { drawMiniBoard(context, board, g.black) }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                if (g.twoPlayer) "Friend (1v1)" else "$nickname, ${LEVELS[(g.level - 1).coerceIn(0, 4)].first.lowercase()}",
                fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = c.ink, maxLines = 1,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                val (word, color) = when (g.result) {
                    "win" -> "Victory" to c.ok
                    "loss" -> "Defeat" to c.ink
                    "resigned" -> "You resigned" to c.ink
                    "draw" -> "Draw" to c.ink
                    else -> (if (now) "On the board" else "Not finished") to c.ink3
                }
                Text(word, fontSize = 13.sp, color = color, fontWeight = FontWeight.Medium)
                Spacer(Modifier.width(8.dp))
                Text("${(g.moves.size + 1) / 2} moves", fontSize = 13.sp, color = c.ink3)
            }
            Text(SimpleDateFormat("d MMM, HH:mm", Locale.getDefault()).format(Date(g.updated)), fontSize = 12.sp, color = c.ink3)
        }
        if (sure) {
            Box(Modifier.clip(RoundedCornerShape(10.dp)).background(c.bad).clickable(onClick = onDelete).padding(horizontal = 12.dp, vertical = 8.dp)) {
                Text("Delete", fontSize = 13.sp, color = Color.White, fontWeight = FontWeight.Medium)
            }
        } else {
            Box(Modifier.size(40.dp).clip(CircleShape).clickable { sure = true }, contentAlignment = Alignment.Center) {
                Icon(MikaIcons.Trash, contentDescription = "Delete", tint = c.ink3, modifier = Modifier.size(20.dp))
            }
        }
    }
}

internal fun chessLevelName(level: Int): String = LEVELS[(level - 1).coerceIn(0, 4)].first

internal fun DrawScope.drawGameMiniBoard(context: Context, board: IntArray, flip: Boolean) =
    drawMiniBoard(context, board, flip)

private fun DrawScope.drawMiniBoard(context: Context, board: IntArray, flip: Boolean) {
    val side = size.width / 8f
    val tint = Color(0xFF6F7886)
    val base = Color(0xFFE8E8E2)
    val light = lerp(base, tint, 0.13f)
    val dark = lerp(base, tint, 0.56f)
    for (sq in 0 until 64) {
        val col = if (flip) 7 - Chess.file(sq) else Chess.file(sq)
        val row = if (flip) Chess.rank(sq) else 7 - Chess.rank(sq)
        val tl = Offset(col * side, row * side)
        drawRect(if ((Chess.file(sq) + Chess.rank(sq)) % 2 == 1) light else dark, tl, Size(side + 0.5f, side + 0.5f))
        if (board[sq] != 0) drawPiece(context, board[sq], tl, side)
    }
}

// ---------- new game page ----------

@Composable
private fun NewGamePage(context: Context, onClose: () -> Unit, onDone: () -> Unit) {
    val c = MikaTheme.colors
    val nickname = rememberAssistantNickname()
    var side by remember { mutableStateOf(if (ChessGame.youBlack) "black" else "white") }
    var twoPlayer by remember { mutableStateOf(ChessGame.twoPlayer) }
    var level by remember { mutableIntStateOf(ChessGame.level) }
    var talk by remember { mutableStateOf(ChessGame.talk) }
    val primaryBg = if (c.isDark) Color(0xFFF1EFE9) else Color(0xFF18181A)
    val primaryFg = if (c.isDark) Color(0xFF141414) else Color(0xFFFFFFFF)

    Column(Modifier.fillMaxSize().background(c.bg).statusBarsPadding().navigationBarsPadding()) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            Row(Modifier.padding(top = 8.dp, bottom = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("New game", fontSize = 24.sp, fontWeight = FontWeight.SemiBold, color = c.ink, modifier = Modifier.weight(1f))
                if (ChessGame.hasGame) {
                    Box(Modifier.size(40.dp).clip(CircleShape).clickable(onClick = onClose), contentAlignment = Alignment.Center) {
                        Icon(MikaIcons.Close, contentDescription = "Close", tint = c.ink3, modifier = Modifier.size(22.dp))
                    }
                }
            }

            SectionLabel("Rival")
            Row(
                Modifier.fillMaxWidth().height(IntrinsicSize.Max),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                ChoiceCard(nickname, "Built-in engine, fast", !twoPlayer, Modifier.weight(1f).fillMaxHeight(), { twoPlayer = false }) {
                    Canvas(Modifier.size(width = 34.dp, height = 20.dp)) {
                        drawIconCloud(0f, 0f, size.width, CloudMood.Happy, 0f, 0f, CLOUD_INK, outline = if (c.isDark) null else CLOUD_INK)
                    }
                }
                ChoiceCard("Friend (1v1)", "Pass & play on phone", twoPlayer, Modifier.weight(1f).fillMaxHeight(), { twoPlayer = true }) {
                    Icon(MikaIcons.Person, contentDescription = null, tint = c.ink, modifier = Modifier.size(24.dp))
                }
            }

            if (!twoPlayer) {
                Spacer(Modifier.height(22.dp))
                SectionLabel("Difficulty")
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).border(1.dp, c.hair, RoundedCornerShape(14.dp))) {
                    LEVELS.forEachIndexed { i, (name, what) ->
                        val on = level == i + 1
                        Row(
                            Modifier.fillMaxWidth().background(if (on) c.fill else Color.Transparent)
                                .clickable { level = i + 1 }
                                .padding(horizontal = 14.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                Modifier.size(26.dp).clip(CircleShape).background(if (on) c.ink else c.surface),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text("${i + 1}", fontSize = 13.sp, color = if (on) c.bg else c.ink3, fontWeight = FontWeight.SemiBold)
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(name, fontSize = 15.sp, color = c.ink, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal)
                                Text(what, fontSize = 12.sp, color = c.ink3)
                            }
                            if (on) Icon(MikaIcons.Check, contentDescription = null, tint = c.ink, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }

            Spacer(Modifier.height(22.dp))
            SectionLabel(if (twoPlayer) "Player 1 color" else "Your color")
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                listOf("white" to "White", "random" to "Random", "black" to "Black").forEach { (id, label) ->
                    val on = side == id
                    Column(
                        Modifier.weight(1f)
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (on) c.fill else c.surface)
                            .border(if (on) 2.dp else 1.dp, if (on) c.ink else c.hair, RoundedCornerShape(14.dp))
                            .clickable { side = id }
                            .padding(vertical = 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Canvas(Modifier.size(44.dp)) {
                            when (id) {
                                "white" -> drawPiece(context, Chess.KING, Offset.Zero, size.width)
                                "black" -> drawPiece(context, Chess.KING or Chess.BLACK, Offset.Zero, size.width)
                                else -> {
                                    clipRect(right = size.width / 2) { drawPiece(context, Chess.KING, Offset.Zero, size.width) }
                                    clipRect(left = size.width / 2) { drawPiece(context, Chess.KING or Chess.BLACK, Offset.Zero, size.width) }
                                }
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(label, fontSize = 13.sp, color = c.ink, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal)
                    }
                }
            }

            if (!twoPlayer) {
                Spacer(Modifier.height(22.dp))
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).border(1.dp, c.hair, RoundedCornerShape(14.dp))
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Talk during the game", fontSize = 15.sp, color = c.ink)
                        Text("$nickname comments on your moves. You can turn it off during the game too.", fontSize = 12.sp, color = c.ink3, lineHeight = 16.sp)
                    }
                    Spacer(Modifier.width(10.dp))
                    MikaSwitch(checked = talk, onCheckedChange = { talk = it })
                }
            }
            Spacer(Modifier.height(16.dp))
        }
        Box(
            Modifier.padding(16.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(primaryBg).clickable {
                val black = when (side) {
                    "black" -> true
                    "white" -> false
                    else -> Math.random() < 0.5
                }
                ChessGame.talkOn(talk)
                ChessGame.newGame(black, level, twoPlayer)
                onDone()
            }.padding(vertical = 15.dp),
            contentAlignment = Alignment.Center,
        ) { Text("Play", fontSize = 16.sp, color = primaryFg, fontWeight = FontWeight.SemiBold) }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(text, fontSize = 13.sp, color = MikaTheme.colors.ink3, fontWeight = FontWeight.Medium, modifier = Modifier.padding(bottom = 8.dp))
}

@Composable
private fun ChoiceCard(
    title: String,
    sub: String,
    on: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
    icon: @Composable () -> Unit,
) {
    val c = MikaTheme.colors
    Column(
        modifier
            .clip(RoundedCornerShape(16.dp))
            .background(if (on) c.fill else c.surface)
            .border(if (on) 2.dp else 1.dp, if (on) c.ink else c.hair, RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(14.dp),
    ) {
        Box(Modifier.height(28.dp), contentAlignment = Alignment.CenterStart) { icon() }
        Spacer(Modifier.height(8.dp))
        Text(title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = c.ink, maxLines = 1)
        Text(sub, fontSize = 12.sp, color = c.ink3, lineHeight = 16.sp)
    }
}

// ---------- pieces (celtic set by Maurizio Monge, MIT) ----------

private object PieceArt {
    private val cache = HashMap<Int, ImageBitmap?>()
    fun of(context: Context, p: Int): ImageBitmap? = cache.getOrPut(p) {
        val name = (if (Chess.isBlack(p)) "b" else "w") + " PNBRQK"[Chess.kind(p)]
        runCatching {
            context.assets.open("chess/$name.png").use { BitmapFactory.decodeStream(it)?.asImageBitmap() }
        }.getOrNull()
    }
}

private fun DrawScope.drawPiece(context: Context, p: Int, at: Offset, s: Float, alpha: Float = 1f) {
    if (p == 0 || alpha <= 0f) return
    val img = PieceArt.of(context, p) ?: return
    drawImage(
        img,
        dstOffset = IntOffset(at.x.roundToInt(), at.y.roundToInt()),
        dstSize = IntSize(s.roundToInt(), s.roundToInt()),
        alpha = alpha,
        filterQuality = FilterQuality.High,
    )
}

private fun DrawScope.drawShards(context: Context, p: Int, at: Offset, side: Float, t: Float, seed: Int) {
    val img = PieceArt.of(context, p) ?: return
    val n = 6
    val src = img.width / n
    val cell = side / n
    val rnd = Random(seed * 7919L + p)
    val e = 1f - (1f - t) * (1f - t)
    for (j in 0 until n) for (i in 0 until n) {
        val cx = (i + 0.5f) / n - 0.5f
        val cy = (j + 0.5f) / n - 0.5f
        val vx = cx * 1.8f + (rnd.nextFloat() - 0.5f) * 0.8f
        val vy = cy * 1.8f - 0.9f + (rnd.nextFloat() - 0.5f) * 0.8f
        val x = at.x + i * cell + vx * side * e
        val y = at.y + j * cell + vy * side * e + 1.5f * side * t * t
        val s = cell * (1f - 0.3f * t)
        drawImage(
            img,
            srcOffset = IntOffset(i * src, j * src),
            srcSize = IntSize(src, src),
            dstOffset = IntOffset(x.roundToInt(), y.roundToInt()),
            dstSize = IntSize(s.roundToInt().coerceAtLeast(1), s.roundToInt().coerceAtLeast(1)),
            alpha = 1f - t * t,
            filterQuality = FilterQuality.None,
        )
    }
}
