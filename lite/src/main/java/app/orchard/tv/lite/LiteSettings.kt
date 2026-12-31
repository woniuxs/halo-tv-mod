package app.orchard.tv.lite

import android.content.Context
import android.content.SharedPreferences
import android.os.SystemClock

/** Storage keys shared with the phone manager and the full editions. */
enum class FocusStyle(val key: String) {
    Standard("standard"), HighContrast("high_contrast"), LiquidSlide("liquid_slide"), Magic("magic");

    companion object {
        fun of(key: String?) = entries.firstOrNull { it.key == key } ?: Magic
    }
}

/** 24- or 12-hour time, or as the TV is set; the full app's ClockHours (issues #1324 #1044). */
enum class ClockHours(val key: String) {
    System("system"), H24("24"), H12("12");

    companion object {
        fun of(key: String?) = values().firstOrNull { it.key == key } ?: System
    }
}

enum class DesktopShortcut(val key: String, val label: Int, val glyph: Glyph) {
    Input("input", R.string.cc_inputs, Glyph.HaloSignalSource),
    Network("network", R.string.cc_network, Glyph.HaloNetwork),
    Clean("clean", R.string.home_clean_background, Glyph.HaloClearBackground),
    Power("power", R.string.halo_power, Glyph.HaloPower),
    Wallpaper("wallpaper", R.string.lite_shuffle_wallpaper, Glyph.HaloChangeWallpaper),
    PhoneSettings("phone_settings", R.string.settings_phone, Glyph.HaloScanSettings),
    Gift("holiday_gift", R.string.holiday_gifts, Glyph.HaloGift);

    companion object {
        // A campaign is a temporary action, never a saved or user-selectable slot.
        val configurable = entries.filter { it != Gift }
        const val MAX = 3
        fun decode(saved: String?): List<DesktopShortcut> = saved.orEmpty().split(',')
            .mapNotNull { key -> configurable.firstOrNull { it.key == key } }.distinct().take(MAX)
    }
}

/**
 * Lite's preferences, under the full app's names and defaults (settings/AerialSettings.kt), so the
 * two read alike and the phone page's settings mean the same. Main thread only.
 */
object LiteSettings {
    private const val PREFS = "settings"
    const val DEFAULT_CLOCK_SIZE_MODE = 1
    private lateinit var prefs: SharedPreferences

    private var chosenFocusStyle = FocusStyle.Magic
    /** As chosen; always the white frame in Elders mode (Kids), as in the full app. */
    val focusStyle: FocusStyle get() = if (Kids.active && Kids.kind == KidsKind.Elders) FocusStyle.HighContrast else chosenFocusStyle
    var homeLayout = 0; private set
    val oneRowHome get() = homeLayout != 2
    val peekNextRow get() = homeLayout == 1
    /** Apps a row on Home and in folders, as the full app's: four, five or six. */
    private var chosenColumns = 6
    val homeColumns: Int get() = if (Kids.active) Kids.desktop.columns(Kids.elderHome) else chosenColumns.coerceAtMost(HOME_COLUMNS.last)
    val homeDockSize: Int get() = if (Kids.active) 2 else dockSize
    val homeAppearanceLocked: Boolean get() = homeLocked || (Kids.elderHome && Kids.desktop.locked)
    var plateStyle = 0; private set
    val homePlate get() = plateStyle != 2
    var iconShape = 0; private set
    var dockWaveEnabled = true; private set
    var dockSize = DockSize.DEFAULT; private set
    private var chosenNameStyle = 2
    /** As chosen; every name in Elders mode. */
    val appNameStyle: Int get() = if (Kids.active) 2 else chosenNameStyle
    val showAllNames: Boolean get() = appNameStyle == 1
    val largeAppTitle: Boolean get() = appNameStyle == 2
    /** 0 left, 2 center, 3 compact status bar. Legacy 1 migrates to left. */
    var clockPosition = 0; private set
    /** Guard's default / large / extra large clock sizes. */
    var clockLight = false; private set
    var clockSizeMode = DEFAULT_CLOCK_SIZE_MODE; private set
    /** White, dark gray, black, or sampled from the wallpaper. */
    var desktopTextColor = DesktopText.AUTO; private set
    var desktopShortcuts: List<DesktopShortcut> = emptyList(); private set
    const val settingsIconPosition = 1
    /** 0 always visible, 1 fade after five seconds, 2 hidden except a brief explicit wake. */
    var settingsIconVisibility = 0; private set
    var largeClock = true; private set
    internal var deviceCapacityDisplay = DeviceCapacityDisplay.Compact; private set
    val showDeviceCapacity get() = deviceCapacityDisplay != DeviceCapacityDisplay.Off
    var showHomeNetworkSpeed = true; private set
    var clockHours = ClockHours.System; private set
    /** No app menus on Home or in folders, as the full app's homeLocked (issues #717 #1013 #1106). */
    var homeLocked = false; private set
    /** How often "My Photos, in turn" moves on, in minutes; the full app's photoMinutes (#1314). */
    var photoMinutes = DAY_MINUTES; private set
    const val DAY_MINUTES = 1440
    val PHOTO_MINUTES = listOf(DAY_MINUTES, 60, 15, 5, 1)
    var showHomeGreeting = true; private set
    var showHomeAvatar = true; private set
    var useCustomGreeting = false; private set
    var customGreeting = ""; private set
    var showHomeTime = true; private set
    var showHomeDate = true; private set
    var flipClock24Hour = true; private set
    var flipFollows = true; private set
    fun followDesktopClock() { flipFollows = true; put { remove("flip_clock_24_hour") } }
    var flipClockSeconds = false; private set
    var flipClockDimText = false; private set
    var flipClockMagic = false; private set
    var magicFollowShape = false; private set
    val magicShape get() = if (magicFollowShape) iconShape else 1
    var builtinWeather = false; private set
    var showWeather = true; private set
    var simpleWeather = false; private set
    internal val weatherDisplay get() = WeatherDisplay.from(showWeather, simpleWeather)
    var showLunarDate = false; private set
    var saverSound = false; private set
    var screensaverClock = true; private set
    var screensaverCaption = true; private set
    var backStartsScreensaver = true; private set
    var uiSounds = UiSounds.Crystal; private set
    var screensaverMinutes = 5; private set
    var bootApp: String? = null; private set

    const val NEVER = 0
    val HOME_COLUMNS get() = DockSize.columns(iconShape)
    /** The full app's choices. */
    val screensaverChoices = listOf(2, 5, 10, 20, NEVER)

    var pinSet = false; private set
    var pinArrows = false; private set
    private var unlockedUntil = 0L
    private const val UNLOCK_MS = 10 * 60 * 1000L

    fun init(context: Context) {
        if (::prefs.isInitialized) return
        prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        FirstInstallDefaults.seed(context.applicationContext, lite = true)
        ParentPin.init(context)
        chosenFocusStyle = FocusStyle.of(prefs.getString("focus_style", null))
        // Legacy dual-row layouts now preview the next row. Preserve an explicit single row.
        // Older releases interpreted a saved false as preview. Only an explicit new choice opts into two rows.
        homeLayout = when {
            prefs.getBoolean("two_row_home", false) -> 2
            !prefs.getBoolean("one_row_home", true) || prefs.getBoolean("peek_next_row", false) -> 1
            else -> 0
        }
        chosenColumns = prefs.getInt("home_columns", 6).takeIf { it in DockSize.HOME_COLUMNS } ?: 6
        iconShape = DockSize.normalizeShape(prefs.getInt("icon_shape", 0))
        dockWaveEnabled = prefs.getBoolean("dock_wave", true)
        dockSize = DockSize.normalize(prefs.getInt("dock_size", DockSize.DEFAULT))
        // Existing Lite televisions keep their original frost/off choice.
        val legacyPlate = if (prefs.getBoolean("home_plate", true)) 0 else 2
        plateStyle = prefs.getInt("plate_style", legacyPlate).takeIf { it in 0..2 } ?: legacyPlate
        chosenNameStyle = prefs.getInt("app_name_style", when {
            prefs.getBoolean("show_all_names", false) -> 1
            // Legacy false only means not all labels. Preserve an explicit style above.
            else -> 2
        }).takeIf { it in 0..2 } ?: 2
        desktopShortcuts = DesktopShortcut.decode(prefs.getString("desktop_shortcuts", null))
        if (prefs.contains("settings_icon_position")) prefs.edit().remove("settings_icon_position").apply()
        settingsIconVisibility = prefs.getInt("settings_icon_visibility", 1).coerceIn(0, 2)
        val legacyClockRight = prefs.getBoolean("clock_right", false)
        val storedClockPosition = prefs.getInt("clock_position",
            prefs.getInt("halo_clock_position", if (legacyClockRight) 1 else 0))
        clockPosition = if (storedClockPosition == 2 || storedClockPosition == 3) storedClockPosition else 0
        if (storedClockPosition != clockPosition || legacyClockRight || !prefs.contains("clock_position")) {
            put { putInt("clock_position", clockPosition); putBoolean("clock_right", false) }
        }
        desktopTextColor = prefs.getInt("clock_text_color", prefs.getInt("halo_text_color", DesktopText.AUTO)).coerceIn(0, DesktopText.AUTO)
        clockLight = prefs.getBoolean("clock_light", false)
        clockSizeMode = when {
            prefs.contains("clock_size_mode_v2") -> prefs.getInt("clock_size_mode_v2", DEFAULT_CLOCK_SIZE_MODE).coerceIn(0, 2)
            prefs.contains("clock_size_mode") || prefs.contains("large_clock") ->
                (prefs.getInt("clock_size_mode", if (prefs.getBoolean("large_clock", true)) 1 else 0) - 1).coerceIn(0, 1)
            else -> DEFAULT_CLOCK_SIZE_MODE
        }
        largeClock = true
        deviceCapacityDisplay = DeviceCapacityDisplay.fromPreferences(
            prefs.getInt("device_capacity_position", -1),
            prefs.getBoolean("show_device_capacity", true),
        )
        showHomeNetworkSpeed = prefs.getBoolean("show_home_network_speed", true)
        clockHours = ClockHours.of(prefs.getString("clock_hours", null))
        homeLocked = prefs.getBoolean("home_locked", false)
        photoMinutes = prefs.getInt("photo_minutes", DAY_MINUTES).takeIf { it == -1 || it in 1..10080 } ?: DAY_MINUTES
        showHomeGreeting = prefs.getBoolean("show_home_greeting", true)
        showHomeAvatar = prefs.getBoolean("show_home_avatar", true)
        customGreeting = homeGreetingText(prefs.getString("custom_greeting", "").orEmpty())
        useCustomGreeting = customGreeting.isNotEmpty() && prefs.getBoolean("use_custom_greeting", false)
        showHomeTime = prefs.getBoolean("show_home_time", true)
        showHomeDate = prefs.getBoolean("show_home_date", true)
        flipFollows = !prefs.contains("flip_clock_24_hour")
        flipClock24Hour = prefs.getBoolean("flip_clock_24_hour", true)
        flipClockSeconds = prefs.getBoolean("flip_clock_seconds", false)
        flipClockDimText = prefs.getBoolean("flip_clock_dim_text", false)
        flipClockMagic = prefs.getBoolean("flip_clock_magic", false)
        showWeather = prefs.getBoolean("show_weather", true)
        magicFollowShape = prefs.getBoolean("magic_follow_shape", false)
        builtinWeather = FirstInstallDefaults.builtInWeather(context, lite = true)
        simpleWeather = prefs.getBoolean("simple_weather", false)
        showLunarDate = prefs.getBoolean("show_lunar_date", true)
        saverSound = prefs.getBoolean("saver_sound", false)
        screensaverClock = prefs.getBoolean("screensaver_clock", true)
        screensaverCaption = prefs.getBoolean("screensaver_caption", true)
        backStartsScreensaver = prefs.getBoolean("back_starts_screensaver", true)
        // As the full app: the TV's own sounds where its key sound switch is on, else Aerial's.
        uiSounds = UiSounds.of(prefs.getString("ui_sounds_kind", null))
            ?: if (prefs.contains("ui_sounds") && !prefs.getBoolean("ui_sounds", true)) UiSounds.Off else UiSounds.Crystal

        if (prefs.contains("auto_clean_idle")) prefs.edit().remove("auto_clean_idle").apply()
        screensaverMinutes = prefs.getInt("screensaver_minutes", 5).takeIf { it in screensaverChoices } ?: 5
        bootApp = prefs.getString("boot_app", null)
        pinSet = prefs.contains("pin_hash")
        pinArrows = prefs.getBoolean("pin_arrows", false)
    }

    private fun put(block: SharedPreferences.Editor.() -> Unit) = prefs.edit(action = block)

    fun chooseFocusStyle(v: FocusStyle) { chosenFocusStyle = v; put { putString("focus_style", v.key) } }
    fun chooseOneRowHome(v: Boolean) { choosePeekNextRow(!v) }
    fun chooseHomeColumns(v: Int) { if (v in HOME_COLUMNS) { chosenColumns = v; put { putInt("home_columns", v) } } }

    fun choosePeekNextRow(on: Boolean) = chooseHomeLayout(if (on) 1 else 0)

    fun chooseHomeLayout(mode: Int) {
        if (mode !in 0..2) return
        homeLayout = mode
        put {
            putBoolean("one_row_home", true)
            putBoolean("peek_next_row", peekNextRow)
            putBoolean("two_row_home", !oneRowHome)
        }
    }
    fun chooseIconShape(value: Int) {
        if (value !in 0..2 || iconShape == value) return
        iconShape = value
        put { putInt("icon_shape", value) }
    }

    fun chooseDockWave(on: Boolean) {
        dockWaveEnabled = on
        put { putBoolean("dock_wave", on) }
    }
    fun chooseDockSize(v: Int) { if (DockSize.valid(v)) { dockSize = v; put { putInt("dock_size", v) } } }
    fun chooseHomePlate(v: Boolean) = choosePlateStyle(if (!v) 2 else if (homePlate) plateStyle else 0)
    fun choosePlateStyle(v: Int) {
        if (v !in 0..2) return
        plateStyle = v
        put { putInt("plate_style", v); putBoolean("home_plate", v != 2) }
    }
    fun chooseShowAllNames(v: Boolean) = chooseAppNameStyle(if (v) 1 else 0)
    fun chooseAppNameStyle(style: Int) {
        if (style !in 0..2) return
        chosenNameStyle = style
        put { putInt("app_name_style", style); putBoolean("show_all_names", style == 1) }
    }
    fun chooseClockPosition(v: Int) {
        if (v !in 0..3 || v == 1) return
        clockPosition = v
        put { putInt("clock_position", clockPosition); putBoolean("clock_right", false) }
    }
    fun toggleShortcut(action: DesktopShortcut): Boolean {
        val chosen = desktopShortcuts
        if (action !in chosen && chosen.size >= DesktopShortcut.MAX) return false
        chooseDesktopShortcuts(if (action in chosen) chosen - action else chosen + action)
        return true
    }

    fun chooseDesktopShortcuts(actions: List<DesktopShortcut>) {
        desktopShortcuts = actions.filter { it != DesktopShortcut.Gift }.distinct().take(DesktopShortcut.MAX)
        put { putString("desktop_shortcuts", desktopShortcuts.joinToString(",") { it.key }) }
    }

    fun chooseSettingsIconVisibility(v: Int) { if (v in 0..2) { settingsIconVisibility = v; put { putInt("settings_icon_visibility", v) } } }
    fun chooseDesktopTextColor(v: Int) { if (v in 0..DesktopText.AUTO) { desktopTextColor = v; put { putInt("clock_text_color", v) } } }
    fun chooseClockLight(on: Boolean) {
        clockLight = on
        put { putBoolean("clock_light", on) }
    }

    fun chooseClockSizeMode(v: Int) { if (v in 0..2) { clockSizeMode = v; largeClock = true; put { putInt("clock_size_mode_v2", v); putBoolean("large_clock", true) } } }
    fun chooseShowDeviceCapacity(visible: Boolean) = chooseDeviceCapacityDisplay(deviceCapacityDisplay.withVisibility(visible))

    internal fun chooseDeviceCapacityDisplay(display: DeviceCapacityDisplay) {
        deviceCapacityDisplay = display
        put {
            putInt("device_capacity_position", display.position)
            putBoolean("show_device_capacity", showDeviceCapacity)
        }
    }
    fun chooseShowHomeNetworkSpeed(on: Boolean) {
        showHomeNetworkSpeed = on
        put { putBoolean("show_home_network_speed", on) }
    }
    fun chooseLargeClock(v: Boolean) { largeClock = v; put { putBoolean("large_clock", v) } }
    fun chooseShowLunarDate(v: Boolean) { showLunarDate = v; put { putBoolean("show_lunar_date", v) } }
    fun choosePhotoMinutes(v: Int) { if (v == -1 || v in 1..10080) { photoMinutes = v; put { putInt("photo_minutes", v) } } }
    fun notifyLockedDesktop(context: Context): Boolean {
        if (!homeAppearanceLocked) return false
        android.widget.Toast.makeText(context, R.string.desktop_locked_settings, android.widget.Toast.LENGTH_LONG).show()
        return true
    }

    fun chooseHomeLocked(v: Boolean) { homeLocked = v; put { putBoolean("home_locked", v) } }
    fun chooseClockHours(v: ClockHours) { clockHours = v; put { putString("clock_hours", v.key) } }
    fun chooseShowHomeGreeting(v: Boolean) {
        showHomeGreeting = v
        put { putBoolean("show_home_greeting", v) }
    }

    fun chooseShowHomeAvatar(v: Boolean) {
        showHomeAvatar = v
        put { putBoolean("show_home_avatar", v) }
    }

    fun chooseCustomGreeting(text: String) {
        customGreeting = homeGreetingText(text)
        useCustomGreeting = customGreeting.isNotEmpty()
        put {
            putBoolean("use_custom_greeting", useCustomGreeting)
            putString("custom_greeting", customGreeting)
        }
    }
    fun chooseShowHomeTime(v: Boolean) { showHomeTime = v; put { putBoolean("show_home_time", v) } }
    fun chooseShowHomeDate(v: Boolean) { showHomeDate = v; put { putBoolean("show_home_date", v) } }
    fun chooseFlipClock24Hour(v: Boolean) { flipFollows = false; flipClock24Hour = v; put { putBoolean("flip_clock_24_hour", v) } }
    fun chooseFlipClockSeconds(v: Boolean) { flipClockSeconds = v; put { putBoolean("flip_clock_seconds", v) } }
    fun chooseFlipClockDimText(v: Boolean) {
        flipClockDimText = v
        put { putBoolean("flip_clock_dim_text", v) }
    }
    fun chooseFlipClockMagic(v: Boolean) { flipClockMagic = v; put { putBoolean("flip_clock_magic", v) } }
    fun chooseMagicFollowShape(on: Boolean) {
        magicFollowShape = on
        put { putBoolean("magic_follow_shape", on) }
    }

    fun chooseBuiltinWeather(v: Boolean) { builtinWeather = v; put { putBoolean(FirstInstallDefaults.WEATHER, v) } }
    fun chooseShowWeather(v: Boolean) { showWeather = v; put { putBoolean("show_weather", v) } }
    fun chooseSimpleWeather(v: Boolean) { simpleWeather = v; put { putBoolean("simple_weather", v) } }
    internal fun chooseWeatherDisplay(display: WeatherDisplay) {
        showWeather = display != WeatherDisplay.Off
        if (showWeather) simpleWeather = display == WeatherDisplay.Simple
        put {
            putBoolean("show_weather", showWeather)
            putBoolean("simple_weather", simpleWeather)
        }
    }
    fun chooseSaverSound(on: Boolean) {
        saverSound = on
        put { putBoolean("saver_sound", on) }
    }

    fun chooseScreensaverClock(v: Boolean) { screensaverClock = v; put { putBoolean("screensaver_clock", v) } }

    fun chooseScreensaverCaption(v: Boolean) { screensaverCaption = v; put { putBoolean("screensaver_caption", v) } }
    fun chooseBackStartsScreensaver(v: Boolean) { backStartsScreensaver = v; put { putBoolean("back_starts_screensaver", v) } }
    fun chooseUiSounds(v: UiSounds) { uiSounds = v; put { putString("ui_sounds_kind", v.key) } }
    fun chooseScreensaverMinutes(v: Int) { if (v !in screensaverChoices) return; screensaverMinutes = v; put { putInt("screensaver_minutes", v) } }
    fun chooseBootApp(pkg: String?) { bootApp = pkg; put { putString("boot_app", pkg) } }

    /** Animations and the focused tile's shadow: with hardware acceleration, unless Effects says Lite. */
    fun full(hardware: Boolean): Boolean = hardware

    // ---- parental PIN (the full app's, issue #10) ----

    val locked: Boolean get() = pinSet && SystemClock.elapsedRealtime() > unlockedUntil

    internal fun unlockVerifiedPin() { unlockedUntil = SystemClock.elapsedRealtime() + UNLOCK_MS }

    fun relock() { unlockedUntil = 0L }

    /** Whether [pin] is the PIN, without unlocking anything: for Kids mode, as in the full app. */
    fun pinError(): Int = if (ParentPin.cooling(prefs)) R.string.pin_cooldown else R.string.pin_wrong

    fun pinMatches(pin: String, remote: Boolean = false): Boolean = ParentPin.matches(prefs, pin, remote)

    internal fun verifyPinAsync(pin: String, onResult: (Boolean) -> Unit) =
        ParentPin.verifyAsync(prefs, pin, onResult)

    /** Sets the PIN, digits or [arrows] (U, D, L, R), or turns it off with null. */
    fun choosePin(pin: String?, arrows: Boolean = false) {
        ParentPin.set(prefs, pin, arrows)
        publishPin()
    }

    internal fun choosePinAsync(pin: String?, arrows: Boolean = false, onResult: (Boolean) -> Unit) {
        ParentPin.setAsync(prefs, pin, arrows) { saved ->
            publishPin()
            onResult(saved)
        }
    }

    private fun publishPin() {
        pinSet = !prefs.getString("pin_hash", null).isNullOrEmpty()
        if (!pinSet && Kids.startupKind == KidsKind.Kids) Kids.chooseStartup(null)
        pinArrows = pinSet && prefs.getBoolean("pin_arrows", false)
        // Locked from the start: a parent who sets the PIN and hands the remote over expects it
        // to hold at once, not after the next Home press (issue #718).
        unlockedUntil = 0L
    }

}
