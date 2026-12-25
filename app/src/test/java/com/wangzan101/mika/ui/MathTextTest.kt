package com.wangzan101.mika.ui

import org.junit.Assert.assertTrue
import org.junit.Test

class MathTextTest {
    @Test
    fun parseNodesTerminatesOnOperatorsAndEscapedPunctuation() {
        val nodes1 = MathText.parseNodes("E = m c^2 + a - b")
        assertTrue(nodes1.any { it is MathText.Node.Op && it.value.contains('=') })
        assertTrue(nodes1.any { it is MathText.Node.Op && it.value.contains('+') })
        assertTrue(nodes1.any { it is MathText.Node.Op && it.value.contains('−') })

        val nodes2 = MathText.parseNodes("""x^\! + y_\{ - 1 = 0""")
        assertTrue(nodes2.isNotEmpty())
    }
}
