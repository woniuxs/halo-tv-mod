package app.orchard.tv.ui.home

import android.app.Activity
import android.graphics.drawable.GradientDrawable
import android.os.Looper
import android.view.KeyEvent
import android.view.View
import android.widget.Button
import app.orchard.tv.settings.AerialSettings
import app.orchard.tv.settings.Restricted
import app.orchard.tv.system.DirectionalKeyFilter
import org.junit.After
import app.orchard.tv.R
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], qualifiers = "w960dp-h540dp-land-mdpi")
class QuizPanelInteractionTest {
    private val host = Robolectric.buildActivity(Activity::class.java)
    private lateinit var quiz: QuizPanel
    private var parentCount = 0
    private var passedCount = 0

    @Before fun setUp() {
        val activity = host.setup().visible().get()
        AerialSettings.init(activity)
        Restricted.init(activity)
        AerialSettings.choosePin("1111")
        quiz = QuizPanel(activity, { passedCount++; true }, { parentCount++ })
        activity.setContentView(quiz)
        layout()
    }
    @After fun tearDown() { host.close() }
    private fun idle() = shadowOf(Looper.getMainLooper()).idle()
    private fun finishPinCheck() {
        val worker = ShadowLooper.getAllLoopers().single { it.thread.name == "HaloTV-PIN" }
        shadowOf(worker).idle()
        idle()
    }
    private fun layout(w: Int = 960, h: Int = 540) {
        quiz.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        quiz.layout(0, 0, w, h)
        idle()
        quiz.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        quiz.layout(0, 0, w, h)
        idle()
    }
    private fun v(tag: String): View = quiz.findViewWithTag(tag)
    private fun key(code: Int) {
        quiz.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
        quiz.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
        idle()
    }
    private fun click(tag: String) { v(tag).requestFocus(); key(KeyEvent.KEYCODE_DPAD_CENTER) }

    @Test @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    fun aFullLengthFamilyPromptAndAnswerFitTheirTwoLines() {
        val activity = host.get()
        val prefix = "W".repeat(55)
        val answer = "W".repeat(17) + "X"
        val rows = (1..5).joinToString(",") { """{"prompt":"$prefix$it","options":["no","$answer"],"answer":1}""" }
        val result = ParentQuizStore.manage(activity,mapOf("action" to "save","revision" to "0","enabled" to "1",
            "selected" to "0","banks" to """[{"name":"test","questions":[$rows]}]"""))
        assertEquals(1L,result.getLong("revision"))
        quiz = QuizPanel(activity, { true }, {})
        activity.setContentView(quiz)
        layout()
        fun labels(v: View): List<android.widget.TextView> = when(v) {
            is android.widget.TextView -> listOf(v)
            is android.view.ViewGroup -> (0 until v.childCount).flatMap { labels(v.getChildAt(it)) }
            else -> emptyList()
        }
        val visible = labels(quiz).filter { it.text.startsWith(prefix) || it.text.toString() == answer }
        assertEquals(2,visible.size)
        for (label in visible) {
            val lines = label.layout
            assertTrue(lines.lineCount in 1..2)
            assertEquals(label.text.length,lines.getLineEnd(lines.lineCount-1))
            assertEquals(0,lines.getEllipsisCount(lines.lineCount-1))
            assertTrue(lines.height <= label.height)
        }
    }

    @Test fun remoteKeepsRoundFormatAndCanRetryAnUncommittedAward() {
        val activity = host.get()
        Restricted.chooseQuizFormat(3, 2)
        val questions = (1..3).joinToString(",") { """{"prompt":"家庭题$it","options":["甲","乙","丙"],"answer":1}""" }
        val fields = mapOf("action" to "save","revision" to "0","enabled" to "1","selected" to "0",
            "banks" to """[{"name":"孩子","questions":[$questions]}]""")
        assertEquals(1L, ParentQuizStore.manage(activity, fields).getLong("revision"))
        quiz = QuizPanel(activity, { ++passedCount > 1 }, { parentCount++ })
        activity.setContentView(quiz)
        layout()
        repeat(3) { n ->
            val answer = if (n == 1) "甲" else "乙"
            val choice = (0..2).single { v("answer-$it").contentDescription.toString().endsWith(" $answer") }
            click("answer-$choice")
            click("submit")
            layout()
            assertSame(v("submit"), quiz.findFocus())
            assertFalse(v("answer-$choice").isEnabled)
            val marked = (0..2).map { v("answer-$it").contentDescription.toString() }
            assertTrue(marked.any { it.contains("乙") && it.endsWith(activity.getString(R.string.scene_right)) })
            if (n == 1) assertTrue(marked.any { it.contains("甲") && it.endsWith(activity.getString(R.string.scene_yours)) })
            click("submit")
            layout()
            if (n == 0) {
                Restricted.chooseQuizFormat(5, 5)
                assertEquals(2L, ParentQuizStore.manage(activity,
                    fields + mapOf("revision" to "1","enabled" to "0")).getLong("revision"))
            }
        }
        assertEquals(0, passedCount)
        click("submit")
        layout()
        assertEquals(1, passedCount)
        click("submit")
        click("submit")
        assertEquals(2, passedCount)
    }

    @Test fun remoteCanSubmitAndReachParentOnEveryQuestion() {
        repeat(5) {
            val options = (0..3).mapNotNull { n -> quiz.findViewWithTag<View>("answer-$n") }
            assertFalse(options.isEmpty())
            options.first().requestFocus()
            key(KeyEvent.KEYCODE_DPAD_CENTER)
            repeat((options.size + 1) / 2) { key(KeyEvent.KEYCODE_DPAD_DOWN) }
            assertSame(v("submit"), quiz.findFocus())
            key(KeyEvent.KEYCODE_DPAD_RIGHT)
            assertSame(v("parent"), quiz.findFocus())
            key(KeyEvent.KEYCODE_DPAD_LEFT)
            assertSame(v("submit"), quiz.findFocus())
            key(KeyEvent.KEYCODE_DPAD_CENTER)
            layout()
            assertSame(v("submit"), quiz.findFocus())
            key(KeyEvent.KEYCODE_DPAD_CENTER)
            layout()
        }
        assertNull(quiz.findViewWithTag<View>("answer-0"))
        key(KeyEvent.KEYCODE_DPAD_RIGHT)
        key(KeyEvent.KEYCODE_DPAD_CENTER)
        assertEquals(1, parentCount)
    }

    @Test fun nextQuestionHasVisibleFocusWithoutAnotherKeyAndCanReturnFromParent() {
        click("answer-0")
        click("submit")
        layout()
        fun checkBlue() {
            val action=v("submit") as Button
            assertSame(action,quiz.findFocus())
            assertTrue(action.isEnabled)
            assertEquals(0xff1254bc.toInt(), (action.background.current as GradientDrawable).color!!.defaultColor)
            assertEquals(0xffffffff.toInt(),action.currentTextColor)
        }
        checkBlue()
        key(KeyEvent.KEYCODE_DPAD_RIGHT)
        assertSame(v("parent"),quiz.findFocus())
        key(KeyEvent.KEYCODE_DPAD_LEFT)
        checkBlue()
        layout(1280,720)
        checkBlue()
        key(KeyEvent.KEYCODE_DPAD_CENTER)
        layout()
        assertSame(v("answer-0"),quiz.findFocus())
    }

    @Test fun focusedActionUsesBlueFillAndWhiteText() {
        click("answer-0")
        val submit = v("submit") as Button
        submit.requestFocus()
        assertEquals(0xff1254bc.toInt(), (submit.background.current as GradientDrawable).color!!.defaultColor)
        assertEquals(0xffffffff.toInt(), submit.currentTextColor)
    }

    @Test fun standaloneOverlayKeypadMovesOncePerNoisyPress() {
        val activity = host.get()
        quiz = QuizPanel(activity, { true }, {}, DirectionalKeyFilter(400, 75))
        activity.setContentView(quiz)
        quiz.showParentPin {}
        layout()
        assertSame(v("pin-1"), quiz.findFocus())
        fun event(down: Long, at: Long, action: Int) {
            quiz.dispatchKeyEvent(KeyEvent(down, at, action, KeyEvent.KEYCODE_DPAD_RIGHT, 0))
        }
        event(100, 100, KeyEvent.ACTION_DOWN)
        event(100, 105, KeyEvent.ACTION_DOWN)
        event(100, 115, KeyEvent.ACTION_UP)
        event(120, 120, KeyEvent.ACTION_DOWN)
        event(120, 127, KeyEvent.ACTION_UP)
        assertSame(v("pin-2"), quiz.findFocus())
        event(200, 200, KeyEvent.ACTION_DOWN)
        assertSame(v("pin-3"), quiz.findFocus())
    }

    @Test fun navigationStaysInsideTheQuizAtEveryOuterEdge() {
        val first = v("answer-0")
        first.requestFocus()
        key(KeyEvent.KEYCODE_DPAD_LEFT)
        key(KeyEvent.KEYCODE_DPAD_UP)
        assertSame(first, quiz.findFocus())
        val parent = v("parent")
        parent.requestFocus()
        for (code in listOf(KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN)) {
            key(code)
            assertSame(parent, quiz.findFocus())
        }
        click("answer-0")
        val submit = v("submit")
        submit.requestFocus()
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        key(KeyEvent.KEYCODE_DPAD_LEFT)
        assertSame(submit, quiz.findFocus())
    }

    @Test fun suspendedQuizCannotTakeFocusOrChangeAnswersEvenAfterResize() {
        click("answer-0")
        quiz.setInteractionEnabled(false)
        assertFalse(v("answer-1").requestFocus())
        v("answer-1").performClick()
        quiz.onWindowFocusChanged(true)
        layout(1280, 720)
        assertFalse(quiz.hasFocus())
        assertTrue(v("answer-0").isSelected)
        (v("answer-0") as android.view.ViewGroup).let { tile ->
            assertTrue((0 until tile.childCount).map { tile.getChildAt(it) }
                .filterIsInstance<android.widget.ImageView>().any { it.visibility == View.VISIBLE && it.drawable != null })
        }
        assertFalse(v("answer-1").isSelected)
        quiz.setInteractionEnabled(true)
        idle()
        assertTrue(quiz.hasFocus())
        assertTrue(v("submit").isEnabled)
    }

    @Test fun cancelNativePinKeepsSelectedAnswerAndReturnsToParent() {
        click("answer-0")
        quiz.showParentPin { fail("PIN was not entered") }
        layout()
        key(KeyEvent.KEYCODE_BACK)
        layout()
        assertTrue(v("answer-0").isSelected)
        (v("answer-0") as android.view.ViewGroup).let { tile ->
            assertTrue((0 until tile.childCount).map { tile.getChildAt(it) }
                .filterIsInstance<android.widget.ImageView>().any { it.visibility == View.VISIBLE && it.drawable != null })
        }
        assertTrue(v("submit").isEnabled)
        assertSame(v("parent"), quiz.findFocus())
        key(KeyEvent.KEYCODE_DPAD_LEFT)
        assertSame(v("submit"), quiz.findFocus())
    }

    @Test fun nativeKeypadRecoversFromWrongPinAndAcceptsRemoteOnlyEntryOnce() {
        var unlocked = 0
        quiz.showParentPin { unlocked++ }
        layout()
        repeat(4) { key(KeyEvent.KEYCODE_2) }
        finishPinCheck()
        assertEquals(0, unlocked)
        assertSame(v("pin-1"), quiz.findFocus())
        repeat(4) { key(KeyEvent.KEYCODE_DPAD_CENTER) }
        finishPinCheck()
        assertEquals(1, unlocked)
        repeat(4) { key(KeyEvent.KEYCODE_1) }
        assertEquals(1, unlocked)
    }

    @Test fun arrowPinUsesDirectionsAndSurvivesResize() {
        AerialSettings.choosePin("UDLR", arrows = true)
        var unlocked = 0
        quiz.showParentPin { unlocked++ }
        layout()
        key(KeyEvent.KEYCODE_DPAD_UP)
        layout(1280, 720)
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        key(KeyEvent.KEYCODE_DPAD_LEFT)
        key(KeyEvent.KEYCODE_DPAD_RIGHT)
        finishPinCheck()
        assertEquals(1, unlocked)
    }

    @Test fun backWhilePinIsCheckingDiscardsTheResult() {
        var unlocked = 0
        quiz.showParentPin { unlocked++ }
        layout()
        repeat(4) { n ->
            quiz.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_1))
            quiz.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_1))
            if (n == 3) assertEquals(0, unlocked)
        }
        quiz.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK))
        quiz.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BACK))
        finishPinCheck()
        assertEquals(0, unlocked)
        assertSame(v("parent"), quiz.findFocus())
    }

    @Test fun canceledOrUnpairedReleaseCannotSubmitOrSelectNextQuestion() {
        click("answer-0")
        val submit = v("submit")
        submit.requestFocus()
        quiz.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER))
        quiz.dispatchKeyEvent(KeyEvent(0, 1, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_CENTER, 0, 0, 0, 0, KeyEvent.FLAG_CANCELED))
        assertSame(submit, v("submit"))
        key(KeyEvent.KEYCODE_DPAD_CENTER)
        layout()
        assertNotSame(submit, v("submit"))
        quiz.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_CENTER))
        assertFalse(v("answer-0").isSelected)
        quiz.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER))
        quiz.showParentPin { fail("old press entered PIN") }
        layout()
        quiz.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_CENTER))
        repeat(3) { key(KeyEvent.KEYCODE_DPAD_CENTER) }
        assertTrue(quiz.findViewWithTag<View>("pin-1").isEnabled)
    }
}
