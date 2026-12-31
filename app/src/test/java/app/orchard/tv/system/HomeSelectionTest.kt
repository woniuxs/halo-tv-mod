package app.orchard.tv.system

import android.app.role.RoleManager
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.ResolveInfo
import app.orchard.tv.BuildConfig
import app.orchard.tv.R
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class HomeSelectionTest {
    private val app = RuntimeEnvironment.getApplication()

    @Test fun roleGrantDoesNotOverrideTheActualLauncher() {
        val manager = shadowOf(app.getSystemService(RoleManager::class.java))
        manager.addAvailableRole(RoleManager.ROLE_HOME)
        manager.addHeldRole(RoleManager.ROLE_HOME)
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val info = ActivityInfo().apply {
            packageName = "com.vendor.launcher"
            name = "com.vendor.launcher.MainActivity"
            exported = true
            applicationInfo = ApplicationInfo().apply {
                packageName = "com.vendor.launcher"
                flags = ApplicationInfo.FLAG_SYSTEM
            }
        }
        val pm = shadowOf(app.packageManager)
        pm.addOrUpdateActivity(info)
        pm.addResolveInfoForIntent(intent, ResolveInfo().apply {
            activityInfo = info
            isDefault = true
            priority = 99
        })
        val state = HomeSelection.read(app)
        assertEquals(false, state.home)
        assertFalse(state.canRequest)
        if (BuildConfig.HALO_EDITION == "standard") {
            assertEquals(true, state.role)
            assertEquals(R.string.home_redirected, state.label())
            assertEquals(R.string.home_redirected_hint, state.hint(0))
        } else {
            assertNull(state.role)
            assertFalse(state.redirected)
        }
    }

    @Test fun noRequestForGuardOrAlreadyGrantedOrEffectiveHome() {
        val roles = shadowOf(app.getSystemService(RoleManager::class.java))
        roles.addAvailableRole(RoleManager.ROLE_HOME)
        assertEquals(BuildConfig.HALO_EDITION == "standard", HomeSelection.read(app).copy(home = false).canRequest)
        for (role in listOf(true, false, null)) {
            val chosen = HomeSelection.State(true, role)
            assertFalse(chosen.canRequest)
            assertEquals(R.string.halo_setup_home_selected, chosen.label())
        }
        assertTrue(HomeSelection.State(null, false).canRequest)
        assertFalse(HomeSelection.State(null, null).canRequest)
    }

    @Test fun chooserOrUnavailableResolutionCannotBeReportedAsSuccessOrRedirect() {
        val pending = HomeSelection.State(null, true)
        assertEquals(R.string.home_unverified, pending.label())
        assertFalse(pending.canRequest)
        assertFalse(pending.redirected)
        assertEquals(R.string.halo_setup_cannot_confirm, HomeSelection.State(null, null).label())
        assertEquals(R.string.halo_setup_home_other, HomeSelection.State(false, false).label())
    }

    @Test @Config(sdk = [23, 28])
    fun noRoleApiOnOlderReleasesAndNoSelectionForGuard() {
        val state = HomeSelection.read(app)
        assertNull(state.role)
        assertFalse(state.canRequest)
        var calls = 0
        HomeSelection.choose(app) { calls++ }
        assertEquals(if (BuildConfig.HALO_EDITION == "guard") 0 else 1, calls)
    }
}
