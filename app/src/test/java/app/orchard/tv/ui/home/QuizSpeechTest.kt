package app.orchard.tv.ui.home

import java.io.File
import java.io.RandomAccessFile
import org.junit.Assert.*
import org.junit.Test

class QuizSpeechTest {
    @Test fun removeOnlyReplacedPackOfTheSameGrade() {
        val dir = java.nio.file.Files.createTempDirectory("fox-pack").toFile()
        try {
            val pack = VoicePacks.packs.first()
            val prefix = "fox-" + pack.stage + "-"
            val keep = listOf("fox-8-000000000000.bin", prefix + "custom.bin", prefix + "ffffffffffff.bin.tmp", "wallpaper.jpg")
            val superseded = File(dir, prefix + "123456789abc.bin")
            keep.forEach { File(dir, it).writeText("keep") }
            superseded.writeText("older")
            VoicePacks.removeSuperseded(dir, pack)
            assertTrue(superseded.exists())
            File(dir, pack.fileName).writeText("current")
            VoicePacks.removeSuperseded(dir, pack)
            assertFalse(superseded.exists())
            assertEquals("current", File(dir, pack.fileName).readText())
            keep.forEach { assertEquals("keep", File(dir, it).readText()) }
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun movingDuringTheInvitationDoesNotCancelThePrompt() {
        val speech = QuestionSpeech()
        speech.begin()
        assertNull(speech.choice(1))
        assertNull(speech.choice(2))
        assertTrue(speech.interrupted())
        assertEquals(2, speech.complete())
        assertEquals(1, speech.choice(1))
    }

    @Test fun noStaleOptionAfterMenuReplayFocusLossOrSubmission() {
        val speech = QuestionSpeech()
        speech.begin()
        speech.choice(1)
        speech.cancelChoice()
        assertNull(speech.complete())
        speech.begin()
        speech.choice(2)
        speech.begin()
        assertNull(speech.complete())
        speech.begin()
        speech.choice(3)
        speech.stop()
        assertFalse(speech.interrupted())
        assertNull(speech.complete())
    }

    @Test fun wholeRangeIsMonotoneWithHeadroom() {
        var previous = Int.MIN_VALUE
        for (v in -32768..32767) {
            val out = speechGain(v.toShort()).toInt()
            assertTrue(out in -29000..29000 && out >= previous)
            previous = out
        }
        assertEquals(18000, speechGain(6000).toInt())
        assertEquals(-18000, speechGain(-6000).toInt())
    }

    @Test fun feedbackUsesDisplayedAnswersInOrder() {
        val q = QuizQuestion("题目",listOf("甲","乙","丙","丁"),linkedSetOf(3,1),1,5)
        assertEquals(true to emptyList<Int>(),quizFeedback(q,setOf(1,3)))
        assertEquals(false to listOf(1,3),quizFeedback(q,setOf(2)))
        assertEquals(false to listOf(1),quizFeedback(q.copy(answers=setOf(1)),setOf(3)))
    }

    @Test fun standaloneMp3StartsAtZeroAndExcludesAdjacentAudio() {
        val src = File.createTempFile("src", ".bin")
        val tmp = File.createTempFile("voice", ".mp3")
        try {
            src.writeBytes(byteArrayOf(1, 2, 73, 68, 51, 9, 10))
            RandomAccessFile(src, "r").use { input ->
                RandomAccessFile(tmp, "rw").use { out ->
                    copySpeech(input, 2, 3, out)
                    assertEquals(0L, out.filePointer)
                    assertArrayEquals(byteArrayOf(73, 68, 51), tmp.readBytes())
                    assertTrue(runCatching { copySpeech(input, 2, 8, out) }.isFailure)
                }
            }
        } finally { src.delete(); tmp.delete() }
    }
}

@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk = [28])
class VoiceDialogTest {
    @Test fun previewOrCancelIsAlwaysSafeAndRemovalRequiresSeparateConfirmation() {
        val owner = org.robolectric.Robolectric.buildActivity(android.app.Activity::class.java).setup()
        try {
            var samples = 0
            var changes = 0
            fun show(on: Boolean) = VoicePacks.showPackDialog(owner.get(), "Grade", "Grade", true,
                if (on) ({ samples++; Unit }) else null) { changes++ }
            fun click(dialog: android.app.Dialog, text: Int) {
                val label = owner.get().getString(text)
                fun find(v: android.view.View): android.widget.TextView? {
                    if (v is android.widget.TextView && v.isClickable && v.text.toString() == label) return v
                    if (v is android.view.ViewGroup) for (i in 0 until v.childCount)
                        find(v.getChildAt(i))?.let { return it }
                    return null
                }
                checkNotNull(find(dialog.window!!.decorView)).performClick()
                org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            }
            val cancel = android.R.string.cancel
            val remove = app.orchard.tv.R.string.voice_remove
            val preview = app.orchard.tv.R.string.voice_preview
            val installed = show(true)
            assertEquals(owner.get().getString(preview), (installed.currentFocus as android.widget.TextView).text)
            click(installed, preview)
            click(show(false), cancel)
            assertEquals(1, samples)
            assertEquals(0, changes)
            click(show(true), remove)
            assertEquals(0, changes)
            val confirm = org.robolectric.shadows.ShadowDialog.getLatestDialog()
            assertEquals(owner.get().getString(cancel), (confirm.currentFocus as android.widget.TextView).text)
            click(confirm, cancel)
            assertEquals(0, changes)
            click(show(false), remove)
            click(org.robolectric.shadows.ShadowDialog.getLatestDialog(), remove)
            assertEquals(1, changes)
        } finally {
            owner.pause().stop().destroy()
        }
    }
}
