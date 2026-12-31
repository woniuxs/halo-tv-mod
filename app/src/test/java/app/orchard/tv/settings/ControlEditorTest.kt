package app.orchard.tv.settings

import android.app.Activity
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import app.orchard.tv.R
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], qualifiers = "zh-rCN-w960dp-h540dp-land-mdpi")
class ControlEditorTest {
    private fun texts(view: View): List<TextView> = when (view) {
        is TextView -> listOf(view)
        is ViewGroup -> (0 until view.childCount).flatMap { texts(view.getChildAt(it)) }
        else -> emptyList()
    }

    // Check the actual merged drawable with Android’s decoder.
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    @Test fun settingsArtworkIsSampledAndSharedBetweenHeaders() {
        val res = org.robolectric.RuntimeEnvironment.getApplication().resources
        val logo = requireNotNull(SettingsBadge.load(res))
        assertEquals(160, logo.width)
        assertEquals(160, logo.height)
        assertSame(logo, SettingsBadge.load(res))
    }

    @Test fun selectingActionsAndReplacementsKeepsFocusInRightColumn() {
        Robolectric.buildActivity(Activity::class.java).setup().use { host ->
            val activity = host.get()
            val editor = ControlEditor(activity, true, true, {}) {}
            editor.show()
            try {
                val root = editor.window!!.decorView
                fun choose(id: Int) {
                    val button = texts(root).last { it.isFocusable && it.text.toString() == activity.getString(id) }
                    assertTrue(button.requestFocus())
                    assertTrue(button.performClick())
                }
                choose(R.string.v5_hide)
                assertEquals(activity.getString(R.string.v5_show), (root.findFocus() as TextView).text.toString())
                choose(R.string.v5_show)
                choose(R.string.cx_columns)
                val focus = root.findFocus() as TextView
                assertEquals(activity.getString(R.string.cx_columns), focus.text.toString())
                val right = org.robolectric.util.ReflectionHelpers.getField<ViewGroup>(editor, "tools")
                assertTrue(right.hasFocus())
                choose(R.string.ce_restore)
                assertTrue(right.hasFocus())
            } finally { editor.dismiss() }
        }
    }

    @Test fun movingFirstToolKeepsTheSameActionAfterAPreviousButtonAppears() {
        Robolectric.buildActivity(Activity::class.java).setup().use { host ->
            val activity = host.get()
            val editor = ControlEditor(activity, true, true, {}) {}
            editor.show()
            try {
                val root = editor.window!!.decorView
                fun action(id: Int) = texts(root).first { it.isFocusable && it.text.toString() == activity.getString(id) }
                action(R.string.cc_network).performClick()
                val before = action(R.string.v5_before)
                assertTrue(before.requestFocus())
                assertTrue(before.performClick())
                assertTrue(action(R.string.v5_after).requestFocus())
                assertTrue(action(R.string.v5_after).performClick())
                assertEquals(R.string.v5_after, root.findFocus().tag)
            } finally { editor.dismiss() }
        }
    }

    @Test fun circleIconsAndShortcutsFitTheRemoteEditor() {
        val host = Robolectric.buildActivity(Activity::class.java).setup()
        val activity = host.get()
        try {
            for (lite in listOf(false, true)) {
                val entries = ControlTarget.entries.filter { !lite || it.liteCategory >= 0 }
                assertEquals(if (lite) 46 else 51, entries.size)
                assertEquals(entries.size, entries.distinctBy { it.key }.size)
                assertEquals((0..6).toSet(), entries.map { it.group }.toSet())
                assertTrue(entries.groupBy { it.group }.values.all { it.size <= 8 })
                val editor = ControlEditor(activity, true, true, {}, lite) {}
                try {
                    editor.show()
                    val buttons = texts(editor.window!!.decorView)
                    val circles = ControlItem.entries.filter { it.group == 2 }.map { item ->
                        buttons.single { it.text == activity.getString(item.title) && it.isFocusable }
                    }
                    assertEquals(5, circles.size)
                    assertEquals(1, circles.map { it.parent }.distinct().size)
                    for (cell in circles) {
                        assertNotNull(cell.background)
                        assertEquals(circles.first().layoutParams.width, cell.layoutParams.width)
                        assertEquals(circles.first().layoutParams.height, cell.layoutParams.height)
                    }
                } finally { editor.dismiss() }
            }
        } finally { host.close() }
    }

    @Suppress("DEPRECATION")
    @Test fun returningFromToolsPreservesTheMenuAndOnlyDoneAppliesTheDraft() {
        val host = Robolectric.buildActivity(Activity::class.java).setup()
        val activity = host.get()
        val before = ControlLayout.load(activity)
        var saved: ControlLayout? = null
        val editor = ControlEditor(activity, true, true, {}) { saved = it }
        try {
            editor.show()
            fun button(id: Int, prefix: String = "") = texts(editor.window!!.decorView)
                .single { it.isFocusable && it.text.toString() == prefix + activity.getString(id) }
            val network = button(R.string.cc_network)
            network.performClick()
            assertSame(network, button(R.string.cc_network))
            editor.onBackPressed()
            assertSame(network, button(R.string.cc_network))
            assertTrue(editor.isShowing)
            network.performClick()
            button(R.string.v5_hide).performClick()
            assertNotNull(button(R.string.cc_network, "＋ "))
            assertNull(saved)
            assertEquals(before, ControlLayout.load(activity))
            button(R.string.v5_done).performClick()
            assertEquals(before.toggle(ControlItem.Network), saved)
            assertEquals(saved, ControlLayout.load(activity))
        } finally {
            editor.dismiss()
            before.save(activity)
            host.close()
        }
    }

    @Test fun replaceAndRestoreUsingRemoteEditor() {
        val host = Robolectric.buildActivity(Activity::class.java).setup()
        val activity = host.get()
        val before = ControlLayout.load(activity)
        try {
            var saved: ControlLayout? = null
            val editor = ControlEditor(activity, true, true, {}) { saved = it }
            editor.show()
            fun button(id: Int) = texts(editor.window!!.decorView)
                .first { it.text.toString() == activity.getString(id) && it.isFocusable }
            button(R.string.cc_network).performClick()
            button(R.string.cx_wave).performClick()
            assertEquals(before, ControlLayout.load(activity))
            button(R.string.v5_done).performClick()
            assertEquals(ControlTarget.Wave, saved?.replacements?.get(ControlItem.Network))
            val undo = ControlEditor(activity, true, true, {}) { saved = it }
            undo.show()
            val entries = texts(undo.window!!.decorView)
            entries.first { it.text == activity.getString(R.string.cx_wave) && it.isFocusable }.performClick()
            texts(undo.window!!.decorView).first { it.text.startsWith(activity.getString(R.string.ce_restore)) }.performClick()
            texts(undo.window!!.decorView).first { it.text == activity.getString(R.string.v5_done) }.performClick()
            assertEquals(before, saved)
        } finally {
            before.save(activity)
            host.close()
        }
    }
}
