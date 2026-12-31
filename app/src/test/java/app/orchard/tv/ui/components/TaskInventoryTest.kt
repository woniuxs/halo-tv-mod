package app.orchard.tv.ui.components

import android.app.Activity
import android.app.ActivityManager.RunningAppProcessInfo
import android.app.Dialog
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.KeyEvent
import android.view.View
import app.orchard.tv.R
import app.orchard.tv.system.BackgroundCleaner
import java.io.File
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

class TaskInventoryTest {
    private val keys = linkedMapOf("1" to "one", "1b" to "one", "2" to "two", "3" to "three", "4" to "four")
    private val ranks = mapOf("one" to 400, "two" to 125, "hidden" to 400, "four" to 400)
    private val observed = BackgroundCleaner.Snapshot(ranks,setOf("one","two"))

    @Test fun onlyVisibleLiveLaunchersAndOneEntryPerPackage() {
        val rows = TaskInventory.rows(keys, observed, 33)
        assertEquals(listOf("1","2","4"),rows.map { it.key })
        assertEquals(listOf(R.string.task_reclaim, R.string.task_live, R.string.task_cached),rows.map { it.state })
        assertEquals(listOf("one"),rows.filter { it.canReclaim }.map { it.pkg })
    }

    @Test fun noHistoryOrForegroundOrDeadProcessesWhenVisibilityIsRestricted() {
        val snapshot = BackgroundCleaner.Snapshot(mapOf("one" to 100,"two" to 200,"three" to 1000),keys.values.toSet())
        assertTrue(TaskInventory.rows(keys,snapshot,28).isEmpty())
        assertTrue(TaskInventory.rows(keys,snapshot.copy(importance = emptyMap()),28).isEmpty())
        for (api in 34..36) assertFalse(TaskInventory.rows(keys, observed.copy(safe = ranks.keys), api).any { it.canReclaim })
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], qualifiers = "zh-rCN-w960dp-h540dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TaskPanelRemoteTest {
    @Test fun identityAndImportanceRespectOtherUsersExitedProcessesAndMultiplePids() {
        fun pid(name: String, id: Int, uid: Int, rank: Int) = RunningAppProcessInfo().apply {
            pid = id; this.uid = uid; importance = rank; pkgList = arrayOf(name)
        }
        val processes = listOf(pid("tv",3,10240,400),pid("user",5,110222,400),pid("exit",0,10220,410),
            pid("live",6,10224,400),pid("live",7,10224,100),pid("hidden",9,10227,400),pid("other",2,10229,400))
        assertEquals(mapOf("live" to 100, "other" to 400), BackgroundCleaner.processRanks(processes,10240,
            setOf("tv","user","exit","live","other")))
    }

    private fun until(condition: () -> Boolean) {
        repeat(200) {
            shadowOf(Looper.getMainLooper()).idle()
            if (condition()) return
            Thread.sleep(10)
        }
        fail("Task window did not settle")
    }

    private fun Dialog.key(code: Int, repeat: Boolean = false) {
        dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN,code))
        if (repeat) dispatchKeyEvent(KeyEvent(0,0,KeyEvent.ACTION_DOWN,code,1))
        dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP,code))
    }

    @Test fun remoteOpensFocusedAppClearsOneOrAllEligibleAcrossPagesAndPreservesServices() {
        val owner = Robolectric.buildActivity(Activity::class.java).setup()
        val calls = java.util.concurrent.CopyOnWriteArrayList<Set<String>>()
        val names = listOf("云视听小电视","QQ 音乐","优酷","芒果 TV","云视听极光")
        val arts = listOf("bilibili","qqmusic","youku","mango","tencent").map { name ->
            owner.get().assets.open("offline-tiles/$name.webp").use { checkNotNull(android.graphics.BitmapFactory.decodeStream(it)) }
        }
        var opened: String? = null
        val dialog = TaskPanel(owner.get(),
            card = { key -> TaskCard(key,names[key.toInt()],arts[key.toInt()]) },
            allowed = { true }, system = {}, details = { fail("Wrong action") }, open = { key, _ -> opened = key },
            read = {
                val lookup = names.indices.associate { it.toString() to "pkg.$it" }
                TaskInventory.rows(lookup,BackgroundCleaner.Snapshot(lookup.values.associateWith { if (it == "pkg.1") 125 else 400 },
                     setOf("pkg.0","pkg.2","pkg.4")),28)
            },
            clear = { set, active -> if (active()) calls.add(set); set.size },
            attempt = { error("Card actions must never invoke the manual fallback") }
        ).show()
        try {
            fun focused(i: Int) = dialog.currentFocus?.contentDescription?.contains(names[i]) == true
            until { focused(0) }
            val decor = dialog.window!!.decorView
            assertEquals(-1,dialog.window!!.attributes.width)
            assertEquals(-1,dialog.window!!.attributes.height)
            val manual = decor.findViewWithTag<View>(R.string.task_try)
            val actions = manual.parent as android.widget.LinearLayout
            assertEquals(6, actions.childCount)
            for (i in 0 until actions.childCount) {
                val button = actions.getChildAt(i)
                assertTrue(button.left >= 0 && button.right <= actions.width)
                if (i > 0) assertTrue(button.left > actions.getChildAt(i - 1).right)
            }
            System.getenv("HALO_TEST_SCREEN_DIR")?.let { path ->
                val frame = Bitmap.createBitmap(decor.width,decor.height,Bitmap.Config.ARGB_8888)
                decor.draw(Canvas(frame))
                File(path,"taskpanel.png").outputStream().use { frame.compress(Bitmap.CompressFormat.PNG,100,it) }
            }
            dialog.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_CENTER))
            assertNull(opened)
            dialog.key(KeyEvent.KEYCODE_DPAD_RIGHT)
            assertTrue("focus was " + dialog.currentFocus?.contentDescription + " " + dialog.currentFocus?.isInTouchMode,focused(1))
            dialog.key(KeyEvent.KEYCODE_DPAD_UP)
            assertTrue(calls.isEmpty())
            repeat(3) { dialog.key(KeyEvent.KEYCODE_DPAD_RIGHT) }
            assertTrue(focused(4))
            val before = dialog.currentFocus
            dialog.key(KeyEvent.KEYCODE_DPAD_UP, true)
            until { focused(4) && before !== dialog.currentFocus }
            assertEquals(listOf(setOf("pkg.4")), calls.toList())
            dialog.key(KeyEvent.KEYCODE_DPAD_DOWN)
            assertEquals(R.string.task_all,dialog.currentFocus?.tag)
            val allButton = dialog.currentFocus
            dialog.key(KeyEvent.KEYCODE_DPAD_CENTER,true)
            until { dialog.currentFocus?.tag == R.string.task_all && dialog.currentFocus !== allButton }
            assertEquals(2,calls.size)
            assertEquals(setOf("pkg.0","pkg.2","pkg.4"),calls.last())
            dialog.key(KeyEvent.KEYCODE_DPAD_UP, true)
            assertTrue(focused(4))
            dialog.key(KeyEvent.KEYCODE_DPAD_LEFT)
            assertTrue(focused(3))
            dialog.key(KeyEvent.KEYCODE_DPAD_CENTER)
            assertEquals("3",opened)
            assertFalse(dialog.isShowing)
        } finally { dialog.dismiss(); owner.pause().stop().destroy() }
    }

    @Test fun emptyVisibilityHasRefreshAndNoClearAllOrFictitiousCard() {
        val owner = Robolectric.buildActivity(Activity::class.java).setup()
        val attempts = java.util.concurrent.atomic.AtomicInteger()
        val dialog = TaskPanel(owner.get(),{ error("No cards") },{ true },null,{}, { _,_ -> fail() },
            { emptyList() },{ _, _ -> error("No eligible cards") }, attempt = { active ->
                check(active() && Looper.myLooper() != Looper.getMainLooper())
                attempts.incrementAndGet()
                BackgroundCleaner.Attempt(BackgroundCleaner.Outcome.Sent, 2)
            }).show()
        try {
            until { dialog.currentFocus?.tag == R.string.task_refresh }
            assertNull(dialog.window!!.decorView.findViewWithTag<View>(R.string.task_all))
            dialog.key(KeyEvent.KEYCODE_DPAD_UP)
            assertEquals(R.string.task_refresh,dialog.currentFocus?.tag)
            val first = dialog.currentFocus
            dialog.key(KeyEvent.KEYCODE_DPAD_CENTER)
            until { dialog.currentFocus !== first && dialog.currentFocus?.tag == R.string.task_refresh }
            dialog.key(KeyEvent.KEYCODE_DPAD_RIGHT)
            assertEquals(R.string.task_try, dialog.currentFocus?.tag)
            dialog.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_CENTER))
            assertEquals(0, attempts.get())
            val before = dialog.currentFocus
            dialog.key(KeyEvent.KEYCODE_DPAD_CENTER, true)
            until { dialog.currentFocus !== before && dialog.currentFocus?.tag == R.string.task_try }
            assertEquals(1, attempts.get())
            val hits = java.util.ArrayList<View>()
            dialog.window!!.decorView.findViewsWithText(hits, owner.get().getString(R.string.home_clean_result, 2), View.FIND_VIEWS_WITH_TEXT)
            assertTrue(hits.isNotEmpty())
            dialog.key(KeyEvent.KEYCODE_BACK)
            assertFalse(dialog.isShowing)
        } finally { dialog.dismiss(); owner.pause().stop().destroy() }
    }
}
