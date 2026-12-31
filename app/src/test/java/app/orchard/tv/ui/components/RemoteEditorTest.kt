package app.orchard.tv.ui.components

import android.app.Activity
import android.app.Dialog
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.TextView
import app.orchard.tv.R
import app.orchard.tv.settings.TilePrompt
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], qualifiers = "w960dp-h540dp-land-xhdpi")
class RemoteEditorTest {
    private fun views(v: View): List<TextView> = when (v) {
        is TextView -> listOf(v)
        is ViewGroup -> (0 until v.childCount).flatMap { views(v.getChildAt(it)) }
        else -> emptyList()
    }
    private fun Dialog.tap(text: String) {
        val target = views(window!!.decorView).first { it.isClickable && it.text.toString() == text && it !is EditText }
        assertTrue(target.performClick())
    }

    @Test fun tileActionsRequireExplicitConsentAndIgnoreLateClicks() {
        val host = Robolectric.buildActivity(Activity::class.java).setup()
        try {
            val ctx = host.get()
            for (action in TilePrompt.entries) {
                var calls = 0
                val cancel = ctx.getString(android.R.string.cancel)
                val prompt = action.show(ctx, "App 100%") { calls++ }
                assertEquals(cancel, (prompt.currentFocus as? TextView)?.text?.toString())
                prompt.tap(cancel)
                assertFalse(prompt.isShowing)
                action.show(ctx, "App 100%") { calls++ }.cancel()
                assertEquals(0, calls)
                val next = action.show(ctx, "App 100%") { calls++ }
                val accept = views(next.window!!.decorView).first { it.isClickable && it.text.toString() == ctx.getString(action.accept) }
                accept.performClick()
                accept.performClick()
                assertEquals(1, calls)
                assertFalse(next.isShowing)
            }
        } finally { host.pause().stop().destroy() }
    }

    @Test fun selectedTextIsReplacedAndOnlyExplicitSaveCommits() {
        val host = Robolectric.buildActivity(Activity::class.java).setup()
        try {
            val ctx = host.get()
            val saved = mutableListOf<String>()
            editSingleLine(ctx, R.string.weather_city_edit, R.string.weather_city_hint, "Xi’an", 3, true) { saved += it }
            val dialog = ShadowDialog.getLatestDialog()
            dialog.tap("A")
            dialog.tap("B")
            dialog.tap("C")
            dialog.tap("D")
            assertTrue(saved.isEmpty())
            dialog.tap(ctx.getString(R.string.v5_done))
            assertEquals(listOf("ABC"), saved)
            assertFalse(dialog.isShowing)
            editFolderName(ctx, "Keep") { saved += it }
            val second = ShadowDialog.getLatestDialog()
            second.tap("A")
            second.tap(ctx.getString(android.R.string.cancel))
            assertFalse(second.isShowing)
            assertEquals(listOf("ABC"), saved)
        } finally { host.pause().stop().destroy() }
    }

    @Test fun backspaceDoesNotSplitAnEmojiOrCommitOnBack() {
        val host = Robolectric.buildActivity(Activity::class.java).setup()
        try {
            val ctx = host.get()
            editHomeGreeting(ctx, "你好🌙") { fail("Back must not save") }
            val dialog = ShadowDialog.getLatestDialog()
            dialog.tap(ctx.getString(R.string.edit_key_erase))
            assertEquals("你好", views(dialog.window!!.decorView).filterIsInstance<EditText>().single().text.toString())
            dialog.cancel()
        } finally { host.pause().stop().destroy() }
    }
}
