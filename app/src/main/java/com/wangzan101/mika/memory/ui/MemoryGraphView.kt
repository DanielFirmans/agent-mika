package com.wangzan101.mika.memory.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

internal class MemNode(
    val id: String,
    val label: String,
    val kind: Int, // 0 = You, 1 = shelf, 2 = fact
    val shelfName: String = "",
) {
    var x = 0f
    var y = 0f
    var vx = 0f
    var vy = 0f
    var shelf = -1
    var ax = 0f
    var ay = 0f
    var room = 0f
    var held = false
    val r: Float get() = when (kind) { 0 -> 15f; 1 -> 9f; else -> 4.5f }
}

internal class MemGraph(val nodes: List<MemNode>, val links: List<Pair<Int, Int>>) {
    private val near = Array(nodes.size) { mutableListOf<Int>() }.also { a ->
        links.forEach { (i, j) -> a[i] += j; a[j] += i }
    }
    var heat = 1f

    fun neighbours(i: Int): List<Int> = near.getOrNull(i).orEmpty()

    fun step(): Float {
        val n = nodes.size
        for (i in 0 until n) {
            val a = nodes[i]
            if (a.kind == 0) continue
            for (j in i + 1 until n) {
                val b = nodes[j]
                if (b.kind == 0) continue
                if (a.kind == 2 && b.kind == 2 && a.shelf != b.shelf) continue
                if (a.kind != b.kind && (if (a.kind == 1) b.shelf != i else a.shelf != j)) continue
                var dx = a.x - b.x
                var dy = a.y - b.y
                var d2 = dx * dx + dy * dy
                if (d2 < 0.01f) { dx = (i - j).toFloat(); dy = 1f; d2 = dx * dx + 1f }
                val d = sqrt(d2)
                if (a.kind == 1 && b.kind == 1) {
                    val over = a.room + b.room + 18f - d
                    if (over > 0f) {
                        val f = over * 0.08f
                        a.vx += dx / d * f; a.vy += dy / d * f
                        b.vx -= dx / d * f; b.vy -= dy / d * f
                    }
                    continue
                }
                if (d2 > 3600f) continue
                val f = 260f / d2
                a.vx += dx / d * f; a.vy += dy / d * f
                b.vx -= dx / d * f; b.vy -= dy / d * f
            }
        }
        var moved = 0f
        for (a in nodes) {
            if (a.kind == 0) { a.x *= 0.9f; a.y *= 0.9f; a.vx = 0f; a.vy = 0f; continue }
            if (a.kind == 1) {
                if (a.held) { a.ax = a.x; a.ay = a.y } else {
                    a.vx += (a.ax - a.x) * 0.05f
                    a.vy += (a.ay - a.y) * 0.05f
                }
            } else {
                val s = nodes[a.shelf]
                val dx = s.x - a.x
                val dy = s.y - a.y
                val d = sqrt(dx * dx + dy * dy).coerceAtLeast(0.1f)
                val edge = s.room - 6f
                val f = 0.004f * d + (if (d > edge) (d - edge) * 0.12f else 0f)
                a.vx += dx / d * f; a.vy += dy / d * f
                if (d < 24f) {
                    a.vx -= dx / d * (24f - d) * 0.1f
                    a.vy -= dy / d * (24f - d) * 0.1f
                }
            }
            if (a.held) { a.vx = 0f; a.vy = 0f; continue }
            a.vx *= 0.8f; a.vy *= 0.8f
            a.x += a.vx * heat
            a.y += a.vy * heat
            moved += (abs(a.vx) + abs(a.vy)) * heat
        }
        for (a in nodes) if (a.kind == 2) {
            val s = nodes[a.shelf]
            if (s.held) { a.x += s.vx; a.y += s.vy }
        }
        return moved
    }

    companion object {
        private val stop = setOf(
            "about", "after", "again", "always", "because", "before", "being", "could", "every",
            "never", "other", "should", "their", "there", "these", "thing", "things", "think",
            "which", "while", "would", "where", "with", "without", "untuk", "dengan", "yang",
            "tidak", "bisa", "dalam", "sudah", "belum", "harus", "selalu",
        )

        private fun words(s: String): Set<String> =
            Regex("[\\p{L}\\p{N}]{5,}").findAll(s.lowercase()).map { it.value }.filter { it !in stop }.toSet()

        fun build(shelves: List<Pair<String, List<String>>>, old: MemGraph? = null): MemGraph {
            val nodes = ArrayList<MemNode>()
            val links = ArrayList<Pair<Int, Int>>()
            nodes += MemNode("you", "You", 0)
            val factWords = ArrayList<Pair<Int, Set<String>>>()
            shelves.filter { it.second.isNotEmpty() }.forEach { (shelfName, items) ->
                val si = nodes.size
                nodes += MemNode("shelf:$shelfName", shelfName, 1, shelfName)
                links += 0 to si
                items.forEachIndexed { idx, text ->
                    val fi = nodes.size
                    nodes += MemNode("fact:$shelfName:$idx:${text.hashCode()}", text, 2, shelfName).also { it.shelf = si }
                    links += si to fi
                    factWords += fi to words(text)
                }
            }
            val count = HashMap<String, Int>()
            factWords.forEach { (_, w) -> w.forEach { count[it] = (count[it] ?: 0) + 1 } }
            val per = HashMap<Int, Int>()
            for (a in factWords.indices) for (b in a + 1 until factWords.size) {
                val (ia, wa) = factWords[a]
                val (ib, wb) = factWords[b]
                if (nodes[ia].shelfName == nodes[ib].shelfName) continue
                if ((per[ia] ?: 0) >= 3 || (per[ib] ?: 0) >= 3) continue
                if (wa.any { it in wb && (count[it] ?: 0) in 2..4 }) {
                    links += ia to ib
                    per[ia] = (per[ia] ?: 0) + 1
                    per[ib] = (per[ib] ?: 0) + 1
                }
            }
            val shelfIdx = nodes.indices.filter { nodes[it].kind == 1 }
            val factsByShelf = nodes.indices.filter { nodes[it].kind == 2 }.groupBy { nodes[it].shelf }
            shelfIdx.forEach { si ->
                nodes[si].room = 36f + 13f * sqrt((factsByShelf[si]?.size ?: 0).toFloat())
            }
            val placed = ArrayList<MemNode>()
            shelfIdx.sortedByDescending { nodes[it].room }.forEach { si ->
                val s = nodes[si]
                var t = 0f
                while (true) {
                    val r = 74f + s.room + 9f * t
                    val x = cos(t * 0.55f) * r
                    val y = sin(t * 0.55f) * r
                    if (placed.none { hypot(it.ax - x, it.ay - y) < it.room + s.room + 22f }) {
                        s.ax = x
                        s.ay = y
                        break
                    }
                    t += 0.25f
                }
                placed += s
            }
            val was = old?.nodes?.associateBy { it.id }.orEmpty()
            nodes.forEachIndexed { i, n ->
                val o = was[n.id]
                if (o != null) {
                    n.x = o.x; n.y = o.y
                    if (n.kind == 1) { n.ax = o.ax; n.ay = o.ay }
                } else if (n.kind == 1) {
                    n.x = n.ax; n.y = n.ay
                } else if (n.kind == 2) {
                    val s = nodes[n.shelf]
                    val list = factsByShelf[n.shelf].orEmpty()
                    val k = list.indexOf(i)
                    val a = k * 2.39996f
                    val r = 26f + (s.room - 32f) * sqrt((k + 0.5f) / list.size.coerceAtLeast(1))
                    n.x = s.ax + cos(a) * r
                    n.y = s.ay + sin(a) * r
                }
            }
            return MemGraph(nodes, links)
        }
    }
}

internal class GraphColors(val line: Color, val text: Color, val dim: Color, val accent: Color, val node: Color)

/**
 * Interactive constellation memory map ported verbatim from cl0udly-mobile (`MemoryGraph.kt`):
 * drag background to pan, pinch to zoom, drag nodes/districts, tap to highlight links & labels.
 */
@Composable
internal fun MemoryGraphView(
    shelves: List<Pair<String, List<String>>>,
    colors: GraphColors,
    modifier: Modifier = Modifier,
    onSelect: (MemNode?) -> Unit = {},
) {
    val measurer = rememberTextMeasurer()
    val running = remember { booleanArrayOf(false) }
    var size by remember { mutableStateOf(IntSize.Zero) }
    var graph by remember { mutableStateOf<MemGraph?>(null) }
    val labels = remember(graph) { HashMap<Long, TextLayoutResult>() }
    var scale by remember { mutableFloatStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    var selected by remember { mutableIntStateOf(-1) }
    var tick by remember { mutableIntStateOf(0) }
    var wake by remember { mutableIntStateOf(0) }
    val appear = remember { Animatable(0f) }

    LaunchedEffect(shelves) {
        val next = MemGraph.build(shelves, graph).also { it.heat = if (graph == null) 1f else 0.5f }
        graph = next
        if (selected !in next.nodes.indices) {
            selected = -1
            onSelect(null)
        }
        wake++
        if (appear.value < 1f) appear.animateTo(1f, tween(720, easing = LinearEasing))
    }

    LaunchedEffect(graph, wake) {
        val g = graph ?: return@LaunchedEffect
        g.heat = maxOf(g.heat, if (g.nodes.any { it.held }) 0.5f else 0.35f)
        running[0] = true
        try {
            while (true) {
                withFrameNanos { }
                g.step()
                val held = g.nodes.any { it.held }
                g.heat = if (held) maxOf(g.heat, 0.5f) else g.heat * 0.965f
                tick++
                if (g.heat < 0.01f && !held) break
            }
        } finally {
            running[0] = false
        }
    }

    fun toWorld(p: Offset) = Offset((p.x - size.width / 2f - pan.x) / scale, (p.y - size.height / 2f - pan.y) / scale)
    fun hit(p: Offset): Int {
        val g = graph ?: return -1
        val w = toWorld(p)
        var best = -1
        var bd = Float.MAX_VALUE
        g.nodes.forEachIndexed { i, n ->
            val d = hypot(n.x - w.x, n.y - w.y)
            if (d < (n.r + 14f / scale) && d < bd) { best = i; bd = d }
        }
        return best
    }

    Box(
        modifier
            .fillMaxSize()
            .clipToBounds()
            .onSizeChanged { size = it }
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    var grab = -1
                    var start = Offset.Zero
                    var moved = false
                    var lastSpan = 0f
                    var lastCenter = Offset.Zero
                    while (true) {
                        val e = awaitPointerEvent()
                        val g = graph
                        if (e.type == PointerEventType.Scroll) {
                            val ch = e.changes.first()
                            val f = if (ch.scrollDelta.y > 0) 0.9f else 1.1f
                            val c = ch.position - Offset(size.width / 2f, size.height / 2f)
                            val ns = (scale * f).coerceIn(0.3f, 4f)
                            pan = c - (c - pan) * (ns / scale)
                            scale = ns
                            ch.consume()
                            continue
                        }
                        val down = e.changes.filter { it.pressed }
                        when {
                            down.size >= 2 -> {
                                val a = down[0].position
                                val b = down[1].position
                                val span = (a - b).getDistance()
                                val center = (a + b) / 2f
                                if (lastSpan > 0f) {
                                    val c = center - Offset(size.width / 2f, size.height / 2f)
                                    val ns = (scale * span / lastSpan).coerceIn(0.3f, 4f)
                                    pan = c - (c - pan) * (ns / scale) + (center - lastCenter)
                                    scale = ns
                                }
                                lastSpan = span
                                lastCenter = center
                                moved = true
                                if (grab >= 0) { g?.nodes?.getOrNull(grab)?.held = false; grab = -1 }
                                down.forEach { it.consume() }
                            }
                            down.size == 1 -> {
                                val ch = down[0]
                                lastSpan = 0f
                                if (ch.previousPressed.not()) {
                                    start = ch.position
                                    moved = false
                                    grab = hit(ch.position)
                                    if (grab >= 0) { g?.nodes?.get(grab)?.held = true; if (!running[0]) wake++ }
                                } else if (ch.positionChanged()) {
                                    val d = ch.position - ch.previousPosition
                                    if ((ch.position - start).getDistance() > 8f) moved = true
                                    if (grab >= 0 && g != null) {
                                        val n = g.nodes[grab]
                                        n.x += d.x / scale
                                        n.y += d.y / scale
                                        if (!running[0]) wake++
                                    } else {
                                        pan += d
                                    }
                                    tick++
                                }
                                ch.consume()
                            }
                            else -> {
                                if (e.changes.any { it.previousPressed } && !moved) {
                                    val i = hit(start)
                                    selected = if (i == selected) -1 else i
                                    onSelect(graph?.nodes?.getOrNull(selected))
                                }
                                if (grab >= 0) { g?.nodes?.getOrNull(grab)?.held = false; grab = -1; wake++ }
                                lastSpan = 0f
                            }
                        }
                    }
                }
            },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            tick
            val g = graph ?: return@Canvas
            val sel = if (selected in g.nodes.indices) selected else -1
            val lit = if (sel >= 0) (g.neighbours(sel) + sel).toSet() else emptySet()
            val a0 = appear.value
            val far = g.nodes.maxOfOrNull { hypot(it.x, it.y) }?.coerceAtLeast(1f) ?: 1f
            val ev = FloatArray(g.nodes.size) { i ->
                if (a0 >= 1f) 1f else {
                    val k = ((a0 - hypot(g.nodes[i].x, g.nodes[i].y) / far * 0.6f) / 0.4f).coerceIn(0f, 1f)
                    1f - (1f - k) * (1f - k) * (1f - k)
                }
            }
            fun px(i: Int) = g.nodes[i].x * (0.55f + 0.45f * ev[i])
            fun py(i: Int) = g.nodes[i].y * (0.55f + 0.45f * ev[i])
            withTransform({
                translate(size.width / 2f + pan.x, size.height / 2f + pan.y)
                scale(scale, scale, Offset.Zero)
            }) {
                val w = 1f / scale
                g.nodes.forEachIndexed { i, n ->
                    if (n.kind != 1) return@forEachIndexed
                    val on = sel >= 0 && (i == sel || g.nodes.getOrNull(sel)?.shelf == i)
                    val col = if (on) colors.accent.copy(alpha = 0.6f) else colors.line.copy(alpha = 0.7f)
                    drawCircle(col.copy(alpha = col.alpha * ev[i]), n.room * (0.7f + 0.3f * ev[i]), Offset(px(i), py(i)), style = Stroke(w))
                }
                for ((i, j) in g.links) {
                    val a = g.nodes[i]
                    val b = g.nodes[j]
                    val on = sel >= 0 && (i == sel || j == sel)
                    val cross = a.kind == 2 && b.kind == 2 || (a.kind == 2 && a.shelf != j) || (b.kind == 2 && b.shelf != i)
                    if (cross && !on) continue
                    if (a.kind == 0 || b.kind == 0) {
                        if (!on) continue
                        val si = if (a.kind == 1) i else j
                        val s = g.nodes[si]
                        val sx = px(si)
                        val sy = py(si)
                        val d = hypot(sx, sy).coerceAtLeast(0.1f)
                        drawLine(colors.accent, Offset.Zero, Offset(sx - sx / d * s.room, sy - sy / d * s.room), strokeWidth = 1.6f * w)
                        continue
                    }
                    if (!on) continue
                    drawLine(colors.accent, Offset(px(i), py(i)), Offset(px(j), py(j)), strokeWidth = 1.6f * w)
                }
                g.nodes.forEachIndexed { i, n ->
                    val dim = sel >= 0 && i !in lit
                    val col = when {
                        i == sel || n.kind == 0 -> colors.accent
                        n.kind == 1 -> colors.node
                        else -> colors.dim
                    }
                    drawCircle(col.copy(alpha = (if (dim) 0.25f else 1f) * ev[i]), n.r * ev[i], Offset(px(i), py(i)))
                }
            }
            val f = (scale / 0.6f).coerceAtMost(1f).let { (it * 10).roundToInt() / 10f }.coerceAtLeast(0.1f)
            val cx = size.width / 2f + pan.x
            val cy = size.height / 2f + pan.y
            val taken = ArrayList<Rect>()
            val order = g.nodes.indices.sortedBy { i ->
                when { i == sel -> 0; i in lit -> 1; g.nodes[i].kind < 2 -> 2; else -> 3 }
            }
            order.forEach { i ->
                val n = g.nodes[i]
                val show = n.kind < 2 || i in lit || scale > 1.25f
                if (!show || ev[i] < 0.05f) return@forEach
                val sx = cx + px(i) * scale
                val sy = cy + (py(i) + n.r) * scale + 3f * scale.coerceAtMost(1f)
                if (sx < -260 * density || sx > size.width + 260 * density || sy < -60 * density || sy > size.height) return@forEach
                val big = i == sel
                val key = (i.toLong() shl 8) or ((f * 10).toLong() shl 1) or (if (big) 1L else 0L)
                val t = labels.getOrPut(key) {
                    measurer.measure(
                        n.label,
                        TextStyle(fontSize = (if (n.kind == 2) 11 else if (n.kind == 1) 13 else 14).sp * f),
                        maxLines = if (n.kind == 2 && !big) 1 else 3,
                        overflow = TextOverflow.Ellipsis,
                        constraints = Constraints(maxWidth = ((if (big) 260 else 170) * density * f).toInt().coerceAtLeast(10)),
                    )
                }
                val box = Rect(sx - t.size.width / 2f - 3f, sy - 1f, sx + t.size.width / 2f + 3f, sy + t.size.height + 1f)
                if (taken.any { it.overlaps(box) }) return@forEach
                taken += box
                drawText(
                    t,
                    color = if (n.kind == 2) colors.dim else colors.text,
                    topLeft = Offset(sx - t.size.width / 2f, sy),
                    alpha = (if (sel >= 0 && i !in lit) 0.3f else 1f) * ev[i],
                )
            }
        }
    }
}
