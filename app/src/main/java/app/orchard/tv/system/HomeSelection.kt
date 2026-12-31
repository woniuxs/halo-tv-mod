package app.orchard.tv.system

import android.app.Activity
import android.app.role.RoleManager
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.os.Build
import android.provider.Settings
import app.orchard.tv.BuildConfig
import app.orchard.tv.R
import app.orchard.tv.ui.components.TvSheet

/** The recorded role and what Android will actually launch can disagree on a TV.
 * Only used on explicit setup/diagnostic screens. Never ask RoleManager in the key path. */
internal object HomeSelection {
    const val REQUEST = 811

    data class State(val home: Boolean?, val role: Boolean?) {
        val redirected get() = role == true && home == false
        val uncertain get() = role == true && home == null
        val canRequest get() = role == false && home != true
        fun label() = when {
            redirected -> R.string.home_redirected
            uncertain -> R.string.home_unverified
            else -> GuardSetupHelp.homeLabel(home)
        }
        fun hint(normal: Int) = when {
            redirected -> R.string.home_redirected_hint
            uncertain -> R.string.home_unverified_hint
            else -> normal
        }
    }

    private fun eligible(context: Context) = BuildConfig.HALO_EDITION != "guard" &&
        !context.packageName.endsWith(".nohome")

    fun read(context: Context) = State(GuardSetupHelp.defaultHome(context),
        if (eligible(context) && Build.VERSION.SDK_INT >= 29) Roles.held(context) else null)

    // Keep the API 29 types out of the path loaded on pre-Lollipop Lite devices.
    @android.annotation.TargetApi(29)
    private object Roles {
        private fun available(context: Context) = context.getSystemService(RoleManager::class.java)
            ?.takeIf { it.isRoleAvailable(RoleManager.ROLE_HOME) }

        fun held(context: Context) = runCatching {
            available(context)?.isRoleHeld(RoleManager.ROLE_HOME)
        }.getOrNull()

        @Suppress("DEPRECATION")
        fun request(host: Activity): Boolean = runCatching {
            val manager = available(host) ?: return false
            if (manager.isRoleHeld(RoleManager.ROLE_HOME)) return false
            // The permission controller identifies its caller from the activity result token.
            // Starting this in NEW_TASK can display an empty page or immediately cancel.
            host.startActivityForResult(manager.createRequestRoleIntent(RoleManager.ROLE_HOME), REQUEST)
            true
        }.getOrDefault(false)
    }

    private fun host(context: Context): Activity? {
        var current = context
        while (current is ContextWrapper) {
            if (current is Activity) return current.takeUnless { it.isFinishing }
            val next = current.baseContext ?: return null
            if (next === current) break
            current = next
        }
        return null
    }

    /** Called after the parent's gate. The ordinary system list remains available even
     * if the role request opened successfully but was rejected or cancelled by the TV. */
    fun choose(context: Context, openList: () -> Unit) {
        if (!eligible(context)) return
        val activity = host(context) ?: return openList()
        val state = read(activity)
        val actions = mutableListOf<Pair<String, () -> Unit>>()
        if (Build.VERSION.SDK_INT >= 29 && state.canRequest) {
            actions += activity.getString(R.string.home_request) to {
                if (!activity.isFinishing && !Roles.request(activity)) openList()
            }
        }
        actions += activity.getString(R.string.home_system_list) to openList
        // Some TV firmwares ship an empty HOME_SETTINGS page, but expose
        // a working default-apps list. Only offer a verifiable system handler.
        if (Build.VERSION.SDK_INT >= 24 && state.home != true) {
            val defaults = GuardSetupHelp.verifiedSettingsActivity(activity,
                Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS))
            if (defaults != null && defaults.component != GuardSetupHelp.verifiedSettingsActivity(
                    activity, Intent(Settings.ACTION_HOME_SETTINGS))?.component) {
                actions += activity.getString(R.string.home_default_apps) to {
                    if (runCatching { activity.startActivity(defaults) }.isFailure) openList()
                }
            }
        }
        if (state.redirected || state.uncertain) {
            actions += activity.getString(R.string.cc_setup_guard_where) to {
                val intent = GuardSetupHelp.settingsPage(activity, Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                if (intent == null || runCatching { activity.startActivity(intent) }.isFailure) {
                    GuardSetupHelp.showUnavailable(activity, R.string.guide_access, R.string.cc_setup_guard_where)
                }
            }
        }
        if (actions.size == 1) {
            // Preserve the old confirmation on TVs with only one settings route.
            if (BuildConfig.HALO_EDITION == "standard") GuardSetupHelp.confirmSettings(
                activity, R.string.cc_setup_home, R.string.local_home_hint, R.drawable.ph_house, openList)
            else openList()
            return
        }
        TvSheet(activity).choices(activity.getString(R.string.cc_setup_home), actions,
            activity.getString(state.hint(R.string.home_actions_hint)))
    }
}
