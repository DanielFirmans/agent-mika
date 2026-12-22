package com.wangzan101.mika.game

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

/** One game in the history: who played what, its moves, and how it ended. */
@Serializable
data class ChessEntry(
    val id: String, val black: Boolean, val level: Int, val moves: List<String>,
    val resigned: Boolean?, val result: String, val started: Long, val updated: Long,
    val twoPlayer: Boolean = false,
)

@Serializable
internal data class ChessSave(
    val talk: Boolean = true,
    val line: String = "",
    val current: String = "",
    val games: List<ChessEntry> = emptyList(),
)

/** Persists chess games to a private JSON file. */
class ChessStore(private val file: File) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; coerceInputValues = true }
    internal fun read(): ChessSave = runCatching { json.decodeFromString<ChessSave>(file.readText()) }.getOrNull() ?: ChessSave()
    internal fun write(save: ChessSave) = runCatching { file.writeText(json.encodeToString(save)) }
}

/**
 * The chess games with the built-in engine. Every game is kept in a history (up to [KEEP]) with its moves, so any of
 * them can be opened again, finished ones to look at, unfinished ones to play on; one of them is the current game.
 * Every move is saved, so it waits for you after the app is closed. The rival is the built-in engine at a level.
 * The engine also talks, with ready lines.
 */
object ChessGame {
    private const val KEEP = 60
    /** Bumped on every change, so the board redraws. */
    var version by androidx.compose.runtime.mutableIntStateOf(0)
        private set
    var pos = Chess.Position()
        private set
    /** The moves so far, as "e2e4", for saving, and as "Nf3", for the list. */
    val moves = ArrayList<String>()
    val sans = ArrayList<String>()
    private val played = ArrayList<Int>()
    private val redoStack = ArrayList<Int>()
    val canRedo: Boolean get() = redoStack.isNotEmpty() && !thinking
    var youBlack by androidx.compose.runtime.mutableStateOf(false)
        private set
    var twoPlayer by androidx.compose.runtime.mutableStateOf(false)
        private set
    var level by androidx.compose.runtime.mutableIntStateOf(3)
        private set
    var talk by androidx.compose.runtime.mutableStateOf(true)
        private set
    var thinking by androidx.compose.runtime.mutableStateOf(false)
        private set
    /** What the rival said last, and the mood its face shows. */
    var line by androidx.compose.runtime.mutableStateOf("")
        private set
    var mood by androidx.compose.runtime.mutableStateOf("idle")
        private set
    var resigned by androidx.compose.runtime.mutableStateOf<Boolean?>(null)
        private set
    /** The history, newest first, and which of it is on the board ("" = none yet). */
    var games by androidx.compose.runtime.mutableStateOf<List<ChessEntry>>(emptyList())
        private set
    var current by androidx.compose.runtime.mutableStateOf("")
        private set
    /** When the game on the board started. */
    var started = 0L
        private set
    /** The piece the last move took and the square it stood on; [captures] counts them, for the board to animate. */
    var captured = 0
        private set
    var capturedAt = -1
        private set
    var captures by androidx.compose.runtime.mutableIntStateOf(0)
        private set
    /** Counts games that ended while being played (not opened finished), for the result page. */
    var ended by androidx.compose.runtime.mutableIntStateOf(0)
        private set
    private var job: kotlinx.coroutines.Job? = null
    private var turns = 0
    private var loaded = false
    private var scope: CoroutineScope? = null
    private var store: ChessStore? = null

    val hasGame: Boolean get() = current.isNotEmpty()

    /** Wire the game to a coroutine scope and a storage file; safe to call more than once. */
    fun start(scope: CoroutineScope, store: ChessStore) {
        this.scope = scope
        this.store = store
        load()
    }

    fun load() {
        if (loaded) return
        loaded = true
        val o = store?.read() ?: return
        talk = o.talk
        line = o.line
        games = o.games
        games.firstOrNull { it.id == o.current }?.let { show(it) }
    }

    /** Puts a game from the history on the board. */
    private fun show(e: ChessEntry) {
        job?.cancel(); thinking = false
        current = e.id; youBlack = e.black; twoPlayer = e.twoPlayer; level = e.level; resigned = e.resigned; started = e.started
        pos = Chess.Position()
        moves.clear(); sans.clear(); played.clear(); redoStack.clear()
        e.moves.forEach { u ->
            val m = pos.parse(u) ?: return@forEach
            sans.add(pos.san(m)); moves.add(Chess.uci(m)); played.add(m); pos.play(m)
        }
        mood = "idle"; captured = 0; capturedAt = -1
        version++
        rivalTurnIfDue()
    }

    /** Opens a game from the history: a finished one to look at, an unfinished one to play on. */
    fun open(id: String) {
        val e = games.firstOrNull { it.id == id } ?: return
        if (id != current) { line = ""; show(e); save() }
    }

    /** Removes a game from the history; if it was on the board, the board goes to the newest one left. */
    fun delete(id: String) {
        games = games.filter { it.id != id }
        if (id == current) {
            job?.cancel(); thinking = false
            val next = games.firstOrNull()
            if (next != null) show(next) else { current = ""; pos = Chess.Position(); moves.clear(); sans.clear(); played.clear(); redoStack.clear(); resigned = null; version++ }
        }
        save()
    }

    /** How the game on the board stands, from your side. */
    fun outcome(): String = when {
        resigned == true -> "resigned"
        pos.end() == Chess.End.Checkmate -> if (pos.black == youBlack) "loss" else "win"
        pos.end() != Chess.End.None -> "draw"
        else -> ""
    }

    private fun save() {
        if (current.isNotEmpty()) {
            val now = System.currentTimeMillis()
            val e = ChessEntry(current, youBlack, level, moves.toList(), resigned, outcome(), started, now, twoPlayer)
            games = (listOf(e) + games.filter { it.id != current }).sortedByDescending { it.updated }.take(KEEP)
        }
        store?.write(ChessSave(talk, line, current, games))
    }

    fun newGame(black: Boolean, level: Int, twoPlayer: Boolean = false) {
        job?.cancel(); thinking = false
        current = "g" + System.currentTimeMillis(); started = System.currentTimeMillis()
        youBlack = black; this.twoPlayer = twoPlayer; this.level = level.coerceIn(1, 5)
        pos = Chess.Position(); moves.clear(); sans.clear(); played.clear(); redoStack.clear(); resigned = null
        mood = "idle"; captured = 0; capturedAt = -1
        line = if (!twoPlayer && talk) say(ChessTalk.hello) else ""
        version++; save()
        rivalTurnIfDue()
    }

    fun talkOn(on: Boolean) { talk = on; if (!on) line = ""; save() }

    val over: Chess.End get() = pos.end()
    val finished: Boolean get() = resigned != null || over != Chess.End.None
    val yourTurn: Boolean get() = !finished && !thinking && (twoPlayer || pos.black == youBlack)

    fun lastMove(): Int? = played.lastOrNull()

    /** The player's move; the engine answers on its own. */
    fun play(m: Int) {
        if (!yourTurn) return
        val before = pos.copy()
        redoStack.clear()
        record(m)
        react(before, m, mine = true)
        rivalTurnIfDue()
    }

    private fun record(m: Int) {
        val at = if (Chess.flags(m) and Chess.EN_PASSANT != 0) Chess.dest(m) + (if (pos.black) 8 else -8) else Chess.dest(m)
        if (pos.board[at] != 0) { captured = pos.board[at]; capturedAt = at; captures++ }
        sans.add(pos.san(m)); moves.add(Chess.uci(m)); played.add(m); pos.play(m)
        version++; save()
    }

    /** Takes back your last move and the engine's answer. */
    fun takeBack() {
        if (moves.isEmpty()) return
        if (thinking) { job?.cancel(); thinking = false }
        val n = if (twoPlayer) 1 else if (pos.black == youBlack) 2 else 1
        repeat(n.coerceAtMost(moves.size)) {
            pos.takeBack()
            moves.removeAt(moves.size - 1)
            sans.removeAt(sans.size - 1)
            redoStack.add(played.removeAt(played.size - 1))
        }
        resigned = null
        version++; save()
        rivalTurnIfDue()
    }

    /** Replays the most recently undone move (plus the engine's answer when in vs-Mika mode). */
    fun redo() {
        if (redoStack.isEmpty() || thinking) return
        val n = if (twoPlayer) 1 else if (redoStack.size >= 2) 2 else 1
        repeat(n.coerceAtMost(redoStack.size)) {
            val m = redoStack.removeAt(redoStack.size - 1)
            sans.add(pos.san(m)); moves.add(Chess.uci(m)); played.add(m); pos.play(m)
        }
        resigned = null
        mood = "idle"
        version++; save()
        rivalTurnIfDue()
    }

    fun resign() {
        if (finished) return
        job?.cancel(); thinking = false
        resigned = true
        mood = "happy"
        ended++
        if (talk) line = say(ChessTalk.youResigned)
        version++; save()
    }

    private fun rivalTurnIfDue() {
        val scope = scope ?: return
        if (twoPlayer || finished || pos.black == youBlack || thinking) return
        thinking = true
        val turn = ++turns
        job = scope.launch {
            try {
                val started = System.currentTimeMillis()
                val snapshot = pos.copy()
                val m = withContext(Dispatchers.Default) { Chess.Engine.best(snapshot, level) }
                val left = 450 - (System.currentTimeMillis() - started)
                if (left > 0) delay(left)
                val move = m ?: return@launch
                val before = pos.copy()
                record(move)
                react(before, move, mine = false)
            } finally {
                if (turn == turns) thinking = false
                version++
            }
        }
    }

    /** The engine's ready lines: after captures, checks and the end of the game. */
    private fun react(before: Chess.Position, m: Int, mine: Boolean) {
        val end = pos.end()
        if (end != Chess.End.None) ended++
        val youWon = end == Chess.End.Checkmate && pos.black != youBlack
        mood = when {
            end == Chess.End.Checkmate -> if (youWon) "angry" else "happy"
            end != Chess.End.None -> "idle"
            mine && Chess.flags(m) and Chess.CAPTURE != 0 -> "surprised"
            !mine && Chess.flags(m) and Chess.CAPTURE != 0 -> "happy"
            else -> mood
        }
        if (!talk || end == Chess.End.None) { version++; return }
        val taken = before.board[Chess.dest(m)].let { Chess.kind(it) }
        val pick = when {
            end == Chess.End.Checkmate -> if (youWon) ChessTalk.youWon else ChessTalk.iWon
            end != Chess.End.None -> ChessTalk.draw
            mine && taken == Chess.QUEEN -> ChessTalk.lostQueen
            mine && taken != 0 && Chess.worth(taken) >= 3 -> ChessTalk.lostPiece
            !mine && taken != 0 && Chess.worth(taken) >= 3 -> ChessTalk.tookPiece
            pos.inCheck() && !mine -> ChessTalk.check
            pos.inCheck() && mine -> ChessTalk.inCheck
            Math.random() < 0.18 && !mine -> ChessTalk.idle
            else -> null
        }
        if (pick != null) { line = say(pick); save() }
        version++
    }

    private fun say(list: List<String>) = list.random()
}

/** What the engine says across the board. */
object ChessTalk {
    val hello = listOf("Let's play. I've been practising on clouds.", "Your move. No pressure. Some pressure.", "I'll go easy on you. Maybe.", "Chess? My favourite weather.")
    val lostPiece = listOf("Hey, I needed that!", "Okay, that one hurt.", "I'll remember this.", "Fine. Take it. See if I care.")
    val lostQueen = listOf("My queen! You monster.", "That was my favourite piece.", "Not the queen…")
    val tookPiece = listOf("Mine now.", "Thanks for the snack.", "You left that one for me, right?", "Oops. For you.")
    val check = listOf("Check.", "Check! Where to now?", "Knock knock. Check.")
    val inCheck = listOf("Rude.", "I see you.", "Okay, okay, I'm moving.")
    val idle = listOf("Hmm. Interesting.", "I see what you're doing.", "Brave move.", "Is that your final answer?", "I've seen worse. Not often.")
    val youWon = listOf("Checkmate… You got me. Rematch?", "Well played. I'm raining now.", "You win. I demand a rematch.")
    val iWon = listOf("Checkmate! Cloud wins.", "Checkmate. Good game, though.", "And that's mate. Again?")
    val draw = listOf("A draw. Nobody cries today.", "Draw. Fair enough.")
    val youResigned = listOf("Giving up already? I'll take it.", "A win is a win. Again?")
}
