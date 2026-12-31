package app.orchard.tv.system

import android.view.InputDevice
import android.view.KeyEvent

/** Classify each event rather than the whole device (some remotes are also keyboards). */
internal object TvInputSafety {
    fun controller(event: KeyEvent): Boolean =
        (event.source and InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD ||
            (event.source and InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK ||
            KeyEvent.isGamepadButton(event.keyCode)

    // Only in the launcher window. Leave D-pad, A/B and normal TV remote keys alone.
    fun ignoreInHome(event: KeyEvent): Boolean = when (event.keyCode) {
        KeyEvent.KEYCODE_UNKNOWN, KeyEvent.KEYCODE_POWER, KeyEvent.KEYCODE_TV_POWER,
        KeyEvent.KEYCODE_SLEEP, KeyEvent.KEYCODE_WAKEUP, KeyEvent.KEYCODE_SOFT_SLEEP -> controller(event)
        else -> false
    }
}

internal object CastReceiver {
    // No generic "cast": avoid matching e.g. BroadcastActivity, podcasts and regular Home.
    private val tokens = listOf("miracast", "airplay", "dlna", "wifidisplay", "wirelessdisplay",
        "screenmirror", "screencast", "castreceiver", "castplayer", "castservice", "multiscreen")
    private fun matches(name: String) = tokens.any { name.contains(it, ignoreCase = true) }

    fun receiverPackage(pkg: String) = pkg == "com.google.android.apps.mediashell" ||
        pkg.startsWith("com.hpplay.") || matches(pkg)

    fun window(pkg: String, cls: String) = receiverPackage(pkg) || matches(cls)
}

/** #194: Android 14 TCL passthrough service uses physical port IDs. Its CEC children
 * and targetSourceId do not reliably switch ports. Never infer the port from its label. */
internal object TclPassthrough {
    private val physical = Regex("com[.]tcl[.]tvinput/[.]TvPassThroughService/HW[0-9]+")
    @android.annotation.TargetApi(21)
    fun route(id: String, hdmi: Boolean, sdk: Int): android.content.Intent? {
        if (!hdmi || sdk != 34 || !physical.matches(id)) return null
        val uri = android.media.tv.TvContract.buildChannelUriForPassthroughInput(id)
        return android.content.Intent(android.content.Intent.ACTION_VIEW)
            .setDataAndType(uri, android.media.tv.TvContract.Channels.CONTENT_ITEM_TYPE)
    }
}
