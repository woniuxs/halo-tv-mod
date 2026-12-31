package app.orchard.tv.lite

import android.content.Context
import org.junit.Assert.*
import org.junit.After
import org.junit.Before
import org.robolectric.util.ReflectionHelpers
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [23])
class ParentQuizLiteTest {
    @Before @After fun resetKids() {
        ReflectionHelpers.setStaticField(Kids::class.java, "started", false)
    }

    @Test fun actualLiteRoundReadsTheActiveHouseholdBankAndKeepsWorkingWhenSwitchedOff() {
        val app: Context = RuntimeEnvironment.getApplication()
        Kids.init(app)
        val rows = (1..5).joinToString(",") { """{"prompt":"家庭题$it","options":["甲","乙"],"answer":1}""" }
        val fields = mapOf("action" to "save", "revision" to "0", "enabled" to "1", "selected" to "0",
            "banks" to """[{"name":"我的题","questions":[$rows]}]""")
        assertEquals(1L,ParentQuizStore.manage(app,fields).getLong("revision"))
        val current = Kids.questions()
        assertEquals(5,current.size)
        assertTrue(current.all { it.prompt.startsWith("家庭题") && it.choices[it.answers.single()] == "乙" })
        ParentQuizStore.manage(app,fields + mapOf("revision" to "1","enabled" to "0"))
        assertTrue(Kids.questions().none { it.prompt.startsWith("家庭题") })
        assertTrue(current.all { it.prompt.startsWith("家庭题") })
    }

    @Test fun fullBankPreservesLiteHistoryAcrossRoundsOutsideTheViewingCounters() {
        val app: Context = RuntimeEnvironment.getApplication()
        val counters = app.getSharedPreferences("restricted", Context.MODE_PRIVATE)
        val history = app.getSharedPreferences("halo_quiz_history", Context.MODE_PRIVATE)
        val prompts = (1..1000).map { "Q$it" }
        val rows = prompts.joinToString(",") { """{"prompt":"$it","options":["甲","乙"],"answer":1}""" }
        val fields = mapOf("action" to "edit", "revision" to "0", "enabled" to "1",
            "selected" to "0", "index" to "0", "name" to "家庭练习", "questions" to "[$rows]")
        assertEquals(1L, ParentQuizStore.manage(app, fields).getLong("revision"))
        counters.edit().putString("quiz_seen", prompts.take(180).joinToString("\n")).commit()
        Kids.init(app)
        Kids.chooseQuizFormat(10, 7)
        val first = Kids.questions()
        assertFalse(counters.contains("quiz_seen"))
        val recent = history.getString("recent", null).orEmpty().lines()
        assertEquals(prompts.take(180) + first.map { it.prompt }, recent)
        // Resume with two full rounds left in the same bank.
        history.edit().putString("recent", prompts.take(980).joinToString("\n")).commit()
        val last = Kids.questions() + Kids.questions()
        assertEquals(prompts.takeLast(20).toSet(), last.map { it.prompt }.toSet())
        assertEquals(1000, history.getString("recent", null).orEmpty().lines().size)
    }

    @Test fun middleSchoolTopUpUsesTheActualSizeAndLeavesTheTimingRulesAlone() {
        val app: Context = RuntimeEnvironment.getApplication()
        Kids.init(app)
        val before = Kids.rules
        val reward = Kids.quizRewardMax
        Kids.chooseQuizFormat(10, 7)
        val fields = mapOf("action" to "edit", "revision" to "0", "enabled" to "1", "selected" to "0",
            "index" to "0", "name" to "家庭练习",
            "questions" to """[{"prompt":"自建题目","options":["甲","乙"],"answer":0}]""")
        assertEquals(1L,ParentQuizStore.manage(app,fields).getLong("revision"))
        for (grade in 6..8) for (subject in 1..6) {
            Kids.chooseQuizStage(grade)
            Kids.chooseQuizSubject(subject)
            val round = Kids.questions()
            assertEquals(10, round.map { it.prompt }.distinct().size)
            assertEquals(1, round.count { it.prompt == "自建题目" })
            assertEquals(9, round.count { it.stage == grade && it.subject == subject })
        }
        assertEquals(before, Kids.rules)
        assertEquals(reward, Kids.quizRewardMax)
    }
}
