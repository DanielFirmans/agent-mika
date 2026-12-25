package com.wangzan101.mika.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Lightweight native-Compose LaTeX renderer (no WebView, no extra Gradle dependency).
 * Renders display blocks (`$$...$$`, `\[...\]`) with centered serif math typography, stacked
 * fractions (`\frac{a}{b}`), superscripts, subscripts, square roots, Greek letters & operators,
 * and converts inline math (`$...$`, `\(...\)`) into crisp Unicode inside prose.
 */
internal object MathText {
    sealed interface Segment {
        data class Markdown(val text: String) : Segment
        data class DisplayMath(val latex: String) : Segment
    }

    private val DISPLAY_REGEX = Regex("""\$\$(.+?)\$\$|\\\[(.+?)\\]""", setOf(RegexOption.DOT_MATCHES_ALL))
    private val INLINE_REGEX = Regex("""\\\((.+?)\\\)|\$(?!\s)([^$\n]+?)(?<!\s)\$(?!\d)""")

    fun hasMath(s: String): Boolean =
        s.contains("$$") || s.contains("\\[") || s.contains("\\(") || INLINE_REGEX.containsMatchIn(s)

    fun splitDisplay(markdown: String): List<Segment> {
        val out = mutableListOf<Segment>()
        var cursor = 0
        for (m in DISPLAY_REGEX.findAll(markdown)) {
            if (m.range.first > cursor) {
                val before = markdown.substring(cursor, m.range.first).trim('\n')
                if (before.isNotBlank()) out += Segment.Markdown(inlineToReadable(before))
            }
            val latex = (m.groupValues[1].ifEmpty { m.groupValues[2] }).trim()
            if (latex.isNotEmpty()) out += Segment.DisplayMath(latex)
            cursor = m.range.last + 1
        }
        if (cursor < markdown.length) {
            val tail = markdown.substring(cursor).trim('\n')
            if (tail.isNotBlank()) out += Segment.Markdown(inlineToReadable(tail))
        }
        return out
    }

    fun inlineToReadable(text: String): String {
        if (!text.contains('$') && !text.contains("\\(")) return text
        // Avoid altering fenced code blocks
        val parts = text.split("```")
        return parts.mapIndexed { idx, part ->
            if (idx % 2 == 1) part else INLINE_REGEX.replace(part) { m ->
                val expr = m.groupValues[1].ifEmpty { m.groupValues[2] }
                latexToUnicode(expr)
            }
        }.joinToString("```")
    }

    private val SYMBOLS: Map<String, String> = mapOf(
        "alpha" to "α", "beta" to "β", "gamma" to "γ", "delta" to "δ", "epsilon" to "ε",
        "varepsilon" to "ε", "zeta" to "ζ", "eta" to "η", "theta" to "θ", "iota" to "ι",
        "kappa" to "κ", "lambda" to "λ", "mu" to "μ", "nu" to "ν", "xi" to "ξ",
        "pi" to "π", "rho" to "ρ", "sigma" to "σ", "tau" to "τ", "upsilon" to "υ",
        "phi" to "φ", "varphi" to "φ", "chi" to "χ", "psi" to "ψ", "omega" to "ω",
        "Gamma" to "Γ", "Delta" to "Δ", "Theta" to "Θ", "Lambda" to "Λ", "Xi" to "Ξ",
        "Pi" to "Π", "Sigma" to "Σ", "Phi" to "Φ", "Psi" to "Ψ", "Omega" to "Ω",
        "times" to "×", "cdot" to "·", "div" to "÷", "pm" to "±", "mp" to "∓",
        "le" to "≤", "leq" to "≤", "ge" to "≥", "geq" to "≥", "ne" to "≠", "neq" to "≠",
        "approx" to "≈", "equiv" to "≡", "propto" to "∝", "infty" to "∞",
        "sum" to "∑", "prod" to "∏", "int" to "∫", "partial" to "∂", "nabla" to "∇",
        "to" to "→", "rightarrow" to "→", "leftarrow" to "←", "leftrightarrow" to "↔",
        "Rightarrow" to "⇒", "Leftarrow" to "⇐", "in" to "∈", "notin" to "∉",
        "subset" to "⊂", "cup" to "∪", "cap" to "∩", "forall" to "∀", "exists" to "∃",
        "deg" to "°", "degree" to "°", "circ" to "°", "ldots" to "…", "cdots" to "⋯",
        "quad" to "  ", "qquad" to "    ", "left" to "", "right" to "",
    )

    private val SUPER = mapOf(
        '0' to '⁰', '1' to '¹', '2' to '²', '3' to '³', '4' to '⁴', '5' to '⁵',
        '6' to '⁶', '7' to '⁷', '8' to '⁸', '9' to '⁹', '+' to '⁺', '-' to '⁻',
        '=' to '⁼', '(' to '⁽', ')' to '⁾', 'n' to 'ⁿ', 'i' to 'ⁱ',
    )
    private val SUB = mapOf(
        '0' to '₀', '1' to '₁', '2' to '₂', '3' to '₃', '4' to '₄', '5' to '₅',
        '6' to '₆', '7' to '₇', '8' to '₈', '9' to '₉', '+' to '₊', '-' to '₋',
        '=' to '₌', '(' to '₍', ')' to '₎', 'a' to 'ₐ', 'e' to 'ₑ', 'o' to 'ₒ',
        'x' to 'ₓ', 'i' to 'ᵢ', 'j' to 'ⱼ', 'k' to 'ₖ', 'm' to 'ₘ', 'n' to 'ₙ',
        'p' to 'ₚ', 'r' to 'ᵣ', 's' to 'ₛ', 't' to 'ₜ', 'u' to 'ᵤ', 'v' to 'ᵥ',
    )

    fun latexToUnicode(raw: String): String {
        val sb = StringBuilder()
        var i = 0
        while (i < raw.length) {
            val ch = raw[i]
            when {
                ch == '\\' -> {
                    if (i + 1 >= raw.length) break
                    val next = raw[i + 1]
                    if (!next.isLetter()) {
                        sb.append(if (next == ' ' || next == ',' || next == ';') " " else next)
                        i += 2
                    } else {
                        val start = i + 1
                        var end = start
                        while (end < raw.length && raw[end].isLetter()) end++
                        val cmd = raw.substring(start, end)
                        i = end
                        when (cmd) {
                            "frac", "dfrac", "tfrac" -> {
                                val (num, a) = readGroup(raw, i)
                                val (den, b) = readGroup(raw, a)
                                sb.append(latexToUnicode(num)).append('/').append(latexToUnicode(den))
                                i = b
                            }
                            "sqrt" -> {
                                val (inner, nextIdx) = readGroup(raw, i)
                                sb.append("√(").append(latexToUnicode(inner)).append(')')
                                i = nextIdx
                            }
                            "text", "mathrm", "mathbf", "mathit" -> {
                                val (inner, nextIdx) = readGroup(raw, i)
                                sb.append(inner)
                                i = nextIdx
                            }
                            else -> sb.append(SYMBOLS[cmd] ?: cmd)
                        }
                    }
                }
                ch == '^' -> {
                    val (inner, nextIdx) = readSingleOrGroup(raw, i + 1)
                    val conv = latexToUnicode(inner)
                    if (conv.all { it in SUPER }) conv.forEach { sb.append(SUPER.getValue(it)) }
                    else sb.append("^(").append(conv).append(')')
                    i = nextIdx
                }
                ch == '_' -> {
                    val (inner, nextIdx) = readSingleOrGroup(raw, i + 1)
                    val conv = latexToUnicode(inner)
                    if (conv.all { it in SUB }) conv.forEach { sb.append(SUB.getValue(it)) }
                    else sb.append('_').append(conv)
                    i = nextIdx
                }
                ch == '{' || ch == '}' -> i++
                else -> { sb.append(ch); i++ }
            }
        }
        return sb.toString().replace(Regex("\\s+"), " ").trim()
    }

    internal sealed interface Node {
        data class Text(val value: String, val italic: Boolean = true) : Node
        data class Op(val value: String) : Node
        data class Frac(val num: List<Node>, val den: List<Node>) : Node
        data class Sqrt(val inner: List<Node>) : Node
        data class Sup(val inner: List<Node>) : Node
        data class Sub(val inner: List<Node>) : Node
    }

    internal fun parseNodes(raw: String): List<Node> {
        val out = mutableListOf<Node>()
        var i = 0
        val buf = StringBuilder()
        fun flush(italic: Boolean = true) {
            if (buf.isNotEmpty()) {
                out += Node.Text(buf.toString(), italic)
                buf.setLength(0)
            }
        }
        while (i < raw.length) {
            val ch = raw[i]
            when {
                ch == '\\' -> {
                    if (i + 1 >= raw.length) break
                    val next = raw[i + 1]
                    if (!next.isLetter()) {
                        if (next == ' ' || next == ',' || next == ';') buf.append(' ') else buf.append(next)
                        i += 2
                    } else {
                        val start = i + 1
                        var end = start
                        while (end < raw.length && raw[end].isLetter()) end++
                        val cmd = raw.substring(start, end)
                        i = end
                        when (cmd) {
                            "frac", "dfrac", "tfrac" -> {
                                flush()
                                val (num, a) = readGroup(raw, i)
                                val (den, b) = readGroup(raw, a)
                                out += Node.Frac(parseNodes(num), parseNodes(den))
                                i = b
                            }
                            "sqrt" -> {
                                flush()
                                val (inner, nextIdx) = readGroup(raw, i)
                                out += Node.Sqrt(parseNodes(inner))
                                i = nextIdx
                            }
                            "text", "mathrm" -> {
                                flush()
                                val (inner, nextIdx) = readGroup(raw, i)
                                out += Node.Text(inner, italic = false)
                                i = nextIdx
                            }
                            "times", "cdot", "div", "pm", "mp", "le", "leq", "ge", "geq", "ne", "neq", "approx", "to", "rightarrow", "leftarrow" -> {
                                flush()
                                out += Node.Op(" ${SYMBOLS[cmd] ?: cmd} ")
                            }
                            else -> {
                                val sym = SYMBOLS[cmd]
                                if (sym != null) buf.append(sym) else buf.append(cmd)
                            }
                        }
                    }
                }
                ch == '^' -> {
                    flush()
                    val (inner, nextIdx) = readSingleOrGroup(raw, i + 1)
                    out += Node.Sup(parseNodes(inner))
                    i = nextIdx
                }
                ch == '_' -> {
                    flush()
                    val (inner, nextIdx) = readSingleOrGroup(raw, i + 1)
                    out += Node.Sub(parseNodes(inner))
                    i = nextIdx
                }
                ch == '=' || ch == '+' || ch == '-' -> {
                    flush()
                    out += Node.Op(" ${if (ch == '-') '−' else ch} ")
                    i++
                }
                ch == '{' || ch == '}' -> i++
                else -> { buf.append(ch); i++ }
            }
        }
        flush()
        return out
    }

    private fun readSingleOrGroup(s: String, start: Int): Pair<String, Int> {
        var i = start
        while (i < s.length && s[i].isWhitespace()) i++
        if (i >= s.length) return "" to i
        if (s[i] == '{') return readGroup(s, i)
        if (s[i] == '\\') {
            var end = i + 1
            while (end < s.length && s[end].isLetter()) end++
            if (end == i + 1 && end < s.length) end++
            return s.substring(i, end) to end
        }
        return s[i].toString() to (i + 1)
    }

    private fun readGroup(s: String, start: Int): Pair<String, Int> {
        var i = start
        while (i < s.length && s[i].isWhitespace()) i++
        if (i >= s.length) return "" to i
        if (s[i] != '{') return readSingleOrGroup(s, i)
        var depth = 0
        val begin = i + 1
        while (i < s.length) {
            if (s[i] == '{') depth++
            else if (s[i] == '}') {
                depth--
                if (depth == 0) return s.substring(begin, i) to (i + 1)
            }
            i++
        }
        return s.substring(begin) to s.length
    }
}

@Composable
internal fun MathDisplayBlock(
    latex: String,
    color: Color,
    fontSize: TextUnit = 19.sp,
    modifier: Modifier = Modifier,
) {
    val nodes = remember(latex) { MathText.parseNodes(latex) }
    Box(
        modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        MathNodeRow(nodes, color, fontSize)
    }
}

@Composable
private fun MathNodeRow(nodes: List<MathText.Node>, color: Color, fontSize: TextUnit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Start,
    ) {
        nodes.forEach { n ->
            when (n) {
                is MathText.Node.Text -> Text(
                    text = n.value,
                    color = color,
                    fontSize = fontSize,
                    fontFamily = FontFamily.Serif,
                    fontStyle = if (n.italic && n.value.any(Char::isLetter)) FontStyle.Italic else FontStyle.Normal,
                    fontWeight = FontWeight.Normal,
                )
                is MathText.Node.Op -> Text(
                    text = n.value,
                    color = color,
                    fontSize = fontSize,
                    fontFamily = FontFamily.Serif,
                    fontStyle = FontStyle.Normal,
                )
                is MathText.Node.Frac -> Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.width(IntrinsicSize.Max).padding(horizontal = 4.dp),
                ) {
                    MathNodeRow(n.num, color, fontSize * 0.86f)
                    Box(
                        Modifier
                            .padding(vertical = 2.dp)
                            .fillMaxWidth()
                            .height(1.2.dp)
                            .background(color),
                    )
                    MathNodeRow(n.den, color, fontSize * 0.86f)
                }
                is MathText.Node.Sqrt -> Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("√", color = color, fontSize = fontSize * 1.1f, fontFamily = FontFamily.Serif)
                    Column(Modifier.width(IntrinsicSize.Max)) {
                        Box(Modifier.fillMaxWidth().height(1.dp).background(color))
                        MathNodeRow(n.inner, color, fontSize * 0.94f)
                    }
                }
                is MathText.Node.Sup -> Text(
                    text = MathText.latexToUnicode(flattenNodes(n.inner)),
                    color = color,
                    fontSize = fontSize * 0.68f,
                    fontFamily = FontFamily.Serif,
                    fontStyle = FontStyle.Normal,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
                is MathText.Node.Sub -> Text(
                    text = MathText.latexToUnicode(flattenNodes(n.inner)),
                    color = color,
                    fontSize = fontSize * 0.68f,
                    fontFamily = FontFamily.Serif,
                    fontStyle = FontStyle.Normal,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        }
    }
}

private fun flattenNodes(nodes: List<MathText.Node>): String = buildString {
    nodes.forEach { n ->
        when (n) {
            is MathText.Node.Text -> append(n.value)
            is MathText.Node.Op -> append(n.value)
            is MathText.Node.Frac -> append(flattenNodes(n.num)).append('/').append(flattenNodes(n.den))
            is MathText.Node.Sqrt -> append("√(").append(flattenNodes(n.inner)).append(')')
            is MathText.Node.Sup -> append('^').append(flattenNodes(n.inner))
            is MathText.Node.Sub -> append('_').append(flattenNodes(n.inner))
        }
    }
}
