package app.orchard.tv.ui.home

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import kotlin.random.Random

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [23])
class ParentQuizStoreTest {
    private val context: Context get() = RuntimeEnvironment.getApplication()
    private fun row(title: String, answer: Any = 1) = JSONObject().put("prompt", title)
        .put("options", JSONArray(listOf("否", "是", "其他"))).put("answer", answer)
    private fun bank(name: String, vararg rows: JSONObject) = JSONObject().put("name", name).put("questions", JSONArray(rows.toList()))
    private fun read() = ParentQuizStore.manage(context, mapOf("action" to "read"))
    private fun save(banks: JSONArray, revision: Long = 0, selected: Int = 0, enabled: Boolean = true) =
        ParentQuizStore.manage(context, mapOf("action" to "save", "banks" to banks.toString(), "revision" to revision.toString(),
            "selected" to selected.toString(), "enabled" to if (enabled) "1" else "0"))
    private fun round() = QuizBank.round(emptySet(), Random(42), parentQuestions = ParentQuizStore.active(context))

    @Test fun orderedHistoryMigratesTheSetAndEvictsTheOldestPromptsFirst() {
        val history = context.getSharedPreferences("halo_quiz_history", Context.MODE_PRIVATE)
        val prompts = (1..6).map { "Q$it" }
        assertEquals(1L, save(JSONArray(listOf(bank("家长", *prompts.map { row(it) }.toTypedArray())))).getLong("revision"))
        history.edit().putStringSet("seen", setOf("Q1")).commit()
        val first = QuizHistory.newRound(context, 6, 1, 5).map { it.prompt }
        assertEquals(prompts.drop(1).toSet(), first.toSet())
        assertEquals(listOf("Q1") + first, history.getString("recent", null).orEmpty().lines())
        val older = (1..1024).map { "old$it" }
        history.edit().putString("recent", older.joinToString("\n")).commit()
        val second = QuizHistory.newRound(context, 6, 1, 5).map { it.prompt }
        assertEquals(older.drop(5) + second, history.getString("recent", null).orEmpty().lines())
    }

    @Test fun disabledByDefaultAndBankChangesOnlyAffectTheNextRound() {
        assertFalse(read().getBoolean("enabled"))
        val first = bank("姐姐", *Array(6) { row("姐姐的题$it") })
        val second = bank("弟弟", row("弟弟的第一题"))
        val banks = JSONArray(listOf(first, second))
        assertEquals(1L, save(banks).getLong("revision"))
        val initial = round()
        assertEquals(5, initial.map { it.prompt }.distinct().size)
        assertTrue(initial.all { it.prompt.startsWith("姐姐") && it.choices[it.answers.single()] == "是" })
        val remaining = QuizBank.round(initial.map { it.prompt }.toSet(), Random(1), parentQuestions = ParentQuizStore.active(context))
        assertEquals(1, remaining.count { q -> initial.none { it.prompt == q.prompt } })
        save(banks, 1, 1)
        assertEquals(listOf("弟弟的第一题"), ParentQuizStore.active(context).map { it.prompt })
        assertEquals(1, round().count { it.prompt.startsWith("弟弟") })
        assertTrue(initial.none { it.prompt.startsWith("弟弟") })
        save(banks, 2, 1, false)
        assertTrue(ParentQuizStore.active(context).isEmpty())
        assertEquals(2, read().getJSONArray("banks").length())
        assertEquals(QuizBank.round(emptySet(), Random(42)), round())
    }

    @Test fun invalidImportDoesNotReplaceAnyValidQuestionsAndStalePhonesCannotOverwrite() {
        val original = bank("家长", row("第一题"))
        val banks = JSONArray(listOf(original))
        assertEquals(1L, save(banks).getLong("revision"))
        for (bad in listOf(
            bank("题库", row("")), bank("题库", row("a", -1)), bank("题库", row("a", 1.5)), bank("题库", row("a", "1")),
            bank("题库", row("a"), row("a")), bank("题库", row("bad\nline")), bank("题库", row("长".repeat(57))),
            bank("题库", row("a").put("options", JSONArray(listOf("是", "是")))),
            bank("题库", row("a").put("options", JSONArray(listOf("是")))),
            bank("题库", row("a").put("options", JSONArray(listOf("是".repeat(19), "否")))),
            bank("题库", row("a").put("options", JSONArray(listOf("a","b","c","d","e")))),
            bank("题库", *Array(1001) { row("Q$it") })
        )) assertEquals("invalid", save(JSONArray(listOf(original,bad)),1).getString("error"))
        assertEquals("invalid", save(JSONArray(listOf(original,original)),1).getString("error"))
        assertEquals("invalid", save(JSONArray((0..6).map { bank("套$it",row("a")) }),1).getString("error"))
        assertEquals("invalid", save(JSONArray(listOf(bank("空"))),1).getString("error"))
        assertEquals("invalid", save(banks,1,3).getString("error"))
        assertEquals("conflict", save(JSONArray(),0,enabled=false).getString("error"))
        assertEquals(1L, read().getLong("revision"))
        assertEquals("第一题",ParentQuizStore.active(context).single().prompt)
        assertTrue(ParentQuizStore.acceptsLength("2097152"))
        for (v in listOf(null, "", "0","-10","2097153","NaN")) assertFalse(ParentQuizStore.acceptsLength(v))
    }

    @Test fun twoPhonesSavingSameRevisionAllowOneCompleteWrite() {
        val start = java.util.concurrent.CountDownLatch(1)
        val pool = java.util.concurrent.Executors.newFixedThreadPool(2)
        try {
            val attempts = listOf("孩子甲","孩子乙").map { name -> pool.submit<JSONObject> {
                start.await(); save(JSONArray(listOf(bank(name, row(name)))))
            } }
            start.countDown()
            val result = attempts.map { it.get(5, java.util.concurrent.TimeUnit.SECONDS) }
            assertEquals(1,result.count { it.optLong("revision") == 1L })
            assertEquals(1,result.count { it.optString("error") == "conflict" })
            assertEquals(1,read().getJSONArray("banks").length())
        } finally { pool.shutdownNow() }
    }

    @Test fun seededSupplementRespectsStageSubjectAndOverlappingQuestions() {
        val builtin = QuizBank.round(emptySet(),Random(4),stage=2,subject=1).first()
        val relative = QuizQuestion(builtin.prompt,listOf("自己的","其他"),setOf(0),1)
        val own = listOf(relative, QuizQuestion("家庭题", listOf("是","否"),setOf(1),1))
        repeat(40) { n ->
            val result = QuizBank.round(emptySet(),Random(n),stage=2,subject=1,parentQuestions=own)
            assertEquals(5,result.map { it.prompt }.distinct().size)
            assertEquals(2,result.count { q -> own.any { it.prompt==q.prompt } })
            assertEquals("自己的",result.single { it.prompt==relative.prompt }.let { it.choices[it.answers.single()] })
            assertTrue(result.filter { q -> own.none { it.prompt==q.prompt } }.all { it.subject==1 && it.stage in listOf(0,2) })
        }
    }

    @Test fun aThousandQuestionsCanFillOneBankAndTheNextQuestionDoesNotReplaceAnything() {
        fun build(total: Int) = JSONArray(listOf(bank("配套练习", *Array(total) { row("题号$it") })))
        assertEquals(1L, save(build(999)).getLong("revision"))
        assertEquals(2L, save(build(1000), 1).getLong("revision"))
        assertEquals("invalid", save(build(1001), 2).getString("error"))
        assertEquals("invalid", save(build(1000).put(bank("溢出", row("另一道"))), 2).getString("error"))
        assertEquals(2L, read().getLong("revision"))
        assertEquals((0..999).map { "题号$it" }, ParentQuizStore.active(context).map { it.prompt })
    }

    @Test fun sixBanksMayShareExactlyAThousandSlots() {
        val six = JSONArray((1..6).map { index ->
            bank("题库$index", *Array(if (index == 6) 500 else 100) { row("题$index-$it") })
        })
        assertEquals(1L, save(six, selected = 5).getLong("revision"))
        val before = read()
        assertEquals(6, before.getJSONArray("banks").length())
        assertEquals(500, ParentQuizStore.active(context).size)
        val extra = mapOf("action" to "edit", "revision" to "1", "index" to "6",
            "name" to "第七套", "questions" to "[]", "enabled" to "1", "selected" to "5")
        assertEquals("invalid", ParentQuizStore.manage(context, extra).getString("error"))
        assertEquals(before.toString(), read().toString())
    }

    @Test fun legacyBankMigratesOnlyAtAValidEditAndBankReadsAreRevisionProtected() {
        val legacy = JSONArray(listOf(bank("旧数据", *Array(80) { row("旧题$it") }))).toString()
        val prefs = context.getSharedPreferences("halo_parent_questions_v1", Context.MODE_PRIVATE)
        prefs.edit().clear().putString("banks", legacy).putLong("revision", 41L).putInt("selected", 0)
            .putBoolean("enabled", true).commit()
        fun post(action: String, rev: Int, index: Int, vararg changes: Pair<String, String>) = ParentQuizStore.manage(
            context, mapOf("action" to action, "revision" to rev.toString(), "index" to index.toString(),
                "selected" to "0", "enabled" to "1") + changes.toMap())
        val metadata = post("list", 0, 0).getJSONArray("banks").getJSONObject(0)
        assertFalse(metadata.has("questions"))
        assertEquals(80, metadata.getInt("count"))
        assertEquals("旧题79", ParentQuizStore.active(context).last().prompt)
        fun questions(n: Int) = JSONArray((1..n).map { row("新题$it") }).toString()
        assertEquals("invalid", post("edit",41,1,"name" to "新题库","questions" to questions(921)).getString("error"))
        assertEquals(legacy, prefs.getString("banks", null))
        assertEquals(42L, post("edit",41,1,"name" to "新题库","questions" to questions(920)).getLong("revision"))
        assertFalse(prefs.contains("banks"))
        assertEquals(80, ParentQuizStore.active(context).size)
        assertEquals("conflict", post("bank",41,1).getString("error"))
        assertEquals("conflict", post("remove",41,0).getString("error"))
        assertEquals(920, post("bank",42,1).getJSONArray("questions").length())
        assertEquals(43L, post("select",42,1,"selected" to "1").getLong("revision"))
        assertEquals("新题920", ParentQuizStore.active(context).last().prompt)
        assertEquals(44L, post("remove",43,0).getLong("revision"))
        assertEquals("新题920", ParentQuizStore.active(context).last().prompt)
        assertFalse(prefs.contains("rows1"))
    }
}
