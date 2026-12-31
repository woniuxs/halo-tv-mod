package app.orchard.tv.system

import android.content.ActivityNotFoundException
import android.content.ContextWrapper
import android.content.Intent
import android.content.res.Configuration
import android.provider.Settings
import android.text.TextUtils
import app.orchard.tv.BuildConfig
import app.orchard.tv.R
import app.orchard.tv.guard.GuardActivation
import com.google.zxing.BinaryBitmap
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class GuardSetupHelpTest {
    private val app = RuntimeEnvironment.getApplication()

    @Test fun guideQrOpensAWebPageWithLocalizedInstructionsForTheInstalledEdition() {
        for (language in listOf("zh", "en", "ru", "uk", "kk")) {
            val local = app.createConfigurationContext(Configuration(app.resources.configuration).apply {
                setLocale(Locale.forLanguageTag(language))
            })
            val ip = "192.168.1.12"
            val url = GuardSetupHelp.guideUrl(ip, 8792)
            assertEquals("http://$ip:8792/guard-guide", url)
            val page = GuardSetupHelp.page(local, ip)
            fun has(id: Int, vararg args: Any) = assertTrue(language, page.contains(TextUtils.htmlEncode(local.getString(id, *args))))
            has(R.string.guard_guide_device_prompt, BuildConfig.VERSION_NAME, BuildConfig.HALO_EDITION, ip, local.packageName)
            has(R.string.guard_guide_connect_prompt, ip)
            has(R.string.guard_guide_full_permissions)
            has(R.string.guard_guide_confirm_prompt)
            has(R.string.guard_guide_copy_prompt)
            assertFalse(page.contains("adb connect"))
            assertFalse(page.contains("@@"))
            val bitmap = GuardSetupHelp.qrBitmap(local, url)
            val size = bitmap.width
            val pixels = IntArray(size * size)
            bitmap.getPixels(pixels, 0, size, 0, 0, size, size)
            val binary = BinaryBitmap(HybridBinarizer(RGBLuminanceSource(size, size, pixels)))
            assertEquals(language, url, QRCodeReader().decode(binary).text)
        }
    }

    @Test fun guardGuideUsesTheActualHttpPortAndKeepsTheOfflineLabelSeparate() {
        val url = GuardSetupHelp.guideUrl("10.0.2.15", 8799)
        assertEquals("http://10.0.2.15:8799/guard-guide", url)
        assertEquals(R.string.guard_guide_online, GuardSetupHelp.guideLabel(url))
        assertNull(GuardSetupHelp.guideUrl(null, 8799))
        assertNull(GuardSetupHelp.guideUrl("10.0.2.15", 0))
        assertEquals(R.string.guard_guide_fallback_title, GuardSetupHelp.guideLabel(null))
    }

    @Test fun systemSettingsAreTriedDirectlyAndBothMissingAndRefusedActivitiesReportFailure() {
        fun launch(failure: RuntimeException?): Boolean {
            var attempted = false
            val context = object : ContextWrapper(app) {
                override fun startActivity(intent: Intent) {
                    assertEquals(Settings.ACTION_ACCESSIBILITY_SETTINGS, intent.action)
                    attempted = true
                    if (failure != null) throw failure
                }
            }
            val opened = GuardActivation.open(context, GuardActivation.Step.Accessibility)
            assertTrue(attempted)
            return opened
        }
        assertTrue(launch(null))
        assertFalse(launch(ActivityNotFoundException()))
        assertFalse(launch(SecurityException()))
    }

    @Test fun publicGuideCodeDecodesWithoutThePhoneServer() {
        val bitmap = (GuardSetupHelp.qrImage(app).drawable as android.graphics.drawable.BitmapDrawable).bitmap
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        val binary = BinaryBitmap(HybridBinarizer(RGBLuminanceSource(bitmap.width, bitmap.height, pixels)))
        assertEquals(GuardSetupHelp.ONLINE, QRCodeReader().decode(binary).text)
    }

    @Test fun autostartCannotReportSuccessByLaunchingGenericAppInfo() {
        val context = object : ContextWrapper(app) {
            override fun startActivity(intent: Intent) { fail("Unexpected fallback: " + intent.action) }
        }
        assertFalse(GuardActivation.open(context, GuardActivation.Step.Autostart))
    }

    @Test fun everyOptionalSystemRouteReturnsFailureWhenSystemRefuses() {
        for (step in listOf(GuardActivation.Step.Accessibility, GuardActivation.Step.Notification,
            GuardActivation.Step.Usage, GuardActivation.Step.Overlay, GuardActivation.Step.Battery)) {
            var attempted = false
            val context = object : ContextWrapper(app) {
                override fun startActivity(intent: Intent) { attempted = true; throw SecurityException() }
            }
            assertFalse(GuardActivation.open(context, step))
            assertTrue(step.name, attempted)
        }
    }

    @Test fun stockTvSettingsEmptyStubIsNotAWorkingPermissionPage() {
        val pm = org.robolectric.Shadows.shadowOf(app.packageManager)
        val intent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
        val stub = android.content.pm.ResolveInfo().apply {
            isDefault = true
            activityInfo = android.content.pm.ActivityInfo().apply {
                packageName = "com.android.tv.settings"
                name = "com.android.tv.settings.EmptyStubActivity"
                exported = true
                applicationInfo = android.content.pm.ApplicationInfo().apply { packageName = "com.android.tv.settings"; flags = android.content.pm.ApplicationInfo.FLAG_SYSTEM }
            }
        }
        pm.setResolveInfosForIntent(intent, listOf(stub))
        assertNull(GuardSetupHelp.settingsPage(app, intent))
        assertFalse(GuardActivation.open(app, GuardActivation.Step.Battery))
    }

    @Test fun authorizationAndAnActualConnectionHaveDistinctStatuses() {
        assertEquals(R.string.halo_setup_guard_bound, GuardSetupHelp.guardLabel(true, null))
        assertEquals(R.string.halo_setup_guard_unbound, GuardSetupHelp.guardLabel(false, true))
        assertEquals(R.string.halo_setup_guard_off, GuardSetupHelp.guardLabel(false, false))
        assertEquals(R.string.halo_setup_cannot_confirm, GuardSetupHelp.guardLabel(false, null))
        assertEquals(R.string.guide_unbound_help, GuardSetupHelp.connectionHint(false, true))
        assertEquals(R.string.guide_unknown_help, GuardSetupHelp.connectionHint(false, null))
        assertNull(GuardSetupHelp.connectionHint(true, null))
    }
}
