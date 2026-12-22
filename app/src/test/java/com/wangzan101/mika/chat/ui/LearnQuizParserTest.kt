package com.wangzan101.mika.chat.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class LearnQuizParserTest {
    @Test fun parsesFiveChoicesWithBelumTahuLast() {
        val raw = """
            [LEARN_QUIZ]
            Q: Apa ibu kota Jepang?
            A: Seoul
            B: Tokyo
            C: Beijing
            D: Bangkok
            E: Belum tahu
            ANS: B
            EXP: Tokyo adalah ibu kota Jepang.
            [/LEARN_QUIZ]
        """.trimIndent()
        val (_, _, quizzes) = extractLearnBlocks(raw)
        assertEquals(1, quizzes.size)
        val q = quizzes.first()
        assertEquals(5, q.options.size)
        assertEquals("B", q.answerKey)
        assertEquals("Belum tahu", q.options.last().second)
        assertEquals("E", q.options.last().first)
    }

    @Test fun appendsBelumTahuWhenMissingFromFourChoices() {
        val raw = """
            [LEARN_QUIZ]
            Q: 2 + 2 = ?
            A: 3
            B: 4
            C: 5
            D: 6
            ANS: B
            EXP: Empat.
            [/LEARN_QUIZ]
        """.trimIndent()
        val (_, _, quizzes) = extractLearnBlocks(raw)
        assertEquals(1, quizzes.size)
        val q = quizzes.first()
        assertEquals(5, q.options.size)
        assertEquals("E", q.options.last().first)
        assertEquals("Belum tahu", q.options.last().second)
    }
}
