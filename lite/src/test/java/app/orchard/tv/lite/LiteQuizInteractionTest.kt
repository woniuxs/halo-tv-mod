package app.orchard.tv.lite

import android.os.Looper
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], qualifiers = "w960dp-h540dp-land-mdpi")
class LiteQuizInteractionTest {
    private val context = RuntimeEnvironment.getApplication()
    private lateinit var quiz: LiteQuizSheet
    private var parents = 0
    @Before fun setup() {
        Ui.init(context)
        LiteSettings.init(context)
        // Each Robolectric test receives a new Application; detach the previous test's preferences.
        org.robolectric.util.ReflectionHelpers.setStaticField(Kids::class.java, "started", false)
        Kids.init(context)
        LiteSettings.choosePin("1111")
        quiz = LiteQuizSheet(context, { parents++ }, { true })
        layout()
    }
    private fun layout() {
        quiz.measure(View.MeasureSpec.makeMeasureSpec(960, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(540, View.MeasureSpec.EXACTLY))
        quiz.layout(0, 0, 960, 540)
    }
    private fun key(sheet: Sheet, code: Int) {
        sheet.onKey(KeyEvent(KeyEvent.ACTION_DOWN, code))
        sheet.onKey(KeyEvent(KeyEvent.ACTION_UP, code))
    }
    private fun finishPinCheck() {
        val worker = ShadowLooper.getAllLoopers().single { it.thread.name == "HaloTV-PIN" }
        shadowOf(worker).idle()
        shadowOf(Looper.getMainLooper()).idle()
    }
    private fun controls(view: View = quiz): List<Control> = when (view) {
        is Control -> listOf(view)
        is ViewGroup -> (0 until view.childCount).flatMap { controls(view.getChildAt(it)) }
        else -> emptyList()
    }

    private fun focusSubmitRow() {
        quiz.focusFirst(0, 0)
        // Exercise normal D-pad navigation for any number of answer choices.
        repeat(controls().size) { key(quiz, KeyEvent.KEYCODE_DPAD_DOWN) }
        // On an odd-sized answer grid the nearest control below can be the parent button.
        key(quiz, KeyEvent.KEYCODE_DPAD_LEFT)
    }

    @Test @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    fun aFullLengthAnswerWrapsWithoutHidingTheDistinguishingLastLetter() {
        val answer = "W".repeat(17) + "X"
        val rows = (1..5).joinToString(",") { """{"prompt":"Test $it","options":["$answer","no"],"answer":0}""" }
        val result = ParentQuizStore.manage(context,mapOf("action" to "save","revision" to "0","enabled" to "1",
            "selected" to "0","banks" to """[{"name":"test","questions":[$rows]}]"""))
        assertEquals(1L,result.getLong("revision"))
        quiz = LiteQuizSheet(context, {}, { true })
        layout()
        val choice = controls().single { it.contentDescription == answer }
        val surface = android.graphics.Bitmap.createBitmap(choice.width,choice.height,android.graphics.Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(surface)
        choice.draw(canvas)
        val wrapField = choice.javaClass.getDeclaredField("wrapped").apply { isAccessible = true }
        val fitted = wrapField.get(choice) as android.text.StaticLayout
        assertEquals(2,fitted.lineCount)
        assertEquals(fitted.text.length,fitted.getLineEnd(1))
        assertTrue(fitted.text.endsWith(answer))
        assertTrue(fitted.height <= choice.height)
        choice.draw(canvas)
        assertSame(fitted,wrapField.get(choice))
        surface.recycle()
    }

    @Test fun answerSelectionPreservesControlsAndFocusThenSubmitAdvancesOnce() {
        val before = controls()
        val first = quiz.focused
        repeat(9) {
            key(quiz, KeyEvent.KEYCODE_DPAD_CENTER)
            assertSame(first, quiz.focused)
            assertEquals(before, controls())
        }
        focusSubmitRow()
        key(quiz, KeyEvent.KEYCODE_DPAD_CENTER)
        layout()
        assertNotEquals(before, controls())
        assertEquals(0 to 0, quiz.position)
        val next = controls()
        quiz.onKey(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_CENTER))
        assertEquals(next, controls())
        focusSubmitRow()
        key(quiz, KeyEvent.KEYCODE_DPAD_RIGHT)
        key(quiz, KeyEvent.KEYCODE_DPAD_CENTER)
        assertEquals(1, parents)
    }

    @Test fun parentActionIsReachableWithTwoThreeOrFourAnswers() {
        for (size in 2..4) {
            val options = (1..size).joinToString(",") { "\"Answer $it\"" }
            val rows = (1..5).joinToString(",") { """{"prompt":"Test $it","options":[$options],"answer":0}""" }
            val result = ParentQuizStore.manage(context, mapOf("action" to "save", "revision" to (size - 2).toString(),
                "enabled" to "1", "selected" to "0", "banks" to """[{"name":"test","questions":[$rows]}]"""))
            assertEquals((size - 1).toLong(), result.getLong("revision"))
            assertTrue(ParentQuizStore.active(context).let { it.size == 5 && it.all { q -> q.choices.size == size } })
            quiz = LiteQuizSheet(context, { parents++ }, { true })
            layout()
            assertEquals(size + 2, controls().size)
            focusSubmitRow()
            key(quiz, KeyEvent.KEYCODE_DPAD_RIGHT)
            key(quiz, KeyEvent.KEYCODE_DPAD_CENTER)
            assertEquals(size - 1, parents)
        }
    }

    @Test fun configuredQuestionCountAndPassLineAllowAnAwardOnce() {
        Kids.chooseQuizFormat(3, 2)
        val rows = (1..3).joinToString(",") { """{"prompt":"Test $it","options":["right","wrong"],"answer":0}""" }
        val result = ParentQuizStore.manage(context, mapOf("action" to "save", "revision" to "0", "enabled" to "1",
            "selected" to "0", "banks" to """[{"name":"test","questions":[$rows]}]"""))
        assertEquals(1L, result.getLong("revision"))
        var grants = 0
        quiz = LiteQuizSheet(context, {}, { grants++; true })
        layout()
        repeat(3) { index ->
            val answer = if (index == 1) "wrong" else "right"
            val choices = controls().filter { it.contentDescription == "right" || it.contentDescription == "wrong" }
            quiz.focusFirst(0, choices.indexOfFirst { it.contentDescription == answer })
            key(quiz, KeyEvent.KEYCODE_DPAD_CENTER)
            focusSubmitRow()
            key(quiz, KeyEvent.KEYCODE_DPAD_CENTER)
            layout()
            assertEquals(0, grants)
            assertTrue(controls().any { it.contentDescription.toString() == "right " + context.getString(R.string.scene_right) })
            if (index == 1) assertTrue(controls().any { it.contentDescription.toString() == "wrong " + context.getString(R.string.scene_yours) })
            key(quiz, KeyEvent.KEYCODE_DPAD_CENTER)
            layout()
        }
        assertEquals(2, controls().size)
        assertEquals(0, grants)
        repeat(2) { key(quiz, KeyEvent.KEYCODE_DPAD_CENTER) }
        assertEquals(1, grants)
    }

    @Test fun coveredQuizDropsOldPressAndPinSupportsOkOnlyRemote() {
        val first = quiz.focused!!
        quiz.onKey(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER))
        quiz.setInteractionEnabled(false)
        assertFalse(first.focusedLook)
        assertFalse(quiz.onKey(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_CENTER)))
        var verified = 0
        val pin = PinPad(context, {}, PinPad.Mode.Verify) { verified++ }
        repeat(4) { key(pin, KeyEvent.KEYCODE_DPAD_CENTER) }
        assertEquals(0, verified)
        finishPinCheck()
        assertEquals(1, verified)
        quiz.setInteractionEnabled(true)
        assertSame(first, quiz.focused)
        assertTrue(first.focusedLook)
        quiz.onKey(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_CENTER))
        focusSubmitRow()
        val unchanged = controls()
        key(quiz, KeyEvent.KEYCODE_DPAD_CENTER)
        assertEquals("Old key release must not have selected an answer", unchanged, controls())
    }

    @Test fun repeatedNumberKeyDoesNotFillPinWithOneHeldPress() {
        var verified = 0
        val pin = PinPad(context, {}, PinPad.Mode.Verify) { verified++ }
        pin.onKey(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_1))
        repeat(5) { n -> pin.onKey(KeyEvent(0, 10L + n, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_1, n + 1)) }
        pin.onKey(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_1))
        assertEquals(0, verified)
        repeat(3) { key(pin, KeyEvent.KEYCODE_1) }
        finishPinCheck()
        assertEquals(1, verified)
    }
}
