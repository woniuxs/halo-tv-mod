package app.orchard.tv.lite

import android.content.ComponentName
import android.content.Intent
import android.app.AppOpsManager
import android.os.Build
import android.os.Process
import android.provider.Settings
import android.view.View
import android.view.Gravity
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlertDialog
import org.robolectric.util.ReflectionHelpers

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [23, 28])
class HomeSetupTest {
    private val app = RuntimeEnvironment.getApplication()
    private var approval: (() -> Unit)? = null
    private val launches = mutableListOf<Intent>()
    private fun panel(launchSucceeds: Boolean = true, page: CcPage = CcPage.ManualSetup, navigate: (CcPage) -> Unit = {}): ControlCenter {
        Ui.init(app); LiteSettings.init(app); Kids.init(app)
        return ControlCenter(app, {}, page, open = { launches.add(it) }, locked = { approval = it },
            personalize = {}, wallpaper = {}, screensaver = {}, showSupport = {}, 
            colorChanged = {}, goTo = navigate, bootLabel = null, clearBoot = {}, shortcut = {}, noInputs = {},
            launchSetup = { launches.add(it); launchSucceeds })
    }
    private fun rows(view: View): List<MenuRow> = when (view) {
        is MenuRow -> listOf(view)
        is ViewGroup -> (0 until view.childCount).flatMap { rows(view.getChildAt(it)) }
        else -> emptyList()
    }
    private fun descendants(view: View): List<View> {
        if (view !is ViewGroup) return listOf(view)
        return listOf(view) + (0 until view.childCount).flatMap { descendants(view.getChildAt(it)) }
    }

    private fun checkNotice(title: String, detail: String) {
        val dialog = ShadowAlertDialog.getLatestAlertDialog()
        val views = descendants(dialog.window!!.decorView)
        val texts = views.filterIsInstance<TextView>()
        assertTrue(texts.any { it.text.toString() == title })
        assertTrue(texts.any { detail in it.text.toString() })
        assertTrue(texts.any { it.text.toString() == app.getString(R.string.guide_consent) })
        assertEquals(1, views.filterIsInstance<ImageView>().count {
            it.contentDescription == app.getString(R.string.guard_guide_fallback_title) && it.drawable != null
        })
        texts.single { it.text.toString() == app.getString(R.string.guide_return) }.performClick()
        shadowOf(android.os.Looper.getMainLooper()).idle()
        assertFalse(dialog.isShowing)
    }

    @Test @Config(sdk = [23], qualifiers = "en-rUS-w960dp-h540dp-land-xhdpi")
    fun manualHeadingFitsAndTheSideTitleCanWrap() {
        val manual = panel()
        val title = app.getString(R.string.local_manual_title)
        val header = rows(manual).single { it.text == title }
        val caption = descendants(manual).filterIsInstance<TextView>().single { it.text.toString() == title }
        assertNull(caption.ellipsize)
        assertTrue(caption.maxLines != 1)
        assertTrue(header.layoutParams.width <= Ui.screenW - Ui.pxi(54f))
        assertTrue(header.layoutParams.width >= Ui.text(25f, 500).measureText(title) + Ui.pxi(58f))
    }

    @Test fun manualStartsOnHomeAndKeepsGuardNextInTheSameList() {
        val center = panel()
        val visible = rows(center).drop(1).filter { it.visibility == View.VISIBLE }
        assertEquals(listOf(R.string.cc_setup_home, R.string.guide_access, R.string.guide_background, R.string.halo_setup_autostart,
            R.string.local_permissions_brightness).map(app::getString), visible.map { it.text })
        assertSame(visible.first(), center.focused)
        assertSame(visible[0].parent, visible[1].parent)
        assertSame(visible[2].parent, visible[3].parent)
        assertTrue(visible.all { it.settingsMaterial })
        val footer = descendants(center).filterIsInstance<TextView>().single { it.text == app.getString(R.string.local_manual_footer) }
        assertEquals(HaloSettingsMaterial.permissionNotice, footer.currentTextColor)
        assertEquals(Gravity.CENTER_HORIZONTAL, footer.gravity and Gravity.HORIZONTAL_GRAVITY_MASK)
        assertTrue(descendants(center).filterIsInstance<ImageView>().isEmpty())
        val setup = panel(page = CcPage.Setup)
        assertTrue(descendants(setup).none { it.contentDescription == app.getString(R.string.guard_guide_fallback_title) && it is ImageView })
        descendants(setup).single { it.tag == R.string.guard_guide_fallback_title }.performClick()
        val guide = org.robolectric.shadows.ShadowDialog.getLatestDialog()
        assertEquals(1, descendants(guide.window!!.decorView).filterIsInstance<ImageView>().count { it.drawable != null })
        guide.dismiss()
    }

    @Test fun missingVendorPanelNamesAutostartAndDoesNotOpenUnrelatedAppInfo() {
        val center = panel()
        val entry = rows(center).single { it.text == app.getString(R.string.halo_setup_autostart) }
        entry.performClick()
        approval!!.invoke()
        assertTrue(launches.isEmpty())
        checkNotice(app.getString(R.string.guide_error, entry.text), app.getString(R.string.guard_guide_online_hint))
        assertSame(entry, center.focused)
    }

    @Test fun liteDoesNotAskForFullEditionPermissions() {
        val center = panel()
        for (id in listOf(R.string.guide_recover, R.string.cc_setup_revival, R.string.guide_overlay, R.string.halo_setup_usage)) {
            assertTrue(rows(center).none { it.text == app.getString(id) })
        }
        assertTrue(launches.isEmpty())
        assertNull(approval)
    }

    @Test fun onTvSetupUsesTheParentGateAndOnlyDeclaredAccessInLite() {
        var destination: CcPage? = null
        val center = panel(page = CcPage.Setup, navigate = { destination = it })
        val items = descendants(center).filter { it.isFocusable && it.tag is Int }
        assertEquals(listOf(R.string.local_manual_title, R.string.local_permissions_title, R.string.local_access_status,
            R.string.guard_guide_fallback_title, R.string.guide_return, R.string.guard_change_port,
            R.string.local_permissions_developer, R.string.local_notice_title), items.map { it.tag })
        assertNull(approval)
        items.single { it.tag == R.string.local_manual_title }.performClick()
        assertNull(destination)
        approval!!.invoke()
        assertEquals(CcPage.ManualSetup, destination)
        approval = null
        items.single { it.tag == R.string.guard_change_port }.performClick()
        assertNotNull(approval)
        assertTrue(launches.isEmpty())
        val controller = Robolectric.buildActivity(LocalPermissionActivity::class.java).create()
        try {
            val activity = controller.get()
            val texts = descendants(activity.window.decorView).filterIsInstance<TextView>().map { it.text.toString() }
            for (id in listOf(R.string.local_permissions_brightness, R.string.local_setup_battery,
                    R.string.local_notice_lite, R.string.local_edition_lite,
                    R.string.local_home_section, R.string.local_home_hint_lite, R.string.local_adb_footer,
                    R.string.local_vendor_manual_hint))
                assertTrue(activity.getString(id) in texts)
            for (step in LocalSetupPage.values().filter { it.applies(activity) }) {
                assertTrue(activity.getString(step.purpose) in texts)
            }
            val footer = descendants(activity.window.decorView).filterIsInstance<TextView>()
                .single { it.text == activity.getString(R.string.local_adb_footer) }
            assertEquals(HaloSettingsMaterial.permissionNotice, footer.currentTextColor)
            assertEquals(Gravity.CENTER_HORIZONTAL, footer.gravity and Gravity.HORIZONTAL_GRAVITY_MASK)
            assertFalse(activity.getString(R.string.local_tcl_brightness_open) in texts)
            assertTrue(listOf(R.string.local_home_action, R.string.cc_setup_home).map(activity::getString).any { it in texts })
            assertFalse(activity.getString(R.string.local_revoke_all) in texts)
            assertFalse(LocalSetupPage.Notifications.applies(activity))
            assertFalse(LocalSetupPage.Usage.applies(activity))
            assertTrue(LocalSetupPage.Guard.applies(activity))
        } finally { controller.destroy() }
    }

    @Test @Config(sdk = [30])
    fun wirelessEntryIsDiscoverableBeforeInstallingTheCompanionAndRequiresApproval() {
        val center = panel(page = CcPage.Setup)
        val options = descendants(center)
        assertNull(approval)
        assertFalse(options.any { it is TextView && it.text.toString() == app.getString(R.string.wifi_download) })
        options.single { it.tag == R.string.wifi_title }.performClick()
        assertNotNull(approval)
        assertTrue(launches.isEmpty())
    }

    @Test fun missingEntryShowsNamedHelpAndReturningKeepsExactRow() {
        val center = panel(launchSucceeds = false)
        for ((id, action) in listOf(R.string.guide_access to Settings.ACTION_ACCESSIBILITY_SETTINGS,
            R.string.guide_background to Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS,
            R.string.cc_setup_home to Settings.ACTION_HOME_SETTINGS)) {
            val control = rows(center).single { it.text == app.getString(id) }
            control.performClick()
            assertNotNull(approval)
            approval!!.invoke()
            assertEquals(action, launches.last().action)
            checkNotice(app.getString(R.string.guide_error, control.text), app.getString(R.string.guard_guide_online_hint))
            assertSame(control, center.focused)
        }
        assertFalse(LiteHomeGuard.authorized(app))
    }

    @Test fun successfulSystemEntryNeedsParentGateAndKeepsGuardPermissionUnchanged() {
        val center = panel()
        val before = Settings.Secure.getString(app.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
        for ((id, action) in listOf(R.string.guide_access to Settings.ACTION_ACCESSIBILITY_SETTINGS,
            R.string.cc_setup_home to Settings.ACTION_HOME_SETTINGS)) {
            val control = rows(center).single { it.text == app.getString(id) }
            val previous = launches.size
            control.performClick()
            assertEquals(previous, launches.size)
            approval!!.invoke()
            assertEquals(action, launches.last().action)
            center.onWindowFocusChanged(true)
            assertSame(control, center.focused)
        }
        assertEquals(before, Settings.Secure.getString(app.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES))
    }


    @Test fun returningFromSystemConsentDistinguishesAnEnabledSwitchFromAConnectedService() {
        val center = panel()
        val guard = ComponentName(app, LiteHomeGuard::class.java).flattenToString()
        Settings.Secure.putString(app.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, guard)
        Settings.Secure.putInt(app.contentResolver, Settings.Secure.ACCESSIBILITY_ENABLED, 1)
        fun assertState(state: Int) {
            center.onWindowFocusChanged(true)
            val row = rows(center).single { it.text == app.getString(R.string.guide_access) }
            assertEquals(app.getString(R.string.halo_setup_named_status, row.text, app.getString(state)), row.contentDescription)
        }
        assertState(R.string.halo_setup_guard_unbound)
        fun unboundHelpVisible() = descendants(center).filterIsInstance<TextView>().any {
            it.text == app.getString(R.string.guide_unbound_help) && it.visibility == View.VISIBLE
        }
        assertTrue(unboundHelpVisible())
        val service = Robolectric.buildService(LiteHomeGuard::class.java).create()
        try {
            ReflectionHelpers.callInstanceMethod<Unit>(service.get(), "onServiceConnected")
            assertState(R.string.halo_setup_guard_bound)
            assertFalse(unboundHelpVisible())
        } finally {
            service.destroy()
        }
        assertState(R.string.halo_setup_guard_unbound)
    }

    @Test @Config(sdk = [33])
    fun restrictedSettingAppearsOnlyAfterAConfirmedDenialAndIsRecheckedOnReturn() {
        val ops = shadowOf(app.getSystemService(AppOpsManager::class.java))
        fun mode(value: Int) = ops.setMode("android:access_restricted_settings", Process.myUid(), app.packageName, value)
        mode(AppOpsManager.MODE_DEFAULT)
        val center = panel()
        val entry = rows(center).single { it.text == app.getString(R.string.halo_guard_restricted) }
        assertEquals(View.GONE, entry.visibility)
        mode(AppOpsManager.MODE_ERRORED)
        center.onWindowFocusChanged(true)
        assertEquals(View.VISIBLE, entry.visibility)
        entry.performClick()
        approval!!.invoke()
        assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, launches.single().action)
        mode(AppOpsManager.MODE_ALLOWED)
        center.onWindowFocusChanged(true)
        assertEquals(View.GONE, entry.visibility)
        assertEquals(app.getString(R.string.guide_access), (center.focused as MenuRow).text)
    }

    @Test @Config(sdk = [23])
    fun oldLiteOnlyOffersHomeAndKeepsTheLauncherChooserInstructions() {
        val sdk = Build.VERSION.SDK_INT
        try {
            ReflectionHelpers.setStaticField(Build.VERSION::class.java, "SDK_INT", 18)
            val legacy = descendants(panel(page = CcPage.Setup))
            assertFalse(legacy.any { it.tag in listOf(R.string.wifi_title, R.string.guard_change_port, R.string.local_permissions_developer) })
            val center = panel()
            assertEquals(listOf(app.getString(R.string.cc_setup_home)), rows(center).drop(1).map { it.text })
            (center.focused as MenuRow).performClick()
            approval!!.invoke()
            checkNotice(app.getString(R.string.cc_setup_home), app.getString(R.string.guide_old_home))
            assertTrue(launches.isEmpty())
        } finally {
            ReflectionHelpers.setStaticField(Build.VERSION::class.java, "SDK_INT", sdk)
        }
    }
}
