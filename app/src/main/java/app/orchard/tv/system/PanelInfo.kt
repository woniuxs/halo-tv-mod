package app.orchard.tv.system

internal object PanelInfo {
    // Diagnostics only. A physical panel size does not establish a usable 4K UI plane (#171).
    internal fun panelHint(): String? =
        panelDimensions(systemProperty("vendor.display-size"))
            ?: panelDimensions(systemProperty("ro.odm.tcl.panel_resolution"))

    internal fun panelDimensions(value: String?): String? {
        val size = value?.trim()?.takeIf { it.length in 7..11 } ?: return null
        val match = Regex("""([0-9]{3,5})[xX×]([0-9]{3,5})""").matchEntire(size) ?: return null
        val w = match.groupValues[1].toInt()
        val h = match.groupValues[2].toInt()
        return ("${w}x$h").takeIf { w in 240..16384 && h in 240..16384 }
    }

    private fun systemProperty(key: String): String? = runCatching {
        Class.forName("android.os.SystemProperties").getMethod("get", String::class.java).invoke(null, key) as String
    }.getOrNull()
}
