package app.orchard.tv.system

import android.content.ComponentName
import android.content.ContextWrapper
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.provider.Settings
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowBuild
import org.robolectric.util.ReflectionHelpers

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class HaierSettingsTest {
    private val app = RuntimeEnvironment.getApplication()
    private val old = ComponentName("com.haier.tv.menusetting", "com.haier.tv.menusetting.RootActivity")
    private val pm = shadowOf(app.packageManager)

    private fun firmware(model: String, exported: Boolean = true) {
        ShadowBuild.setModel(model)
        ReflectionHelpers.setStaticField(android.os.Build::class.java, "DISPLAY", "14-R-20260715.1107")
        DeviceProfile.setOwn(app, null)
        register(old, Intent.ACTION_MAIN, true)
        register(TvSettingsRoute.panel, Settings.ACTION_SETTINGS, exported)
        assertEquals(model == "HRA966D5_64_ALI_A" || model == "65H7D", DeviceProfile.current(app).tvSettingsFirst)
    }

    private fun register(component: ComponentName, action: String, visible: Boolean) {
        val ai = ApplicationInfo().apply {
            packageName = component.packageName
            enabled = true
            flags = ApplicationInfo.FLAG_SYSTEM
        }
        pm.installPackage(PackageInfo().apply { packageName = ai.packageName; applicationInfo = ai })
        pm.addOrUpdateActivity(ActivityInfo().apply {
            packageName = component.packageName
            name = component.className
            applicationInfo = ai
            enabled = true
            exported = visible
        })
        pm.addIntentFilterForActivity(component, IntentFilter(action).apply { addCategory(Intent.CATEGORY_DEFAULT) })
        if (visible) {
            val info = app.packageManager.resolveActivity(Intent(action).setComponent(component), 0)?.activityInfo
            assertTrue("Missing fixture " + component, info?.exported == true)
        }
    }

    @Test fun knownFirmwareUsesMainSettingsAndRecoversFromLaunchFailure() {
        firmware("HRA966D5_64_ALI_A")
        val intent = SystemProbe.settingsIntent(app)
        assertEquals(TvSettingsRoute.panel, intent.component)
        assertEquals(Settings.ACTION_SETTINGS, intent.action)
        val starts = mutableListOf<ComponentName?>()
        val caller = object : ContextWrapper(app) {
            override fun startActivity(intent: Intent) {
                starts.add(intent.component)
                if (intent.component == TvSettingsRoute.panel) throw SecurityException("Blocked by firmware")
            }
        }
        SystemProbe.startSettingsIntent(caller, intent)
        assertEquals(listOf(TvSettingsRoute.panel, old), starts)
    }

    @Test fun unexportedPanelCannotOverrideOldRoute() {
        firmware("65H7D", exported = false)
        assertEquals(old, SystemProbe.settingsIntent(app).component)
    }

    @Test @Config(sdk = [28]) fun older65U2StillOpensItsOwnPanel() {
        firmware("65U2")
        assertEquals(old, SystemProbe.settingsIntent(app).component)
    }
}
