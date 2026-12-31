package app.orchard.tv.settings

import app.orchard.tv.R

import app.orchard.tv.system.Sounds

import android.content.Context
import android.content.SharedPreferences
import app.orchard.tv.weather.WeatherDisplay
import android.graphics.Bitmap
import app.orchard.tv.wallpaper.DesktopText
import app.orchard.tv.wallpaper.DesktopAvatar
import app.orchard.tv.wallpaper.homeGreetingText
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import android.os.SystemClock
import app.orchard.tv.guard.GuardSetup
import app.orchard.tv.system.DeviceClass
import app.orchard.tv.system.DeviceCapacityDisplay
import app.orchard.tv.wallpaper.AerialFormats
import app.orchard.tv.wallpaper.AerialQuality

/**
 * How the focused app shows itself, named after tvOS's Accessibility > Increase Contrast > Focus Style.
 *
 * tvOS's standard focus relies on the Siri Remote's touch surface: the icon tilts with the thumb, and
 * that motion is what the eye follows. With the D-pad remotes these TVs ship with, the icon only
 * grows, and owners lost track of it. Clear glass slides on the shelf, and follows each tile inside a folder.
 */
enum class FocusStyle(val key: String) {
    Standard("standard"), HighContrast("high_contrast"), LiquidSlide("liquid_slide"), Magic("magic");

    val sliding: Boolean get() = this == LiquidSlide

    companion object {
        fun of(key: String?) = entries.firstOrNull { it.key == key } ?: Magic
    }
}

/**
 * How much of the interface's light and motion to draw. Full is the glass panels, a focused tile's
 * sheen, parallax and shadow. Lite draws the panels in plain dark glass (no offscreen layer per
 * frame), and a focused tile without sheen, parallax or shadow (issues #232, #354). A separate
 * setting controls the refresh rate. Auto is Lite on a low-end TV (DeviceClass) and Full elsewhere.
 */
enum class Effects(val key: String) {
    Auto("auto"), Full("full"), Lite("lite");

    companion object {
        fun of(key: String?) = entries.firstOrNull { it.key == key } ?: Auto
    }
}

/**
 * 24- or 12-hour time. System follows the TV's own setting, and 24 hours where the TV has none: an
 * unset setting means the locale's habit, and zh_CN's is 12-hour, which TV clocks here never show
 * (TCL 65S515D, issue #15).
 */
enum class ClockHours(val key: String) {
    System("system"), H24("24"), H12("12");

    companion object {
        fun of(key: String?) = entries.firstOrNull { it.key == key } ?: System
    }
}

/** Aerial's own preferences. Compose state, written on the main thread only. */
object AerialSettings {
    private const val PREFS = "settings"
    const val DEFAULT_CLOCK_SIZE_MODE = 1
    private var started = false
    private lateinit var app: Context

    private var chosenFocusStyle by mutableStateOf(FocusStyle.Magic)

    /** The style chosen; always the white frame in Elders mode (Restricted), where it is easiest to see (#969). */
    val focusStyle: FocusStyle get() = if (Restricted.active && Restricted.kind == RestrictedKind.Elders) FocusStyle.HighContrast else chosenFocusStyle


    /**
     * TV inputs the owner took out of the inputs list, by id: ports the firmware lists but the TV
     * does not have (TCL 75V2 lists four HDMI for its two, issue #279), or never uses (#744).
     */
    var hiddenSources by mutableStateOf<Set<String>>(emptySet()); private set

    /**
     * Switch to an input when the device on it switches itself on over HDMI-CEC (CecSwitch, issue
     * #1020). Off unless chosen: a console waking should not take the TV from everyone.
     */
    var cecSwitch by mutableStateOf(false); private set

    /** TV inputs pinned to Home as tiles, by TvInputInfo id. */
    var pinnedSources by mutableStateOf<Set<String>>(emptySet()); private set

    /**
     * The input to open when the TV is switched on (a set-top box, an Apple TV), by TvSource id;
     * null for none. Home still comes back to Aerial. Issue #25.
     */
    var bootSource by mutableStateOf<String?>(null); private set

    /**
     * An app to open when the TV is switched on instead of an input, by package name: a live TV
     * app that plays the last channel. Only one of this and [bootSource] is set.
     */
    var bootApp by mutableStateOf<String?>(null); private set

    /**
     * Only the top row on Home, low on the screen, so the wallpaper (a family photo) shows above it,
     * as tvOS does under a full-screen top shelf. The rest of the grid is one press down.
     */
    var homeLayout by mutableIntStateOf(0); private set
    val oneRowHome get() = homeLayout != 2

    /** Home and folders share the selected column count. Family desktops have their own range. */
    private var chosenColumns by mutableIntStateOf(DEFAULT_HOME_COLUMNS)

    val homeColumns: Int get() = if (Restricted.active) Restricted.desktop.columns(Restricted.elderHome) else chosenColumns.coerceAtMost(HOME_COLUMNS.last)
    val homeDockSize: Int get() = if (Restricted.active) 2 else dockSize
    val homeAppearanceLocked: Boolean get() = homeLocked || (Restricted.elderHome && Restricted.desktop.locked)

    /**
     * Home shows only its first this many tiles, for trying a nearly empty Home on a TV that has
     * many apps (ConfigReceiver preview_apps). Kept in memory only: nothing is hidden or moved,
     * and the next start, or 0, shows them all again.
     */
    var previewApps by mutableIntStateOf(0)

    /** In one-row mode, the top of the second row peeking under the first; off hides it until you go down. */
    val peekNextRow get() = homeLayout == 1

    /** Interface sounds (system/Sounds), as tvOS plays them on every press. */
    var uiSounds by mutableStateOf(UiSounds.Crystal); private set

    const val DAY_MINUTES = 1440
    /** The choices for [photoMinutes]: a day, an hour, 15, 5 and 1 minutes. */
    val PHOTO_MINUTES = listOf(DAY_MINUTES, 60, 15, 5, 1)

    /**
     * Home's apps stay where they are: holding OK or Menu on one opens no menu, so nothing gets
     * moved, hidden, put in a folder or uninstalled by a stray press (issues #717 #1013 #1106).
     * Unlocking asks for the parental PIN when one is set.
     */
    var homeLocked by mutableStateOf(false); private set

    /** The Liquid Glass plate under the top row; some prefer the apps straight on the wallpaper (#151). */
    val homePlate get() = plateStyle != 2
    var iconShape by mutableIntStateOf(0); private set
    var dockWaveEnabled by mutableStateOf(true); private set
    var dockSize by mutableIntStateOf(DockSize.DEFAULT); private set

    /** The footer under the app list: the manage hint and the TV inputs button. */
    var showDockInputs by mutableStateOf(true); private set
    /** Keep the app grid's wallpaper clear instead of frosted. */
    var gridFrostClear by mutableStateOf(false); private set
    var plateStyle by mutableIntStateOf(1); private set

    /** Individual visibility controls for the desktop clock. */
    var showHomeGreeting by mutableStateOf(true); private set
    var showHomeAvatar by mutableStateOf(true); private set
    var useCustomGreeting by mutableStateOf(false); private set
    var customGreeting by mutableStateOf(""); private set
    var homeAvatar by mutableStateOf<Bitmap?>(null); private set

    fun refreshHomeAvatar() { homeAvatar = DesktopAvatar.bitmap }

    fun chooseCustomGreeting(text: String) {
        customGreeting = homeGreetingText(text)
        useCustomGreeting = customGreeting.isNotEmpty()
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit {
            putBoolean("use_custom_greeting", useCustomGreeting)
            putString("custom_greeting", customGreeting)
        }
    }
    var showHomeTime by mutableStateOf(true); private set
    var showHomeDate by mutableStateOf(true); private set
    var globalRam by mutableStateOf(false); private set
    var globalSpeed by mutableStateOf(false); private set
    fun chooseGlobalMetric(memory: Boolean, enabled: Boolean) {
        if (enabled) {
            if (memory && !showDeviceCapacity) chooseDeviceCapacityDisplay(DeviceCapacityDisplay.Compact)
            if (!memory && !showNetworkSpeed) chooseShowNetworkSpeed(true)
        }
        if (memory) globalRam = enabled else globalSpeed = enabled
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit {
            putBoolean(if (memory) "global_ram" else "global_speed", enabled)
        }
    }

    var showNetworkSpeed by mutableStateOf(true); private set

    fun chooseShowHomeGreeting(value: Boolean) {
        showHomeGreeting = value
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putBoolean("show_home_greeting", value) }
    }

    fun chooseShowHomeAvatar(value: Boolean) {
        showHomeAvatar = value
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putBoolean("show_home_avatar", value) }
    }

    fun chooseShowHomeTime(value: Boolean) {
        showHomeTime = value
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putBoolean("show_home_time", value) }
    }

    fun chooseShowHomeDate(value: Boolean) {
        showHomeDate = value
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putBoolean("show_home_date", value) }
    }

    fun chooseShowDockInputs(value: Boolean) {
        showDockInputs = value
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putBoolean("show_dock_inputs", value) }
    }

    fun chooseGridFrostClear(value: Boolean) {
        gridFrostClear = value
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putBoolean("grid_frost_clear", value) }
    }

    fun chooseShowNetworkSpeed(value: Boolean) {
        if (globalSpeed) chooseGlobalMetric(false, false)
        showNetworkSpeed = value
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putBoolean("show_network_speed", value) }
    }

    var clock24Hour by mutableStateOf(true); private set
    var flipClock24Hour by mutableStateOf(true); private set
    var flipFollows by mutableStateOf(true); private set
    fun followDesktopClock() {
        flipFollows = true
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { remove("flip_clock_24_hour") }
    }
    fun chooseFlipClock24Hour(value: Boolean) {
        flipFollows = false
        flipClock24Hour = value
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putBoolean("flip_clock_24_hour", value) }
    }
    var flipClockSeconds by mutableStateOf(false); private set
    // The obsolete blink preference must not turn on seconds or change the clock background.
    var flipClockMagic by mutableStateOf(false); private set
    fun chooseFlipClockMagic(value: Boolean) {
        flipClockMagic = value
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putBoolean("flip_clock_magic", value) }
    }
    fun chooseClock24Hour(value: Boolean) {
        chooseClockHours(if (value) ClockHours.H24 else ClockHours.H12)
    }
    fun chooseFlipClockSeconds(value: Boolean) {
        flipClockSeconds = value
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putBoolean("flip_clock_seconds", value) }
    }
    var flipClockDimText by mutableStateOf(false); private set
    fun chooseFlipClockDimText(value: Boolean) {
        flipClockDimText = value
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putBoolean("flip_clock_dim_text", value) }
    }
    var clockRight by mutableStateOf(false); private set
    var clockPosition by mutableIntStateOf(0); private set
    var clockLight by mutableStateOf(false); private set
    var clockSizeMode by mutableIntStateOf(DEFAULT_CLOCK_SIZE_MODE); private set
    internal var clockMaterial by mutableStateOf(ClockMaterial.Glass); private set
    var clockTextColor by mutableIntStateOf(DesktopText.AUTO); private set

    /** 0: beside the greeting, 1: Home's usual right position, 2: upper-right corner. */
    const val settingsIconPosition = 1
    var settingsIconVisibility by mutableIntStateOf(0); private set
    var desktopShortcuts by mutableStateOf(emptyList<DesktopShortcut>()); private set

    /** The date and weather over a big clock above the top row, instead of one small line in the corner. */
    var largeClock by mutableStateOf(true); private set

    /**
     * How often "My Photos, in turn" moves to the next photo, in minutes; a day (1440) unless the
     * owner chose shorter, for a home that wants Home to be a slideshow (issue #1314).
     */
    var photoMinutes by mutableIntStateOf(DAY_MINUTES); private set

    /** 24- or 12-hour time, or as the TV is set (issues #1324 #1044). */
    var clockHours by mutableStateOf(ClockHours.System); private set

    /**
     * The moving wallpaper (aerial films, the owner's own videos) plays on the top row whatever the
     * keys do, under a little shade, rather than only once Home has sat still (issues #360, #456).
     * The grid below and panels still stop it: they cover it.
     */
    var wallpaperAlwaysMoves by mutableStateOf(true); private set
    var smartPlayback by mutableStateOf(true); private set
    fun chooseSmartVideo() {
        smartPlayback = true
        wallpaperAlwaysMoves = true
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { remove("wallpaper_always_moves") }
    }

    /** The weather beside the clock; off for those who want the time alone (issue #472). */
    var showWeather by mutableStateOf(true); private set
    var simpleWeather by mutableStateOf(false); private set
    internal val weatherDisplay get() = WeatherDisplay.from(showWeather, simpleWeather)

    /** Show the Chinese lunar date in the Home clock. */
    var showLunarDate by mutableStateOf(true); private set

    /** Show available RAM in the status bar. */
    internal var deviceCapacityDisplay by mutableStateOf(DeviceCapacityDisplay.Compact); private set
    val showDeviceCapacity get() = deviceCapacityDisplay != DeviceCapacityDisplay.Off

    /**
     * The time over Aerial's aerial and photo screensavers (issue #240: TCL's firmware puts its own
     * clock over the system screensaver). The clock screensaver is the clock and keeps it.
     */
    var saverSound by mutableStateOf(false); private set
    var screensaverClock by mutableStateOf(true); private set
    var screensaverCaption by mutableStateOf(true); private set

    /** Every app's name under its tile, not only the focused one's (issue #28), the top row's on the glass plate too. */
    private var chosenNameStyle by mutableIntStateOf(2)

    /** As chosen; always every name in Elders mode (Restricted). */
    val appNameStyle: Int get() = if (Restricted.active) 2 else chosenNameStyle
    val showAllNames: Boolean get() = appNameStyle == 1
    val largeAppTitle: Boolean get() = appNameStyle == 2

    /** Back on Home's top row starts the screensaver, as on tvOS; off for homes where it gets pressed by accident (issue #94). */
    var backStartsScreensaver by mutableStateOf(true); private set

    /**
     * Parental PIN (issue #10): asked before TV settings open and before hidden apps come back.
     * Kept as a SHA-256 hash. One right entry holds for a while, until Home is pressed, Aerial
     * leaves the screen or the screensaver starts.
     */
    var pinSet by mutableStateOf(false); private set

    /**
     * The PIN is four presses of the arrow keys rather than four digits: quicker on a remote with
     * no number keys, and a child watching sees nothing on screen to copy (issue #368).
     */
    var pinArrows by mutableStateOf(false); private set
    private var unlockedUntil = 0L
    private const val UNLOCK_MS = 10 * 60 * 1000L

    /**
     * Minutes of no input on Home before Aerial's screensaver starts (issue #66). The firmware's own
     * screensaver still caps it: Aerial starts just ahead of that one, see MainActivity.
     * [NEVER] starts none, and switches off the system's while that is Aerial's (issue #333).
     */
    var screensaverMinutes by mutableIntStateOf(DEFAULT_SCREENSAVER_MINUTES); private set


    const val NEVER = 0

    val screensaverChoices = listOf(2, 5, 10, 20, NEVER)

    /** Which of Apple's files the aerial screensaver plays; Auto is the best this TV decodes (issues #198, #217). */
    var aerialQuality by mutableStateOf(AerialQuality.Auto); private set

    var videoWallpaperMuted by mutableStateOf(true); private set
    var videoWallpaperFit by mutableStateOf(false); private set
    var magicFollowShape by mutableStateOf(false); private set
    val magicShape get() = if (magicFollowShape) iconShape else 1
    var builtinWeather by mutableStateOf(false); private set

    var effects by mutableStateOf(Effects.Auto); private set

    /** Refresh rate requested by the Aerial window; Auto only switches to OS-declared seamless modes. */

    /** This TV counts as low-end for [Effects.Auto]; see DeviceClass. */
    var lowEnd = false; private set

    /** Draw the lighter interface (see [Effects]). */
    val lite: Boolean get() = effects == Effects.Lite || (effects == Effects.Auto && lowEnd)
    private const val DEFAULT_SCREENSAVER_MINUTES = 5

    val HOME_COLUMNS get() = DockSize.columns(iconShape)
    private const val DEFAULT_HOME_COLUMNS = 6

    fun init(context: Context) {
        if (started) return
        started = true
        app = context.applicationContext
        FirstInstallDefaults.seed(context.applicationContext, lite = false)
        ParentPin.init(context)
        val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        chosenFocusStyle = FocusStyle.of(prefs.getString("focus_style", FocusStyle.Magic.key))
        pinnedSources = prefs.getStringSet("pinned_sources", null)?.toSet() ?: emptySet()
        hiddenSources = prefs.getStringSet("hidden_sources", null)?.toSet() ?: emptySet()
        cecSwitch = prefs.getBoolean("cec_switch", false)
        bootSource = prefs.getString("boot_source", null)
        bootApp = prefs.getString("boot_app", null)
        pinSet = prefs.contains("pin_hash")
        pinArrows = prefs.getBoolean("pin_arrows", false)
        // Legacy dual-row layouts now preview the next row. Preserve an explicit single row.
        // Older releases interpreted a saved false as preview. Only an explicit new choice opts into two rows.
        homeLayout = when {
            prefs.getBoolean("two_row_home", false) -> 2
            !prefs.getBoolean("one_row_home", true) || prefs.getBoolean("peek_next_row", false) -> 1
            else -> 0
        }
        chosenColumns = prefs.getInt("home_columns", DEFAULT_HOME_COLUMNS).takeIf { it in DockSize.HOME_COLUMNS } ?: DEFAULT_HOME_COLUMNS
        showHomeGreeting = prefs.getBoolean("show_home_greeting", true)
        showHomeAvatar = prefs.getBoolean("show_home_avatar", true)
        customGreeting = homeGreetingText(prefs.getString("custom_greeting", "").orEmpty())
        useCustomGreeting = customGreeting.isNotEmpty() && prefs.getBoolean("use_custom_greeting", false)
        showHomeTime = prefs.getBoolean("show_home_time", true)
        showHomeDate = prefs.getBoolean("show_home_date", true)
        globalRam = prefs.getBoolean("global_ram", false)
        globalSpeed = prefs.getBoolean("global_speed", false)
        showNetworkSpeed = prefs.getBoolean("show_network_speed", true)
        clock24Hour = prefs.getBoolean("clock_24_hour", true)
        flipClock24Hour = prefs.getBoolean("flip_clock_24_hour", clock24Hour)
        flipFollows = !prefs.contains("flip_clock_24_hour")
        flipClockSeconds = prefs.getBoolean("flip_clock_seconds", false)
        flipClockDimText = prefs.getBoolean("flip_clock_dim_text", false)
        flipClockMagic = prefs.getBoolean("flip_clock_magic", false)
        clockRight = prefs.getBoolean("clock_right", false)
        largeClock = prefs.getBoolean("large_clock", true)
        val savedClockPosition = prefs.getInt("clock_position", if (clockRight) 1 else 0)
        clockPosition = homeClockPosition(savedClockPosition)
        if (savedClockPosition != clockPosition || clockRight) {
            clockRight = false
            prefs.edit { putInt("clock_position", clockPosition); putBoolean("clock_right", false) }
        }
        clockLight = prefs.getBoolean("clock_light", false)
        clockSizeMode = when {
            prefs.contains("clock_size_mode_v2") -> prefs.getInt("clock_size_mode_v2", DEFAULT_CLOCK_SIZE_MODE).coerceIn(0, 2)
            prefs.contains("clock_size_mode") || prefs.contains("large_clock") ->
                (prefs.getInt("clock_size_mode", if (largeClock) 1 else 0) - 1).coerceIn(0, 1)
            else -> DEFAULT_CLOCK_SIZE_MODE
        }
        clockTextColor = prefs.getInt("clock_text_color", DesktopText.AUTO).coerceIn(0, DesktopText.AUTO)
        clockMaterial = ClockMaterial.read(prefs)
        if (prefs.contains("settings_icon_position")) prefs.edit().remove("settings_icon_position").apply()
        settingsIconVisibility = prefs.getInt("settings_icon_visibility", if (prefs.getBoolean("settings_icon_auto_fade", true)) 1 else 0).coerceIn(0, 2)
        desktopShortcuts = DesktopShortcut.decode(prefs.getString(DesktopShortcut.PREF_KEY, null))
        clockHours = if (prefs.contains("clock_hours")) ClockHours.of(prefs.getString("clock_hours", null))
            else if (clock24Hour) ClockHours.H24 else ClockHours.H12
        homeLocked = prefs.getBoolean("home_locked", false)
        photoMinutes = prefs.getInt("photo_minutes", DAY_MINUTES).takeIf { it == -1 || it in 1..10080 } ?: DAY_MINUTES
        val legacyPlate = prefs.getBoolean("home_plate", true)
        iconShape = DockSize.normalizeShape(prefs.getInt("icon_shape", 0))
        dockWaveEnabled = prefs.getBoolean("dock_wave", true)
        dockSize = DockSize.normalize(prefs.getInt("dock_size", DockSize.DEFAULT))
        showDockInputs = prefs.getBoolean("show_dock_inputs", true)
        gridFrostClear = prefs.getBoolean("grid_frost_clear", false)
        plateStyle = prefs.getInt("plate_style", if (prefs.contains("home_plate")) { if (legacyPlate) 0 else 2 } else 1).coerceIn(0, 2)
        chosenNameStyle = prefs.getInt("app_name_style", when {
            prefs.getBoolean("show_all_names", false) -> 1
            // Legacy false only means not all labels. Preserve an explicit style above.
            else -> 2
        }).takeIf { it in 0..2 } ?: 2
        smartPlayback = !prefs.contains("wallpaper_always_moves")
        wallpaperAlwaysMoves = prefs.getBoolean("wallpaper_always_moves", true)
        showWeather = prefs.getBoolean("show_weather", true)
        simpleWeather = prefs.getBoolean("simple_weather", false)
        showLunarDate = prefs.getBoolean("show_lunar_date", true)
        deviceCapacityDisplay = DeviceCapacityDisplay.fromPreferences(
            prefs.getInt("device_capacity_position", -1),
            prefs.getBoolean("show_device_capacity", true),
        )
        saverSound = prefs.getBoolean("saver_sound", false)
        screensaverClock = prefs.getBoolean("screensaver_clock", true)
        screensaverCaption = prefs.getBoolean("screensaver_caption", true)
        // Before 1.28 this was on or off; on meant whichever sounds Aerial played.
        uiSounds = UiSounds.of(prefs.getString("ui_sounds_kind", null))
            ?: if (prefs.contains("ui_sounds") && !prefs.getBoolean("ui_sounds", true)) UiSounds.Off else UiSounds.Crystal
        backStartsScreensaver = prefs.getBoolean("back_starts_screensaver", true)
        if (prefs.contains("auto_clean_idle")) prefs.edit { remove("auto_clean_idle") }
        screensaverMinutes = prefs.getInt("screensaver_minutes", DEFAULT_SCREENSAVER_MINUTES).takeIf { it in screensaverChoices } ?: DEFAULT_SCREENSAVER_MINUTES
        aerialQuality = AerialQuality.of(prefs.getString("aerial_quality", null))
        videoWallpaperMuted = prefs.getBoolean("video_wallpaper_muted", true)
        videoWallpaperFit = prefs.getBoolean("video_wallpaper_fit", false)
        magicFollowShape = prefs.getBoolean("magic_follow_shape", false)
        builtinWeather = FirstInstallDefaults.builtInWeather(context, lite = false)
        effects = Effects.of(prefs.getString("effects", null))
        lowEnd = DeviceClass.lowEnd(app)
    }

    fun chooseBootSource(id: String?) {
        bootSource = id
        bootApp = null
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putString("boot_source", id).remove("boot_app") }
    }

    fun chooseBootApp(pkg: String?) {
        bootApp = pkg
        bootSource = null
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putString("boot_app", pkg).remove("boot_source") }
    }

    /** Something opens when the TV is switched on. */
    val hasBootTarget: Boolean get() = bootSource != null || bootApp != null

    val locked: Boolean get() = pinSet && SystemClock.elapsedRealtime() > unlockedUntil

    fun unlock(pin: String): Boolean {
        if (!pinMatches(pin)) return false
        unlockVerifiedPin()
        return true
    }

    internal fun unlockVerifiedPin() { unlockedUntil = SystemClock.elapsedRealtime() + UNLOCK_MS }

    fun relock() { unlockedUntil = 0L }

    /** Whether [pin] is the PIN, without unlocking anything: for leaving Kids mode and its time limits. */
    fun pinError(): Int = if (ParentPin.cooling(app.getSharedPreferences(PREFS, Context.MODE_PRIVATE))) R.string.pin_cooldown else R.string.pin_wrong

    fun pinMatches(pin: String, remote: Boolean = false): Boolean = ParentPin.matches(app.getSharedPreferences(PREFS, Context.MODE_PRIVATE), pin, remote)

    internal fun verifyPinAsync(pin: String, onResult: (Boolean) -> Unit) =
        ParentPin.verifyAsync(app.getSharedPreferences(PREFS, Context.MODE_PRIVATE), pin, onResult)

    /** Sets the PIN, digits or [arrows] (U, D, L, R), or turns it off with null. */
    fun choosePin(pin: String?, arrows: Boolean = false) {
        val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        ParentPin.set(prefs, pin, arrows)
        publishPin(prefs)
    }

    internal fun choosePinAsync(pin: String?, arrows: Boolean = false, onResult: (Boolean) -> Unit) {
        val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        ParentPin.setAsync(prefs, pin, arrows) { saved ->
            publishPin(prefs)
            onResult(saved)
        }
    }

    private fun publishPin(prefs: SharedPreferences) {
        // SharedPreferences updates its in-memory snapshot even if the disk write fails.
        pinSet = !prefs.getString("pin_hash", null).isNullOrEmpty()
        pinArrows = pinSet && prefs.getBoolean("pin_arrows", false)
        // Locked from the start: a parent who sets the PIN and hands the remote over expects it
        // to hold at once, not after the next Home press (issue #718).
        unlockedUntil = 0L
    }


    fun chooseOneRowHome(on: Boolean) {
        choosePeekNextRow(!on)
    }

    fun chooseHomeColumns(columns: Int) {
        if (columns !in HOME_COLUMNS) return
        chosenColumns = columns
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putInt("home_columns", columns) }
    }


    fun choosePeekNextRow(on: Boolean) = chooseHomeLayout(if (on) 1 else 0)

    fun chooseHomeLayout(mode: Int) {
        if (mode !in 0..2) return
        homeLayout = mode
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit {
            putBoolean("one_row_home", true)
            putBoolean("peek_next_row", peekNextRow)
            putBoolean("two_row_home", !oneRowHome)
        }
    }

    fun chooseUiSounds(kind: UiSounds) {
        uiSounds = kind
        Sounds.prepare()
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putString("ui_sounds_kind", kind.key) }
    }

    fun chooseIconShape(value: Int) {
        if (value !in 0..2 || iconShape == value) return
        iconShape = value
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putInt("icon_shape", value) }
    }

    fun chooseDockWave(on: Boolean) {
        dockWaveEnabled = on
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putBoolean("dock_wave", on) }
    }

    fun chooseDockSize(value: Int) {
        if (!DockSize.valid(value)) return
        dockSize = value
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putInt("dock_size", value) }
    }

    fun choosePlateStyle(style: Int) {
        plateStyle = style.coerceIn(0, 2)
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit {
            putInt("plate_style", plateStyle)
            putBoolean("home_plate", homePlate)
        }
    }

    fun chooseHomePlate(on: Boolean) {
        choosePlateStyle(if (!on) 2 else if (homePlate) plateStyle else 0)
    }

    fun chooseSettingsIconVisibility(value: Int) {
        settingsIconVisibility = value.coerceIn(0, 2)
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putInt("settings_icon_visibility", settingsIconVisibility) }
    }

    fun chooseDesktopShortcuts(shortcuts: List<DesktopShortcut>) {
        val next = shortcuts.filter { it != DesktopShortcut.Gift }.distinct()
        if (next.size > DesktopShortcut.LIMIT || next == desktopShortcuts) return
        desktopShortcuts = next
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit {
            if (next.isEmpty()) remove(DesktopShortcut.PREF_KEY)
            else putString(DesktopShortcut.PREF_KEY, next.joinToString(",") { it.key })
        }
    }

    fun toggleDesktopShortcut(shortcut: DesktopShortcut) {
        val current = desktopShortcuts
        chooseDesktopShortcuts(if (shortcut in current) current - shortcut else current + shortcut)
    }

    internal fun chooseClockMaterial(value: ClockMaterial) {
        if (value == clockMaterial) return
        clockMaterial = value
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putString(ClockMaterial.PREF, value.key) }
    }

    fun chooseClockTextColor(value: Int) {
        clockTextColor = value.coerceIn(0, DesktopText.AUTO)
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putInt("clock_text_color", clockTextColor) }
    }

    private fun homeClockPosition(value: Int): Int = if (value == 2 || value == 3) value else 0

    fun chooseClockPosition(value: Int) {
        clockPosition = homeClockPosition(value)
        clockRight = false
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit {
            putInt("clock_position", clockPosition); putBoolean("clock_right", clockRight)
        }
    }

    fun chooseClockLight(on: Boolean) {
        clockLight = on
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putBoolean("clock_light", on) }
    }

    fun chooseClockSizeMode(value: Int) {
        clockSizeMode = value.coerceIn(0, 2)
        largeClock = true
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit {
            putInt("clock_size_mode_v2", clockSizeMode); putBoolean("large_clock", true)
        }
    }

    fun chooseClockRight(on: Boolean) {
        clockRight = on
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putBoolean("clock_right", on) }
    }

    fun chooseLargeClock(on: Boolean) {
        largeClock = on
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putBoolean("large_clock", on) }
    }

    fun choosePhotoMinutes(minutes: Int) {
        if (minutes != -1 && minutes !in 1..10080) return
        photoMinutes = minutes
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putInt("photo_minutes", minutes) }
    }

    fun chooseHomeLocked(on: Boolean) {
        homeLocked = on
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putBoolean("home_locked", on) }
    }

    fun chooseClockHours(hours: ClockHours) {
        clockHours = hours
        if (hours != ClockHours.System) clock24Hour = hours == ClockHours.H24
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit {
            putString("clock_hours", hours.key)
            putBoolean("clock_24_hour", clock24Hour)
        }
    }

    fun chooseShowAllNames(on: Boolean) = chooseAppNameStyle(if (on) 1 else 0)

    fun chooseAppNameStyle(style: Int) {
        if (style !in 0..2) return
        chosenNameStyle = style
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit {
            putInt("app_name_style", style); putBoolean("show_all_names", style == 1)
        }
    }

    fun chooseVideoWallpaperMuted(on: Boolean) {
        videoWallpaperMuted = on
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putBoolean("video_wallpaper_muted", on) }
    }

    fun chooseVideoWallpaperFit(on: Boolean) {
        videoWallpaperFit = on
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putBoolean("video_wallpaper_fit", on) }
    }

    fun chooseMagicFollowShape(on: Boolean) {
        magicFollowShape = on
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putBoolean("magic_follow_shape", on) }
    }

    fun chooseBuiltinWeather(on: Boolean) {
        builtinWeather = on
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putBoolean(FirstInstallDefaults.WEATHER, on) }
    }

    fun chooseWallpaperAlwaysMoves(on: Boolean) {
        smartPlayback = false
        wallpaperAlwaysMoves = on
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putBoolean("wallpaper_always_moves", on) }
    }

    fun chooseShowWeather(on: Boolean) {
        showWeather = on
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putBoolean("show_weather", on) }
    }

    fun chooseSimpleWeather(on: Boolean) {
        simpleWeather = on
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putBoolean("simple_weather", on) }
    }

    internal fun chooseWeatherDisplay(display: WeatherDisplay) {
        showWeather = display != WeatherDisplay.Off
        if (showWeather) simpleWeather = display == WeatherDisplay.Simple
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit {
            putBoolean("show_weather", showWeather)
            putBoolean("simple_weather", simpleWeather)
        }
    }

    fun chooseShowLunarDate(on: Boolean) {
        showLunarDate = on
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putBoolean("show_lunar_date", on) }
    }

    fun chooseShowDeviceCapacity(on: Boolean) = chooseDeviceCapacityDisplay(deviceCapacityDisplay.withVisibility(on))

    internal fun chooseDeviceCapacityDisplay(display: DeviceCapacityDisplay) {
        if (globalRam) chooseGlobalMetric(true, false)
        deviceCapacityDisplay = display
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit {
            putInt("device_capacity_position", display.position)
            putBoolean("show_device_capacity", showDeviceCapacity)
        }
    }

    fun chooseSaverSound(on: Boolean) {
        saverSound = on
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putBoolean("saver_sound", on) }
    }

    fun chooseScreensaverClock(on: Boolean) {
        screensaverClock = on
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putBoolean("screensaver_clock", on) }
    }

    fun chooseScreensaverCaption(on: Boolean) {
        screensaverCaption = on
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putBoolean("screensaver_caption", on) }
    }

    fun chooseBackStartsScreensaver(on: Boolean) {
        backStartsScreensaver = on
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putBoolean("back_starts_screensaver", on) }
    }

    fun chooseAerialQuality(quality: AerialQuality) {
        AerialFormats.resetLegacyTrial()
        aerialQuality = quality
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putString("aerial_quality", quality.key) }
    }

    fun chooseScreensaverMinutes(minutes: Int) {
        if (minutes !in screensaverChoices) return
        screensaverMinutes = minutes
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putInt("screensaver_minutes", minutes) }
        GuardSetup.setSystemScreensaverOff(app, minutes == NEVER)
    }

    fun chooseCecSwitch(on: Boolean) {
        cecSwitch = on
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putBoolean("cec_switch", on) }
    }

    fun setSourceHidden(inputId: String, hidden: Boolean) {
        hiddenSources = if (hidden) hiddenSources + inputId else hiddenSources - inputId
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putStringSet("hidden_sources", hiddenSources) }
    }

    fun setPinned(inputId: String, pinned: Boolean) {
        replacePins(if (pinned) pinnedSources + inputId else pinnedSources - inputId)
    }

    fun replacePins(ids: Set<String>) {
        pinnedSources = ids.toSet()
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putStringSet("pinned_sources", pinnedSources) }
    }




    fun chooseEffects(choice: Effects) {
        effects = choice
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putString("effects", choice.key) }
    }

    fun chooseFocusStyle(style: FocusStyle) {
        chosenFocusStyle = style
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putString("focus_style", style.key) }
    }

}
