package app.orchard.tv.announcements

import android.content.Context
import android.os.Looper
import app.orchard.tv.settings.DesktopShortcut
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class GiftDeliveryTest {
    private val app: Context = RuntimeEnvironment.getApplication()
    private val prefs = app.getSharedPreferences("gift-test", 0)
    private val cache = File(app.cacheDir, "holiday/greeting.mp4")
    private val digest = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"
    private val now = System.currentTimeMillis()

    private fun feed(start: Long = now - 60_000, id: String = "new-year"): String {
        val utc = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
        val from = utc.format(Date(start))
        val until = utc.format(Date(start + Holiday.DAY))
        return """{"schema":1,"enabled":true,"announcements":[],"holidayGift":{
            "enabled":true,"id":"$id","startsAt":"$from","endsAt":"$until",
            "small":{"file":"small.mp4","sha256":"$digest"},"standard":{"file":"large.mp4","sha256":"$digest"}}}"""
    }

    private fun init(text: String = feed()) {
        cache.parentFile!!.mkdirs()
        cache.writeText("abc")
        prefs.edit().putString("feed", text).putBoolean("holidayFiles", true).commit()
        HolidayGreetings.init(app, false, prefs)
    }

    // Deletion happens on the I/O thread. The main-thread completion clears
    // busy and the marker later. Let that callback run before Robolectric
    // drops this test's looper queue, even when the file has already gone.
    private fun isIdle() = !org.robolectric.util.ReflectionHelpers
        .getStaticField<Boolean>(HolidayGreetings::class.java, "busy")

    private fun await(condition: () -> Boolean) {
        repeat(500) {
            shadowOf(Looper.getMainLooper()).idle()
            if (isIdle() && condition()) return
            Thread.sleep(4)
        }
        fail("Gift state did not settle. idle=${isIdle()} file=${cache.exists()} prefs=${prefs.all.keys}")
    }

    @Test fun threeCompletionsRemoveFileAndStayConsumedAfterRelaunch() {
        init()
        await { HolidayGreetings.current() != null }
        // Select the actual device profile, including the small rendition on low RAM.
        val gift = requireNotNull(HolidayGreetings.current()).first
        repeat(8) { HolidayGreetings.update() }
        assertFalse(prefs.contains(gift.progress))
        assertFalse(prefs.contains(gift.receipt))
        repeat(2) { index ->
            HolidayGreetings.completed(gift)
            assertEquals(index + 1, prefs.getInt(gift.progress, -1))
            assertNotNull(HolidayGreetings.current())
            assertTrue(cache.isFile)
            HolidayGreetings.refresh("")
            await { !prefs.contains("holidayFiles") }
            init()
            await { HolidayGreetings.current() != null }
        }
        HolidayGreetings.completed(gift)
        assertNull(HolidayGreetings.current())
        assertFalse(prefs.contains(gift.progress))
        assertTrue(prefs.contains(gift.receipt))
        await { !cache.exists() && !prefs.contains("holidayFiles") }
        HolidayGreetings.refresh("")
        HolidayGreetings.init(app, false, prefs)
        assertNull(HolidayGreetings.current())
        assertFalse(prefs.contains("holidayFiles"))
    }

    @Test fun earlyCacheStaysHiddenAndOptOutRemovesItEvenBeforeAWeekAway() {
        init(feed(start = now + 5 * Holiday.DAY))
        await { cache.isFile }
        assertTrue(cache.isFile)
        assertNull(HolidayGreetings.current())
        HolidayGreetings.setEnabled(false)
        await { !cache.exists() && !prefs.contains("holidayFiles") }
        HolidayGreetings.refresh(feed())
        assertNull(HolidayGreetings.current())
        assertFalse(HolidayGreetings.enabled())
        assertFalse(prefs.contains("holidayFiles"))
        cache.writeText("abc")
        HolidayGreetings.setEnabled(true)
        await { HolidayGreetings.current() != null }
        HolidayGreetings.setEnabled(false)
        assertNull(HolidayGreetings.current())
        await { !cache.exists() }
    }

    @Test fun expiredWithdrawnAndOldReceiptsNeverShowOrRedownload() {
        init(feed(now - 2 * Holiday.DAY))
        await { !cache.exists() && !prefs.contains("holidayFiles") }
        val gift = requireNotNull(Holiday.read(feed(), false))
        prefs.edit().putLong(gift.receipt, gift.end).commit()
        HolidayGreetings.refresh(feed())
        assertNull(HolidayGreetings.current())
        assertFalse(prefs.contains("holidayFiles"))
        init(feed(id = "other"))
        await { HolidayGreetings.current() != null }
        HolidayGreetings.completed(gift)
        assertFalse(prefs.contains(gift.progress))
        HolidayGreetings.refresh("""{"enabled":false}""")
        assertNull(HolidayGreetings.current())
        await { !cache.exists() }
    }

    @Test fun aCancelledPrefetchCannotBringBackTheGiftOrLeaveAPart() {
        init()
        File(cache.parentFile, "incoming.part").writeText("partial")
        HolidayGreetings.setEnabled(false)
        await { !prefs.contains("holidayFiles") }
        assertFalse(cache.exists())
        assertFalse(File(cache.parentFile, "incoming.part").exists())
        assertNull(HolidayGreetings.current())
    }

    @Test fun temporaryGiftDoesNotConsumeAShortcutSlot() {
        assertFalse(DesktopShortcut.Gift in DesktopShortcut.configurable)
        assertEquals(listOf(DesktopShortcut.Source, DesktopShortcut.Network, DesktopShortcut.Power),
            DesktopShortcut.decode("source,holiday_gift,network,power"))
        assertTrue(AnnouncementFeed.parse(feed()).isEmpty())
        assertEquals("small.mp4", Holiday.read(feed(), true)?.file)
        assertEquals("large.mp4", Holiday.read(feed(), false)?.file)
        val disabled = feed().replace("\"holidayGift\":", "\"holidayGift\":{\"enabled\":false},\"holiday\":")
        assertNull(Holiday.read(disabled, true))
    }
}
