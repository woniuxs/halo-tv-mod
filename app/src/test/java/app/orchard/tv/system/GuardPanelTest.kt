package app.orchard.tv.system

import android.app.Activity
import android.app.Dialog
import android.os.Build
import android.os.Looper
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.EditText
import android.widget.TextView
import app.orchard.tv.R
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog
import org.robolectric.util.ReflectionHelpers

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = "zh-rCN-w960dp-h540dp-land-xhdpi")
class GuardPanelTest {
    private fun children(root: View): List<View> = if (root is ViewGroup) {
        listOf(root) + (0 until root.childCount).flatMap { children(root.getChildAt(it)) }
    } else listOf(root)

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()
    private fun Dialog.views() = children(window!!.decorView)

    @Test @Config(sdk = [23, 28, 30, 34])
    fun routeFollowsOsNotInstallationAndNeverConnectsOnFocus() {
        val owner = Robolectric.buildActivity(Activity::class.java).setup()
        try {
            val host = owner.get()
            val saved = host.getSharedPreferences("local_adb_port", 0)
            saved.edit().putInt("port", 37641).commit()
            val actions = mutableListOf<Int>()
            val panel = GuardPanel(host, 0, { actions.add(-1) }, { actions.add(it) }, {})
            host.setContentView(panel)
            idle()
            assertTrue(children(panel).filterIsInstance<TextView>().any {
                it.text.toString().contains(host.getString(R.string.halo_setup_guard_off))
            })
            panel.onWindowFocusChanged(true)
            val controls = children(panel).filter { it.tag is Int }
            val port = controls.single { it.tag == R.string.guard_change_port }
            assertTrue(port.contentDescription.toString().contains("37641"))
            assertEquals(Build.VERSION.SDK_INT >= 30, controls.any { it.tag == R.string.wifi_title })
            assertFalse(controls.any { it.tag == R.string.local_revoke_all })
            fun move(code: Int, id: Int) {
                for (a in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP))
                    assertTrue(panel.dispatchKeyEvent(KeyEvent(a, code)))
                assertEquals(id, panel.findFocus()?.tag)
            }
            port.requestFocusFromTouch()
            val route = if (Build.VERSION.SDK_INT >= 30) R.string.wifi_title else R.string.guard_change_port
            move(KeyEvent.KEYCODE_DPAD_RIGHT, route)
            move(KeyEvent.KEYCODE_DPAD_DOWN, R.string.local_permissions_developer)
            move(KeyEvent.KEYCODE_DPAD_DOWN, R.string.local_notice_title)
            move(KeyEvent.KEYCODE_DPAD_UP, R.string.local_permissions_developer)
            move(KeyEvent.KEYCODE_DPAD_UP, route)
            assertTrue(actions.isEmpty())
            panel.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_CENTER))
            assertTrue(actions.isEmpty())
            for (a in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP))
                panel.dispatchKeyEvent(KeyEvent(a, KeyEvent.KEYCODE_DPAD_CENTER))
            assertEquals(listOf(route), actions)
            if (Build.VERSION.SDK_INT >= 30) move(KeyEvent.KEYCODE_DPAD_LEFT, R.string.guard_change_port)
            move(KeyEvent.KEYCODE_DPAD_LEFT, R.string.local_permissions_title)
            move(KeyEvent.KEYCODE_DPAD_UP, R.string.local_manual_title)
            panel.findFocus()!!.performClick()
            assertEquals(listOf(route, -1), actions)
            assertEquals(37641, saved.getInt("port", 0))
            saved.edit().clear().commit()
        } finally { owner.pause().stop().destroy() }
    }

    @Test fun revokeOnlyAppearsAfterCheckingStatusAndUsesTheSameGate() {
        val owner = Robolectric.buildActivity(Activity::class.java).setup()
        try {
            val host = owner.get()
            var action = 0
            val panel = GuardPanel(host, R.string.local_access_status, {}, { action = it }, {})
            host.setContentView(panel)
            idle()
            children(panel).single { it.tag == R.string.local_access_status }.performClick()
            assertEquals(0, action)
            val page = ShadowDialog.getLatestDialog()
            page.views().filterIsInstance<TextView>().single {
                it.text.toString() == host.getString(R.string.local_revoke_all)
            }.performClick()
            assertFalse(page.isShowing)
            assertEquals(R.string.local_revoke_all, action)
        } finally { owner.pause().stop().destroy() }
    }

    @Test fun pairingRequiresASeparateDownloadDecisionAndCancelDoesNotReopen() {
        val host = org.robolectric.RuntimeEnvironment.getApplication()
        val owner = Robolectric.buildActivity(LocalPermissionActivity::class.java,
            LocalPermissionActivity.intent(host, R.string.wifi_title)).setup()
        val ui = owner.get()
        try {
            ui.onWindowFocusChanged(true)
            idle()
            val download = ShadowDialog.getLatestDialog()
            assertTrue(download.isShowing)
            assertTrue(download.views().filterIsInstance<TextView>().any {
                it.text.toString() == ui.getString(R.string.wifi_download)
            })
            download.cancel()
            idle()
            ui.onWindowFocusChanged(true)
            idle()
            assertFalse(ShadowDialog.getLatestDialog().isShowing)
            assertNull(shadowOf(ui).nextStartedActivity)
        } finally { owner.pause().stop().destroy() }
    }

    @Test fun revocationIsASeparateReviewWithNoGrantActionOrAutomaticChange() {
        val host = org.robolectric.RuntimeEnvironment.getApplication()
        val owner = Robolectric.buildActivity(LocalPermissionActivity::class.java,
            LocalPermissionActivity.intent(host, R.string.local_revoke_all)).setup()
        val activity = owner.get()
        try {
            val texts = children(activity.window.decorView).filterIsInstance<TextView>().map { it.text.toString() }
            assertTrue(activity.getString(R.string.local_revoke_all) in texts)
            assertFalse(activity.getString(R.string.local_setup_all) in texts)
            activity.onWindowFocusChanged(true)
            idle()
            val picker = ShadowDialog.getLatestDialog()
            assertTrue(picker.isShowing)
            assertTrue(picker.views().filterIsInstance<TextView>().any {
                it.text.toString() == activity.getString(R.string.guard_revoke_route)
            })
            picker.cancel()
            idle()
            assertNull(shadowOf(activity).nextStartedActivity)
        } finally { owner.pause().stop().destroy() }
    }

    @Test fun numericFieldsRemainLocalAndAlreadyPairedClearsBothSecrets() {
        val owner = Robolectric.buildActivity(LocalPermissionActivity::class.java).setup()
        try {
            val host = owner.get()
            // Exercise the view alone without ever downloading a component or connecting to ADB.
            ReflectionHelpers.callInstanceMethod<Unit>(host, "showPairingForm",
                ReflectionHelpers.ClassParameter.from(Boolean::class.javaPrimitiveType!!, true))
            val sheet = ShadowDialog.getLatestDialog()
            assertTrue(sheet.window!!.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0)
            val fields = sheet.views().filterIsInstance<EditText>()
            assertEquals(listOf(R.string.guard_pair_short, R.string.guard_code_short, R.string.guard_link_short)
                .map(host::getString), fields.map { it.contentDescription })
            assertTrue(fields.none { it.isSaveEnabled })
            val (pair, code, link) = fields
            fun press(id: Int) {
                sheet.views().filterIsInstance<TextView>().single { it.text.toString() == host.getString(id) }.performClick()
                idle()
            }
            pair.setText("37777")
            code.setText("01234")
            press(R.string.sheet_grant)
            assertNotNull(code.error)
            assertTrue(sheet.isShowing)
            code.setText("012345")
            link.setText("37777")
            press(R.string.sheet_grant)
            assertNotNull(link.error)
            assertTrue(sheet.isShowing)
            press(R.string.guard_already_paired)
            assertEquals("", code.text.toString())
            assertEquals("", pair.text.toString())
            assertEquals("37777", link.text.toString())
            assertEquals(View.GONE, (code.parent as View).visibility)
            press(R.string.guard_repair_code)
            assertEquals(View.VISIBLE, (code.parent as View).visibility)
            code.setText("000123")
            sheet.cancel()
            idle()
            assertEquals("", code.text.toString())
            assertNull(shadowOf(host).nextStartedActivity)
        } finally { owner.pause().stop().destroy() }
    }
}
