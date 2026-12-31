package app.orchard.tv.lite

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.content.IntentFilter
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.net.ConnectivityManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import android.view.View
import android.view.KeyEvent
import android.widget.FrameLayout
import android.widget.Toast
import java.util.concurrent.Executors

/**
 * Aerial Lite's only Activity: Home. Holds Home, the panels and the screensaver, and routes every
 * key itself; loading runs on one background thread so the main thread only places views. Home is
 * arranged as the full app's HomeViewModel arranges it: the shared LayoutStore (order, folders,
 * hidden apps, the first run's order) over the apps with the names typed on the phone page.
 */
class HomeActivity : Activity(), HomeView.Host {
    @Suppress("DEPRECATION")
    override fun onLowMemory() {
        super.onLowMemory()
        trimLiteArtwork()
    }

    private lateinit var root: FrameLayout
    private lateinit var home: HomeView
    private lateinit var layout: LayoutStore
    /** The panels open, the top one taking keys: a folder under an app's menu, say. */
    private val panels = ArrayList<Sheet>()
    private var saver: SaverView? = null
    private var backdrop: Drawable? = null
    /** The wallpaper as Home shows it, for the clock screensaver's light. */
    private var wallpaperPicture: Bitmap? = null
    private var publishedFrost: Bitmap? = null
    private var blurredPhoto: BitmapDrawable? = null
    private var ambientTile: Bitmap? = null
    private var shownWindowBackdrop: Drawable? = null
    /** The grid's background: the frosted wallpaper as the plate's milky glass, not darkened, stretched (the full app's, issue #727). */
    private var inGrid = false
    private var all: List<AppEntry> = emptyList()
    private var ownerApps: List<AppEntry> = emptyList()
    private var portTiles = emptyList<AppEntry>()
    private var portRevision = 0
    private var portRequest = 0

    private val updateRemovable = Runnable { if (!destroyed) refreshPorts() }
    private val mountNotices = TvUtilities.MountNotices()
    private val removable = object : android.content.BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            handler.removeCallbacks(updateRemovable)
            handler.postDelayed(updateRemovable, 650L)
            val ticket = mountNotices.begin(i, isInitialStickyBroadcast) ?: return
            handler.postDelayed({
                if (resumed && !destroyed) work.execute {
                    val message = TvUtilities.mountText(applicationContext, i)
                    if (message != null) handler.post {
                        if (resumed && !destroyed && mountNotices.visible(ticket, android.os.SystemClock.elapsedRealtime()))
                            showCapsule(getString(message), Glyph.Usb)
                    }
                }
            }, 660L)
        }
    }

    private fun refreshPorts() {
        val pinned = LitePorts.pinned(this)
        val rev = ++portRevision
        if (pinned.isEmpty()) { portTiles = emptyList(); return }
        work.execute {
            val ports = LitePorts.read(this).associateBy { it.key }
            val tiles = pinned.map { key ->
                LitePorts.tile(resources, key, ports[key]?.name ?: getString(R.string.cc_inputs))
            }
            handler.post {
                if (!destroyed && rev == portRevision) {
                    portTiles = tiles
                    arrange()
                }
            }
        }
    }

    internal fun editSourcePins(from: String? = null) {
        if (Kids.active || LiteSettings.notifyLockedDesktop(this) || destroyed) return
        val origin = panels.lastOrNull()
        work.execute {
            val names = LitePorts.read(this).associate { it.key to it.name }
            handler.post {
                if (destroyed || isFinishing || !resumed || Kids.active || panels.lastOrNull() !== origin) return@post
                val before = LitePorts.pinned(this)
                PortDialogs.choose(this, names, before, from, fallback = {
                    if (!SystemIntents.openInputPicker(this)) Toast.makeText(this, R.string.lite_inputs_help, Toast.LENGTH_LONG).show()
                }) { selected, replacing ->
                    val to = (selected - before).singleOrNull()
                    val oldBoot = LiteSettings.bootApp
                    val replaces = replacing != null && oldBoot == replacing
                    PortDialogs.confirm(this, names[to].orEmpty(), replaces) {
                        if (destroyed || !resumed || Kids.active || LiteSettings.notifyLockedDesktop(this) ||
                            LitePorts.pinned(this) != before || LiteSettings.bootApp != oldBoot) return@confirm
                        if (replacing != null && to != null) {
                            layout.replaceSource(replacing, to)
                            if (replaces) LiteSettings.chooseBootApp(to)
                        }
                        updatePortPins(selected)
                    }
                }
            }
        }
    }

    private fun updatePortPins(selected: Set<String>) {
        val boot = LiteSettings.bootApp
        if (boot != null && boot.startsWith(SOURCE_KEY_PREFIX) && boot !in selected) LiteSettings.chooseBootApp(null)
        for (key in selected - LitePorts.pinned(this)) layout.unhide(key)
        LitePorts.save(this, selected)
        portTiles = portTiles.filter { it.key in selected }
        arrange()
        refreshPorts()
    }

    private fun openPort(key: String, boot: Boolean = false, opened: () -> Unit = {}) {
        if (destroyed) return
        val generation = ++portRequest
        fun current() = !destroyed && !isFinishing && resumed && !Kids.active && generation == portRequest &&
            key in LitePorts.pinned(this) && (!boot || (bootAppAllowed(key) && !LiteUpdateReturn.keepHome(this)))
        fun resolve(retries: Int) {
            if (!current()) return
            work.execute {
                val intent = LitePorts.read(this).firstOrNull { it.key == key }?.intent
                handler.post {
                    if (!current()) return@post
                    if (boot && panels.isNotEmpty()) return@post
                    if (intent == null && retries > 0) {
                        handler.postDelayed({ resolve(retries - 1) }, 1500)
                        return@post
                    }
                    val launched = when {
                        intent == null -> false
                        TclMs901Sources.isPortIntent(intent) -> TclMs901Sources.switch(this, intent)
                        else -> runCatching { startActivity(intent) }.isSuccess
                    }
                    if (launched) opened()
                    else if (!boot && !SystemIntents.openInputPicker(this)) editSourcePins(key)
                }
            }
        }
        resolve(if (boot) 3 else 0)
    }

    private var arrangedRevision = -1L
    private val layoutChanged: () -> Unit = {
        if (!destroyed && all.isNotEmpty() && arrangedRevision != layout.revision) arrange()
    }
    private var folderApps: Map<String, List<AppEntry>> = emptyMap()
    private var hiddenApps: List<AppEntry> = emptyList()
    private val folderTiles = HashMap<String, Pair<List<Bitmap>, Bitmap>>()
    private val work = Executors.newSingleThreadExecutor()
    private val wallpaperWork = Executors.newSingleThreadExecutor()
    // A slow online library must not queue ahead of local wallpaper and tile redraws.
    private val network = Executors.newSingleThreadExecutor()
    @Volatile private var destroyed = false
    @Volatile private var backdropGeneration = 0
    private val handler = Handler(Looper.getMainLooper())
    @Volatile private var resumed = false
    private var photoReturnPending = false
    private val holiday = HolidayPlayer(this, {
        resumed && !destroyed && ::home.isInitialized && !home.arrangingApps && !inGrid &&
            panels.isEmpty() && saver == null && pendingBootApp == null && !Kids.active
    }, { if (::home.isInitialized) home.showGift(it) }) { if (resumed) resetIdle() }
    private var pendingBootApp: Runnable? = null
    /** The key whose press woke the screensaver: its repeats and release are not for Home. */
    private var swallow = -1

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ResourceBudget.init(this)

        Ui.init(this)
        TileFactory.useScreen()
        LiteSettings.init(this)
        Kids.init(this)
        Kids.onChange = ::kidsChanged
        Kids.onNotice = { Toast.makeText(this, it, Toast.LENGTH_LONG).show() }
        Kids.onBreakWarning = { text ->
            if (!::root.isInitialized || !resumed) Kids.onNotice(text)
            else if (Kids.kind == KidsKind.Elders) showCapsule(text, Glyph.Elders)
            else {
                val banner = KidsScene(this,banner = true).apply { notice(text) }
                root.post {
                    if (destroyed || !resumed || !::home.isInitialized || !Kids.active || Kids.lock != null) return@post
                    // The app list can finish loading after the warning and push the clock up.
                    val clock = home.clock
                    fun noticeSlot(compact: Boolean): FrameLayout.LayoutParams {
                        val align = if (compact) android.view.Gravity.START else android.view.Gravity.CENTER_HORIZONTAL
                        return FrameLayout.LayoutParams(Ui.pxi(256f), Ui.pxi(64f), android.view.Gravity.TOP or align).apply {
                            setMargins(if (compact) Ui.pxi(54f) else 0, Ui.pxi(if (compact) 80f else 13f), 0, 0)
                        }
                    }
                    val threshold = Ui.pxi(83f)
                    var compact = (clock.layoutParams as FrameLayout.LayoutParams).topMargin < threshold
                    val onMove = View.OnLayoutChangeListener { _, _, top, _, _, _, _, _, _ ->
                        if (compact != (top < threshold)) {
                            compact = top < threshold
                            banner.layoutParams = noticeSlot(compact)
                        }
                    }
                    clock.addOnLayoutChangeListener(onMove)
                    root.addView(banner, noticeSlot(compact))
                    banner.postDelayed({
                        clock.removeOnLayoutChangeListener(onMove)
                        root.removeView(banner)
                    }, 4000L)
                }
            }
        }
        kidsWas = Kids.kind.takeIf { Kids.active }
        familyDesktopWas = Kids.desktop.takeIf { Kids.active }
        Wallpapers.init(this, deferCatalog = true)
        AppNames.init(this)
        Net.init(this)
        LiteOnlineUpdates.init(this)
        Weather.init(this)
        Sounds.init(this)
        migrateOldLayout()
        layout = LayoutStore.shared(this)
        root = FrameLayout(this)
        home = HomeView(this, this, work)
        layout.observe(layoutChanged)
        root.addView(home)
        setContentView(root)
        // The existing serial worker loads the catalog before decoding the first wallpaper.
        work.execute {
            Wallpapers.ensureCatalog()
            handler.post {
                if (!destroyed) {
                    Wallpapers.reconcilePhotos()
                    (panels.lastOrNull() as? Personalize)?.wallpapersChanged()
                }
            }
            removeRetiredDisplayChoices(applicationContext)
        }
        hideBars()
        work.execute {
            DesktopAvatar.ensureLoaded(applicationContext)
            handler.post { if (!destroyed && DesktopAvatar.bitmap != null) home.applySettings() }
        }
        loadBackdrop()
        loadApps()
        work.execute {
            ScreensaverVideos.clearAbandonedImports(applicationContext)
            DiskCacheBudget.clearStaleTemporaryFiles(applicationContext.cacheDir)
        }
        refreshDaily()
        runCatching { registerReceiver(removable, TvUtilities.mediaFilter()) }
        registerReceiver(packages, IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_CHANGED)
            addDataScheme("package")
        })
        // Volumes hosting applications do not send a package: URI.
        runCatching {
            registerReceiver(packages, IntentFilter().apply {
                addAction(Intent.ACTION_EXTERNAL_APPLICATIONS_AVAILABLE)
                addAction(Intent.ACTION_EXTERNAL_APPLICATIONS_UNAVAILABLE)
            })
        }
        @Suppress("DEPRECATION")
        registerReceiver(connectivity, IntentFilter(ConnectivityManager.CONNECTIVITY_ACTION))
        registerReceiver(familyPower, IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
        })
        registerReceiver(clockSet, IntentFilter().apply {
            addAction(Intent.ACTION_DATE_CHANGED)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
        })
        if (savedInstanceState == null && SystemClock.elapsedRealtime() < 3 * 60 * 1000L) openBootApp()
    }

    /** The first builds kept Home's order as a JSON array in "lite"; LayoutStore keeps it its own way. */
    private fun migrateOldLayout() {
        val old = getSharedPreferences("lite", MODE_PRIVATE)
        if (!old.contains("order") && !old.contains("hidden")) return
        val current = getSharedPreferences("layout", MODE_PRIVATE)
        if (!current.contains("initialized") && !current.contains("order") &&
            !current.contains("folders") && !current.contains("hidden")) {
            fun keys(value: Any?): List<String>? = when (value) {
                null -> emptyList()
                is Set<*> -> value.filterIsInstance<String>().takeIf { it.size == value.size }
                is String -> runCatching {
                    val array = org.json.JSONArray(value)
                    List(array.length()) { array.getString(it) }
                }.getOrNull()
                else -> null
            }
            val values = old.all
            val order = keys(values["order"]) ?: return
            val hidden = keys(values["hidden"]) ?: return
            val encodedOrder = order.distinct().joinToString(",")
            if (!current.edit().putString("order", encodedOrder)
                    .putStringSet("hidden", hidden.toSet()).putBoolean("initialized", true).commit()) return
            if (current.getString("order", null) != encodedOrder || current.getStringSet("hidden", null) != hidden.toSet()) return
        }
        old.edit().remove("order").remove("hidden").apply()
    }

    override fun onDestroy() {
        holiday.pause()
        wallpaperWork.shutdownNow()
        if (!::home.isInitialized) { destroyed = true; work.shutdownNow(); network.shutdownNow(); handler.removeCallbacksAndMessages(null); super.onDestroy(); return }
        destroyed = true
        layout.removeObserver(layoutChanged)
        backdropGeneration++
        Kids.onChange = {}
        Kids.onNotice = {}
        Kids.onBreakWarning = null
        runCatching { unregisterReceiver(removable) }
        mountNotices.reset()
        unregisterReceiver(packages)
        unregisterReceiver(connectivity)
        unregisterReceiver(familyPower)
        unregisterReceiver(clockSet)
        hideSaver()
        if (Glass.frost === publishedFrost) Glass.frost = null
        publishedFrost = null
        PhoneServer.stop(phoneOps)
        work.shutdownNow()
        network.shutdownNow()
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        holiday.focus(hasFocus)
        if (!hasFocus) directionalKeys.clear()
        if (hasFocus) hideBars()
        if (hasFocus && resumed && !destroyed && Kids.startupKind != null) checkFamilyPower()
        // A window of the TV's over the screensaver: one of its own keys was pressed, whose lift
        // then went to that window (Coocaa C10's hotkey popup, issue #915; as in the full app).
        if (!hasFocus && resumed && saver != null) hideSaver()
    }

    /**
     * TVs have no navigation bar; Android-x86 and a few boxes do. HIDE_NAVIGATION alone, without
     * 4.4's immersive flags: those show a "swipe down to exit full screen" dialog the first time,
     * and a remote has no way to swipe.
     */
    @Suppress("DEPRECATION")
    private fun hideBars() {
        val id = Resources.getSystem().getIdentifier("config_showNavigationBar", "bool", "android")
        val navBar = id != 0 && Resources.getSystem().getBoolean(id)
        root.systemUiVisibility = if (navBar) android.view.View.SYSTEM_UI_FLAG_HIDE_NAVIGATION else android.view.View.SYSTEM_UI_FLAG_LOW_PROFILE
    }

    private val trimHiddenArt = Runnable { if (!resumed) Shapes.trimMemory() }

    override fun onStop() {
        centerExit?.cancel()
        super.onStop()
        handler.removeCallbacks(trimHiddenArt)
        if (!isFinishing) handler.postDelayed(trimHiddenArt, ResourceBudget.current.trimAfterMs)
    }

    @Suppress("DEPRECATION")
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= TRIM_MEMORY_RUNNING_LOW && level != TRIM_MEMORY_UI_HIDDEN) {
            trimLiteArtwork()
        }
    }

    private val familyPower = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (Kids.startupKind == null || destroyed) return
            if (intent.action == Intent.ACTION_SCREEN_OFF) BootOpen.noteScreenOff(context)
            else if (intent.action == Intent.ACTION_SCREEN_ON && resumed) checkFamilyPower()
        }
    }

    private fun checkFamilyPower() {
        if (!Kids.enterOnPowerOn()) return
        pendingBootApp?.let(handler::removeCallbacks)
        pendingBootApp = null
        if (saver != null) hideSaver()
        if (panels.isNotEmpty()) closeAll()
        kidsChanged()
    }

    override fun onResume() {
        super.onResume()
        handler.removeCallbacks(trimHiddenArt)
        if (!::home.isInitialized) return
        saverTiming.invalidate()
        LiteHomeGuard.noteHomeVisible(this)
        LiteOnlineUpdates.homeResumed()
        resumed = true
        if (externalAppsChanged) queuePackageRefresh()
        if (magicView is StoryView) bindMagicTile()
        checkFamilyPower()
        holiday.resume()
        if (photoReturnPending) {
            photoReturnPending = false
            if (Wallpapers.rotateLocalPhotosOnReturn()) loadBackdrop()
        }
        home.setIconActive(true)
        LiteOnlineUpdates.check(this)
        PhoneServer.listen(this, phoneOps)
        Kids.saverShowing = saver != null
        Kids.homeInFront = true
        if (Kids.lock != null) kidsChanged()
        home.refreshClock()
        showNetwork()
        showWeather()
        refreshDaily()
        handler.removeCallbacks(weatherTick)
        weatherTick.run()
        resetIdle()
        work.execute { if (resumed && !destroyed) TclMs901Sources.backToStorage(applicationContext) }
        if (SystemIntents.settingsBounced(this)) handler.postDelayed({
            if (resumed && hasWindowFocus()) SystemIntents.showXiaomiSettingsPopup(this)
        }, 400)
    }

    override fun onPause() {
        taskDialog?.dismiss()
        handler.removeCallbacks(hideCapsule)
        hideCapsule.run()
        holiday.pause()
        portRequest++
        if (!::home.isInitialized) { super.onPause(); return }
        pendingBootApp?.let(handler::removeCallbacks)
        pendingBootApp = null
        handler.removeCallbacks(weatherTick)
        handler.removeCallbacks(dailyRetry)
        resumed = false
        (magicView as? StoryView)?.pause()
        home.pauseClock()
        home.setIconActive(false)
        Kids.homeInFront = false
        handler.removeCallbacks(idle)
        (panels.lastOrNull() as? AnnouncementSheet)?.let { closePanel() }
        hideSaver()
        // Back on Home the PIN is asked again (the full app relocks when an app opens).
        LiteSettings.relock()
        LiteOnlineUpdates.homePaused()
        super.onPause()
    }

    private val weatherTick = object : Runnable {
        override fun run() {
            if (!resumed || destroyed) return
            if (LiteSettings.showWeather || Kids.elderHome ||
                (LiteSettings.builtinWeather && Landscapes.weatherEligible(Wallpapers.selectedId))) {
                Weather.refreshIfStale({ network.execute(it) }) { handler.post { if (!destroyed && resumed) weatherReceived() } }
            }
            refreshDaily()
            handler.postDelayed(this, 60_000L)
        }
    }

    private val clockSet = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (!resumed || destroyed) return
            home.refreshClock()
            if (Landscapes.matches(Wallpapers.selectedId) || Wallpapers.selectedId == FamilyAlbum.ID) loadBackdrop()
            saver?.refreshTime()
            panels.forEach { (it as? ControlCenter)?.refreshTime() }
            refreshDaily(soon = true, newDay = intent.action == Intent.ACTION_DATE_CHANGED)
        }
    }

    private fun weatherReceived() {
        showWeather()
        (panels.lastOrNull() as? Personalize)?.weatherStatusChanged()
    }

    private fun showWeather() {
        if (Landscapes.matches(Wallpapers.selectedId) || Wallpapers.selectedId == FamilyAlbum.ID) loadBackdrop()
        home.updateWeather(if (LiteSettings.showWeather || Kids.elderHome) Weather.line(this) else null)
        bindMagicTile()
    }

    /** The Home key while Home is in front: back to the first tile, as the full app does. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (!::home.isInitialized) return
        // Some Skyworth/Coocaa firmwares answer Home by starting the home component themselves,
        // with no action and no category (7S77_M2, Android 8.0, issue #1508, the full app; not
        // tried on a Lite TV). Lite's own starts of this activity carry ACTION_MAIN.
        val homeByComponent = intent.action == null && intent.component?.packageName == packageName
        if (intent.hasCategory(Intent.CATEGORY_HOME) || homeByComponent) {
            if (intent.hasCategory(Intent.CATEGORY_HOME) && saver == null) Sounds.key(KeyEvent.KEYCODE_HOME)
            portRequest++
            if (LiteSettings.bootApp?.startsWith(SOURCE_KEY_PREFIX) == true) {
                pendingBootApp?.let(handler::removeCallbacks)
                pendingBootApp = null
            }
            TclMs901Sources.homeRequested()
            work.execute { if (resumed && !destroyed) TclMs901Sources.backToStorage(applicationContext) }
            hideSaver()
            closeAll()
            home.reset()
            kidsChanged()
        }
    }

    /** Keys whose press came here and which have not been lifted yet. */
    private val keysDown = HashSet<Int>()

    private val directionalKeys = DirectionalKeyFilter()

    override fun dispatchTouchEvent(event: android.view.MotionEvent): Boolean =
        holiday.touch(event) || super.dispatchTouchEvent(event)

    override fun dispatchKeyEvent(e: KeyEvent): Boolean {
        if (TvInputSafety.ignoreInHome(e)) return true
        if (holiday.key(e)) return true
        resetIdle()
        // A lift whose press never reached us still wakes the screensaver: some remotes' keys are
        // pressed for a vendor hotkey service and only lifted for the app (Coocaa C10, issue #915).
        val loneLift = e.action == KeyEvent.ACTION_UP && !e.isCanceled && !keysDown.contains(e.keyCode)
        if (e.action == KeyEvent.ACTION_DOWN) keysDown.add(e.keyCode) else keysDown.remove(e.keyCode)
        if (saver != null) {
            if (e.action == KeyEvent.ACTION_DOWN) {
                swallow = e.keyCode
                hideSaver()
            } else if (loneLift) {
                hideSaver()
            }
            return true
        }
        if (e.keyCode == swallow) {
            if (e.action == KeyEvent.ACTION_UP) swallow = -1
            return true
        }
        if (directionalKeys.consumes(e)) return true
        if (e.action == KeyEvent.ACTION_DOWN && e.repeatCount == 0) Sounds.key(e.keyCode)
        panels.lastOrNull()?.let { if (it.onKey(e)) return true; return super.dispatchKeyEvent(e) }
        if (home.canUseAppKeys && RemoteAppKeys.handle(this, e) { id ->
                val app = visibleKeyTargets().firstOrNull { it.key == id }
                if (app != null) launch(app)
                app != null
            }) return true
        if (home.onKey(e)) return true
        return super.dispatchKeyEvent(e)
    }

    // ---- loading ----

    /** "My Photos, in turn" on to its next photo when due: on coming back to Home and each minute while up. */
    private var capacityPending = false
    override fun minute() {
        if (!resumed || destroyed) return
        panels.forEach { (it as? ControlCenter)?.refreshTime() }
        if (Wallpapers.rotationDue() || Landscapes.matches(Wallpapers.selectedId)) loadBackdrop()
        refreshCapacity()
    }

    private fun refreshCapacity() {
        if (!resumed || destroyed || capacityPending || Kids.elderHome || !LiteSettings.showDeviceCapacity) return
        val display = LiteSettings.deviceCapacityDisplay
        capacityPending = true
        work.execute {
            val snapshot = DeviceCapacitySnapshot.read(applicationContext, display == DeviceCapacityDisplay.Detailed)
            handler.post {
                capacityPending = false
                if (!destroyed && resumed && !Kids.elderHome) {
                    if (display == LiteSettings.deviceCapacityDisplay) home.updateCapacity(snapshot)
                    else refreshCapacity()
                }
            }
        }
    }

    private var displayedBackdropKey: String? = null

    private var magicView: android.view.View? = null
    private var requestedCampCenter: Boolean? = null

    private fun refreshCampLayout() {
        if (Kids.effectiveWallpaper == Landscapes.FIRE && requestedCampCenter != (LiteSettings.clockPosition == 2)) {
            handler.removeCallbacks(bake)
            handler.postDelayed(bake, 180)
        }
    }

    private fun loadBackdrop() {
        if (destroyed) return
        requestedCampCenter = if (Kids.effectiveWallpaper == Landscapes.FIRE) LiteSettings.clockPosition == 2 else null
        home.bindAlbum(Kids.effectiveWallpaper==FamilyAlbum.ID){loadBackdrop()}
        val request = ++backdropGeneration
        val effective = Kids.effectiveWallpaper
        if (MagicAppView.reactive(effective) || effective == Wallpapers.AUTO) {
            if (displayedBackdropKey != effective) {
                home.sceneGlass = null
                displayedBackdropKey = effective
                backdrop = if (effective == Wallpapers.AUTO) Wallpapers.followTint(null) else ColorDrawable(0xff07101d.toInt())
                blurredPhoto = null
                wallpaperPicture = null
                publishedFrost = null
                Glass.frost = null
                home.setGlass(null)
                home.setWallpaperSamples(null)
            }
            applyHomeBackdrop()
            if (effective == Wallpapers.AUTO) refreshTint()
            return
        }
        val displayed = displayedBackdropKey
        wallpaperWork.execute {
            if (destroyed || request != backdropGeneration) return@execute
            val b = runCatching { Wallpapers.loadIfChanged(displayed) }
                .onFailure { Log.w(TAG, "wallpaper ${Wallpapers.selectedId}", it) }.getOrNull() ?: return@execute
            handler.post {
                if (destroyed || isFinishing || request != backdropGeneration) {
                    b.home.recycle(); b.frost.recycle()
                    return@post
                }
                displayedBackdropKey = b.key
                backdrop = BitmapDrawable(resources, b.home)
                blurredPhoto = if (Wallpapers.isPhotoBackground(effective))
                    BitmapDrawable(resources, b.frost).apply { isFilterBitmap = true } else null
                wallpaperPicture = b.home
                saver?.updateDesktopPicture(b.home)
                publishedFrost = b.frost
                Glass.frost = b.frost
                home.setGlass(b.frost)
                applyHomeBackdrop()
                panels.filterIsInstance<ControlCenter>().firstOrNull { it.floatingMain }?.let(::prepareControlCenterGlass)
            }
        }
    }

    private var magicSky: MagicSky? = null
    private var magicPosition = -1
    private var magicScene = -1
    private var weatherLayer: MagicWeatherLayer? = null
    private fun bindMagicTile() {
        if (!::home.isInitialized) return
        val view = magicView
        // A suspended scene still has a GPU display list. Keep it attached for a hot
        // return, but do not replay it underneath the opaque app grid or screen saver.
        val visible = if (saver != null) saver?.usesDesktopLayer == true else !inGrid
        view?.visibility = if (visible) View.VISIBLE else View.INVISIBLE
        val position = if (Kids.elderHome) 2 else LiteSettings.clockPosition
        val effective = Kids.effectiveWallpaper
        val sky = Wallpapers.sky(effective)
        val scene = when (effective) {
            Landscapes.VINYL -> Landscapes.RECORD
            Landscapes.SEA -> Wallpapers.scene(effective)
            else -> -1
        }
        if (magicSky != sky || magicPosition != position || scene != magicScene) {
            magicScene = scene
            weatherLayer = sky?.let { MagicWeatherLayer(it,true,position,.78f,scene) }
            magicSky = sky
            magicPosition = position
        }
        // Non-reactive scenes share a single static layer. No album re-encode on weather changes.
        home.stillWeather = if (view == null) weatherLayer else null
        if (view == null) return
        val sceneId = displayedBackdropKey
        val sink: (Bitmap) -> Unit = { sample ->
            if (!destroyed && magicView === view && displayedBackdropKey == sceneId) home.sceneGlass = sample
        }
        if (view is StoryView) {
            view.mist.publish = sink
            home.bindStory(view, displayedBackdropKey == Landscapes.DUO, position, weatherLayer,
                visible && resumed && panels.isEmpty())
            return
        }
        (view as MagicAppView).mist.publish = sink
        view.bind(ambientTile, playing = visible, weather = weatherLayer, shape = LiteSettings.magicShape, clockPosition = position,
            vinyl = displayedBackdropKey == Landscapes.VINYL)
    }

    private fun refreshTint() {
        val tile = ambientTile ?: return
        if (displayedBackdropKey != Wallpapers.AUTO || destroyed || saver != null || inGrid) return
        val request = ++backdropGeneration
        wallpaperWork.execute {
            if (destroyed || request != backdropGeneration) return@execute
            val tint = runCatching { Wallpapers.followTint(tile) }.getOrNull() ?: return@execute
            handler.post {
                if (destroyed || request != backdropGeneration || displayedBackdropKey != Wallpapers.AUTO || ambientTile !== tile) return@post
                backdrop = tint
                applyHomeBackdrop()
            }
        }
    }

    override fun storyLayoutChanged() {
        if (!destroyed && magicView is StoryView) bindMagicTile()
    }

    override fun ambientTileChanged(tile: Bitmap?) {
        ambientTile = tile
        if (inGrid) return
        refreshTint()
        bindMagicTile()
    }

    private fun applyHomeBackdrop() {
        if (saver != null || !::home.isInitialized) return
        if (MagicAppView.reactive(displayedBackdropKey)) {
            val story = Landscapes.story(displayedBackdropKey)
            if (magicView == null || story != (magicView is StoryView)) {
                magicView?.let { root.removeView(it) }
                magicView = (if (story) StoryView(this) else MagicAppView(this)).also {
                    root.addView(it, 0, FrameLayout.LayoutParams(-1,-1))
                }
            }
            bindMagicTile()
        } else {
            magicView?.let { root.removeView(it) }
            magicView = null
            home.sceneGlass = null
            bindMagicTile()
        }
        val picture = if (Wallpapers.blurStill) blurredPhoto ?: backdrop else backdrop
        home.setWallpaperSamples(if (blurredPhoto != null && Wallpapers.blurStill) publishedFrost else wallpaperPicture)
        if (picture != null && shownWindowBackdrop !== picture) {
            shownWindowBackdrop = picture
            window.setBackgroundDrawable(picture)
        }
    }

    private var dailyCheckedAt = 0L

    /**
     * Bing's photo of the day: looked at again when Home is back, at most every three hours, and
     * after a failed fetch as soon as a network comes up ([networkUp]) or half an hour on. Home
     * started at boot before Wi-Fi joined failed once and stayed in front, so it never looked
     * again (Lite in /system, ZTE W152D, Android 11, issue #1443). A clock change or a retry for an
     * unpublished picture bypasses the resume throttle (Aerial #1750).
     */
    private fun refreshDaily(networkUp: Boolean = false, soon: Boolean = false, newDay: Boolean = false) {
        val retry = soon || Wallpapers.dailyFailed && (networkUp || SystemClock.elapsedRealtime() - dailyCheckedAt >= DAILY_RETRY_MS)
        if (!retry && SystemClock.elapsedRealtime() - dailyCheckedAt < 3 * 60 * 60 * 1000L && dailyCheckedAt != 0L) return
        dailyCheckedAt = SystemClock.elapsedRealtime()
        handler.removeCallbacks(dailyRetry)
        network.execute {
            if (destroyed) return@execute
            val added = Wallpapers.refreshDaily(newDay)
            if (Wallpapers.dailyFailed || !Wallpapers.hasTodaysDaily()) handler.post {
                if (resumed && !destroyed && !isFinishing) {
                    handler.removeCallbacks(dailyRetry)
                    handler.postDelayed(dailyRetry, DAILY_RETRY_MS)
                }
            }
            if (!added) return@execute
            Wallpapers.rebuildList()
            handler.post {
                if (destroyed) return@post
                if (Wallpapers.selectedId.startsWith("daily:") || Wallpapers.resolve()?.kind == WallpaperKind.Daily) loadBackdrop()
                (panels.lastOrNull() as? Personalize)?.wallpapersChanged()
            }
        }
    }

    /** The face size the tiles were last loaded at (AppCatalog.faceW). */
    private var loadedFaceW = 0
    private var loadedCorner = HomeView.CORNER

    /** Another number of apps a row: the faces again at the new size, as the full app's artwork. */
    private fun refaceIfResized() {
        if (loadedFaceW == 0 || (loadedFaceW == AppCatalog.faceW && loadedCorner == HomeView.CORNER)) return
        folderTiles.clear()
        loadApps()
    }

    private fun loadApps(retry: Boolean = true) {
        if (destroyed) return
        refreshPorts()
        loadedFaceW = AppCatalog.faceW
        loadedCorner = HomeView.CORNER
        work.execute {
            if (destroyed) return@execute
            val started = System.currentTimeMillis()
            // Home first, with stand-ins for tiles not made yet; then the real ones as they come.
            val first = try {
                AppCatalog.load(this, quick = true)
            } catch (e: Exception) {
                Log.w(TAG, "Application list unavailable", e)
                if (retry && !destroyed) handler.postDelayed({ loadApps(retry = false) }, 1_000)
                return@execute
            }
            Log.i(TAG, "${first.size} apps in ${System.currentTimeMillis() - started} ms")
            handler.post { if (!destroyed && !isFinishing) {
                handler.removeCallbacks(publishArtwork)
                pendingArtwork.clear()
                all = first
                arrange()
            } }
            // One new app must not re-decode and republish every already-cached tile.
            val missing = first.mapNotNullTo(HashSet()) { if (it.placeholder) it.key else null }
            if (missing.isNotEmpty()) {
                val list = try {
                    AppCatalog.load(this, onlyPackages = missing) { batch ->
                        handler.post { if (!destroyed && !isFinishing) replace(batch) }
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "Application artwork unavailable", e)
                    if (retry && !destroyed) handler.postDelayed({ loadApps(retry = false) }, 1_000)
                    return@execute
                }
                Log.i(TAG, "${list.size} tiles made in ${System.currentTimeMillis() - started} ms")
            }
            AppCatalog.prune(this, first.mapTo(HashSet()) { it.key })
            // The icon library's pictures, once Home is up; new ones redraw those tiles.
            try {
                network.execute {
                    if (!destroyed && runCatching { IconLibrary.refresh(AppCatalog.installed) }.getOrDefault(false))
                        handler.post { if (!destroyed) reload.run() }
                }
            } catch (_: java.util.concurrent.RejectedExecutionException) {
                // Activity was destroyed while its last tile batch was finishing.
            }
        }
    }

    // Worker callbacks arrive in order. Coalesce bursts and never apply a queued
    // batch to the next catalog, even if the package names have not changed.
    private val pendingArtwork = HashMap<String, AppEntry>()
    private val publishArtwork = Runnable {
        if (!destroyed && !isFinishing && pendingArtwork.isNotEmpty()) {
            all = all.map { pendingArtwork[it.key] ?: it }
            pendingArtwork.clear()
            arrange()
        }
    }

    private fun replace(batch: List<AppEntry>) {
        if (batch.isEmpty()) return
        if (pendingArtwork.isEmpty()) handler.postDelayed(publishArtwork, 16L)
        for (entry in batch) pendingArtwork[entry.key] = entry
    }

    private val reload = Runnable { loadApps() }

    /**
     * A network or VPN coming or going (a VPN's tunnel sends CONNECTIVITY_ACTION too). The pill
     * showed Wi-Fi whatever the network until it took the VPN badge (issue #809).
     */
    private val connectivity = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            showNetwork()
            val connected = runCatching {
                (getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager).activeNetworkInfo?.isConnected == true
            }.getOrDefault(false)
            if (!connected) return
            // What failed before the network was there (issue #1443).
            if (Wallpapers.dailyFailed) refreshDaily(networkUp = true)
            Weather.refreshIfStale({ network.execute(it) }, networkUp = true) { handler.post { if (!destroyed) weatherReceived() } }
        }
    }

    private val dailyRetry = Runnable { refreshDaily(soon = true) }

    private fun showNetwork() {
        work.execute {
            val net = ControlCenter.network(this)
            handler.post {
                if (!destroyed) {
                    home.setBarNetwork(net)
                    panels.forEach { (it as? ControlCenter)?.updateNetwork(net) }
                }
            }
        }
    }

    private var externalAppsChanged = false
    private val packageRefresh = Runnable {
        if (destroyed || (externalAppsChanged && !resumed)) return@Runnable
        externalAppsChanged = false
        reload.run()
    }
    private fun queuePackageRefresh() {
        handler.removeCallbacks(packageRefresh)
        handler.postDelayed(packageRefresh, 500)
    }

    private val packages = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_EXTERNAL_APPLICATIONS_AVAILABLE ||
                intent.action == Intent.ACTION_EXTERNAL_APPLICATIONS_UNAVAILABLE) {
                externalAppsChanged = true
                if (!resumed) return
            }
            queuePackageRefresh()
        }
    }

    /** Home's tiles, as the full app's HomeViewModel.arrange: names from the phone page first. */
    private fun arrange() {
        val named = (if (portTiles.isEmpty()) all else all + portTiles).map { e -> AppNames.of(e.key)?.let(e::named) ?: e }
        val arranged = layout.arrange(named) { folder, inside -> folderEntry(folder, folderTile(folder, inside)) }
        ownerApps = arranged.home
        arrangedRevision = layout.revision
        folderApps = arranged.folders
        folderTiles.keys.removeAll { folderApps[it].isNullOrEmpty() }
        hiddenApps = arranged.hidden
        // Every app Kids and Elders mode can show: Home's with each folder's in its place, then the hidden ones.
        kidsCandidates = arranged.home.flatMap { e -> e.folder?.let { arranged.folders[it.id].orEmpty() } ?: listOf(e) } + arranged.hidden
        if (portTiles.isNotEmpty()) kidsCandidates = kidsCandidates.filterNot { it.key.startsWith(SOURCE_KEY_PREFIX) }
        if (Kids.enabled) Kids.notePackages(kidsCandidates.filter { it.key in Kids.allowed }.mapTo(HashSet()) { it.component.packageName })
        home.setApps(if (Kids.active) Kids.allowed.mapNotNull { k -> kidsCandidates.firstOrNull { it.key == k } } else arranged.home)
        refreshOpenFolder(panels, folderApps, ::closePanel)
    }

    /** A folder's picture, made again only when what it shows changes. */
    private fun folderTile(folder: Folder, inside: List<AppEntry>): Bitmap {
        // The package stays the same when its picture changes on the phone page.
        val shown = inside.take(9).map { it.tile }
        folderTiles[folder.id]?.takeIf { it.first == shown }?.let { return it.second }
        val art = TileFactory.forFolder(shown)
        val face = Shapes.face(art, AppCatalog.faceW, AppCatalog.faceH, Ui.px((if (LiteSettings.iconShape == 0) 12f else HomeView.CORNER) * HomeView.FOCUS_SCALE), Ui.px(0.5f * HomeView.FOCUS_SCALE))
        art.recycle()
        folderTiles[folder.id] = shown to face
        return face
    }

    /** Any app by its key, on Home, in a folder or hidden. */
    private fun entry(key: String): AppEntry? =
        home.apps.firstOrNull { it.key == key } ?: folderApps.values.flatten().firstOrNull { it.key == key } ?: hiddenApps.firstOrNull { it.key == key }

    // ---- HomeView.Host ----

    private var taskDialog: android.app.Dialog? = null

    private fun openTasks() {
        val owner = panels.lastOrNull()
        fun allowed() = panels.lastOrNull() === owner && saver == null && !Kids.active && resumed && !destroyed &&
            !LiteSettings.notifyLockedDesktop(this)
        if (!allowed() || taskDialog?.isShowing == true) return
        fun current(key: String) = visibleKeyTargets().firstOrNull { it.key == key }
        val entries = visibleKeyTargets().toList()
        taskDialog = showTaskPanel(this, entries.associate { it.key to it.component.packageName },
            entries.filter { it.removable }.map { it.component.packageName }.toSet(),
            includeUnreported = false,
            card = { key -> current(key)?.let { TaskCard(it.key,it.label,it.tile) } }, allowed = ::allowed,
            system = if (!LiteHomeGuard.connected() || android.os.Build.VERSION.SDK_INT < 21) null else ({
                if (allowed()) verifyParentIfConfigured {
                    if (allowed()) {
                        closeAll()
                        if (!LiteHomeGuard.showSystemTasks()) android.widget.Toast.makeText(
                            this, R.string.task_unavailable, android.widget.Toast.LENGTH_SHORT).show()
                    }
                }
            }),
            details = { pkg -> if (allowed()) verifyParentIfConfigured {
                if (allowed() && visibleKeyTargets().any { it.component.packageName == pkg }) {
                    closeAll()
                    open(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        android.net.Uri.fromParts("package",pkg,null)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
            } },
        ) { key, _ ->
            if (allowed()) current(key)?.let { selected ->
                closeAll()
                launch(selected)
            }
        }.also { dialog ->
            dialog.setOnDismissListener { if (taskDialog === dialog) { taskDialog = null; if (resumed) resetIdle() } }
        }
    }

    private fun visibleKeyTargets() = (home.apps.asSequence() + folderApps.values.asSequence().flatten())
        .filter { it.folder == null && !it.key.startsWith(SOURCE_KEY_PREFIX) }

    override fun launch(app: AppEntry) = launch(app, parentVerified = false)

    private fun launch(app: AppEntry, parentVerified: Boolean) {
        // Kids and Elders mode opens only its own tiles, and none while locked.
        if (Kids.active && (app.key !in Kids.allowed || Kids.lock != null)) return
        if (app.key.startsWith(SOURCE_KEY_PREFIX)) { if (!Kids.active) openPort(app.key); return }
        try {
            // Keep vendor route discovery inside the launch recovery boundary as well.
            // The TV's settings sit behind the parental PIN, as in the full app.
            if (!parentVerified && LiteSettings.pinSet &&
                (AppCatalog.isSettingsTile(app.key) || isSettingsApp(app.component.packageName))) {
                verifyParentIfConfigured { launch(app, parentVerified = true) }
                return
            }
            if (parentVerified) Kids.allowParentSettings(true)
            if (app.folder == null && (AppCatalog.isSettingsTile(app.key) || XgimiPanel.isStub(app.component))) {
                if (!SystemIntents.openSettingsTile(this, app.launchIntent())) {
                    Kids.allowParentSettings(false)
                    Toast.makeText(this, R.string.unavailable, Toast.LENGTH_SHORT).show()
                }
                return
            }
            startActivity(app.launchIntent())
            photoReturnPending = true
        } catch (t: Throwable) {
            Kids.allowParentSettings(false)
            Log.w(TAG, "could not open ${app.key}", t)
            if (t is SecurityException && openStandIn(app)) return
            Toast.makeText(this, getString(R.string.launch_failed, app.label), Toast.LENGTH_SHORT).show()
        }
    }

    /**
     * An entry of the same page that Aerial may start, for one that needs a permission it cannot
     * hold: Xiaomi's PatchWall lists `.MainActivityUserMode`, which requires its signature
     * permission HOME_STATE, beside `.MainActivity`, which shows the same home and needs none
     * (MiTV-ANSP0, Android 9, issue #971; the full app's StandIn).
     */
    private fun openStandIn(app: AppEntry): Boolean {
        val pkg = app.component.packageName
        val blocked = app.component.className
        val open = runCatching {
            packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).setPackage(pkg), 0)
        }.getOrNull().orEmpty().mapNotNull { r ->
            val a = r.activityInfo ?: return@mapNotNull null
            val allowed = a.exported && (a.permission == null ||
                checkPermission(a.permission, android.os.Process.myPid(), android.os.Process.myUid()) == PackageManager.PERMISSION_GRANTED)
            if (allowed) a.name else null
        }
        val name = open.filter { it != blocked && blocked.startsWith(it) }.maxByOrNull { it.length } ?: return false
        return runCatching {
            startActivity(Intent(Intent.ACTION_MAIN).setComponent(ComponentName(pkg, name)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.isSuccess
    }

    private fun isSettingsApp(pkg: String) = pkg in SETTINGS_APPS ||
        runCatching { packageManager.resolveActivity(Intent(Settings.ACTION_SETTINGS), 0)?.activityInfo?.packageName == pkg }.getOrDefault(false)

    override fun openFolder(folder: AppEntry) {
        val f = folder.folder ?: return
        val inside = folderApps[f.id] ?: return
        showPanel(FolderView(this, ::closePanel, f.id, f.name, inside, launch = ::launch, menu = { app, tile -> openMenu(app, tile) },
            moveTo = { key, target -> layout.moveInFolder(key, target); arrange() }), keepBelow = false)
    }

    override fun openMenu(app: AppEntry, tile: android.view.View) {
        // Nothing to rearrange in Kids and Elders mode (#1013), nor on a locked Home: say where it unlocks.
        if (Kids.active) return
        if (LiteSettings.notifyLockedDesktop(this)) return
        showMenu(app, tileRect(tile), MenuPage.Main)
    }

    private enum class MenuPage { Main, Folders, Rename }

    /**
     * A tile's menu, as the full app's AppMenu: an app's (move or take out of its folder, into a
     * folder, hide, the phone page's picture, info, what the TV starts on, uninstall), or a
     * folder's (move, rename, ungroup). Sub-pages come back to the main page with Back.
     */
    private fun showMenu(app: AppEntry, anchor: android.graphics.RectF, page: MenuPage) {
        val folder = app.folder
        val holder = layout.folderHolding(app.key)
        val rows = ArrayList<MenuRow>()
        fun add(glyph: Glyph, text: Int, trailing: String? = null, destructive: Boolean = false, action: () -> Unit) {
            rows += MenuRow(this, glyph, getString(text), trailing, destructive, plate = true, labelSize = 16f).apply { this.action = action }
        }
        fun addText(glyph: Glyph, text: String, action: () -> Unit) {
            rows += MenuRow(this, glyph, text, plate = true, labelSize = 16f).apply { this.action = action }
        }
        fun confirmed(glyph: Glyph, label: Int, prompt: TilePrompt, action: () -> Unit) {
            add(glyph, label, destructive = prompt == TilePrompt.Uninstall) {
                val menu = panels.lastOrNull() as? TileMenu ?: return@add
                val dialog = prompt.show(this, app.label) {
                    if (panels.lastOrNull() === menu && !destroyed && resumed && !Kids.active &&
                        !LiteSettings.notifyLockedDesktop(this)) action()
                }
                menu.showPrompt(dialog)
            }
        }
        var title = app.label
        when (page) {
            MenuPage.Main -> if (folder != null) {
                add(Glyph.Move, R.string.menu_move) { closeMenu(); home.startMove(app) }
                add(Glyph.Pencil, R.string.menu_rename_folder, "›") { showMenu(app, anchor, MenuPage.Rename) }
                confirmed(Glyph.Folder, R.string.menu_ungroup, TilePrompt.Ungroup) { closeMenu(); layout.ungroup(folder.id); folderTiles.remove(folder.id); arrange() }
            } else {
                // In a folder too: its apps keep an order of their own (issue #1344).
                add(Glyph.Move, R.string.menu_move) {
                    closeMenu()
                    val open = panels.lastOrNull() as? FolderView
                    if (open == null && holder == null) home.startMove(app)
                    else if (open != null && open.folderId == holder?.id) open.startMove(app.key)
                }
                if (holder != null) add(Glyph.Folder, R.string.menu_out_of_folder) { closeMenu(); layout.takeOutOfFolder(app.key); arrange() }
                add(Glyph.Folder, R.string.menu_to_folder, "›") { showMenu(app, anchor, MenuPage.Folders) }
                if (app.key.startsWith(SOURCE_KEY_PREFIX)) {
                    add(Glyph.Input, R.string.v5_port) { closeMenu(); editSourcePins(app.key) }
                    add(Glyph.EyeSlash, R.string.v5_unpin) {
                        closeMenu()
                        updatePortPins(LitePorts.pinned(this) - app.key)
                    }
                } else {
                confirmed(Glyph.EyeSlash, R.string.menu_hide, TilePrompt.Hide) { closeMenu(); layout.hide(app.key); arrange() }
                // A picture chosen on the phone page; changing it is done there.
                if (CustomIcons.cachedPresence(app.key) ?: CustomIcons.has(app.key)) add(Glyph.Photo, R.string.menu_reset_icon) {
                    closeMenu()
                    CustomIcons.clear(app.key)
                    reload.run()
                }
                confirmed(Glyph.Info, R.string.menu_info, TilePrompt.Info) {
                    closeAll()
                    showPanel(AppInfoSheet(this, ::closePanel, app.label, app.component.packageName, ::verifyParentIfConfigured))
                }
                }
                // What the TV starts on, for homes that switch it on to watch something.
                val boots = LiteSettings.bootApp == app.key
                add(if (boots) Glyph.Check else Glyph.Power, if (boots) R.string.menu_boot_off else R.string.menu_boot_on) {
                    closeMenu()
                    val before = LiteSettings.bootApp
                    PortDialogs.confirm(this, app.label, !boots && before != null) {
                        if (Kids.active || LiteSettings.notifyLockedDesktop(this) ||
                            before != LiteSettings.bootApp || destroyed || !resumed) return@confirm
                        LiteSettings.chooseBootApp(if (boots) null else app.key)
                    }
                }
                if (app.removable) confirmed(Glyph.Trash, R.string.menu_uninstall, TilePrompt.Uninstall) {
                    closeAll()
                    val pkg = app.component.packageName
                    val uninstall = {
                        if (!SystemIntents.requestUninstall(this, pkg)) {
                            showPanel(AppInfoSheet(this, ::closePanel, app.label, pkg, ::verifyParentIfConfigured))
                            Toast.makeText(this, R.string.lite_system_uninstall_unavailable, Toast.LENGTH_LONG).show()
                        }
                    }
                    if (pkg == packageName) verifyParentIfConfigured(uninstall) else uninstall()
                }
            }
            MenuPage.Folders -> {
                title = getString(R.string.menu_to_folder)
                add(Glyph.Folder, R.string.menu_new_folder) { closeMenu(); putInFolder(app, null) }
                // The folder the app is already in is not offered.
                for (f in layout.folders().filter { it.id != holder?.id }) addText(Glyph.Folder, f.name) {
                    closeMenu()
                    // An absent destination would otherwise silently create a new folder.
                    if (f in layout.folders()) putInFolder(app, f.id)
                }
            }
            MenuPage.Rename -> {
                title = getString(R.string.menu_rename_folder)
                if (folder != null) add(Glyph.Pencil, R.string.menu_custom_folder_name, "›") {
                    editFolderName(this, folder.name) { name ->
                        layout.renameFolder(folder.id, name)
                        closeMenu()
                        arrange()
                    }
                }
                val current = folder?.name
                // The folder's own name first, ticked, so OK on it changes nothing.
                val names = resources.getStringArray(R.array.folder_names).toList()
                for (name in listOfNotNull(current) + names.filter { it != current }) {
                    addText(if (name == current) Glyph.Check else Glyph.Pencil, name) {
                        closeMenu()
                        folder?.let { layout.renameFolder(it.id, name); arrange() }
                    }
                }
            }
        }
        // A sub-page replaces the main one; Back goes to it again.
        if (panels.lastOrNull() is TileMenu) panels.removeAt(panels.size - 1).also { root.removeView(it) }
        val back: () -> Unit = if (page == MenuPage.Main) ::closeMenu else { { showMenu(app, anchor, MenuPage.Main) } }
        val menu = TileMenu(this, back, title, anchor, rows, app)
        // A pointer click can already be queued when a refresh dismisses or replaces its menu.
        for (row in rows) {
            val action = row.action
            row.action = { if (panels.lastOrNull() === menu) action() }
        }
        showPanel(menu, keepBelow = true)
    }

    private fun closeMenu() {
        if (panels.lastOrNull() is TileMenu) closePanel()
    }

    /** As the full app's putInFolder: a new folder is named after what the app is, numbered when taken. */
    private fun putInFolder(app: AppEntry, id: String?) {
        val names = resources.getStringArray(R.array.folder_names)
        // Firmware apps are what most folders on a TV are for.
        val base = if (!app.removable) names[0] else getString(R.string.folder_default)
        val taken = layout.folders().map { it.name }.toSet()
        val name = generateSequence(1) { it + 1 }.map { if (it == 1) base else "$base $it" }.first { it !in taken }
        layout.putInFolder(app.key, id, name)
        arrange()
    }

    /** Where [tile]'s picture is on screen, at its focused size. */
    private fun tileRect(tile: android.view.View): android.graphics.RectF {
        val loc = IntArray(2)
        tile.getLocationInWindow(loc)
        val ext = Ui.px(HomeView.TILE_EXT) * tile.scaleX
        // getLocationInWindow gives the scaled view's top left.
        return android.graphics.RectF(loc[0] + ext, loc[1] + ext, loc[0] + tile.width * tile.scaleX - ext, loc[1] + tile.height * tile.scaleY - ext)
    }

    override fun openControlCenter() = showControlCenter(CcPage.Main)

    override fun openWallpaperSettings() = openPersonalize(0)

    private fun overSettingsPage() = panels.any { it is Personalize || it is KidsSetup || it is SupportSheet }

    override fun openNetworkSettings() {
        if (Kids.active) return
        verifyParentIfConfigured {
            if (Kids.active) return@verifyParentIfConfigured
            if (SystemIntents.openNetworkPage(this, home.ethernet) || SystemIntents.openSettings(this)) closeAll()
            else Toast.makeText(this, R.string.lite_system_network_unavailable, Toast.LENGTH_LONG).show()
        }
    }

    override fun activateShortcut(shortcut: DesktopShortcut) {
        if (Kids.active) return
        val fromDesktop = panels.isEmpty()
        when (shortcut) {
            DesktopShortcut.Input -> {
                if (SystemIntents.xiaomiInputs(this).isNotEmpty() || SystemIntents.hasMstarInputFirmware(this))
                    showControlCenter(CcPage.Inputs, fromDesktop)
                else if (SystemIntents.openInputsPanel(this) || SystemIntents.openInputPicker(this)) closeAll()
                else showControlCenter(CcPage.Inputs, fromDesktop)
            }
            DesktopShortcut.Network -> openNetworkSettings()
            DesktopShortcut.Clean -> openTasks()
            DesktopShortcut.Gift -> holiday.playFromGift()
            DesktopShortcut.Power -> showControlCenter(CcPage.Power, fromDesktop)
            DesktopShortcut.PhoneSettings -> openPhoneSettings()
            DesktopShortcut.Wallpaper -> {
                if (LiteSettings.notifyLockedDesktop(this)) return
                val changed = Wallpapers.shuffle()
                if (changed) loadBackdrop()
                showCapsule(getString(if (changed) R.string.cc_wallpaper_changed else R.string.lite_shuffle_unavailable),
                    Glyph.HaloChangeWallpaper)
            }
        }
    }

    private var capsule: View? = null
    private val hideCapsule = Runnable {
        capsule?.let { root.removeView(it) }
        capsule = null
    }

    @Suppress("DEPRECATION")
    private fun showCapsule(message: String, glyph: Glyph) {
        handler.removeCallbacks(hideCapsule)
        hideCapsule.run()
        val capsuleInk = if (::home.isInitialized) home.clock.ink else android.graphics.Color.WHITE
        val darkInk = android.graphics.Color.green(capsuleInk) < 128
        val view = android.widget.LinearLayout(this).apply {
            gravity = android.view.Gravity.CENTER_VERTICAL
            setPadding(Ui.pxi(20f), Ui.pxi(12f), Ui.pxi(20f), Ui.pxi(12f))
            setBackgroundDrawable(android.graphics.drawable.GradientDrawable().apply {
                val style = if (Kids.active) 0 else LiteSettings.plateStyle
                setColor(DockSize.glassWash(style, darkInk, false))
                setStroke(Ui.pxi(1f).coerceAtLeast(1), DockSize.glassRim(style))
                cornerRadius = Ui.px(36f)
            })
            addView(GlyphView(context, glyph, 16f, capsuleInk))
            addView(android.widget.TextView(context).apply {
                text = message
                maxWidth = Ui.pxi(452f)
                maxLines = 2
                ellipsize = android.text.TextUtils.TruncateAt.END
                setPadding(Ui.pxi(10f), 0, 0, 0)
                setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, Ui.px(15f))
                setTextColor(capsuleInk)
                typeface = Ui.font(600, 15f)
            })
        }
        root.addView(view, FrameLayout.LayoutParams(-2, -2, android.view.Gravity.TOP or android.view.Gravity.CENTER_HORIZONTAL).apply {
            topMargin = Ui.pxi(24f)
        })
        capsule = view
        handler.postDelayed(hideCapsule, if (glyph == Glyph.Elders) 6500L else 3000L)
    }

    private fun showControlCenter(page: CcPage, fromDesktop: Boolean = false, returnFrom: CcPage? = null) {
        val fromSettings = page == CcPage.Update && panels.lastOrNull() is Personalize
        if (!fromSettings) closeAll()
        fun leaveMode() {
            Kids.leave()
            closeAll()
        }
        fun navigate(target: CcPage) {
            if ((fromDesktop || fromSettings) && target == CcPage.Main) closePanel()
            else showControlCenter(target, fromDesktop, page)
        }
        val panel = ControlCenter(
            this, {
                val parent = page.backPage(fromDesktop)
                if (parent != null) navigate(parent)
                else if (page == CcPage.Main) dismissControlCenter()
                else closePanel()
            }, page,
            open = {
                if (page != CcPage.Setup && page != CcPage.ManualSetup) closeAll()
                open(it)
            },
            locked = ::verifyParentIfConfigured,
            personalize = { openPersonalize() },
            jumpToSetting = { tab, row -> openPersonalize(tab, row) },
            wallpaper = { openPersonalize(0) },
            screensaver = { openPersonalize(3) },
            showSupport = { showPanel(SupportSheet(this, ::closePanel, ::whenUnlocked), keepBelow = true) },
            colorChanged = { home.applySettings(); showWeather() },
            goTo = ::navigate,
            returnFrom = returnFrom,
            resumeFrom = closingCenter,
            bootLabel = LiteSettings.bootApp?.let { pkg -> entry(pkg)?.label ?: pkg },
            clearBoot = { LiteSettings.chooseBootApp(null); showControlCenter(CcPage.Main) },
            noInputs = { Toast.makeText(this, R.string.lite_inputs_unavailable, Toast.LENGTH_LONG).show() },
            kidsLeave = { if (Kids.kidsActive) whenVerified(::leaveMode) else leaveMode() },
            kidsToggle = ::toggleKidsShortcut,
            shortcut = ::activateShortcut,
        )
        home.barNetwork?.let(panel::updateNetwork)
        if (panel.floatingMain && !panel.hasFrost) {
            // Never sample a panel which is still fading out over the desktop.
            prepareControlCenterGlass(panel, sample = returnFrom == null && closingCenter == null)
        }
        showPanel(panel, keepBelow = fromSettings)
    }

    private fun prepareControlCenterGlass(panel: ControlCenter, sample: Boolean = false) {
        val generation = ++panel.frostGeneration
        if (ResourceBudget.current.staticGlass(window.decorView.isHardwareAccelerated) ||
            liteMotion(this) == TvMotion.Off) return
        panel.animatedBackdrop = true
        ControlCenterFrost.sample(if (sample) window else null) { picture ->
            if (destroyed || generation != panel.frostGeneration) picture?.recycle()
            else bakePanel(panel, generation, picture)
        }
    }

    private fun bakePanel(panel: ControlCenter, generation: Int, picture: Bitmap?) {
        val wallpaper = Glass.frost
        val ambient = ambientTile.takeIf { magicView != null || wallpaper == null }
        val width = Ui.screenW.toFloat()
        val height = Ui.screenH.toFloat()
        wallpaperWork.execute {
            if (destroyed || generation != panel.frostGeneration) { picture?.recycle(); return@execute }
            val glass = picture?.let(ControlCenterFrost::diffuse) ?: ControlCenterFrost.bake(width, height, wallpaper, emptyList(), wallpaperOnly = true, ambient = ambient)
            // The worker owns this finished frame. Queue its upload before the
            // panel starts cross-fading; no second copy or change to the fade.
            if (picture != null && android.os.Build.VERSION.SDK_INT >= 24) runCatching { glass.prepareToDraw() }
            handler.post {
                if (!destroyed && panel in panels && generation == panel.frostGeneration) panel.setFrostedHome(glass) else glass.recycle()
            }
        }
    }

    internal fun settingsAction(id: Int) {
        when (id) {
            R.string.cc_setup_title, R.string.local_permissions_title -> { closeAll(); showControlCenter(CcPage.Setup) }
            R.string.local_manual_title -> verifyParentIfConfigured { closeAll(); showControlCenter(CcPage.ManualSetup) }
            R.string.halo_ann_entry -> (Announcements.unread() ?: Announcements.available())?.let {
                showPanel(AnnouncementSheet(this, it, ::closePanel), keepBelow = true)
            }
            R.string.halo_update_manage -> showControlCenter(CcPage.Update)
            R.string.cc_support_feedback -> showPanel(SupportSheet(this, ::closePanel, ::whenUnlocked), keepBelow = true)
            R.string.map_title -> verifyParentIfConfigured {
                val sheet = panels.lastOrNull() as? Personalize ?: return@verifyParentIfConfigured
                RemoteAppKeys.Menu(this, visibleKeyTargets().map { it.key to it.label }.toList()) { page ->
                    RemoteAppKeys.capture(this, page) { sheet.showKeyPage(page) }
                }.overview()
            }
            R.string.halo_lite_wallpaper -> openPersonalize(0, fromSettings = true)
            R.string.wp_screensaver -> openPersonalize(3, fromSettings = true)
            R.string.v5_edit -> verifyParentIfConfigured {
                ControlEditor(this, OutputDevice.showsVolume(this), true,
                    onInteraction = { resetIdle() }, lite = true) {}.show()
            }
        }
    }

    private fun openPersonalize(initialTab: Int = 7, initialRow: Int = 0, fromSettings: Boolean = false) {
        val localGallery = initialTab == LOCAL_WALLPAPER_TAB
        if ((initialTab == 0 || initialTab == 3 || localGallery) && LiteSettings.notifyLockedDesktop(this)) return
        if (!localGallery && !fromSettings) closeAll()
        val close: () -> Unit = if (localGallery || fromSettings) ::closePanel else { { closeAll(); showControlCenter(CcPage.Main) } }
        showPanel(Personalize(
            this, close,
            hiddenCount = hiddenApps.size,
            previewApps = { home.apps },
            previewWallpaper = { wallpaperPicture ?: publishedFrost },
            onWallpaper = {
                applyHomeBackdrop()
                // Baking takes a moment on these CPUs: only the one the owner stops on.
                handler.removeCallbacks(bake)
                handler.postDelayed(bake, 500)
            },
            onLayout = {
                home.applySettings()
                refreshCampLayout()
                showWeather()
                refaceIfResized()
                if (!home.hasCapacitySample) refreshCapacity()
            },
            onHidden = { whenUnlocked(::openHidden) },
            // Locking needs nothing; unlocking, the PIN where one is set.
            onHomeLock = { on ->
                if (on) { LiteSettings.chooseHomeLocked(true); refreshPersonalize() }
                else verifyParentIfConfigured { LiteSettings.chooseHomeLocked(false); refreshPersonalize() }
            },
            onWeatherRefresh = { phoneOps.weatherChanged() },
            onWeatherCity = { city ->
                network.execute {
                    val found = Weather.choose(city)
                    handler.post {
                        if (destroyed) return@post
                        if (found) {
                            refreshPersonalize()
                            phoneOps.weatherChanged()
                        } else Toast.makeText(this, R.string.weather_city_failed, Toast.LENGTH_LONG).show()
                    }
                }
            },
            onBing = { showPanel(BingSheet(this, ::closePanel) { id ->
                Wallpapers.select(id)
                closePanel()
                loadBackdrop()
                (panels.lastOrNull() as? Personalize)?.wallpapersChanged()
            }, keepBelow = true) },
            onLocalPhotos = { openPersonalize(LOCAL_WALLPAPER_TAB) },
            onSaverNow = { closeAll(); showSaver() },
            initialTab = initialTab,
            initialRow = initialRow,
            onPin = { on ->
                if (on) showPanel(PinPad(this, ::closePanel, PinPad.Mode.Create, settingsPage = overSettingsPage()) { closePanel(); refreshPersonalize() }, keepBelow = true)
                // Kids mode cannot be left without a PIN: it goes with it.
                else verifyParentIfConfigured {
                    LiteSettings.choosePin(null)
                    if (Kids.kind == KidsKind.Kids) Kids.chooseEnabled(false)
                    refreshPersonalize()
                }
            },
            onKids = ::setUpKids,
        ), keepBelow = localGallery || fromSettings || panels.lastOrNull() is ControlCenter)
    }

    private fun refreshPersonalize() { (panels.lastOrNull() as? Personalize)?.refreshChips() }

    private fun openPhoneSettings() {
        showPanel(LitePhoneSettings(this, ::closePanel), keepBelow = true)
    }

    private val bake = Runnable { loadBackdrop() }

    internal fun recoverApps()=whenUnlocked {
        AppRecovery.open(this,(home.apps+folderApps.values.flatten()).mapTo(HashSet()){it.key},
            hiddenApps.associate{it.key to it.label},{!Kids.active && !destroyed},
            {key->layout.unhide(key);arrange()},{loadApps()})
    }

    private fun openHidden() {
        showPanel(HiddenApps(this, ::closePanel, hiddenApps) { app ->
            layout.unhide(app.key)
            arrange()
            closePanel()
            if (hiddenApps.isNotEmpty()) openHidden()
        }, keepBelow = true)
    }

    // ---- Kids and Elders mode ----

    private var kidsCandidates: List<AppEntry> = emptyList()
    private var kidsWas: KidsKind? = null
    private var familyDesktopWas: FamilyDesktop? = null

    private fun setUpKids(kind: KidsKind) {
        if (kind == KidsKind.Kids && !LiteSettings.pinSet) {
            showPanel(PinPad(this, ::closePanel, PinPad.Mode.Create, settingsPage = overSettingsPage()) { closePanel(); openKidsSetup(kind) }, keepBelow = true)
        } else whenUnlocked { openKidsSetup(kind) }
    }

    private fun openKidsSetup(kind: KidsKind) {
        showPanel(KidsSetup(this, ::closePanel, kidsCandidates, kind) {
            fun enter() {
                Kids.chooseKind(kind)
                if (!Kids.enabled) Kids.chooseEnabled(true)
                closeAll()
                Kids.start()
                Kids.changedElsewhere()
            }
            if (Kids.kidsActive) verifyParentIfConfigured(::enter)
            else if (kind == KidsKind.Kids && !LiteSettings.pinSet) showPanel(PinPad(this, ::closePanel, PinPad.Mode.Create, settingsPage = overSettingsPage()) {
                closePanel()
                enter()
            }, keepBelow = true)
            else enter()
        }, keepBelow = true)
    }

    private fun toggleKidsShortcut(kind: KidsKind) {
        if (!Kids.canEnter(kind)) {
            val message = if (kind == KidsKind.Kids) R.string.halo_kids_configure_first else R.string.kids_pick_first
            Toast.makeText(this, message, Toast.LENGTH_LONG).show()
            return
        }
        val action = {
            if (Kids.active && Kids.kind == kind) Kids.leave()
            else {
                Kids.chooseKind(kind)
                if (!Kids.enabled) Kids.chooseEnabled(true)
                Kids.start()
                Kids.changedElsewhere()
            }
            closeAll()
        }
        if (Kids.kidsActive) verifyParentIfConfigured(action) else action()
    }

    /** Asks for the PIN without unlocking the rest (PinPad.Mode.Verify), then runs [action]. */
    private fun whenVerified(action: () -> Unit) {
        showPanel(PinPad(this, ::closePanel, PinPad.Mode.Verify, settingsPage = overSettingsPage()) { closePanel(); action() }, keepBelow = true)
    }

    private fun verifyParentIfConfigured(action: () -> Unit) {
        if (LiteSettings.pinSet) whenVerified(action) else action()
    }

    /** Into or out of the mode, or its lock coming or going: Home and the lock follow. */
    private fun kidsChanged() {
        val mode = Kids.kind.takeIf { Kids.active }
        val profile = Kids.desktop.takeIf { Kids.active }
        if (mode != kidsWas || profile != familyDesktopWas) {
            kidsWas = mode
            familyDesktopWas = profile
            home.applySettings()
            showWeather()
            loadBackdrop()
            refaceIfResized()
            arrange()
            home.reset()
        } else if (Kids.active) arrange()
        if (!resumed) return
        val lock = if (Kids.active) Kids.lock else null
        val shown = panels.firstOrNull { it is KidsLockSheet || it is LiteQuizSheet }
        if (shown is LiteQuizSheet && lock == KidsLock.Quiz) return
        if (shown is KidsLockSheet && shown.lock.logName == lock?.logName) return
        if (shown != null) while (panels.contains(shown)) closePanel()
        if (lock == null) {
            redrawAllInSoftware()
            return
        }
        hideSaver()
        closeAll()
        if (lock == KidsLock.Quiz) {
            showPanel(LiteQuizSheet(this, parent = {
                whenVerified {
                    closePanel()
                    showPanel(KidsLockSheet(this, lock, onParent = { it() }, onLeave = { Kids.leave() }))
                }
            }, finish = {
                val granted = Kids.completeQuiz()
                val pkg = Kids.quizReturn.consume(granted && Kids.kidsActive, Kids.rules, Kids.allowed, Kids.allowedPackages)
                // completeQuiz posts the clock tick first. Recheck after it has dismissed the lock.
                if (pkg != null) handler.post {
                    if (resumed && !destroyed && !isFinishing && panels.isEmpty() && Kids.kidsActive &&
                        Kids.lock == null && Kids.lockNow() == null && pkg in Kids.allowed && pkg in Kids.allowedPackages) {
                        kidsCandidates.firstOrNull { it.key == pkg && it.component.packageName == pkg &&
                            it.folder == null && !it.placeholder }?.let { launch(it) }
                    }
                }
                granted
            }))
        } else showPanel(KidsLockSheet(this, lock, onParent = { right -> whenVerified(right) }, onLeave = { Kids.leave() }))
    }

    /** Runs [action] at once, or after unlocking an active Kids profile. */
    private fun whenUnlocked(action: () -> Unit) {
        if (!Kids.kidsActive || !LiteSettings.locked) { action(); return }
        showPanel(PinPad(this, ::closePanel, PinPad.Mode.Unlock, settingsPage = overSettingsPage()) { closePanel(); action() }, keepBelow = true)
    }

    override fun startSaver() = showSaver()

    override fun inGrid(grid: Boolean) {
        // Keep one stable window background while scrolling. Several older GPUs flash when a
        // TransitionDrawable replaces the full-screen surface during directional navigation.
        if (inGrid == grid) return
        inGrid = grid
        if (!grid) refreshTint()
        bindMagicTile()
    }

    override fun moved(key: String, target: String) {
        layout.move(key, target)
        arrange()
    }

    // ---- panels and the screensaver ----

    /** Opens [p] over Home; [keepBelow] leaves the panel under it (a folder under its app's menu). */
    private fun showPanel(p: Sheet, keepBelow: Boolean = false) {
        centerExit?.cancel()
        if (!keepBelow) closeAll()
        (panels.lastOrNull() as? LiteQuizSheet)?.setInteractionEnabled(false)
        if (p is Personalize && keepBelow) panels.lastOrNull()?.visibility = View.INVISIBLE
        panels += p
        (magicView as? StoryView)?.pause()
        root.addView(p)
        home.coveredBelow = 0
        // Once Personalize has slid in (320 ms), Home draws only above it.
        if (p is Personalize) handler.postDelayed({ if (panels.lastOrNull() === p) home.coveredBelow = p.covers }, 400)
        // Panels at the top right take the status pill's place, as in the full app.
        home.setIconCovered(panels.isNotEmpty())
        redrawAllInSoftware()
    }

    private var centerExit: android.animation.ValueAnimator? = null
    private var closingCenter: ControlCenter? = null

    /** Remove input ownership immediately. Only the small right-hand panel
     * fades as a layer; the veil draws directly with reduced paint alpha. */
    private fun dismissControlCenter() {
        val panel = panels.lastOrNull() as? ControlCenter
        if (panel == null || !panel.floatingMain || ResourceBudget.current.staticGlass(root.isHardwareAccelerated) ||
            liteMotion(this) == TvMotion.Off) {
            closePanel()
            return
        }
        centerExit?.cancel()
        root.startViewTransition(panel)
        closePanel()
        closingCenter = panel
        val exit = panel.exitAnimation {
            closingCenter = null
            root.endViewTransition(panel)
            centerExit = null
        }
        centerExit = exit
        exit.start()
    }

    private fun closePanel() {
        val removed = panels.removeLastOrNull()
        if (removed is ControlCenter) removed.frostGeneration++
        if (removed != null) root.removeView(removed)
        if (magicView is StoryView && panels.isEmpty()) bindMagicTile()
        if (removed is Personalize) panels.lastOrNull()?.visibility = View.VISIBLE
        (panels.lastOrNull() as? LiteQuizSheet)?.setInteractionEnabled(true)
        home.coveredBelow = 0
        home.setIconCovered(panels.isNotEmpty())
        redrawAllInSoftware()
    }

    /** Every panel but Kids mode's lock, which only the mode itself takes away (kidsChanged). */
    private fun closeAll() {
        while (panels.isNotEmpty() && panels.last() !is KidsLockSheet && panels.last() !is LiteQuizSheet) closePanel()
    }

    /**
     * Drawn by the CPU, a frame only repaints its dirty region and keeps the rest from the buffer
     * before. Right after the first start (Android-x86 4.4, every fresh install) that buffer can
     * still be black, and opening a panel left Home black around it but for a strip at the top.
     * A panel opens or closes rarely, so there the whole window is drawn again.
     */
    private fun redrawAllInSoftware() {
        if (!root.isHardwareAccelerated) root.invalidate()
    }

    private fun showSaver() {
        if (panels.any { it is AnnouncementSheet || it is SupportSheet }) { resetIdle(); return }
        if (saver != null) return
        LiteSettings.relock()
        if (Kids.active && Kids.lock != null) return
        closeAll()
        val s = SaverView(this, Wallpapers.screensaver, wallpaperPicture,
            clockFrost = home.sceneGlass ?: Glass.frost.takeUnless { Kids.usesMagic })
        saver = s
        Kids.saverShowing = true
        bindMagicTile()
        root.addView(s)
        // Home underneath would be drawn for nothing: hide it and the wallpaper.
        home.setIconActive(false)
        home.visibility = android.view.View.INVISIBLE
        if (!s.usesDesktopLayer) window.setBackgroundDrawable(ColorDrawable(0xFF000000.toInt()))
        // Holding the screen on keeps the firmware's screensaver from starting over ours; after a
        // long stretch it lets go so the TV's own power policy can still turn the panel off.
        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        handler.postDelayed(releaseScreen, SCREENSAVER_HOLD_MS)
    }

    private val releaseScreen = Runnable { window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }

    private fun hideSaver() {
        val s = saver ?: return
        saver = null
        Kids.saverShowing = false
        s.release()
        root.removeView(s)
        handler.removeCallbacks(releaseScreen)
        window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        home.visibility = android.view.View.VISIBLE
        home.setIconActive(resumed)
        shownWindowBackdrop = null
        applyHomeBackdrop()
        home.refreshClock()
        resetIdle()
    }

    private val idle = Runnable { if (resumed && taskDialog?.isShowing != true && panels.none { it is PinPad }) showSaver() }

    internal fun resetIdle() {
        handler.removeCallbacks(idle)
        if (resumed && saver == null && LiteSettings.screensaverMinutes > 0) {
            handler.postDelayed(idle, idleBeforeSaver())
        }
    }

    private val saverTiming = ScreensaverTiming(readFirmware = {
        runCatching { Settings.System.getLong(contentResolver, "screen_saver_timeout") }.getOrNull()
    })

    private fun idleBeforeSaver() =
        saverTiming.plan(SystemClock.elapsedRealtime(), LiteSettings.screensaverMinutes * 60_000L).delayMs

    /**
     * What the TV starts on, as the full app: once, within a few minutes of power-on, the app the
     * owner chose from its tile's menu, after the network for up to 20 s (a live TV app opened
     * before it shows an error and stays on it, the full app's issue #553).
     */
    private fun openBootApp() {
        if (LiteUpdateReturn.keepHome(this)) return
        val pkg = LiteSettings.bootApp ?: return
        if (!bootAppAllowed(pkg)) return
        // Once per power-on, kept on disk: a firmware that stops Lite in the background made each
        // cold start back in it open the app again (the full app's issue #766, Coocaa).
        val prefs = getSharedPreferences("boot_open", MODE_PRIVATE)
        val bootStamp = System.currentTimeMillis() - SystemClock.elapsedRealtime()
        val openedAt = prefs.getLong("elapsed", -1L)
        if (openedAt in 0..SystemClock.elapsedRealtime() && Math.abs(prefs.getLong("boot", 0L) - bootStamp) < 2 * 60 * 1000L) {
            Log.i(TAG, "already opened $pkg since power-on")
            return
        }
        val port = pkg.startsWith(SOURCE_KEY_PREFIX)
        val launch = if (port) null else runCatching {
            (if (android.os.Build.VERSION.SDK_INT >= 21) packageManager.getLeanbackLaunchIntentForPackage(pkg) else null)
                ?: packageManager.getLaunchIntentForPackage(pkg)
        }.getOrNull() ?: return
        val since = SystemClock.elapsedRealtime()
        val tryOpen = object : Runnable {
            override fun run() {
                if (!resumed || isFinishing || !bootAppAllowed(pkg) || LiteUpdateReturn.keepHome(this@HomeActivity)) return
                val online = port || ControlCenter.network(this@HomeActivity).glyph != Glyph.Offline
                if (!online && SystemClock.elapsedRealtime() - since < 20_000) { handler.postDelayed(this, 500); return }
                pendingBootApp = null
                Log.i(TAG, "opening $pkg, what the TV starts on")
                fun markOpened() {
                    prefs.edit().putLong("elapsed", SystemClock.elapsedRealtime()).putLong("boot", bootStamp).apply()
                }
                if (port) openPort(pkg, boot = true, opened = ::markOpened)
                else if (launch != null) {
                    markOpened()
                    open(launch.addFlags(Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED))
                }
            }
        }
        pendingBootApp = tryOpen
        handler.postDelayed(tryOpen, 1500)
    }

    internal fun bootAppAllowed(pkg: String): Boolean =
        pkg == LiteSettings.bootApp && !(LiteSettings.pinSet && (AppCatalog.isSettingsTile(pkg) || isSettingsApp(pkg))) &&
            (!Kids.active || pkg in Kids.allowed && Kids.lockNow() == null)

    private fun open(intent: Intent) {
        if (TclMs901Sources.isPortIntent(intent)) {
            if (TclMs901Sources.switch(this, intent)) closeAll()
            else if (SystemIntents.openInputPicker(this)) closeAll()
            else Toast.makeText(this, R.string.lite_inputs_help, Toast.LENGTH_SHORT).show()
            return
        }
        try {
            startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (t: Throwable) {
            Log.w(TAG, "could not open $intent", t)
        }
    }

    // ---- the phone page ----

    /** What the phone page changes, called on the main thread; Home and Personalize follow. */
    private val phoneOps = object : PhoneServer.Ops {
        override fun preview(): Bitmap? {
            if (home.width == 0 || home.height == 0 || Kids.active) return null
            val height = (480 * home.height / home.width).coerceAtLeast(1)
            val image = Bitmap.createBitmap(480, height, Bitmap.Config.ARGB_8888)
            val canvas = android.graphics.Canvas(image)
            wallpaperPicture?.let { canvas.drawBitmap(it, null, android.graphics.Rect(0, 0, 480, height), android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG)) }
            canvas.scale(480f / home.width, height.toFloat() / home.height)
            home.draw(canvas)
            return image
        }
        override fun pinInput(key: String, pinned: Boolean): Boolean {
            if (destroyed || LiteSettings.homeAppearanceLocked) return false
            val old = LitePorts.pinned(this@HomeActivity)
            val next = if (pinned) old + key else old - key
            if (next != old) updatePortPins(next)
            return LitePorts.pinned(this@HomeActivity) == next
        }
        override fun home(): List<AppEntry> = ownerApps
        override fun folderApps(): Map<String, List<AppEntry>> = folderApps
        override fun hidden(): List<AppEntry> = hiddenApps
        override fun ownArt(app: AppEntry): Bitmap? = AppCatalog.ownArt(this@HomeActivity, app)
        override fun move(key: String, target: String): Boolean =
            layout.move(key, target).also { if (it) arrange() }
        override fun moveInFolder(key: String, target: String): Boolean =
            layout.moveInFolder(key, target).also { if (it) arrange() }
        override fun hide(key: String) { layout.hide(key); arrange() }
        override fun unhide(key: String) { layout.unhide(key); arrange() }
        override fun toFolder(key: String, id: String?) {
            (ownerApps.firstOrNull { it.key == key } ?: entry(key))?.let { putInFolder(it, id) }
        }
        override fun outOfFolder(key: String) { layout.takeOutOfFolder(key); arrange() }
        override fun ungroup(id: String) { layout.ungroup(id); folderTiles.remove(id); arrange() }
        override fun renameFolder(id: String, name: String) { layout.renameFolder(id, name); arrange() }
        override fun rename(key: String, name: String?) { AppNames.rename(key, name); arrange() }
        override fun iconsChanged() = reload.run()
        override fun wallpaperChanged(rebake: Boolean) {
            if (rebake) loadBackdrop()
            (panels.lastOrNull() as? Personalize)?.wallpapersChanged()
        }
        override fun settingsChanged() {
            saver?.refreshSound()
            home.applySettings()
            refreshCampLayout()
            showWeather()
            refaceIfResized()
            if (!home.hasCapacitySample) refreshCapacity()
            (panels.lastOrNull() as? Personalize)?.phoneSettingsChanged()
        }
        override fun kidsCandidates(): List<AppEntry> = kidsCandidates
        override fun weatherChanged() {
            showWeather()
            Weather.refreshIfStale({ network.execute(it) }, force = true) { handler.post { if (!destroyed) weatherReceived() } }
            (panels.lastOrNull() as? Personalize)?.weatherStatusChanged()
        }
    }

    companion object {
        private const val TAG = "AerialLite"
        private const val SCREENSAVER_HOLD_MS = 4 * 60 * 60 * 1000L
        private const val DAILY_RETRY_MS = 30 * 60 * 1000L
        /** The TVs' settings apps, kept behind the PIN (the full app's SystemProbe.isSettingsApp). */
        val SETTINGS_APPS = setOf(
            "com.android.newsettings",
            "com.android.settings", "com.android.tv.settings", "com.xiaomi.mitv.settings", "com.tcl.settings",
            "com.tcl.mstar.settings", "com.haier.tv.menusetting", "com.pptv.setting", "com.baofengtv.settings",
            "com.stv.globalsetting", "com.stv.t2.globalsetting", "com.konka.tvsettings", "com.konka.settingcenter",
            "com.konka.systemsetting", "com.skyworthdigital.settings", "cn.formovie.fengos.settings",
        )
    }
}

// A brief trip into a player keeps the warm caches. On actual memory pressure, let
// thumbnails, masks and glyphs go without recycling images held by attached views.
internal fun trimLiteArtwork() {
    Shapes.trimMemory()
    MagicGlow.trim()
    Wallpapers.trimMemory()
    Glyphs.trimMemory()
    ControlSymbols.trimMemory()
    Personalize.trimMemory()
}
