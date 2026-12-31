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
import org.robolectric.shadows.ShadowDialog

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class PortDialogsTest {
    private fun labels(view: View): List<TextView> = when (view) {
        is TextView -> listOf(view)
        is ViewGroup -> (0 until view.childCount).flatMap { labels(view.getChildAt(it)) }
        else -> emptyList()
    }

    @Test fun selectingSeveralInputsNeedsDoneButASingleReplacementReturnsImmediately() {
        val controller = Robolectric.buildActivity(Activity::class.java).setup()
        val host = controller.get()
        val names = mapOf("h1" to "HDMI 1", "h2" to "HDMI 2")
        val applied = mutableListOf<Pair<Set<String>, String?>>()
        fun open(from: String?) {
            PortDialogs.choose(host, names, setOf("h1"), from, { fail() }) { keys, key ->
                applied.add(keys to key)
            }
        }
        try {
            open(null)
            val first = ShadowDialog.getLatestDialog()
            val items = labels(first.window!!.decorView)
            items.single { it.tag == "h2" }.performClick()
            assertTrue(first.isShowing)
            assertTrue(applied.isEmpty())
            items.single { it.text.toString() == host.getString(R.string.v5_done) }.performClick()
            assertFalse(first.isShowing)
            assertEquals(setOf("h1", "h2"), applied.single().first)
            open("h1")
            val second = ShadowDialog.getLatestDialog()
            labels(second.window!!.decorView).single { it.tag == "h2" }.performClick()
            assertFalse(second.isShowing)
            assertEquals(setOf("h2") to "h1", applied.last())
            open(null)
            ShadowDialog.getLatestDialog().cancel()
            assertEquals(2, applied.size)
        } finally { controller.destroy() }
    }

    @Test fun noSourceNeverLaunchesTheManufacturerMenuWithoutAnExplicitChoice() {
        val controller = Robolectric.buildActivity(Activity::class.java).setup()
        try {
            PortDialogs.choose(controller.get(), emptyMap(), emptySet(), null, { fail() }) { _, _ -> fail() }
            val dialog = ShadowDialog.getLatestDialog()
            assertTrue(dialog.isShowing)
            dialog.cancel()
        } finally { controller.destroy() }
    }
}
