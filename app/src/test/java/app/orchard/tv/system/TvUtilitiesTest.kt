package app.orchard.tv.system

import android.content.Intent
import android.os.Environment
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class TvUtilitiesTest {
    @Test fun openingPowerOnlyRequestsTheSystemDialogOnce() {
        assertFalse(TvUtilities.showPowerMenu(null))
        val service = object : android.accessibilityservice.AccessibilityService() {
            override fun onAccessibilityEvent(event: android.view.accessibility.AccessibilityEvent?) = Unit
            override fun onInterrupt() = Unit
        }
        val history = org.robolectric.Shadows.shadowOf(service).globalActionsPerformed
        assertTrue(history.isEmpty())
        assertTrue(TvUtilities.showPowerMenu(service))
        assertEquals(listOf(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_POWER_DIALOG), history)
        assertNull(org.robolectric.Shadows.shadowOf(RuntimeEnvironment.getApplication()).nextStartedActivity)
    }

    @Test fun recoveryFiltersServicesInternalScreensHomeAndPermissionProtectedApps(){
        val c=RuntimeEnvironment.getApplication()
        val r=android.content.pm.ResolveInfo()
        assertNull(AppRecovery.candidate(c,r))
        r.filter=android.content.IntentFilter(Intent.ACTION_MAIN)
        val a=android.content.pm.ActivityInfo().apply{
            name="test.tv.Player";packageName="test.tv";enabled=true;exported=true
            applicationInfo=android.content.pm.ApplicationInfo().apply{ enabled=true;flags=0 }
        }
        r.activityInfo=a
        assertNotNull(AppRecovery.candidate(c,r))
        a.applicationInfo.flags=android.content.pm.ApplicationInfo.FLAG_SYSTEM
        assertNull(AppRecovery.candidate(c,r))
        r.filter.addCategory(Intent.CATEGORY_LAUNCHER)
        assertNotNull(AppRecovery.candidate(c,r))
        a.exported=false
        assertNull(AppRecovery.candidate(c,r))
        a.exported=true;a.enabled=false
        assertNull(AppRecovery.candidate(c,r))
        a.enabled=true;a.permission="test.tv.INTERNAL"
        assertNull(AppRecovery.candidate(c,r))
        a.permission=null;r.filter.addCategory(Intent.CATEGORY_HOME)
        assertNull(AppRecovery.candidate(c,r))
    }

    @Test fun acceptOnlyReadablePhysicalMediaAndRefreshOnPlugEjectAndRemoval() {
        val filter = TvUtilities.mediaFilter()
        assertTrue(filter.hasDataScheme("file"))
        for (action in listOf(Intent.ACTION_MEDIA_MOUNTED, Intent.ACTION_MEDIA_UNMOUNTED,
            Intent.ACTION_MEDIA_EJECT, Intent.ACTION_MEDIA_REMOVED, Intent.ACTION_MEDIA_BAD_REMOVAL))
            assertTrue(filter.hasAction(action))
        assertTrue(TvUtilities.readable(true, false, Environment.MEDIA_MOUNTED))
        assertTrue(TvUtilities.readable(true, false, Environment.MEDIA_MOUNTED_READ_ONLY))
        assertFalse(TvUtilities.readable(true, false, Environment.MEDIA_UNMOUNTED))
        assertFalse(TvUtilities.readable(true, true, Environment.MEDIA_MOUNTED))
        assertFalse(TvUtilities.readable(false, false, Environment.MEDIA_MOUNTED))
    }
}
