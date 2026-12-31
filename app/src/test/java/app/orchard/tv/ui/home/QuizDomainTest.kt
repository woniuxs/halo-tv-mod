package app.orchard.tv.ui.home

import org.junit.Assert.*
import org.junit.Test

class QuizDomainTest {
    @Test fun allProbabilityOptionsAreDistinctProperFractionsAndExactlyOneMatchesTheDeck() {
        val cards = Regex("""有 (\d+) 张蓝卡和 (\d+) 张红卡，随机抽一张，抽到红卡的概率是多少？""")
        val rows = QuizBank.inventory().filter { cards.matches(it.prompt) }
        assertEquals(22, rows.size)
        // Distractors may come from valid decks outside the 300-question selection.
        val validDecks = (1..12).flatMap { blue -> (1..5).map { red -> "$red/${blue + red}" } }.toSet()
        for (q in rows) {
            val (blue, red) = cards.matchEntire(q.prompt)!!.groupValues.drop(1).map(String::toInt)
            assertEquals(8, q.stage)
            assertEquals(4, q.choices.size)
            val fractions = q.choices.map {
                assertTrue(q.prompt, it in validDecks)
                val (num, den) = it.split('/').map(String::toInt)
                assertTrue(q.prompt, num in 1 until den)
                num to den
            }
            for (i in fractions.indices) for (j in 0 until i) {
                val (a,b) = fractions[i]
                val (c,d) = fractions[j]
                assertTrue(q.prompt, a*d != b*c)
            }
            val correct = fractions.indices.filter { i ->
                val (num,den) = fractions[i]
                num*(blue+red) == red*den
            }
            assertEquals(q.prompt, listOf(q.answers.single()), correct)
        }
    }

    @Test fun boundedQuantitiesDoNotInheritSignedAlgebraDistractors() {
        val digits = Regex("""\d+""")
        val all = QuizBank.inventory()
        var balls = 0
        var medians = 0
        for (q in all) {
            val p = q.prompt
            fun numbers() = digits.findAll(p).map { it.value.toInt() }.toList()
            fun verify(range: IntRange) = assertTrue(p, q.choices.all { it.toInt() in range })
            when {
                p.startsWith("袋中 ") -> {
                    val (red,blue) = numbers()
                    // Two- and three-ball bags have fewer than four positive counts.
                    verify(1..maxOf(4, red+blue))
                    assertEquals(p, blue+1, q.choices[q.answers.single()].toInt())
                    balls++
                }
                p.startsWith("四次用时分别为") -> {
                    val values = numbers().sorted()
                    verify(values.first()..maxOf(values.first()+3, values.last()))
                    assertEquals(p, values[1]+values[2], 2*q.choices[q.answers.single()].toInt())
                    medians++
                }
                p.startsWith("钟面上是") -> verify(1..12)
                "时整到当天" in p -> verify(1..11)
                "星星排第几" in p -> verify(1..8)
                "人乘车" in p || "每人几只" in p -> verify(1..12)
                p.startsWith("矩形周长") || p.startsWith("化简根式后求值") ||
                    p.startsWith("相似图形对应边长比为") -> verify(1..Int.MAX_VALUE)
                q.subject == QuizOptions.LIFE || q.subject == QuizOptions.SCIENCE ->
                    assertFalse(p, q.choices.any { it.startsWith("0") || it.startsWith("-") })
            }
        }
        assertEquals(36, balls)
        assertEquals(22, medians)
        assertTrue(all.any { it.stage == 6 && it.choices[it.answers.single()].startsWith("-") })
    }
}
