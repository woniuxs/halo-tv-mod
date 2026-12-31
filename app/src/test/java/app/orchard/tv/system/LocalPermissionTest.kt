package app.orchard.tv.system

import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.ResolveInfo
import android.content.pm.ServiceInfo
import android.os.Build
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import app.orchard.tv.BuildConfig
import app.orchard.tv.R
import app.orchard.tv.guard.GuardRecoveryPolicy
import app.orchard.tv.guard.GuardSetup
import app.orchard.tv.guard.HomeGuardService
import app.orchard.tv.ui.components.HaloSettingsMaterial
import com.tananaev.adblib.AdbProtocol
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class LocalPermissionTest {
    @Test fun statusLabelUsesTheSameReadingAsTheStatusColor() {
        val app = RuntimeEnvironment.getApplication()
        val page = LocalSetupPage.Notifications
        assertEquals(R.string.local_permissions_granted, page.stateTextFor(app, true))
        assertFalse(page.stateTextFor(app, false) == R.string.local_permissions_granted)
        assertFalse(page.stateTextFor(app, null) == R.string.local_permissions_granted)
    }

    @Test fun internalEntryStartsWithNoPermissionsSelected() {
        val controller = Robolectric.buildActivity(LocalPermissionActivity::class.java).create()
        try {
            val activity = controller.get()
            val info = activity.packageManager.getActivityInfo(ComponentName(activity, LocalPermissionActivity::class.java), 0)
            assertFalse(info.exported)
            val views = descendants(activity.window.decorView)
            val texts = views.filterIsInstance<TextView>().map { it.text.toString() }
            val standard = BuildConfig.HALO_EDITION == "standard"
            val notice = if (standard) R.string.local_notice_full else R.string.local_notice_title
            assertFalse(activity.getString(R.string.local_revoke_all) in texts)
            for (id in listOf(notice, R.string.local_setup_all,
                R.string.local_guard_access, R.string.cc_setup_revival_where, R.string.halo_setup_overlay,
                R.string.local_adb_footer, R.string.local_permissions_brightness, R.string.local_vendor_manual_hint)) {
                assertTrue(activity.getString(id), activity.getString(id) in texts)
            }
            for (step in LocalSetupPage.values().filter { it.applies(activity) }) {
                assertTrue(activity.getString(step.purpose), activity.getString(step.purpose) in texts)
            }
            val footer = views.filterIsInstance<TextView>().single { it.text == activity.getString(R.string.local_adb_footer) }
            assertEquals(HaloSettingsMaterial.permissionNotice, footer.currentTextColor)
            assertEquals(Gravity.CENTER_HORIZONTAL, footer.gravity and Gravity.HORIZONTAL_GRAVITY_MASK)
            assertFalse(activity.getString(R.string.local_tcl_brightness_open) in texts)
            val edition = if (standard) R.string.local_edition_standard else R.string.local_edition_guard
            assertTrue(activity.getString(edition) in texts)
            assertEquals(standard, activity.getString(R.string.local_home_section) in texts)
            assertEquals(standard, activity.getString(R.string.local_home_hint) in texts)
            val homeActions = listOf(R.string.local_home_action, R.string.cc_setup_home).map(activity::getString)
            assertEquals(standard, homeActions.any { it in texts })
            assertFalse(LocalSetupPage.Guard.atTarget(activity, true))
        } finally { controller.destroy() }
    }

    @Test fun operationsAreLimitedToTheInstalledEditionAndAndroidUser() {
        assertEquals("shell:appops set --user 0 app.halotv.launcher WRITE_SETTINGS allow",
            LocalAccess.Brightness.service("app.halotv.launcher", 10201))
        assertEquals("shell:appops set --user 10 app.halotv.launcher GET_USAGE_STATS allow",
            LocalAccess.Usage.service("app.halotv.launcher", 1010201))
        assertFalse(LocalAccess.Usage.inEdition("app.halotv.launcher.lite"))
        assertEquals("shell:dumpsys deviceidle whitelist +app.halotv.launcher.lite",
            LocalAccess.Battery.service("app.halotv.launcher.lite", 10201))
        assertThrows(IllegalArgumentException::class.java) { LocalAccess.Battery.service("app.halotv.launcher", 1010201) }
        for (access in LocalAccess.values()) {
            assertThrows(IllegalArgumentException::class.java) { access.service("com.android.settings", 10201) }
        }
    }

    @Test fun completedShellCommandsDoNotInterruptLaterPermissions() {
        val replies = listOf(
            LocalAdbFrame(AdbProtocol.CMD_CLSE, 0, 2, byteArrayOf()),
            LocalAdbFrame(AdbProtocol.CMD_OKAY, 71, 3, byteArrayOf()),
            LocalAdbFrame(AdbProtocol.CMD_WRTE, 71, 3, byteArrayOf(1)),
            LocalAdbFrame(AdbProtocol.CMD_CLSE, 71, 3, byteArrayOf()),
            LocalAdbFrame(AdbProtocol.CMD_CLSE, 0, 4, byteArrayOf()), // refused operation, keep connection
            LocalAdbFrame(AdbProtocol.CMD_OKAY, 72, 5, byteArrayOf()),
            LocalAdbFrame(AdbProtocol.CMD_CLSE, 72, 5, byteArrayOf())
        ).iterator()
        val acknowledgements = mutableListOf<Int>()
        for (id in 3..5) LocalAdbReply.drain(id, replies::next) { acknowledgements.add(it) }
        assertEquals(listOf(71), acknowledgements)
        assertFalse(replies.hasNext())
    }

    @Test fun coocaaStartupUsesOnlyTheReportedFirmwareAndOwnerPackages() {
        val build = "eng.www-da.20260902.162554"
        assertTrue(CoocaaStartup.matchesFirmware("7T634_P3H", 33, build))
        assertFalse(CoocaaStartup.matchesFirmware("7T633_A3F", 33, build))
        assertFalse(CoocaaStartup.matchesFirmware("7T634_P3H", 33, build + ".ota"))
        assertFalse(CoocaaStartup.matchesFirmware("7T634_P3H", 34, build))
        assertFalse(LocalAccess.CoocaaAutoStart.applies(RuntimeEnvironment.getApplication()))
        val access = LocalAccess.CoocaaAutoStart
        assertEquals("shell:service call skyresource 5 s16 app.halotv.launcher i32 0 i32 1",
            access.service("app.halotv.launcher", 10201, true))
        assertEquals("shell:service call skyresource 5 s16 app.halotv.launcher.lite i32 0 i32 0",
            access.service("app.halotv.launcher.lite", 10201, false))
        assertThrows(IllegalArgumentException::class.java) { access.service("app.halotv.launcher", 1010201) }
        assertThrows(IllegalArgumentException::class.java) { CoocaaStartup.readService("com.android.settings") }
    }

    @Test fun coocaaStartupRequiresAnUnambiguousPermissionReadback() {
        assertEquals(true, CoocaaStartup.granted("Result: Parcel(00000000 00000001   '........')\n"))
        assertEquals(false, CoocaaStartup.granted("Result: Parcel(\n0x00000000: 00000000 00000000 '........'\n)\n"))
        assertNull(CoocaaStartup.granted("Result: Parcel(00000000 ffffffff '........')"))
        assertNull(CoocaaStartup.granted("Result: Parcel(ffffffff 00000001 '........')"))
        assertNull(CoocaaStartup.granted("Result: Parcel(00000000)"))
        assertNull(CoocaaStartup.granted("Permission denied"))
    }

    @Test @Config(sdk = [33])
    fun supportedFirmwareStillNeedsTheNativeStartupPageToGrantVendorAccess() {
        val app = RuntimeEnvironment.getApplication()
        val model = Build.MODEL
        val build = Build.VERSION.INCREMENTAL
        ReflectionHelpers.setStaticField(Build::class.java, "MODEL", "7T634_P3H")
        ReflectionHelpers.setStaticField(Build.VERSION::class.java, "INCREMENTAL", "eng.www-da.20260902.162554")
        try {
            val page = VendorStartupPage.Coocaa
            val access = LocalAccess.CoocaaAutoStart
            assertTrue(access.applies(app))
            assertFalse(LocalAccess.mayRequest(app, access))
            assertTrue(LocalAccess.mayRequest(app, access, enable = false))
            assertTrue(LocalAccess.mayRequest(app, LocalAccess.Brightness))
            assertEquals(R.string.local_setup_vendor_state, LocalSetupPage.Autostart.stateText(app))

            shadowOf(app.packageManager).setResolveInfosForIntent(page.intent(), listOf(startupActivity(page)))
            assertEquals(page.component, page.resolve(app)?.component)
            assertTrue(LocalAccess.mayRequest(app, access))
            assertTrue(LocalSetupPage.Autostart.canEnableStartupByAdb(app))
            assertFalse(LocalSetupPage.AssociatedStartup.canEnableStartupByAdb(app))
        } finally {
            ReflectionHelpers.setStaticField(Build::class.java, "MODEL", model)
            ReflectionHelpers.setStaticField(Build.VERSION::class.java, "INCREMENTAL", build)
        }
    }

    @Test fun onlyTheOpenableOriginalSystemPageCountsAsVendorSupport() {
        val app = RuntimeEnvironment.getApplication()
        val pm = shadowOf(app.packageManager)
        val page = VendorStartupPage.Tcl
        assertEquals(page, LocalAccess.AutoStart.startupPage)
        assertEquals(page, LocalAccess.AssociatedStart.startupPage)
        val invalid = listOf(
            startupActivity(page).apply { activityInfo.name = page.component.packageName + ".OtherActivity" },
            startupActivity(page).apply { activityInfo.targetActivity = page.component.packageName + ".EmptyStub" },
            startupActivity(page).apply { activityInfo.exported = false },
            startupActivity(page).apply { activityInfo.enabled = false },
            startupActivity(page).apply { activityInfo.applicationInfo.enabled = false },
            startupActivity(page).apply { activityInfo.applicationInfo.flags = 0 },
            startupActivity(page).apply { activityInfo.permission = "vendor.permission.INTERNAL" },
        )
        pm.setResolveInfosForIntent(page.intent(), invalid)
        assertNull(page.resolve(app))
        pm.setResolveInfosForIntent(page.intent(), invalid + startupActivity(page))
        assertEquals(page.component, page.resolve(app)?.component)
        assertFalse(LocalAccess.mayRequest(app, LocalAccess.AutoStart))
    }

    private fun startupActivity(page: VendorStartupPage) = ResolveInfo().apply {
        isDefault = true
        filter = IntentFilter(page.action).apply { addCategory(Intent.CATEGORY_DEFAULT) }
        activityInfo = ActivityInfo().apply {
            packageName = page.component.packageName
            name = page.component.className
            exported = true
            enabled = true
            applicationInfo = ApplicationInfo().apply {
                packageName = page.component.packageName
                enabled = true
                flags = ApplicationInfo.FLAG_SYSTEM
            }
        }
    }

    @Test fun shellReadbackReceivesOnlyTheActiveStream() {
        val replies = listOf(
            LocalAdbFrame(AdbProtocol.CMD_OKAY, 71, 3, byteArrayOf()),
            LocalAdbFrame(AdbProtocol.CMD_WRTE, 70, 2, "old".toByteArray()),
            LocalAdbFrame(AdbProtocol.CMD_WRTE, 71, 3, "read".toByteArray()),
            LocalAdbFrame(AdbProtocol.CMD_WRTE, 71, 3, "back".toByteArray()),
            LocalAdbFrame(AdbProtocol.CMD_CLSE, 71, 3, byteArrayOf())
        ).iterator()
        val readback = StringBuilder()
        LocalAdbReply.drain(3, replies::next, { readback.append(String(it, Charsets.UTF_8)) }) {}
        assertEquals("readback", readback.toString())
    }

    @Test fun wrongPeerOrUnopenedShellStreamStillStopsTheTransaction() {
        fun rejects(vararg messages: LocalAdbFrame) {
            val replies = messages.iterator()
            assertThrows(LocalAdbFailure::class.java) { LocalAdbReply.drain(2, replies::next) { fail() } }
        }
        rejects(LocalAdbFrame(AdbProtocol.CMD_OKAY, 14, 3, byteArrayOf()))
        rejects(LocalAdbFrame(AdbProtocol.CMD_OKAY, 14, 2, byteArrayOf()),
            LocalAdbFrame(AdbProtocol.CMD_WRTE, 32, 2, byteArrayOf(3)))
    }

    @Test fun revocationsTargetOnlyTheCurrentEditionAndUser() {
        val pkg = "app.halotv.launcher"
        assertEquals("shell:appops set --user 10 app.halotv.launcher WRITE_SETTINGS ignore",
            LocalAccess.Brightness.service(pkg, 1010201, false))
        assertEquals("shell:dumpsys deviceidle whitelist -app.halotv.launcher", LocalAccess.Battery.service(pkg, 10201, false))
        assertEquals("shell:cmd notification disallow_listener app.halotv.launcher/app.orchard.tv.guard.RevivalListener 10",
            LocalAccess.Notifications.service(pkg, 1010201, false))
        assertFalse(LocalAccess.Notifications.inEdition("app.halotv.launcher.lite"))
        assertFalse(LocalAccess.Overlay.inEdition("app.halotv.launcher.lite"))
        assertThrows(IllegalArgumentException::class.java) { LocalAccess.Notifications.service("com.other", 10201, false) }
    }

    @Test fun nativeConfirmationRemainsAvailableAlongsideLocalSetupAndVendorStatusIsVerified() {
        val context = org.robolectric.RuntimeEnvironment.getApplication()
        assertNull(LocalSetupPage.Autostart.granted(context))
        assertTrue(LocalSetupPage.Autostart.intents(context).isEmpty())
        assertEquals(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS,
            LocalSetupPage.Guard.intents(context).last().action)
        assertEquals(android.provider.Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS,
            LocalSetupPage.Notifications.intents(context).single().action)
        assertEquals(LocalAccess.HomeGuard, LocalSetupPage.Guard.access)
        assertEquals(LocalAccess.Notifications, LocalSetupPage.Notifications.access)
    }

    @Test @Config(sdk = [30])
    fun android11UsesTheNotificationManagerForOnlyItsOwnListener() {
        val app = RuntimeEnvironment.getApplication()
        assertTrue(LocalAccess.mayRequest(app, LocalAccess.Notifications))
        assertEquals("shell:cmd notification allow_listener app.halotv.launcher/app.orchard.tv.guard.RevivalListener 0",
            LocalAccess.Notifications.service(app.packageName, 10201))
        val pages = LocalSetupPage.Guard.intents(app)
        assertEquals(LocalSetupServices.guardComponent(app).flattenToString(),
            pages.first().getStringExtra(Intent.EXTRA_COMPONENT_NAME))
        assertEquals(Settings.ACTION_ACCESSIBILITY_SETTINGS, pages.last().action)
    }

    @Test fun namedTclOperationsAreSeparateAndRestrictedToThisEditionAndUser() {
        val context = RuntimeEnvironment.getApplication()
        assertFalse(LocalAccess.AutoStart.applies(context))
        assertFalse(LocalAccess.AssociatedStart.applies(context))
        assertEquals("shell:appops set --user 0 app.halotv.launcher android:auto_start allow",
            LocalAccess.AutoStart.service("app.halotv.launcher", 10201))
        assertEquals("shell:appops set --user 10 app.halotv.launcher.lite android:assoc_start allow",
            LocalAccess.AssociatedStart.service("app.halotv.launcher.lite", 1010201))
    }

    @Test fun anExistingRecoveryGrantAndOwnerOptInAreBothRequiredAndRestoreOnlyHomeGuard() {
        val app = RuntimeEnvironment.getApplication()
        shadowOf(app.getSystemService(android.os.UserManager::class.java)).setUserUnlocked(true)
        app.getSharedPreferences("system", 0).edit().clear().commit()
        ReflectionHelpers.setStaticField(GuardSetup::class.java, "shutdownPending", false)
        ReflectionHelpers.getStaticField<java.util.concurrent.atomic.AtomicBoolean>(GuardSetup::class.java, "rebindPending").set(false)
        val r = app.contentResolver
        val existing = "vendor.reader/.Voice"
        val own = ComponentName(app, HomeGuardService::class.java)
        val key = Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        Settings.Secure.putString(r, key, existing)
        Settings.Secure.putInt(r, Settings.Secure.ACCESSIBILITY_ENABLED, 1)
        Settings.Secure.putString(r, "enabled_notification_listeners", "vendor.music/.Listener")
        shadowOf(app).denyPermissions(android.Manifest.permission.WRITE_SECURE_SETTINGS)
        GuardRecoveryPolicy.setEnabled(app, true)
        assertFalse(LocalSetupServices.restoreGuard(app))
        assertEquals(existing, Settings.Secure.getString(r, key))
        shadowOf(app).grantPermissions(android.Manifest.permission.WRITE_SECURE_SETTINGS)
        GuardRecoveryPolicy.setEnabled(app, false)
        assertFalse(LocalSetupServices.restoreGuard(app))
        assertEquals(existing, Settings.Secure.getString(r, key))
        GuardRecoveryPolicy.setEnabled(app, true)
        assertFalse("The test user must be unmanaged", LocalAccess.systemOnly(app))
        assertTrue("The user previously approved recovery", GuardSetup.recoveryAllowed(app))
        assertTrue(LocalSetupServices.restoreGuard(app))
        val services = Settings.Secure.getString(r, key).split(':').map(ComponentName::unflattenFromString)
        assertEquals(listOf(ComponentName.unflattenFromString(existing), own), services)
        assertEquals("vendor.music/.Listener", Settings.Secure.getString(r, "enabled_notification_listeners"))
        assertEquals(R.string.local_setup_guard_waiting, LocalSetupPage.Guard.stateText(app))
        LocalSetupServices.stopGuardRecovery(app)
        assertFalse(GuardRecoveryPolicy.enabled(app))
        assertFalse(LocalSetupServices.canRestoreGuard(app))
    }

    @Test @Config(sdk = [30])
    fun aMissingSystemScreenDoesNotBlockFirstTimeGuardSetupOnAndroid11() {
        val context = RuntimeEnvironment.getApplication()
        val page = LocalSetupPage.Guard
        val intent = page.intents(context).last()
        val pm = shadowOf(context.packageManager)
        fun register(system: Boolean) {
            val info = ResolveInfo().apply {
                isDefault = true
                filter = IntentFilter(intent.action).apply { addCategory(Intent.CATEGORY_DEFAULT) }
                activityInfo = ActivityInfo().apply {
                    packageName = "vendor.settings"
                    name = "vendor.settings.Accessibility"
                    exported = true
                    enabled = true
                    applicationInfo = ApplicationInfo().apply {
                        packageName = "vendor.settings"
                        enabled = true
                        flags = if (system) ApplicationInfo.FLAG_SYSTEM else 0
                    }
                }
            }
            pm.setResolveInfosForIntent(intent, listOf(info))
        }
        register(system = false)
        assertTrue(page.needsExternalGuide(context))
        assertTrue(LocalAccess.mayRequest(context, LocalAccess.HomeGuard))
        assertTrue(LocalAccess.HomeGuard.needsChange(context, true))
        assertEquals(R.string.local_setup_batch_available, page.stateText(context))
        register(system = true)
        assertFalse(page.needsExternalGuide(context))
        assertEquals(ComponentName("vendor.settings", "vendor.settings.Accessibility"),
            GuardSetupHelp.verifiedSettingsActivity(context, intent)?.component)
        assertFalse(page.granted(context) == true)
        assertNull(LocalSetupPage.Autostart.granted(context))
    }

    @Test @Config(sdk = [33])
    fun restrictedSettingsLeaveFirstTimeGuardToTheSystem() {
        val app = RuntimeEnvironment.getApplication()
        val ops = app.getSystemService(android.app.AppOpsManager::class.java)
        shadowOf(ops).setMode("android:access_restricted_settings", android.os.Process.myUid(), app.packageName,
            android.app.AppOpsManager.MODE_IGNORED)
        assertFalse(LocalAccess.mayRequest(app, LocalAccess.HomeGuard, true))
        assertTrue(LocalAccess.mayRequest(app, LocalAccess.HomeGuard, false))
    }

    @Test fun pictureShortcutRequiresAnAccessibleTclSystemService() {
        val context = RuntimeEnvironment.getApplication()
        val panel = Intent("com.tcl.settings.SHOW_WINDOW").setPackage("com.tcl.settings")
        assertFalse(OutputDevice.hasTclPicturePanel(context))
        val pm = shadowOf(context.packageManager)
        fun register(system: Boolean, exported: Boolean, permission: String? = null) {
            val info = ResolveInfo().apply {
                serviceInfo = ServiceInfo().apply {
                    packageName = "com.tcl.settings"
                    name = "com.tcl.settings.ShowWindowService"
                    this.exported = exported
                    enabled = true
                    this.permission = permission
                    applicationInfo = ApplicationInfo().apply {
                        packageName = "com.tcl.settings"
                        flags = if (system) ApplicationInfo.FLAG_SYSTEM else 0
                        enabled = true
                    }
                }
            }
            pm.setResolveInfosForIntent(panel, listOf(info))
        }
        register(system = false, exported = true)
        assertFalse(OutputDevice.hasTclPicturePanel(context))
        register(system = true, exported = false)
        assertFalse(OutputDevice.hasTclPicturePanel(context))
        register(system = true, exported = true, permission = "vendor.signature.PRIVATE_SETTINGS")
        assertFalse(OutputDevice.hasTclPicturePanel(context))
        register(system = true, exported = true)
        assertTrue(OutputDevice.hasTclPicturePanel(context))
    }

    @Test @Config(sdk = [34])
    fun newAndroidUsesThisAppsNotificationListener() {
        val context = org.robolectric.RuntimeEnvironment.getApplication()
        val first = LocalSetupPage.Notifications.intents(context).first()
        assertEquals(android.provider.Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS, first.action)
        assertEquals(LocalSetupServices.listener(context)!!.flattenToString(),
            first.getStringExtra(android.provider.Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME))
    }

    @Test fun eachAttemptHasANewFingerprint() {
        val first = LocalAdbIdentity.create()
        val second = LocalAdbIdentity.create()
        assertFalse(first.publicKey.contentEquals(second.publicKey))
        assertFalse(first.fingerprint == second.fingerprint)
        assertTrue(first.fingerprint.matches(Regex("([0-9A-F]{2}:){15}[0-9A-F]{2}")))
    }

    private fun descendants(view: View): List<View> = if (view is ViewGroup) {
        listOf(view) + (0 until view.childCount).flatMap { descendants(view.getChildAt(it)) }
    } else listOf(view)
}
