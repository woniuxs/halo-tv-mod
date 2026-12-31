package app.orchard.tv.ui.home

import app.orchard.tv.settings.QuizRenewals
import kotlin.random.Random

internal data class QuizQuestion(val prompt: String, val choices: List<String>, val answers: Set<Int>, val difficulty: Int, val stage: Int = 0, val subject: Int = 0)

/** Build the text-only question bank on first use. History stores the prompts already shown. */
internal object QuizBank {
    // Only one active grade is retained, already separated by subject. No quiz
    // generation is needed for the count on the phone's settings page.
    private const val PER_GRADE = 300
    private data class Pool(val grade: Int, val groups: List<List<QuizQuestion>>)
    @Volatile private var active: Pool? = null

    private fun build(grade: Int) = listOf(
        QuizLanguages.poetry(grade),
        QuizLanguages.english(grade),
        QuizPractice.math(grade),
        QuizPractice.logic(grade),
        QuizTopics.life(grade),
        QuizTopics.science(grade)
    ).filter { it.isNotEmpty() }

    private fun groups(grade: Int): List<List<QuizQuestion>> {
        active?.takeIf { it.grade == grade }?.let { return it.groups }
        return build(grade).also { active = Pool(grade, it) }
    }

    internal fun size() = QuizOptions.stages.size * PER_GRADE
    internal fun inventory() = QuizOptions.stages.flatMap { build(it.first).flatten() }

    fun round(seen: Set<String>, rng: Random = Random.Default, stage: Int = 0, subject: Int = 0,
              parentQuestions: List<QuizQuestion> = emptyList(), questionCount: Int = QuizRenewals.DEFAULT_QUESTIONS): List<QuizQuestion> {
        val count = questionCount.coerceIn(1, QuizRenewals.MAX_QUESTIONS)
        val chosen = ArrayList<QuizQuestion>(count)
        val prompts = HashSet<String>()

        // Draw one per subject at a time. A partial Fisher-Yates shuffle touches
        // only as many slots as needed, without modifying the shared bank.
        fun draw(pools: List<List<QuizQuestion>>, excluded: Set<String>) {
            val queues = pools.shuffled(rng).map { it.toMutableList() }
            do {
                var added = false
                for (queue in queues) {
                    while (queue.isNotEmpty()) {
                        val index = rng.nextInt(queue.size)
                        val row = queue[index]
                        queue[index] = queue.last()
                        queue.removeAt(queue.lastIndex)
                        if (row.prompt in excluded || !prompts.add(row.prompt)) continue
                        chosen += row
                        if (chosen.size == count) return
                        added = true
                        break
                    }
                }
            } while (added)
        }

        // A whole grade now fits in the 1,024-prompt ordered history. When a
        // pool is exhausted, avoid the last round unless the pool is too small.
        fun repeatOlder(pools: List<List<QuizQuestion>>) {
            if (chosen.size == count) return
            if (seen.size > QuizRenewals.MAX_QUESTIONS) {
                val recent = seen.asSequence().drop(seen.size - QuizRenewals.MAX_QUESTIONS).toSet()
                draw(pools, recent)
            }
            if (chosen.size < count) draw(pools, emptySet())
        }

        if (parentQuestions.isNotEmpty()) {
            val family = listOf(parentQuestions)
            draw(family, seen)
            repeatOlder(family)
        }
        if (chosen.size < count) {
            val grade = QuizOptions.stage(stage)
            val topic = QuizOptions.subject(subject, grade)
            // Legacy mode may draw from grades 1–5 only. Try another grade if
            // needed instead of creating all five banks at once.
            val grades = if (grade == 0) (1..QuizOptions.INTRO).shuffled(rng) else listOf(grade)
            for ((index, candidate) in grades.withIndex()) {
                val pools = groups(candidate).filter {
                    val id = it.first().subject
                    (topic == 0 || topic == id) && (grade != 0 || id != QuizOptions.ENGLISH)
                }
                draw(pools, seen)
                if (chosen.size == count) break
                if (index == grades.lastIndex) repeatOlder(pools)
            }
        }
        val slotOffset = rng.nextInt(60)
        return chosen.mapIndexed { index, q -> shuffle(q, index + slotOffset, rng) }.shuffled(rng)
    }

    private fun shuffle(q: QuizQuestion, index: Int, rng: Random): QuizQuestion {
        val order = q.choices.indices.shuffled(rng).toMutableList()
        if (q.answers.size == 1) {
            // Spread correct positions within every round as well as randomizing their text.
            val target = index % order.size
            val correctAt = order.indexOf(q.answers.single())
            val swap = order[target]; order[target] = order[correctAt]; order[correctAt] = swap
        }
        return q.copy(choices = order.map { q.choices[it] }, answers = order.indices.filter { order[it] in q.answers }.toSet())
    }
}
