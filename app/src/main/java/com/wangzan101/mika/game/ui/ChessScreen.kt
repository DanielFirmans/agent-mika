package com.wangzan101.mika.game.ui

import com.wangzan101.mika.game.Chess
import com.wangzan101.mika.game.ChessGame
import com.wangzan101.mika.game.ChessStore
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wangzan101.mika.ui.components.PageScaffold
import com.wangzan101.mika.ui.theme.MikaTheme
import com.wangzan101.mika.ui.theme.MikaType
import java.io.File

private val BoardLight = Color(0xFFF0D9B5)
private val BoardDark = Color(0xFFB58863)
private val PieceWhite = Color(0xFFFAFAFA)
private val PieceBlack = Color(0xFF262421)
private val FilledGlyph = intArrayOf(0, 0x265F, 0x265E, 0x265D, 0x265C, 0x265B, 0x265A)

private fun pieceChar(p: Int): Char = FilledGlyph[Chess.kind(p)].toChar()

private fun squareAt(displayRow: Int, displayCol: Int, youBlack: Boolean): Int =
    if (youBlack) displayRow * 8 + (7 - displayCol) else (7 - displayRow) * 8 + displayCol

@Composable
fun ChessScreen(onBack: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) {
        ChessGame.start(scope, ChessStore(File(context.filesDir, "chess-game.json")))
    }
    val version = ChessGame.version
    PageScaffold("Chess", onBack) {
        var setup by remember { mutableStateOf(!ChessGame.hasGame) }
        if (setup || !ChessGame.hasGame) {
            SetupPanel { black, level ->
                ChessGame.newGame(black, level)
                setup = false
            }
        } else {
            GameArea(version) { setup = true }
            if (ChessGame.finished) {
                ResultBanner { setup = true }
            }
        }
    }
}

@Composable
private fun SetupPanel(onStart: (black: Boolean, level: Int) -> Unit) {
    val c = MikaTheme.colors
    var black by remember { mutableStateOf(false) }
    var level by remember { mutableIntStateOf(3) }
    Column(Modifier.fillMaxWidth().padding(vertical = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text("Play chess", style = MikaType.Title, color = c.ink)
        Spacer(Modifier.height(4.dp))
        Text("You play against Mika's built-in engine. Pick a side and a strength.", style = MikaType.Caption, color = c.ink3, textAlign = TextAlign.Center)
        Spacer(Modifier.height(20.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SideChoice("White", !black) { black = false }
            SideChoice("Black", black) { black = true }
        }
        Spacer(Modifier.height(20.dp))
        Text("Strength", style = MikaType.Label, color = c.ink2)
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (l in 1..5) {
                Box(
                    Modifier.size(38.dp).clip(CircleShape)
                        .background(if (level == l) c.accent else c.neutralSoft)
                        .clickable { level = l },
                    contentAlignment = Alignment.Center,
                ) { Text("$l", color = if (level == l) Color.White else c.ink2, fontWeight = FontWeight.SemiBold) }
            }
        }
        Spacer(Modifier.height(24.dp))
        Box(
            Modifier.clip(RoundedCornerShape(14.dp)).background(c.accent).clickable { onStart(black, level) }.padding(horizontal = 28.dp, vertical = 12.dp),
        ) { Text("Start game", color = Color.White, fontWeight = FontWeight.SemiBold) }
    }
}

@Composable
private fun SideChoice(label: String, selected: Boolean, onClick: () -> Unit) {
    val c = MikaTheme.colors
    Box(
        Modifier.clip(RoundedCornerShape(14.dp))
            .background(if (selected) c.accentSoft else c.neutralSoft)
            .border(1.5.dp, if (selected) c.accent else Color.Transparent, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 26.dp, vertical = 12.dp),
    ) { Text(label, color = if (selected) c.accent else c.ink2, fontWeight = FontWeight.Medium) }
}

@Composable
private fun GameArea(version: Int, onNew: () -> Unit) {
    val c = MikaTheme.colors
    Column(Modifier.fillMaxWidth()) {
        Board(version)
        Spacer(Modifier.height(8.dp))
        if (ChessGame.line.isNotBlank()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 2.dp), verticalAlignment = Alignment.Top) {
                Text("Mika: ", style = MikaType.Caption, color = c.accent, fontWeight = FontWeight.SemiBold)
                Text(ChessGame.line, style = MikaType.Caption, color = c.ink2)
            }
            Spacer(Modifier.height(6.dp))
        }
        Controls(onNew)
        Spacer(Modifier.height(8.dp))
        MoveList(version)
    }
}

@Composable
private fun Board(version: Int) {
    val c = MikaTheme.colors
    val legal = remember(version) { ChessGame.pos.legal() }
    var selected by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(version) { selected = null }
    val last = ChessGame.lastMove()
    val accentTint = c.accent.copy(alpha = 0.30f)
    BoxWithConstraints(Modifier.fillMaxWidth().aspectRatio(1f)) {
        val square = maxWidth / 8
        val pieceSize = square * 0.70f
        Column(Modifier.fillMaxSize()) {
            repeat(8) { dr ->
                Row(Modifier.fillMaxWidth()) {
                    repeat(8) { dc ->
                        val sq = squareAt(dr, dc, ChessGame.youBlack)
                        val piece = ChessGame.pos.board[sq]
                        val isSel = selected == sq
                        val isLast = last != null && (Chess.from(last) == sq || Chess.dest(last) == sq)
                        val isLight = (Chess.file(sq) + Chess.rank(sq)) % 2 == 1
                        val hint = if (selected != null && !isSel) legal.firstOrNull { Chess.from(it) == selected && Chess.dest(it) == sq } else null
                        Box(
                            Modifier.size(square)
                                .background(if (isSel) accentTint else if (isLast) accentTint else if (isLight) BoardLight else BoardDark)
                                .clickable {
                                    if (!ChessGame.yourTurn) return@clickable
                                    val p = ChessGame.pos.board[sq]
                                    val sel = selected
                                    when {
                                        sel == null -> if (p != 0 && Chess.isBlack(p) == ChessGame.youBlack) selected = sq
                                        sq == sel -> selected = null
                                        p != 0 && Chess.isBlack(p) == ChessGame.youBlack -> selected = sq
                                        else -> {
                                            val moves = legal.filter { Chess.from(it) == sel && Chess.dest(it) == sq }
                                            if (moves.isNotEmpty()) ChessGame.play(moves.first())
                                            selected = null
                                        }
                                    }
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            if (piece != 0) {
                                Text(
                                    pieceChar(piece).toString(),
                                    fontSize = pieceSize.value.sp,
                                    color = if (Chess.isBlack(piece)) PieceBlack else PieceWhite,
                                    lineHeight = pieceSize.value.sp,
                                )
                            }
                            if (hint != null) {
                                if (piece == 0) {
                                    Box(Modifier.size(square * 0.28f).background(c.accent.copy(alpha = 0.55f), CircleShape))
                                } else {
                                    Box(Modifier.size(square * 0.86f).border(square * 0.07f, c.accent.copy(alpha = 0.65f), CircleShape))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Controls(onNew: () -> Unit) {
    val c = MikaTheme.colors
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        ControlChip("Undo", enabled = ChessGame.moves.isNotEmpty() && !ChessGame.finished) { ChessGame.takeBack() }
        ControlChip("Resign", enabled = !ChessGame.finished) { ChessGame.resign() }
        ControlChip(if (ChessGame.talk) "Talk: on" else "Talk: off") { ChessGame.talkOn(!ChessGame.talk) }
        Spacer(Modifier.weight(1f))
        ControlChip("New", primary = true, onClick = onNew)
    }
}

@Composable
private fun ControlChip(label: String, enabled: Boolean = true, primary: Boolean = false, onClick: () -> Unit) {
    val c = MikaTheme.colors
    val bg = when {
        primary -> c.accent
        enabled -> c.neutralSoft
        else -> c.neutralSoft.copy(alpha = 0.4f)
    }
    val fg = when {
        primary -> Color.White
        enabled -> c.ink
        else -> c.ink3
    }
    Box(
        Modifier.clip(RoundedCornerShape(12.dp)).background(bg)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 9.dp),
    ) { Text(label, color = fg, style = MikaType.Label) }
}

@Composable
private fun MoveList(version: Int) {
    val c = MikaTheme.colors
    val sans = remember(version) { ChessGame.sans.toList() }
    if (sans.isEmpty()) return
    Column(
        Modifier.fillMaxWidth().height(72.dp).clip(RoundedCornerShape(12.dp)).background(c.neutralSoft.copy(alpha = 0.5f))
            .verticalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        var i = 0
        while (i < sans.size) {
            val white = sans[i]
            val black = sans.getOrNull(i + 1)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("${i / 2 + 1}.", style = MikaType.Hint, color = c.ink3, modifier = Modifier.size(width = 26.dp, height = 18.dp))
                Text(white, style = MikaType.Hint, color = c.ink2, modifier = Modifier.size(width = 52.dp, height = 18.dp))
                Text(black.orEmpty(), style = MikaType.Hint, color = c.ink2, modifier = Modifier.size(width = 52.dp, height = 18.dp))
            }
            i += 2
        }
    }
}

@Composable
private fun ResultBanner(onNew: () -> Unit) {
    val c = MikaTheme.colors
    val result = ChessGame.outcome()
    val text = when (result) {
        "win" -> "You win!"
        "loss" -> "Mika wins."
        "draw" -> "Draw."
        "resigned" -> "You resigned."
        else -> "Game over."
    }
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(c.accentSoft)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(text, style = MikaType.BodyStrong, color = c.ink, modifier = Modifier.weight(1f))
        Box(
            Modifier.clip(RoundedCornerShape(12.dp)).background(c.accent).clickable(onClick = onNew).padding(horizontal = 16.dp, vertical = 8.dp),
        ) { Text("New game", color = Color.White, style = MikaType.Label) }
    }
}
