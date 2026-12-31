package app.orchard.tv.lite

import android.app.Application
import android.content.ActivityNotFoundException
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.Signature
import android.os.Bundle
import android.os.Looper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode
import org.robolectric.shadows.ShadowToast

@RunWith(RobolectricTestRunner::class)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = [23])
@Suppress("DEPRECATION")
class LitePendingUpdateTest {
    private val app: Application = RuntimeEnvironment.getApplication()
    private val staged get() = LiteUpdate.file(app)
    private val nextCode = BuildConfig.VERSION_CODE + 1
    private val nextVersion = "4.0.1"
    private fun info(code: Int) = PackageInfo().apply {
        packageName = app.packageName
        versionName = nextVersion
        versionCode = code
        signatures = arrayOf(Signature(javaClass.getResourceAsStream("/halo-independent-cert.der")!!.use { it.readBytes() }))
        applicationInfo = ApplicationInfo().apply {
            packageName = app.packageName
            metaData = Bundle().apply { putString("app.halotv.update.variant", "lite") }
        }
    }

    @Before fun preparePackage() {
        shadowOf(app.packageManager).installPackage(info(BuildConfig.VERSION_CODE))
        staged.writeBytes(byteArrayOf(1))
        shadowOf(app.packageManager).setPackageArchiveInfo(staged.path, info(nextCode))
    }

    @Test fun onlineMirrorMustMatchTheOfferEvenWithoutItsInternalVersion() {
        assertEquals("ready", LiteUpdate.validateApk(app, staged, nextVersion))
        assertEquals("wrong_app", LiteUpdate.validateApk(app, staged, "4.0.2"))
        assertEquals("wrong_app", LiteUpdate.validateApk(app, staged, nextVersion, nextCode + 1L))
        assertEquals("ready", LiteUpdate.validateApk(app, staged, nextVersion, nextCode.toLong()))
    }

    @Test
    @Config(sdk = [28])
    fun installerRejectionShowsOneErrorAndKeepsTheDownloadReadyForRetry() {
        var blocked = true
        var opened = 0
        val tv = object : ContextWrapper(app) {
            override fun startActivity(intent: Intent) {
                if (blocked) throw ActivityNotFoundException()
                opened++
            }
        }
        LiteOnlineUpdates.homeResumed()
        try {
            LiteOnlineUpdates.downloadReady(tv, installAfterDownload = true)
            awaitInstall()
            assertEquals(1, ShadowToast.shownToastCount())
            assertEquals(app.getString(R.string.lite_update_failed), ShadowToast.getTextOfLatestToast())
            assertTrue(LiteOnlineUpdates.ready)
            assertEquals(LiteOnlineUpdates.State.Ready, LiteOnlineUpdates.state)
            blocked = false
            LiteOnlineUpdates.installReady(tv)
            LiteOnlineUpdates.installReady(tv)
            awaitInstall()
            assertEquals(1, opened)
            assertEquals(1, ShadowToast.shownToastCount())
        } finally {
            LiteOnlineUpdates.homePaused()
            LiteUpdateReturn.cancel(app)
        }
    }

    private fun awaitInstall() {
        val deadline = System.nanoTime() + 5_000_000_000L
        while (LiteOnlineUpdates.installing && System.nanoTime() < deadline) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(5)
        }
        assertFalse(LiteOnlineUpdates.installing)
    }

    @Test @Config(sdk = [28])
    fun leavingAndReturningDuringVerificationCannotLaunchTheInstaller() {
        var opened = 0
        val tv = object : ContextWrapper(app) {
            override fun startActivity(intent: Intent) { opened++ }
        }
        LiteOnlineUpdates.homeResumed()
        try {
            LiteOnlineUpdates.downloadReady(tv, installAfterDownload = true)
            LiteOnlineUpdates.homePaused()
            LiteOnlineUpdates.homeResumed()
            awaitInstall()
            assertEquals(0, opened)
            assertTrue(LiteOnlineUpdates.ready)
        } finally {
            LiteOnlineUpdates.homePaused()
        }
    }

    @Test fun evictedPhoneUploadNoLongerAppearsInstallable() {
        fun refreshFromPhoneThread() {
            var notified = false
            val observer = { notified = true }
            LiteOnlineUpdates.observe(observer)
            try {
                Thread { LiteOnlineUpdates.refreshUploaded(app) }.apply { start(); join() }
                val deadline = System.nanoTime() + 5_000_000_000L
                while (!notified && System.nanoTime() < deadline) {
                    shadowOf(Looper.getMainLooper()).idle()
                    Thread.sleep(5)
                }
                assertTrue("refresh delivered to control center", notified)
            } finally {
                LiteOnlineUpdates.removeObserver(observer)
            }
        }
        refreshFromPhoneThread()
        assertTrue(LiteOnlineUpdates.ready)
        assertEquals(LiteOnlineUpdates.State.Ready, LiteOnlineUpdates.state)
        assertTrue(staged.delete())
        refreshFromPhoneThread()
        assertFalse(LiteOnlineUpdates.ready)
        assertEquals(LiteOnlineUpdates.State.Idle, LiteOnlineUpdates.state)
    }
}
