package app.orchard.tv.ui.home

import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random

class QuizInventoryTest {
    @Test fun everyQuestionHasDistinctValidChoicesAndArithmeticIsCorrect() {
        val all = QuizBank.inventory()
        assertEquals(2_400, all.size)
        assertEquals(QuizOptions.stages.associate { it.first to 300 }, all.groupingBy { it.stage }.eachCount())
        assertEquals(QuizBank.size(), all.size)
        assertEquals(all.size, all.distinctBy { it.prompt }.size)
        val fractions = Regex("""^多选：与 (\d+)/(\d+) 大小相等的是哪些？$""")
        val missing = Regex("""^凑成 (\d+)，已经有 (\d+)，还缺几？$""")
        val bus = Regex("""^(\d+) 人乘车，每车限坐 (\d+) 人，至少要几辆车？$""")
        var checked = 0
        for (q in all) {
            assertTrue(q.prompt, q.prompt.length in 1..56 && q.choices.all { it.length in 1..18 })
            assertTrue(q.prompt, q.choices.size == 4 && q.choices.size == q.choices.distinct().size)
            assertTrue(q.prompt, q.answers.isNotEmpty() && q.answers.all { it in q.choices.indices })
            fun answer() = q.choices[q.answers.single()].toInt()
            missing.matchEntire(q.prompt)?.destructured?.let { (a,b) ->
                assertEquals(q.prompt, a.toInt() - b.toInt(), answer())
                checked++
            }
            bus.matchEntire(q.prompt)?.destructured?.let { (a,b) ->
                assertEquals(q.prompt, (a.toInt() - 1) / b.toInt() + 1, answer())
                checked++
            }
            fractions.matchEntire(q.prompt)?.destructured?.let { (num,den) ->
                assertEquals(q.prompt, q.choices.indices.filter { i ->
                    val (x,y) = q.choices[i].split('/').map(String::toInt)
                    x * den.toInt() == y * num.toInt()
                }.toSet(), q.answers)
                checked++
            }
        }
        assertEquals(10 + 15 + 36, checked)
    }

    @Test fun earlyGradesNeverDrawEnglishEvenIfSavedOrExhausted() {
        val all = QuizBank.inventory()
        val seen = all.map { it.prompt }.toSet()
        val latin = Regex("[A-Za-z]")
        for (stage in listOf(QuizOptions.INTRO,1,2)) {
            assertFalse(QuizOptions.subjectsFor(stage).any { it.first == 2 })
            all.filter { it.stage == stage }.forEach {
                assertTrue(it.prompt, it.subject != 2 && (it.choices + it.prompt).none(latin::containsMatchIn))
            }
            for (used in listOf(emptySet(),seen)) {
                val q = QuizBank.round(used, Random(1), stage, 2, questionCount = 10)
                assertEquals(10, q.size)
                assertTrue(q.all { it.stage == stage && it.subject != 2 })
            }
        }
    }

    @Test fun juniorMassChoicesRemainDistinctAfterConvertingToGrams() {
        val junior = QuizBank.inventory().filter { it.stage in QuizOptions.GRADE_7..QuizOptions.GRADE_9 }
        assertEquals(900, junior.size)
        val mass = Regex("""(\d+(?:\.\d+)?)\s*(千克|克)""")
        fun grams(choice: String): Double? {
            val (value, unit) = mass.matchEntire(choice)?.destructured ?: return null
            return value.toDouble() * if (unit == "千克") 1000 else 1
        }
        for (q in junior) {
            val weights = q.choices.mapNotNull(::grams)
            assertEquals(q.prompt, weights.size, weights.distinct().size)
        }
        val boxes = junior.single { it.prompt == "每袋豆子重 250 克，4 袋共重多少？" }
        assertEquals(4, boxes.choices.mapNotNull(::grams).size)
        assertEquals(1000.0, grams(boxes.choices[boxes.answers.single()])!!, 0.0)
    }

    @Test fun everyStageAndSubjectHasAtLeastFourFreshRounds() {
        val all = QuizBank.inventory()
        for ((stage) in QuizOptions.stages) for ((subject) in QuizOptions.subjectsFor(stage).drop(1)) {
            val count = all.count { it.stage == stage && it.subject == subject }
            assertTrue("stage=$stage subject=$subject count=$count", count >= 20)
        }
    }

    @Test fun curatedVocabularyTranslationsMatchInBothDirections() {
        val all = QuizBank.inventory().filter { it.subject == 2 }
        val words = all.filter { it.prompt.startsWith("给单词") }.associate {
            it.choices[it.answers.single()] to it.prompt.substringAfter("给单词 ").substringBefore(' ')
        }
        assertEquals(160,words.size)
        assertEquals(240, all.size)
        for (q in all) {
            val meaning = q.prompt.substringAfter("“").substringBefore("”")
            val answer = q.choices[q.answers.single()]
            if (q.prompt.startsWith("哪个")) assertEquals(words[meaning], answer)
            if (q.prompt.startsWith("拼出")) assertEquals(words[meaning],
                q.prompt.substringAfter("：").substringBefore(' ').replace("＿", answer))
        }
    }

    @Test fun everyFilterHasEnoughUniqueQuestionsAndHonoursHistory() {
        val bank = QuizBank.inventory()
        for (stage in listOf(0) + QuizOptions.stages.map { it.first }) for ((subject) in QuizOptions.subjectsFor(stage)) {
            val seen = mutableSetOf<String>()
            repeat(2) { n ->
                val round = QuizBank.round(seen, Random(stage * 100 + subject * 10 + n), stage, subject)
                assertEquals(5, round.size); assertEquals(5, round.map { it.prompt }.distinct().size)
                round.forEach { q ->
                    assertTrue(q.prompt, stage == 0 || q.stage == 0 || q.stage == stage)
                    assertTrue(q.prompt, subject == 0 || q.subject == subject)
                }
                val available = bank.count { (stage == 0 || it.stage == 0 || it.stage == stage) && (subject == 0 || it.subject == subject) }
                if (available >= 10) assertTrue(round.none { it.prompt in seen })
                seen.addAll(round.map { it.prompt })
            }
        }
    }

    @Test fun juniorGradesStayIndependentEvenAfterExhaustingEveryQuestionOrUsingParentQuestions() {
        assertEquals(listOf(5, 1, 2, 3, 4, 6, 7, 8), QuizOptions.stages.map { it.first })
        val all = QuizBank.inventory()
        val seen = all.map { it.prompt }.toSet()
        val parent = (1..3).map { QuizQuestion("家庭题$it",listOf("甲","乙"),setOf(0),1) }
        for (grade in QuizOptions.GRADE_7..QuizOptions.GRADE_9) {
            assertEquals(grade, QuizOptions.stage(grade))
            for ((subject) in QuizOptions.subjects) {
                for (count in 1..10) {
                    val rows = QuizBank.round(seen, Random(count), grade, subject, parent, count)
                    assertEquals(count, rows.map { it.prompt }.distinct().size)
                    assertEquals(minOf(count, 3), rows.count { it.prompt.startsWith("家庭题") })
                    val added = rows.filterNot { it.prompt.startsWith("家庭题") }
                    assertTrue(added.all { it.stage == grade && (subject == 0 || it.subject == subject) })
                    if (subject == 0 && count >= 9) assertEquals(6, added.map { it.subject }.distinct().size)
                }
            }
        }
        assertEquals(0, QuizOptions.stage(9))
        repeat(10) { seed ->
            assertTrue(QuizBank.round(seen, Random(seed)).all { it.stage <= QuizOptions.INTRO })
        }
    }

    @Test fun middleSchoolMathAndAnswersSurviveShuffling() {
        val all = QuizBank.inventory()
        for (grade in 6..8) for (subject in 1..6) {
            val answers = all.filter { it.stage == grade && it.subject == subject }
                .associate { it.prompt to it.choices[it.answers.single()] }
            for (question in QuizBank.round(emptySet(), Random(73), grade, subject, questionCount = 10)) {
                assertEquals(answers[question.prompt], question.choices[question.answers.single()])
            }
        }
        fun answer(prompt: String) = all.single { it.prompt == prompt }.let { it.choices[it.answers.single()] }
        assertEquals("-5", answer("计算 (−3) × 2 ＋ 1。"))
        assertEquals("7", answer("若 4x − 7 ＝ 21，求 x。"))
        assertEquals("3", answer("点 (8，25) 在直线 y ＝ kx ＋ 1 上，求 k。"))
        assertEquals("15", answer("化简根式后求值：√81 ＋ √36。"))
        assertEquals("4", answer("抛物线 y ＝ −(x ＋ 6)² ＋ 4 的最大值是多少？"))
        assertEquals("21", answer("相似图形对应边长比为 1∶3，小图周长 7 厘米，大图周长多少厘米？"))
    }

    @Test fun everyStageCanExhaustItsFullBankBeforeRepeatingAndAvoidsTheLastRound() {
        for ((grade) in QuizOptions.stages) {
            val rng = Random(100 + grade)
            val seen = linkedSetOf<String>()
            repeat(30) {
                val rows = QuizBank.round(seen, rng, stage = grade, questionCount = 10)
                assertEquals(10, rows.size)
                for (q in rows) {
                    assertEquals(grade, q.stage)
                    assertTrue(q.prompt, seen.add(q.prompt))
                }
            }
            assertEquals(300, seen.size)
            val latest = seen.toList().takeLast(10)
            val more = QuizBank.round(seen, rng, stage = grade, questionCount = 10)
            assertEquals(10, more.map { it.prompt }.distinct().size)
            assertTrue(more.none { it.prompt in latest })
        }
    }

    @Test fun earlyPictureQuestionsMatchDisplayedSymbols() {
        val rows = QuizBank.inventory().filter { it.stage == QuizOptions.INTRO || it.stage == 1 }
        val picture = Regex("""([●▲★■]+) ([●▲★■]+)，""")
        val position = Regex("""([●▲★■] [●▲★■] [●▲★■] [●▲★■])，从([左右])数第 (\d) 个""")
        var counts = 0
        var positions = 0
        var patterns = 0
        for (q in rows) {
            val answer = q.choices[q.answers.single()]
            if (q.subject == 1) picture.find(q.prompt)?.destructured?.let { (left, right) ->
                val expected = when {
                    "左边" in q.prompt -> left.length
                    "相差" in q.prompt -> kotlin.math.abs(left.length - right.length)
                    else -> left.length + right.length
                }
                assertEquals(q.prompt, expected.toString(), answer)
                counts++
            }
            position.find(q.prompt)?.destructured?.let { (line, side, n) ->
                val symbols = line.split(' ')
                val index = if (side == "左") n.toInt() - 1 else symbols.size - n.toInt()
                assertEquals(q.prompt, symbols[index], answer)
                positions++
            }
            if ("一组重复" in q.prompt) {
                val symbols = q.prompt.substringAfter("：").replace("□", answer).split(' ')
                val half = symbols.size / 2
                assertEquals(q.prompt, symbols.take(half), symbols.drop(half))
                patterns++
            }
        }
        assertEquals(72, counts)
        assertEquals(48, positions)
        assertEquals(48, patterns)
    }

    @Test fun earlyPictureCardsAreConsistentWithTheirVocabulary() {
        val all = QuizBank.inventory()
        val terms = all.filter { it.prompt.startsWith("说到“") }.associate {
            it.prompt.substringAfter('“').substringBefore('”') to it.choices[it.answers.single()]
        }
        val prompts = all.filter { it.prompt.startsWith("四张卡片") }
        assertEquals(28, prompts.size)
        for (q in prompts) {
            val cards = q.prompt.substringAfter("：").substringBefore("。").split('、')
            val clue = q.prompt.substringAfter('“').substringBefore('”')
            assertEquals(q.prompt, 4, cards.distinct().size)
            assertEquals(q.prompt, listOf(clue), cards.mapNotNull(terms::get).filter { it == clue })
            val index = q.choices[q.answers.single()].toInt() - 1
            assertEquals(q.prompt, clue, terms[cards[index]])
        }
    }
}
