package app.orchard.tv.lite

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.ResolveInfo
import android.provider.Settings
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class ChildWindowTest {
    private val app = RuntimeEnvironment.getApplication()
    private val pm = shadowOf(app.packageManager)

    @Before fun configure() {
        app.getSharedPreferences("restricted", Context.MODE_PRIVATE).edit().clear()
            .putBoolean("enabled", true).putString("allowed_kids", "demo.allowed")
            .putBoolean("block_others_kids", true).commit()
        ReflectionHelpers.setStaticField(Kids::class.java, "started", false)
        Kids.init(app)
        Kids.homeInFront = false
        Kids.allowParentSettings(false)
        assertTrue(Kids.kidsActive)
    }

    @After fun reset() {
        // HomeView also reads the family singleton in other Robolectric fixtures.
        Kids.allowParentSettings(false)
        Kids.leave()
        Settings.Secure.putString(app.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD, null)
        app.getSharedPreferences("restricted", Context.MODE_PRIVATE).edit().clear().commit()
        ReflectionHelpers.setStaticField(Kids::class.java, "started", false)
    }

    private fun register(pkg: String, system: Boolean = false): ComponentName {
        val window = ComponentName(pkg, "$pkg.Panel")
        val info = ActivityInfo().apply {
            packageName = pkg
            name = window.className
            taskAffinity = pkg
            exported = true
            enabled = true
            applicationInfo = ApplicationInfo().apply {
                packageName = pkg
                flags = if (system) ApplicationInfo.FLAG_SYSTEM else 0
            }
        }
        pm.addOrUpdateActivity(info)
        if (system) pm.addResolveInfoForIntent(Intent(Settings.ACTION_SETTINGS), ResolveInfo().apply {
            activityInfo = info
            isDefault = true
            priority = 100
        })
        return window
    }

    @Test fun vendorSettingsVisitEndsAtHome() {
        val settings = register("demo.vendor.settings", true)
        assertTrue(Kids.isBlockedShortcut(settings))
        Kids.allowParentSettings(true)
        assertFalse(Kids.isBlockedShortcut(settings))
        Kids.homeInFront = true
        Kids.homeInFront = false
        assertTrue(Kids.isBlockedShortcut(settings))
    }

    @Test fun independentActivityIsSeparateFromImeOrPermissionUi() {
        val keyboard = register("demo.keyboard")
        Settings.Secure.putString(app.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD, "demo.keyboard/.IME")
        assertFalse(Kids.isBlockedShortcut(keyboard))
        assertFalse(Kids.isBlockedShortcut(register("com.android.permissioncontroller")))
        assertFalse(Kids.isBlockedShortcut(register("demo.allowed")))
        assertFalse(Kids.isBlockedShortcut(ComponentName("unknown", "unknown.Overlay")))
        assertTrue(Kids.isBlockedShortcut(register("demo.blocked")))
    }
}
