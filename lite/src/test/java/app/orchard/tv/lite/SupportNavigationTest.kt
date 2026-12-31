package app.orchard.tv.lite

import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [23, 28], qualifiers = "zh-rCN-w960dp-h540dp-land-mdpi")
class SupportNavigationTest {
    private val app = RuntimeEnvironment.getApplication()
    private fun tree(view: View): List<View> = listOf(view) + if (view is ViewGroup)
        (0 until view.childCount).flatMap { tree(view.getChildAt(it)) } else emptyList()
    private fun layout(view: View) {
        view.measure(View.MeasureSpec.makeMeasureSpec(960, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(540, View.MeasureSpec.EXACTLY))
        view.layout(0, 0, 960, 540)
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        view.measure(View.MeasureSpec.makeMeasureSpec(960, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(540, View.MeasureSpec.EXACTLY))
        view.layout(0, 0, 960, 540)
    }

    @Test fun backFromSubpagesMatchesTheirHeadersAndRespectsTheShortcutOrigin() {
        for (page in CcPage.values()) {
            when (page) {
                CcPage.Main -> assertEquals(null, page.backPage(false))
                CcPage.ManualSetup -> assertEquals(CcPage.Setup, page.backPage(false))
                else -> {
                    assertEquals(CcPage.Main, page.backPage(false))
                    assertEquals(null, page.backPage(true))
                }
            }
        }
    }

    @Test fun openingMainControlsDoesNotRecheckUploadedApks() {
        Ui.init(app); LiteSettings.init(app); Kids.init(app)
        Kids.leave()
        org.robolectric.Robolectric.buildActivity(android.app.Activity::class.java).setup().use { host ->
            val center = ControlCenter(host.get(), {}, CcPage.Main, open = {}, locked = { it() },
                personalize = {}, wallpaper = {}, screensaver = {}, showSupport = {}, colorChanged = {},
                goTo = {}, bootLabel = null, clearBoot = {}, shortcut = {}, noInputs = {})
            fun generation() = org.robolectric.util.ReflectionHelpers.getStaticField<Int>(
                LiteOnlineUpdates::class.java, "pendingGeneration")
            val before = generation()
            host.get().setContentView(center)
            assertNotNull(center.windowToken)
            assertEquals(before, generation())
        }
    }

    @Test fun customControlCenterRestoresTheShortcutThatOpenedTheSubpage() {
        Ui.init(app); LiteSettings.init(app); Kids.init(app)
        Kids.leave()
        val previous = ControlLayout.load(app)
        try {
            val custom = ControlLayout.default.toggle(ControlItem.Hero).toggle(ControlItem.Network)
                .move(ControlItem.Input, 1).move(ControlItem.Update, -1)
            custom.save(app)
            fun returning(page: CcPage): ControlCenter = ControlCenter(app, {}, CcPage.Main,
                open = {}, locked = { it() }, personalize = {}, wallpaper = {}, screensaver = {},
                showSupport = {}, colorChanged = {}, goTo = {}, bootLabel = "Player", clearBoot = {},
                shortcut = {}, noInputs = {}, returnFrom = page)
            fun label(page: CcPage) = (returning(page).focused as MenuRow).text
            assertEquals(app.getString(R.string.v5_edit), label(CcPage.Main))
            assertEquals(app.getString(R.string.cc_boot), label(CcPage.Boot))
            assertEquals(app.getString(R.string.lite_update), label(CcPage.Update))
            assertEquals(app.getString(R.string.cc_setup_title), label(CcPage.Setup))
            val inputs = returning(CcPage.Inputs)
            assertSame(tree(inputs).filterIsInstance<QuickControl>()[1], inputs.focused)
            val power = returning(CcPage.Power)
            assertSame(tree(power).filterIsInstance<QuickControl>().last(), power.focused)
            custom.toggle(ControlItem.Update).save(app)
            assertEquals(app.getString(R.string.lite_update), label(CcPage.Update))
        } finally { previous.save(app) }
    }

    @Test fun mainPanelPairsWallpapersWithPhoneAndSupportWithUpdate() {
        Ui.init(app); LiteSettings.init(app); Kids.init(app)
        Kids.leave()
        var support = 0
        val shortcuts = mutableListOf<DesktopShortcut>()
        val center = ControlCenter(app, {}, CcPage.Main, open = {}, locked = { it() }, personalize = {},
            wallpaper = {}, screensaver = {}, showSupport = { support++ },
            colorChanged = {}, goTo = {}, bootLabel = null, clearBoot = {}, shortcut = { shortcuts.add(it) }, noInputs = {})
        layout(center)
        val rows = tree(center).filterIsInstance<MenuRow>()
        fun findRow(vararg labels: Int): MenuRow {
            val names = labels.map { app.getString(it) }
            return checkNotNull(rows.singleOrNull { it.text in names }) {
                "Expected one of $names in ${rows.map { it.text }}"
            }
        }
        val kids = findRow(R.string.halo_kids_mode)
        val elders = findRow(R.string.halo_elders_mode)
        val shuffle = findRow(R.string.lite_shuffle_wallpaper)
        val scan = findRow(R.string.cc_phone_scan)
        assertSame(kids.parent, elders.parent)
        assertSame(shuffle.parent, scan.parent)
        assertTrue(shuffle.left < scan.left && kids.left < elders.left)
        assertTrue((shuffle.parent as View).bottom <= (kids.parent as View).top)
        shuffle.click()
        scan.click()
        assertEquals(listOf(DesktopShortcut.Wallpaper, DesktopShortcut.PhoneSettings), shortcuts)
        val entry = findRow(R.string.cc_support_feedback)
        val update = findRow(R.string.lite_update, R.string.lite_online_new)
        val edit = findRow(R.string.v5_edit)
        assertEquals(Ui.pxi(31f), edit.measuredHeight)
        center.focusFirst(Int.MAX_VALUE)
        assertSame(edit, center.focused)
        val content = checkNotNull(center.scroller)
        assertTrue("content ${content.height}, panel ${center.viewport}", content.height in 1..center.viewport)
        assertEquals(0f, content.translationY, 0f)
        assertTrue(edit.top >= (update.parent as View).bottom)
        val footer = edit.parent as android.view.ViewGroup
        val lane = footer.width - footer.paddingLeft - footer.paddingRight
        assertTrue(kotlin.math.abs(entry.width + update.width + Ui.pxi(8f) - lane) <= 1)
        assertEquals(lane, edit.width)
        assertTrue(footer.getChildAt(footer.childCount - 1).top >= edit.bottom)
        val quick = tree(center).filterIsInstance<QuickControl>().sortedBy { it.left }.toList()
        assertEquals(5, quick.size)
        assertEquals(0, quick.first().left)
        assertEquals(edit.width, quick.last().right)
        assertSame(update.parent, entry.parent)
        assertTrue(entry.left < update.left)
        assertTrue(kotlin.math.abs(entry.width - update.width) <= 1)
        assertFalse(rows.any { it.text == app.getString(R.string.halo_notice_title) || it.text == app.getString(R.string.cc_text_color) })
        entry.click()
        assertEquals(1, support)

    }

    @Test fun sheetBackClosesOneLevelAndBranchesReuseTheTvResources() {
        Ui.init(app)
        var exits = 0
        var unlock: (() -> Unit)? = null
        val sheet = SupportSheet(app, { exits++ }, { unlock = it })
        layout(sheet)
        fun back() {
            sheet.onKey(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK))
            sheet.onKey(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BACK))
            layout(sheet)
        }
        fun action(tag: String) = sheet.findViewWithTag<View>(tag)!!
        assertEquals("feedback", sheet.findFocus().tag)
        action("code-" + R.raw.donate_wechat).performClick(); layout(sheet)
        assertNotNull(action("zoom-back")); back()
        assertNotNull(action("code-" + R.raw.donate_wechat))
        assertNotNull(action("code-" + R.drawable.donate_alipay))
        assertEquals("code-" + R.raw.donate_wechat, sheet.findFocus().tag)
        action("contact").performClick(); layout(sheet)
        val contacts = tree(sheet).mapNotNull { it.tag as? String }.filter { it.startsWith("code-") }.toSet()
        assertEquals(setOf("code-" + R.drawable.lite_contact_douyin, "code-" + R.drawable.lite_contact_xiaohongshu), contacts)
        action("code-" + R.drawable.lite_contact_douyin).performClick(); layout(sheet)
        assertNotNull(action("zoom-back"))
        back(); assertEquals("code-" + R.drawable.lite_contact_douyin, sheet.findFocus().tag)
        back(); assertEquals("contact", sheet.findFocus().tag)
        action("feedback").performClick(); layout(sheet)
        assertNotNull(unlock)
        assertTrue(tree(sheet).filterIsInstance<TextView>().any { it.text.toString() == app.getString(R.string.support_title) })
        unlock!!.invoke(); layout(sheet)
        assertNotNull(action("return"))
        back(); assertEquals("feedback", sheet.findFocus().tag)
        assertEquals(0, exits)
        back(); assertEquals(1, exits)
    }
}
