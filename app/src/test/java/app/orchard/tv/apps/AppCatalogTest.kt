package app.orchard.tv.apps

import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AppCatalogTest {
    private val context = RuntimeEnvironment.getApplication()
    private val packages = shadowOf(context.packageManager)

    private fun install(pkg: String, system: Boolean, vararg entries: Pair<String, String?>) {
        val app = ApplicationInfo().apply {
            packageName = pkg
            enabled = true
            flags = if (system) ApplicationInfo.FLAG_SYSTEM else 0
            icon = android.R.drawable.sym_def_app_icon
            nonLocalizedLabel = pkg
        }
        packages.installPackage(PackageInfo().apply {
            packageName = pkg
            applicationInfo = app
        })
        for ((name, category) in entries) {
            val component = ComponentName(pkg, "$pkg.$name")
            packages.addOrUpdateActivity(ActivityInfo().apply {
                packageName = pkg
                this.name = component.className
                applicationInfo = app
                exported = true
                enabled = true
            })
            packages.addIntentFilterForActivity(component, IntentFilter(Intent.ACTION_MAIN).apply {
                category?.let(::addCategory)
            })
        }
    }

    @Test fun inaccessibleTvEntryDoesNotMaskAWorkingLauncherOfTheSameApp() {
        val pkg = "example.dual"
        val app = ApplicationInfo().apply { packageName = pkg; enabled = true }
        fun entry(activity: String, permissionName: String? = null) = ActivityInfo().apply {
            applicationInfo = app
            packageName = pkg
            name = "$pkg.$activity"
            enabled = true
            exported = true
            permission = permissionName
        }
        val found = linkedMapOf<String, LauncherActivity>()
        val blocked = entry("Tv", "example.permission.FIRMWARE_ONLY")
        LauncherActivity.record(context, found, null, LauncherActivity.LEANBACK)
        LauncherActivity.record(context, found, blocked, LauncherActivity.LEANBACK)
        LauncherActivity.record(context, found, entry("Private").apply { exported = false }, Intent.CATEGORY_LAUNCHER)
        assertEquals(blocked, found.getValue(pkg).info)
        val usable = entry("Phone")
        LauncherActivity.record(context, found, usable, Intent.CATEGORY_LAUNCHER)
        LauncherActivity.record(context, found, entry("Another"), Intent.CATEGORY_LAUNCHER)
        assertEquals(LauncherActivity(usable, Intent.CATEGORY_LAUNCHER), found.values.single())
    }

    @Test fun listsNormalAndVerifiedEntriesWithoutPromotingHiddenFirmwareActivities() = runBlocking {
        install("example.phone", false, "Phone" to Intent.CATEGORY_LAUNCHER)
        install("example.tv", true, "Tv" to LauncherActivity.LEANBACK, "Phone" to Intent.CATEGORY_LAUNCHER)
        install("example.firmware.helper", true, "About" to Intent.CATEGORY_INFO)
        install("example.firmware.vendor", true, "Entry" to "example.firmware.category.TV_LAUNCHER")
        install("example.firmware.bare", true, "MainActivity" to null)
        install("com.gitv.dvb.live", true, "activity.PlayActivity" to null)

        val entries = AppCatalog.load(context)
            .filter { it.packageName.startsWith("example.") || it.packageName == "com.gitv.dvb.live" }
            .associate { it.packageName to it.component.className }

        assertEquals(mapOf(
            "example.phone" to "example.phone.Phone",
            "example.tv" to "example.tv.Tv",
            "com.gitv.dvb.live" to "com.gitv.dvb.live.activity.PlayActivity",
        ), entries)
    }
}
