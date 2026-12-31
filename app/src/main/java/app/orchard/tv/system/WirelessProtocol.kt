package app.orchard.tv.system

/** Shared wire format. The client cannot send a host, package name or shell command. */
internal object WirelessProtocol {
    const val PACKAGE = "app.halotv.pairing"
    const val SERVICE = "$PACKAGE.PairingService"
    const val PAIR = 1
    const val CONNECT = 2
    const val APPLY = 3
    const val CLOSE = 4
    const val STANDARD = "app.halotv.launcher"
    const val LITE = "$STANDARD.lite"
    fun validCode(code: String) = code.length == 6 && code.all { it in '0'..'9' }
    fun operation(name: String, pkg: String, uid: Int, enable: Boolean, guardList: String?): String? {
        require(uid >= 0 && (pkg == STANDARD || pkg == LITE))
        val user = uid / 100000
        val mode = if (enable) "allow" else "ignore"
        if (pkg == LITE && name in listOf("Usage", "Notifications", "Overlay")) return null
        return when (name) {
            "HomeGuard" -> LocalGuardRegistration.command(pkg, user, enable, guardList)
            "Brightness" -> "shell:appops set --user $user $pkg WRITE_SETTINGS $mode"
            "Usage" -> "shell:appops set --user $user $pkg GET_USAGE_STATS $mode"
            "Overlay" -> "shell:appops set --user $user $pkg SYSTEM_ALERT_WINDOW $mode"
            "Notifications" -> {
                val command = if (enable) "allow_listener" else "disallow_listener"
                "shell:cmd notification $command $pkg/app.orchard.tv.guard.RevivalListener $user"
            }
            "AutoStart" -> "shell:appops set --user $user $pkg android:auto_start $mode"
            "AssociatedStart" -> "shell:appops set --user $user $pkg android:assoc_start $mode"
            "Battery" -> {
                require(user == 0)
                "shell:dumpsys deviceidle whitelist ${if (enable) "+" else "-"}$pkg"
            }
            else -> null
        }
    }
}
