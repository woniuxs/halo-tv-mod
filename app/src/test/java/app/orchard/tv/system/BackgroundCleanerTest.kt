package app.orchard.tv.system

import android.app.ActivityManager
import android.app.ActivityManager.RunningAppProcessInfo
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.junit.Test

class BackgroundCleanerTest {
    private fun app(name: String, uid: Int = 10080, system: Boolean = false) =
        BackgroundCleaner.Candidate(name, uid, system)

    @Test fun limitedProcessVisibilityNeverFallsBackToInstalledApps() {
        assertEquals(emptySet<String>(), BackgroundCleaner.cached(emptyMap(),setOf("video"),33))
        val ranks = mapOf("video" to 400, "music" to 125, "other" to 499, "dead" to 1000)
        assertEquals(setOf("video"), BackgroundCleaner.cached(ranks,ranks.keys - "other",33))
        assertEquals(emptySet<String>(), BackgroundCleaner.cached(ranks,ranks.keys,34))
    }

    @Test fun networkHelpersInputServicesForegroundAndSharedUidAreNeverTargets() {
        assertEquals(listOf("cached"), BackgroundCleaner.select(
            listOf(app("vpn"), app("keyboard"), app("reader"), app("player"),
                app("system", system = true), app("halo-helper", 10070), app("cached"), app("cached")),
            "halo", 10070, setOf("vpn", "keyboard", "reader"), setOf("player")))
    }

    @Test fun observedActiveProcessWinsOverCachedProcessInSamePackage() {
        assertEquals(emptyList<String>(), BackgroundCleaner.select(listOf(app("player")),
            "halo", 10070, emptySet(), setOf("player")))
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class ManualCleanupTest {
    private fun task(name: String, id: Int, rank: Int) = RunningAppProcessInfo().apply {
        pid = id + 10
        uid = id
        pkgList = arrayOf(name)
        importance = rank
    }

    @Test fun onlyManualFullEditionIncludesUnreportedAppsAndAlwaysExcludesProtectedUids() {
        val list = listOf("tv", "editor", "cached", "music", "com.hpplay.tv", "shared", "foreign",
            "input", "app.halotv.launcher.lite", "system", "reader", "vpn", "sibling", "service")
        val apps = list.mapIndexed { index, pkg ->
            val uid = when (pkg) {
                "sibling" -> 10005
                "foreign" -> 110006
                else -> 10000 + index
            }
            BackgroundCleaner.Candidate(pkg, uid, pkg == "system")
        }
        val processes = listOf(task("music",10003,400), task("music",10003,125),
            task("cached",10002,400), task("service",10013,300))
        fun targets(full: Boolean) = BackgroundCleaner.manualTargets(apps, processes, "tv", 10000,
            setOf("input","reader","vpn"), full)
        assertEquals(listOf("editor", "cached"), targets(true))
        assertEquals(listOf("cached"), targets(false))
    }

    @Test fun onlyExplicitLegacyRequestTriesUserPackageWhenThereAreNoCards() {
        val app = RuntimeEnvironment.getApplication()
        val pm = app.packageManager
        val am = app.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val name = "example.background.video"
        shadowOf(pm).installPackage(PackageInfo().apply {
            packageName = name
            applicationInfo = ApplicationInfo().apply {
                packageName = name
                uid = app.applicationInfo.uid / 100000 * 100000 + 17823
                flags = 0
                enabled = true
            }
        })
        shadowOf(am).setProcesses(emptyList())
        assertTrue(BackgroundCleaner.snapshot(app,setOf(name),setOf(name)).safe.isEmpty())
        assertEquals(0, BackgroundCleaner.request(app, setOf(name)) { true })
        assertEquals(0, BackgroundCleaner.tryClean(app, false) { true }.requested)
        val done = BackgroundCleaner.tryClean(app, true) { true }
        assertEquals(BackgroundCleaner.Outcome.Sent, done.outcome)
        assertTrue(done.requested >= 1)
        assertFalse(shadowOf(am).isPackageForceStopped(name))
        assertEquals(0, BackgroundCleaner.tryClean(app,true) { false }.requested)
    }

    @Test fun activeAudioIsProtectedAndDoesNotLeaveTheCleanerBusy() {
        val app = RuntimeEnvironment.getApplication()
        val audio = shadowOf(app.getSystemService(Context.AUDIO_SERVICE) as android.media.AudioManager)
        audio.setIsMusicActive(true)
        try {
            val result = BackgroundCleaner.tryClean(app, true) { true }
            assertEquals(BackgroundCleaner.Outcome.Protected, result.outcome)
            assertEquals(0, result.requested)
        } finally {
            audio.setIsMusicActive(false)
        }
        assertNotEquals(BackgroundCleaner.Outcome.Busy, BackgroundCleaner.tryClean(app, false) { true }.outcome)
    }

    @Test @Config(sdk = [34]) fun restrictedSystemReturnsBeforeLookingUpPackages() {
        val result = BackgroundCleaner.tryClean(RuntimeEnvironment.getApplication(), true) { true }
        assertEquals(BackgroundCleaner.Outcome.Unsupported, result.outcome)
        assertEquals(0, result.requested)
    }
}
