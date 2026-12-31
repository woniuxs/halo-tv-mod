package app.orchard.tv.system

import android.content.ComponentName
import android.provider.Settings

/** One foreground ADB operation on our own declared Guard, in the calling Android user. */
internal object LocalGuardRegistration {
    fun component(pkg: String): ComponentName = when (pkg) {
        "app.halotv.launcher" -> ComponentName(pkg, "app.orchard.tv.guard.HomeGuardService")
        "app.halotv.launcher.lite" -> ComponentName(pkg, "app.orchard.tv.lite.LiteHomeGuard")
        else -> throw IllegalArgumentException("Unknown HaloTV edition")
    }

    fun command(pkg: String, user: Int, enable: Boolean, snapshot: String?): String? {
        require(user >= 0)
        val own = component(pkg)
        val name = own.flattenToString()
        val listKey = Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        val masterKey = Settings.Secure.ACCESSIBILITY_ENABLED
        val read = "settings --user $user get secure"
        val write = "settings --user $user put secure"

        // Treat the system list as data. Preserve other services, their order and their spelling.
        val emptySnapshot = snapshot.isNullOrEmpty() || snapshot == "null" || snapshot == "[]"
        val entries = if (emptySnapshot) emptyList() else snapshot.orEmpty().split(':').filter { it.isNotEmpty() }
        if (entries.any { !validEntry.matches(it) }) return null
        val others = entries.filterNot { ComponentName.unflattenFromString(it) == own }
        val listed = others.size != entries.size
        val commands = mutableListOf<String>()
        if (enable && others.isNotEmpty()) {
            // An explicitly disabled master with dormant peers requires the TV's system UI.
            commands += "[ \"\$($read $masterKey)\" = 1 ] || exit 1"
        }
        commands += "current=\$($read $listKey) || exit 1"
        commands += if (emptySnapshot)
            "case \"\$current\" in null|'[]'|'') ;; *) exit 1 ;; esac"
        else "[ \"\$current\" = '$snapshot' ] || exit 1"
        if (listed != enable) {
            val next = if (enable) entries + name else others
            commands += "$write $listKey '${next.joinToString(":")}' || exit 1"
        }
        if (enable) {
            // The framework normally updates the master itself. Only switch it on if our
            // registration is still present and it is the only service that would be woken.
            commands += "current=\$($read $listKey) || exit 1"
            commands += "case \":\$current:\" in *':$name:'*) ;; *) exit 1 ;; esac"
            commands += "master=\$($read $masterKey) || exit 1"
            commands += "case \"\$master\" in 1) ;; 0|null|'') [ \"\$current\" = '$name' ] && $write $masterKey 1 ;; esac"
        }
        // Snapshot and replacement must fit the legacy ADB OPEN payload including its NUL.
        val request = "shell:" + commands.joinToString("\n")
        return request.takeIf { it.toByteArray(Charsets.UTF_8).size < 4096 }
    }

    // Android component names may contain an inner-class '$'. Single quotes, control
    // characters, whitespace and shell syntax are not component data.
    private val validEntry = Regex("""[\p{L}\p{N}_.]+/[\p{L}\p{N}_.$\-]+""")
}
