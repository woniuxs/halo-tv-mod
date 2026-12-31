package app.orchard.tv.lite

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.Inet4Address
import java.net.NetworkInterface
import fi.iki.elonen.NanoHTTPD

/**
 * The full app's phone page (wallpaper/PhoneServer.kt), the same page and the same requests:
 * choose a wallpaper and the screensaver, send photos and screensaver films, give a tile a picture
 * of one's own or a name, arrange Home, name the weather's city. Input discovery runs only when opening the input page.
 *
 * It listens on the local network while Lite runs, and every address carries a random token shown
 * only on the TV, kept from one start to the next. Changes to Home go through [Ops] on the main
 * thread before the answer, so the state sent back shows them.
 */
class PhoneServer private constructor(private val context: Context, @Volatile private var token: String, @Volatile private var ops: Ops, port: Int) : NanoHTTPD(port) {

    /** What the page changes on Home; called on the main thread. */
    interface Ops {
        /** Home's tiles in order, folders included. */
        fun preview(): Bitmap?
        fun pinInput(key: String, pinned: Boolean): Boolean
        fun home(): List<AppEntry>
        fun folderApps(): Map<String, List<AppEntry>>
        fun hidden(): List<AppEntry>
        fun ownArt(app: AppEntry): Bitmap?
        fun move(key: String, target: String): Boolean
        fun moveInFolder(key: String, target: String): Boolean
        fun hide(key: String)
        fun unhide(key: String)
        fun toFolder(key: String, id: String?)
        fun outOfFolder(key: String)
        fun ungroup(id: String)
        fun renameFolder(id: String, name: String)
        fun rename(key: String, name: String?)
        fun iconsChanged()
        fun wallpaperChanged(rebake: Boolean)
        fun settingsChanged()
        fun weatherChanged()
        /** Every app Kids mode can show, in Home's order. */
        fun kidsCandidates(): List<AppEntry>
    }

    override fun serve(session: IHTTPSession): Response {
        val prefix = "/$token"
        val uri = session.uri
        // This standalone guide can only display instructions. Management routes still require the token.
        if (uri == GuardSetupHelp.PATH && session.method == Method.GET) {
            val page = GuardSetupHelp.page(context, lanAddress(), session.parameters["for"]?.firstOrNull() == "home")
            return newFixedLengthResponse(Response.Status.OK, "text/html; charset=utf-8", page).apply {
                addHeader("Cache-Control", "no-store")
                addHeader("Referrer-Policy", "no-referrer")
                addHeader("X-Content-Type-Options", "nosniff")
                addHeader("Content-Security-Policy", "default-src 'none'; style-src 'unsafe-inline'; script-src 'unsafe-inline'; base-uri 'none'; frame-ancestors 'none'; form-action 'none'")
            }
        }
        if (uri != prefix && !uri.startsWith("$prefix/")) {
            return text(Response.Status.NOT_FOUND, "Not found")
        }
        // Relative page assets need the token URL to end in a slash.
        if (uri == prefix && session.method == Method.GET) {
            return newFixedLengthResponse(Response.Status.REDIRECT, "text/plain", "").apply {
                addHeader("Location", "$prefix/")
                addHeader("Cache-Control", "no-store")
            }
        }
        val path = uri.removePrefix(prefix).ifEmpty { "/" }
        if (session.method == Method.POST && path !in setOf("/api/family", "/api/upload", "/api/icon", "/api/videos/send", "/api/halo/update-apk", "/api/halo/avatar")) {
            val length = session.headers["content-length"]?.toLongOrNull()
            val limit = when (path) {
                "/api/kids/questions" -> ParentQuizStore.MAX_FORM_BYTES
                PhoneVoiceUpload.PATH -> PhoneVoiceUpload.MAX_BYTES
                else -> 1_048_576L
            }
            if (session.headers.containsKey("transfer-encoding") || length == null || length !in 0L..limit)
                return text(Response.Status.PAYLOAD_TOO_LARGE, "Form too large").apply { closeConnection(true) }
        }
        val post = session.method == Method.POST
        return runCatching {
            val pin = session.headers["x-aerial-pin"]
            val profileCommand = path in setOf("/api/kids/unlock", "/api/kids/config", "/api/kids/start", "/api/kids/leave")
            val parentCommand = path == "/api/kids/allow" || path == "/api/kids/questions" || path == PhoneVoiceUpload.PATH
            if (post && !profileCommand && (parentCommand || onMain { Kids.kidsActive }) && !pinOk(pin)
            ) {
                val info = if (path == "/api/videos/send" || path == "/api/videos/check" || path == "/api/kids/questions" || path == PhoneVoiceUpload.PATH) JSONObject() else state()
                return json(info.put("saved", false).put("kidsLocked", true)).apply {
                    // The rejected POST body was not consumed; do not reuse this socket for the next request.
                    closeConnection(true)
                }
            }
            if (post && DesktopEdits.changesDesktop(path) && onMain { LiteSettings.homeAppearanceLocked }) {
                return json(state().put("saved", false).put("desktopLocked", true)).apply { closeConnection(true) }
            }
            when {
                path == "/feedback.html" -> newFixedLengthResponse(Response.Status.REDIRECT, "text/plain", "").apply {
                    addHeader("Location", GithubFeedback.URL)
                    addHeader("Cache-Control", "no-store")
                    addHeader("Referrer-Policy", "no-referrer")
                }
                path == "/api/feedback" || path.startsWith("/api/feedback/") ->
                    text(Response.Status.GONE, "Feedback has moved to GitHub Issues").apply { closeConnection(true) }

                path == "/" -> newFixedLengthResponse(Response.Status.OK, "text/html; charset=utf-8", page())
                    .apply { addHeader("Cache-Control", "no-store") }
                path == "/halo.js" || path == "/parent-quiz.js" -> asset("web$path", "application/javascript")
                    .apply { addHeader("Cache-Control", "no-store") }
                session.method == Method.GET && path == "/logo.png" ->
                    newChunkedResponse(Response.Status.OK, "image/png", openPhoneLogo(context))
                        .apply { addHeader("Cache-Control", "private, max-age=86400") }
                session.method == Method.GET && path == "/inter.ttf" ->
                    newChunkedResponse(Response.Status.OK, "font/ttf", context.assets.open("inter.ttf"))
                        .apply { addHeader("Cache-Control", "private, max-age=86400") }
                path == "/api/halo/donate-wechat.png" -> {
                    val mark = WeChatAppreciation.markPng(context.resources, R.raw.donate_wechat)
                    if (mark == null) text(Response.Status.INTERNAL_ERROR, "Image unavailable") else stream("image/png", mark)
                }
                path == "/api/halo/wechat-appreciation.jpg" ->
                    stream("image/jpeg", context.resources.openRawResource(R.raw.donate_wechat).use { it.readBytes() })
                path == "/api/halo/home-preview.jpg" -> {
                    val preview = onMain { ops.preview() }
                    if (preview == null) text(Response.Status.SERVICE_UNAVAILABLE, "Preview not ready")
                    else try {
                        jpeg(preview, 78, "no-store").apply { addHeader("X-Halo-Preview", "desktop") }
                    } finally { preview.recycle() }
                }
                path == "/api/halo/bing" -> json(PhoneOnlineLibrary.page(
                    context, session.parms["page"]?.toIntOrNull() ?: 0, session.parms["category"].orEmpty().take(32)
                ))
                path == "/api/halo/bing/original" -> json(PhoneOnlineLibrary.original(session.parms["date"].orEmpty()))
                post && path == "/api/halo/bing/apply" -> {
                    val fields = form(session)
                    val request = onMain { Wallpapers.beginOnlineRequest() }
                    var temp: java.io.File? = null
                    val saved = try {
                        val staged = runCatching {
                            PhoneOnlineLibrary.withPicture(context, fields["date"].orEmpty()) { file, _ ->
                                val photo = Wallpapers.onlinePicture(file) ?: error("Image could not be decoded")
                                try { Wallpapers.prepareOnline(photo) } finally { photo.recycle() }
                            }
                        }.getOrNull()
                        temp = staged
                        staged != null && onMain {
                            !LiteSettings.homeAppearanceLocked &&
                                Wallpapers.commitOnline(staged, request)?.also { ops.wallpaperChanged(true) } != null
                        }
                    } finally {
                        temp?.delete()
                        Wallpapers.finishOnlineRequest(request)
                    }
                    json(state().put("saved", saved))
                }
                post && path == "/api/halo/update-apk" -> {
                    val reason = if (onMain { Kids.active }) "restricted"
                        else LiteUpdate.receive(context, session.inputStream, session.headers["content-length"]?.toLongOrNull() ?: 0L)
                    if (reason == "ready") LiteOnlineUpdates.refreshUploaded(context)
                    json(JSONObject().put("saved", reason == "ready").put("reason", reason).put("result", reason)).apply { closeConnection(true) }
                }
                session.method == Method.GET && path == "/api/halo/avatar" -> avatar()
                post && path == "/api/halo/avatar" -> receiveAvatar(session)
                post && path == "/api/halo/avatar/remove" -> {
                    val saved = DesktopAvatar.remove(context)
                    if (saved) onMain { ops.settingsChanged() }
                    json(state().put("saved", saved))
                }
                post && path == "/api/halo/settings" -> {
                    val fields = form(session)
                    val saverChange = PhoneSaverSettings.change(context, fields["key"], fields["value"], lite = true)
                    val (saved, locked) = onMain {
                        val blocked = LiteSettings.homeAppearanceLocked && DesktopEdits.changesSetting(fields["key"])
                        val saved = when {
                            blocked -> false
                            saverChange != null -> { saverChange(); ops.settingsChanged(); true }
                            else -> setHalo(fields["key"], fields["value"])
                        }
                        saved to blocked
                    }
                    json(state().put("saved", saved).put("desktopLocked", locked))
                }
                post && path == "/api/kids/unlock" -> {
                    val ok = pinOk(form(session)["pin"])
                    json(state().put("saved", ok).put("pinRight", ok))
                }
                post && path == "/api/kids/allow" -> {
                    val minutes = form(session)["minutes"]?.toIntOrNull()
                    onMain { Kids.allow(minutes?.takeIf { it > 0 }) }
                    json(state().put("saved", true))
                }
                post && path == PhoneVoiceUpload.PATH -> {
                    val result = PhoneVoiceUpload.receive(context.cacheDir, session.headers, session.inputStream) { file ->
                        prefix == "/$token" && VoicePacks.importFile(context, file)
                    }
                    json(JSONObject().put("saved", result == "ready").put("reason", result)).apply {
                        closeConnection(true)
                    }
                }
                post && path == "/api/kids/questions" -> {
                    if (!ParentQuizStore.acceptsLength(session.headers["content-length"])) {
                        json(JSONObject().put("error", "invalid")).apply { closeConnection(true); addHeader("Cache-Control", "no-store") }
                    } else json(ParentQuizStore.manage(context, form(session))).apply { addHeader("Cache-Control", "no-store") }
                }
                post && path == "/api/kids/config" -> kidsConfig(form(session), pin)
                post && path == "/api/kids/leave" -> {
                    val saved = onMain {
                        if (Kids.kidsActive && !pinOk(pin)) return@onMain false
                        Kids.leave()
                        true
                    }
                    json(state().put("saved", saved).put("kidsLocked", !saved)).apply { if (!saved) closeConnection(true) }
                }
                post && path == "/api/kids/start" -> {
                    val can = onMain {
                        if (!Kids.enabled || !Kids.canEnter(Kids.kind)) return@onMain false
                        Kids.start()
                        true
                    }
                    json(state().put("saved", can))
                }
                path == "/api/inputs" && !post -> {
                    // Never query the TV input service on every phone status poll.
                    inputNames = LitePorts.read(context).associate { it.key to it.name }
                    json(state())
                }
                post && path == "/api/source/pin" -> {
                    val f = form(session)
                    val key = f["id"].orEmpty()
                    val saved = f["pinned"] in setOf("0", "1") && key in inputNames &&
                        LitePorts.read(context).any { it.key == key } &&
                        onMain { ops.pinInput(key, f["pinned"] == "1") }
                    json(state().put("saved", saved))
                }
                path == "/api/state" -> json(state())
                session.method == Method.GET && path == "/api/diagnostics/summary" -> json(GithubFeedback.summary(
                    BuildConfig.VERSION_NAME, "Lite", "${Ui.screenW}x${Ui.screenH}",
                    guardDiagnostics() + "\n" + "Weather: enabled=${LiteSettings.showWeather}, shown=${Weather.now != null}, chosen=${Weather.chosen}",
                ))
                path == "/api/diagnostics" -> text(Response.Status.OK, GithubFeedback.sanitize(diagnostics()))
                path.startsWith("/thumb/") -> thumb(path.removePrefix("/thumb/"))
                post && path == "/api/wallpaper" -> {
                    val id = form(session)["id"].orEmpty()
                    var known = false
                    val locked = onMain {
                        known = id == Wallpapers.AUTO || id == MagicAppView.STILL || id == Wallpapers.LATEST_DAILY ||
                            id == Wallpapers.ROTATE_PHOTOS && Wallpapers.items.any { it.kind == WallpaperKind.Photo } ||
                            Wallpapers.items.any { it.id == id }
                        if (LiteSettings.homeAppearanceLocked) true
                        else {
                            if (known) {
                                Wallpapers.select(id)
                                ops.wallpaperChanged(rebake = true)
                            }
                            false
                        }
                    }
                    json(state().put("saved", known && !locked).put("desktopLocked", locked))
                }
                post && path == "/api/screensaver" -> {
                    val key = form(session)["mode"]
                    val mode = ScreensaverMode.entries.firstOrNull { it.key == key }
                    if (mode != null) onMain { Wallpapers.chooseScreensaver(mode); ops.settingsChanged() }
                    json(state())
                }
                post && path == "/api/setting" -> {
                    val f = form(session)
                    val on = f["on"] == "1"
                    val known = when (f["key"]) {
                        "showWeather" -> { onMain { LiteSettings.chooseShowWeather(on); ops.settingsChanged() }; true }
                        "screensaverClock" -> { onMain { LiteSettings.chooseScreensaverClock(on); ops.settingsChanged() }; true }
                        "screensaverCaption" -> { onMain { LiteSettings.chooseScreensaverCaption(on); ops.settingsChanged() }; true }
                        else -> false
                    }
                    json(state().put("saved", known))
                }
                post && path == "/api/focus" -> {
                    val style = FocusStyle.of(form(session)["style"])
                    onMain { LiteSettings.chooseFocusStyle(style); ops.settingsChanged() }
                    json(state())
                }
                post && path == "/api/delete" -> {
                    val id = form(session)["id"].orEmpty()
                    if (!Wallpapers.deletePhoto(id)) return text(Response.Status.CONFLICT, "Photo not removed")
                    onMain {
                        Wallpapers.reconcilePhotos(id)
                        ops.wallpaperChanged(rebake = true)
                    }
                    json(state())
                }
                post && path == "/api/family" -> familyUpload(session)
                session.method == Method.POST && path == "/api/upload" -> upload(session)
                post && path == "/api/videos/check" -> checkVideo(session)
                post && path == "/api/videos/send" -> video(session)
                post && path == "/api/videos/delete" -> {
                    val removed = ScreensaverVideos.delete(context, form(session)["id"].orEmpty())
                    json(state().put("removed", removed))
                }
                path.startsWith("/tile/") -> tile(path.removePrefix("/tile/"), artMode = session.parameters["art"]?.firstOrNull())
                post && path == "/api/icon" -> icon(session)
                post && path == "/api/app/name" -> {
                    val f = form(session)
                    val key = f["app"].orEmpty()
                    val saved = installed(key)
                    if (saved) onMain { ops.rename(key, f["name"]) }
                    json(state().put("saved", saved))
                }
                post && path == "/api/layout" -> layout(form(session))
                post && path == "/api/folder/name" -> {
                    val f = form(session)
                    val id = f["id"].orEmpty()
                    val name = f["name"].orEmpty().trim().take(FOLDER_NAME_MAX)
                    val known = onMain { ops.home().any { it.folder?.id == id } }
                    if (known && name.isNotEmpty()) onMain { ops.renameFolder(id, name) }
                    json(state().put("saved", known && name.isNotEmpty()))
                }
                post && path == "/api/icon/pick" -> {
                    val f = form(session)
                    val pkg = f["app"].orEmpty()
                    val wantLibrary = f["pick"] == "library"
                    // Decode off the UI thread before removing a custom image. Offline, stale
                    // and missing pictures must leave the previous selection intact.
                    val ok = installed(pkg) && (f["pick"] == "own" || (wantLibrary &&
                        IconLibrary.has(pkg) && runCatching {
                            IconLibrary.load(pkg, preview = true)?.also { it.recycle() } != null
                        }.getOrDefault(false)))
                    if (ok) {
                        if (wantLibrary) {
                            val selected = IconLibrary.chosen(pkg)
                            val source = IconLibrary.borrowed(pkg)?.takeIf { it.second == selected }?.first
                            IconLibrary.choose(pkg, IconLibrary.Pick.Library, selected?.id, source)
                        } else IconLibrary.choose(pkg, IconLibrary.Pick.Own)
                        CustomIcons.clear(pkg)
                        onMain { ops.iconsChanged() }
                    }
                    json(state().put("saved", ok))
                }
                post && path == "/api/icon/reset" -> {
                    val pkg = form(session)["app"].orEmpty()
                    if (installed(pkg)) { CustomIcons.clear(pkg); onMain { ops.iconsChanged() } }
                    json(state())
                }
                post && path == "/api/weather/city" -> {
                    val name = form(session)["name"].orEmpty()
                    val found = name.isNotBlank() && Weather.choose(name)
                    if (found) onMain { ops.weatherChanged() }
                    json(state().put("found", found))
                }
                post && path == "/api/weather/auto" -> {
                    Weather.useNetworkLocation()
                    onMain { ops.weatherChanged() }
                    json(state())
                }
                else -> text(Response.Status.NOT_FOUND, "Not found")
            }
        }.getOrElse {
            Log.w(TAG, "request failed", it)
            if (it is MainThreadTimeout) text(Response.Status.SERVICE_UNAVAILABLE, "result unknown").apply {
                // Earlier steps in this request may already have committed even if its queued block did not start.
                addHeader("X-Halo-Main-Outcome", "unknown")
                addHeader("Cache-Control", "no-store")
            } else text(Response.Status.INTERNAL_ERROR, "error")
        }
    }

    private fun page(): String = context.assets.open("web/index.html").bufferedReader().use { it.readText() }
        .replace("<script src=\"halo.js\"></script>", "<script>window.haloLite=true;</script><script src=\"halo.js\"></script>")
        .replace("<!-- HALO_SYMBOLS -->", ControlSymbols.sprite(context.resources))
        .replace("{{DEVICE}}", Build.MODEL.replace("_", " "))

    private fun stream(type: String, bytes: ByteArray): Response =
        newFixedLengthResponse(Response.Status.OK, type, ByteArrayInputStream(bytes), bytes.size.toLong())

    private fun asset(path: String, type: String): Response =
        stream(type, context.assets.open(path).use { it.readBytes() })

    private fun haloSettings() = JSONObject()
        .put("desktopLocked", LiteSettings.homeAppearanceLocked)
        .put("version", BuildConfig.VERSION_NAME)
        .put("edition", "Lite")
        .put("homeLayout", LiteSettings.homeLayout)
        .put("oneRowHome", LiteSettings.oneRowHome).put("homeColumns", LiteSettings.homeColumns)
        .put("peekNextRow", LiteSettings.peekNextRow).put("showAllNames", LiteSettings.showAllNames).put("appNameStyle", LiteSettings.appNameStyle)
        .put("plateStyle", LiteSettings.plateStyle).put("focusStyle", LiteSettings.focusStyle.key)
        .put("iconShape", LiteSettings.iconShape)
        .put("dockSize", LiteSettings.dockSize)
        .put("settingsIconVisibility", LiteSettings.settingsIconVisibility)
        .put("clockTextColor", LiteSettings.desktopTextColor).put("clockPosition", LiteSettings.clockPosition)
        .put("clockSizeMode", LiteSettings.clockSizeMode)
        .put("clockLight", LiteSettings.clockLight).put("clockHours", LiteSettings.clockHours.key)
        .put("showHomeGreeting", LiteSettings.showHomeGreeting)
        .put("showHomeAvatar", LiteSettings.showHomeAvatar)
        .put("useCustomGreeting", LiteSettings.useCustomGreeting).put("customGreeting", LiteSettings.customGreeting)
        .put("hasAvatar", DesktopAvatar.bitmap != null)
        .put("avatarRevision", DesktopAvatar.file(context).lastModified()).put("showHomeTime", LiteSettings.showHomeTime)
        .put("showHomeDate", LiteSettings.showHomeDate).put("flipClock24Hour", LiteSettings.flipClock24Hour).put("flipFollows", LiteSettings.flipFollows)
        .apply { PhoneSaverSettings.append(context, this, lite = true) }
        .put("localPhotoMinutes", if (Wallpapers.selectedId == Wallpapers.ROTATE_PHOTOS) LiteSettings.photoMinutes else 0)
        .put("flipClockDimText", LiteSettings.flipClockDimText)
        .put("flipClockSeconds", LiteSettings.flipClockSeconds)
        .put("saverSound", LiteSettings.saverSound)
        .put("flipClockMagic", LiteSettings.flipClockMagic)
        .put("showLunarDate", LiteSettings.showLunarDate).put("showWeather", LiteSettings.showWeather)
        .put("simpleWeather", LiteSettings.simpleWeather)

        .put("magicFollowShape", LiteSettings.magicFollowShape)
        .put("builtinWeather", LiteSettings.builtinWeather)
        .put("weatherDisplay", LiteSettings.weatherDisplay.key)
        .put("desktopShortcuts", JSONArray(LiteSettings.desktopShortcuts.map { it.key }))
        .put("shortcutOptions", JSONArray().apply { DesktopShortcut.configurable.forEach { put(JSONArray().put(it.key).put(context.getString(it.label))) } })
        .put("showNetworkSpeed", LiteSettings.showHomeNetworkSpeed)
        .put("showDeviceCapacity", LiteSettings.showDeviceCapacity)
        .put("deviceCapacityPosition", LiteSettings.deviceCapacityDisplay.position)
        .put("screensaverMinutes", LiteSettings.screensaverMinutes)
        .put("backStartsScreensaver", LiteSettings.backStartsScreensaver).put("screensaverClock", LiteSettings.screensaverClock)
        .put("screensaverCaption", LiteSettings.screensaverCaption)
        .put("uiSounds", LiteSettings.uiSounds.key)

    private fun parseShortcuts(raw: String): List<DesktopShortcut>? {
        if (raw.isEmpty()) return emptyList()
        val keys = raw.split(',')
        if (keys.size > DesktopShortcut.MAX || keys.distinct().size != keys.size) return null
        return keys.map { key -> DesktopShortcut.configurable.firstOrNull { it.key == key } ?: return null }
    }

    private fun setHalo(key: String?, raw: String?): Boolean {
        val n = raw?.toIntOrNull()
        val on = when (raw) { "true" -> true; "false" -> false; else -> null }
        when (key) {
            "oneRowHome" -> LiteSettings.chooseOneRowHome(on ?: return false)
            "homeColumns" -> LiteSettings.chooseHomeColumns(n?.takeIf { it in LiteSettings.HOME_COLUMNS } ?: return false)
            "peekNextRow" -> LiteSettings.choosePeekNextRow(on ?: return false)
            "homeLayout" -> LiteSettings.chooseHomeLayout(n?.takeIf { it in 0..2 } ?: return false)
            "appNameStyle" -> LiteSettings.chooseAppNameStyle(n?.takeIf { it in 0..2 } ?: return false)
            "showAllNames" -> LiteSettings.chooseShowAllNames(on ?: return false)
            "plateStyle" -> LiteSettings.choosePlateStyle(n?.takeIf { it in 0..2 } ?: return false)
            "focusStyle" -> LiteSettings.chooseFocusStyle(FocusStyle.entries.firstOrNull { it.key == raw } ?: return false)
            "clockTextColor" -> LiteSettings.chooseDesktopTextColor(n?.takeIf { it in 0..DesktopText.AUTO } ?: return false)
            "iconShape" -> LiteSettings.chooseIconShape(n?.takeIf { it in 0..2 } ?: return false)
            "dockSize" -> LiteSettings.chooseDockSize(n?.takeIf { it in 0..2 } ?: return false)
            "settingsIconVisibility" -> LiteSettings.chooseSettingsIconVisibility(n?.takeIf { it in 0..2 } ?: return false)
            "clockPosition" -> LiteSettings.chooseClockPosition(n?.takeIf { it == 0 || it == 2 || it == 3 } ?: return false)
            "clockLight" -> LiteSettings.chooseClockLight(on ?: return false)
            "saverSound" -> LiteSettings.chooseSaverSound(on ?: return false)
            "clockSizeMode" -> LiteSettings.chooseClockSizeMode(n?.takeIf { it in 0..2 } ?: return false)
            "clockHours" -> LiteSettings.chooseClockHours(ClockHours.entries.firstOrNull { it.key == raw } ?: return false)
            "showHomeGreeting" -> LiteSettings.chooseShowHomeGreeting(on ?: return false)
            "showHomeAvatar" -> LiteSettings.chooseShowHomeAvatar(on ?: return false)
            "customGreeting" -> LiteSettings.chooseCustomGreeting(raw ?: return false)
            "showHomeTime" -> LiteSettings.chooseShowHomeTime(on ?: return false)
            "showHomeDate" -> LiteSettings.chooseShowHomeDate(on ?: return false)
            "localPhotoMinutes" -> {
                val minutes = n?.takeIf { it in -1..10080 } ?: return false
                if (minutes != 0 && Wallpapers.items.none { it.kind == WallpaperKind.Photo }) return false
                Wallpapers.chooseLocalPhotoRotation(minutes)
                ops.wallpaperChanged(rebake = true)
            }
            "flipClock24Hour" -> if (raw == "auto") LiteSettings.followDesktopClock() else LiteSettings.chooseFlipClock24Hour(on ?: return false)
            "flipClockDimText" -> LiteSettings.chooseFlipClockDimText(on ?: return false)
            "flipClockSeconds" -> LiteSettings.chooseFlipClockSeconds(on ?: return false)
            "flipClockMagic" -> LiteSettings.chooseFlipClockMagic(on ?: return false)
            "showLunarDate" -> LiteSettings.chooseShowLunarDate(on ?: return false)
            "showWeather" -> LiteSettings.chooseShowWeather(on ?: return false)
            "simpleWeather" -> LiteSettings.chooseSimpleWeather(on ?: return false)
            "magicFollowShape" -> { if (LiteSettings.notifyLockedDesktop(context)) return false; LiteSettings.chooseMagicFollowShape(on ?: return false) }
            "builtinWeather", "magicWeather", "seaWeather", "treeWeather" -> { if (LiteSettings.notifyLockedDesktop(context)) return false; LiteSettings.chooseBuiltinWeather(on ?: return false) }
            "weatherDisplay" -> LiteSettings.chooseWeatherDisplay(WeatherDisplay.of(raw) ?: return false)
            "desktopShortcuts" -> LiteSettings.chooseDesktopShortcuts(parseShortcuts(raw ?: return false) ?: return false)
            "showNetworkSpeed" -> LiteSettings.chooseShowHomeNetworkSpeed(on ?: return false)
            "showDeviceCapacity" -> LiteSettings.chooseShowDeviceCapacity(on ?: return false)
            "deviceCapacityPosition" -> LiteSettings.chooseDeviceCapacityDisplay(n?.let(DeviceCapacityDisplay::fromPosition) ?: return false)
            "screensaverMinutes" -> LiteSettings.chooseScreensaverMinutes(n?.takeIf { it in LiteSettings.screensaverChoices } ?: return false)
            "backStartsScreensaver" -> LiteSettings.chooseBackStartsScreensaver(on ?: return false)
            "screensaverClock" -> LiteSettings.chooseScreensaverClock(on ?: return false)
            "screensaverCaption" -> LiteSettings.chooseScreensaverCaption(on ?: return false)
            "uiSounds" -> { LiteSettings.chooseUiSounds(UiSounds.of(raw) ?: return false); Sounds.prepare() }
            else -> return false
        }
        ops.settingsChanged()
        return true
    }

    /** Every app Lite lists, by the name Home shows. */
    private fun loaded(): List<AppEntry> = onMain { (ops.home().filter { it.folder == null } + ops.folderApps().values.flatten() + ops.hidden()).distinctBy { it.key } }

    @Volatile private var inputNames = emptyMap<String, String>()

    private fun state(): JSONObject {
        val videoLibrary = ScreensaverVideos.library(context)
        val selected = Wallpapers.selectedId
        val list = JSONArray()
        val effects = listOfNotNull(Wallpapers.resolve(MagicAppView.STILL), Wallpapers.resolve(Wallpapers.AUTO))
        effects.forEach { effect ->
            val hint = if (effect.id == Wallpapers.AUTO) R.string.wp_auto_note else R.string.magic_label_still
            list.put(JSONObject().put("id", effect.id).put("kind", "builtin")
                .put("title", effect.title).put("caption", context.getString(hint)))
        }
        Wallpapers.items.forEach { w ->
            list.put(JSONObject().put("id", w.id).put("kind", w.kind.name.lowercase()).put("title", w.title).put("caption", w.caption ?: "").put("version", Wallpapers.contentRevision(w.id)))
        }
        return JSONObject()
            .put("halo", onMain { haloSettings() })
            .put("selected", selected)
            .put("wallpaperVersion", if (selected == Wallpapers.ROTATE_PHOTOS || selected == Wallpapers.LATEST_DAILY)
                Wallpapers.previewKey(selected) else Wallpapers.contentRevision(selected))
            .put("latestDaily", Wallpapers.LATEST_DAILY)
            .put("rotatePhotos", Wallpapers.ROTATE_PHOTOS)
            .put("screensaver", Wallpapers.screensaver.key)
            .put("screensaverFollows", Wallpapers.screensaverFollows)
            .put("videos", JSONArray().apply {
                videoLibrary.films.forEach { put(JSONObject().put("id", it.id).put("name", it.name)) }
            })
            .put("videoRoom", videoLibrary.room)
            .put("focusStyle", LiteSettings.focusStyle.key)
            .put("kids", onMain { kidsState() })
            .put("showWeather", LiteSettings.showWeather)
            .put("simpleWeather", LiteSettings.simpleWeather)
            .put("screensaverClock", LiteSettings.screensaverClock)
            .put("screensaverCaption", LiteSettings.screensaverCaption)
            .put("wallpapers", list)
            .put("apps", JSONArray().apply {
                // By the name Home shows; [default] is the one a blank name goes back to.
                loaded().sortedBy { it.label }.forEach { a ->
                    val own = AppNames.of(a.key)
                    val custom = CustomIcons.has(a.key)
                    val hasLibrary = IconLibrary.has(a.key)
                    val icon = when {
                        custom -> "custom"
                        hasLibrary && AppCatalog.usesLibrary(a.key) -> "library"
                        else -> "own"
                    }
                    put(JSONObject().put("key", a.key).put("label", a.label).put("default", if (own != null) appLabel(a.key) ?: a.label else a.label)
                        .put("name", own ?: "")
                        .put("custom", custom).put("icon", icon).put("hasLibrary", hasLibrary)
                        .put("stamp", CustomIcons.stamp(a.key) + IconLibrary.stamp(a.key) + icon.hashCode()))
                }
            })
            .put("layout", layoutState())
            .put("devices", JSONArray())
            .put("inputs", JSONArray().apply {
                val pinned = LitePorts.pinned(context)
                inputNames.forEach { (id, name) ->
                    put(JSONObject().put("id", id).put("port", name).put("pinned", id in pinned))
                }
            })
            .put("folders", JSONArray().apply {
                onMain { ops.home().filter { it.folder != null } }.forEach { e ->
                    val f = e.folder ?: return@forEach
                    put(JSONObject().put("id", f.id).put("key", e.key).put("name", f.name).put("count", f.apps.size).put("stamp", e.tile.hashCode()))
                }
            })
            .put("weather", JSONObject().apply {
                put("place", Weather.place ?: "")
                put("chosen", Weather.chosen)
                Weather.now?.let { put("celsius", it.celsius); put("kind", it.kind.name.lowercase()); put("day", it.day) }
            })
    }

    /** The app's own label, under any name typed here. */
    private fun appLabel(pkg: String): String? = runCatching {
        val pm = context.packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
    }.getOrNull()

    /** Home in order, each folder's apps and the hidden apps, by the names Home shows. */
    private fun layoutState(): JSONObject = onMain {
        fun tile(e: AppEntry) = JSONObject().put("key", e.key).put("label", e.label)
            .put("kind", if (e.folder != null) "folder" else "app")
            .put("stamp", if (e.folder != null) e.tile.hashCode().toLong() else CustomIcons.stamp(e.key) + IconLibrary.stamp(e.key))
            .apply { e.folder?.let { put("id", it.id) } }
        val folders = JSONObject()
        ops.folderApps().forEach { (id, apps) -> folders.put(id, JSONArray().apply { apps.forEach { put(tile(it)) } }) }
        // With the parental PIN on, hidden apps stay hidden from here, as on the TV.
        val locked = Kids.kidsActive && LiteSettings.locked
        JSONObject()
            .put("home", JSONArray().apply { ops.home().forEach { put(tile(it)) } })
            .put("folders", folders)
            .put("hidden", JSONArray().apply { if (!locked) ops.hidden().forEach { put(tile(it)) } })
            .put("hiddenCount", ops.hidden().size)
            .put("columns", LiteSettings.homeColumns)
            .put("locked", locked)
            .put("ready", ops.home().isNotEmpty())
    }

    /** One step of arranging Home from the phone, as the full app's: move, movein, hide, unhide, folder, unfolder, ungroup. */
    private fun layout(f: Map<String, String>): Response {
        val key = f["key"].orEmpty()
        val target = f["target"].orEmpty()
        val folder = f["folder"].orEmpty()
        val (saved, locked) = onMain {
            if (LiteSettings.homeAppearanceLocked) return@onMain false to true
            val home = ops.home()
            val folders = ops.folderApps()
            val hidden = ops.hidden()
            fun contains(list: List<AppEntry>, id: String) = list.any { it.key == id }
            fun known() = contains(home, key) || folders.values.any { contains(it, key) } || contains(hidden, key)
            val saved = when (f["op"]) {
                "move" -> contains(home, key) && contains(home, target) && ops.move(key, target)
                "movein" -> folders.values.any { contains(it, key) && contains(it, target) } && ops.moveInFolder(key, target)
                "hide" -> known().also { if (it) ops.hide(key) }
                "unhide" -> (contains(hidden, key) && !(Kids.kidsActive && LiteSettings.locked)).also { if (it) ops.unhide(key) }
                "folder" -> (known() && !key.startsWith(FOLDER_KEY_PREFIX) && (folder.isEmpty() || folder in folders))
                    .also { if (it) ops.toFolder(key, folder.ifEmpty { null }) }
                "unfolder" -> folders.values.any { contains(it, key) }.also { if (it) ops.outOfFolder(key) }
                "ungroup" -> (folder in folders).also { if (it) ops.ungroup(folder) }
                else -> false
            }
            saved to false
        }
        return json(state().put("saved", saved).put("desktopLocked", locked))
    }

    /** An app on the TV: the only tiles a picture may be sent for. */
    private fun installed(pkg: String) = pkg.isNotEmpty() && loaded().any { it.key == pkg }

    /** The tile as Home shows it; with [own], as the app's own art would draw it. */
    private fun tile(key: String, artMode: String?): Response {
        val own = artMode == "own"
        val app = onMain { (ops.home() + ops.folderApps().values.flatten() + ops.hidden()).firstOrNull { it.key == key } }
            ?: return text(Response.Status.NOT_FOUND, "")
        // A pick or an upload replies before Home's asynchronous reload: drawn from the saved
        // picture or the pick, so the phone does not cache the old tile under the new URL.
        val isApp = app.folder == null
        val library = isApp && !own && IconLibrary.has(key)
        val picked = if (own || !isApp) null
            else if (artMode == "library") IconLibrary.load(key, preview = true)
            else CustomIcons.load(key) ?: if (library && AppCatalog.usesLibrary(key)) IconLibrary.load(key) else null
        val owned = picked ?: if (isApp && (own || library)) ops.ownArt(app) else null
        val art = owned ?: app.tile
        // Keep the original rounded corners on light phone surfaces. Never recycle Home's tile.
        return try {
            if (art.hasAlpha()) {
                val bytes = ByteArrayOutputStream()
                check(art.compress(Bitmap.CompressFormat.PNG, 100, bytes))
                stream("image/png", bytes.toByteArray()).apply {
                    addHeader("Cache-Control", "private, max-age=600")
                }
            } else jpeg(art, 85, "private, max-age=600")
        } finally {
            // Decoded for this request only; Home's shared app.tile remains alive.
            owned?.recycle()
        }
    }

    private fun icon(session: IHTTPSession): Response {
        if (tooLarge(session)) return text(Response.Status.BAD_REQUEST, "too large")
        val files = HashMap<String, String>()
        session.parseBody(files)
        val pkg = session.parameters["app"]?.firstOrNull().orEmpty()
        if (!installed(pkg)) return text(Response.Status.BAD_REQUEST, "unknown app")
        val f = files.values.map(::File).firstOrNull { it.exists() && it.length() > 0 } ?: return text(Response.Status.BAD_REQUEST, "no picture")
        val saved = f.inputStream().use { CustomIcons.save(pkg, it, context.cacheDir) }
        if (saved) onMain { ops.iconsChanged() }
        return json(state().put("saved", saved))
    }

    private fun thumb(id: String): Response {
        val bmp = Wallpapers.thumbnail(id) ?: return text(Response.Status.NOT_FOUND, "")
        return jpeg(bmp, 82)
    }

    private fun jpeg(bmp: Bitmap, quality: Int, cacheControl: String = "max-age=600"): Response {
        val out = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.JPEG, quality, out)
        val bytes = out.toByteArray()
        return newFixedLengthResponse(Response.Status.OK, "image/jpeg", ByteArrayInputStream(bytes), bytes.size.toLong()).apply {
            addHeader("Cache-Control", cacheControl)
        }
    }

    private fun avatar(): Response {
        val stored = DesktopAvatar.file(context)
        return runCatching {
            val stream = stored.inputStream()
            newChunkedResponse(Response.Status.OK, "image/png", stream)
                .apply { addHeader("Cache-Control", "no-store") }
        }.getOrElse { text(Response.Status.NOT_FOUND, "Not found") }
    }

    private fun receiveAvatar(session: IHTTPSession): Response {
        val length = session.headers["content-length"]?.toLongOrNull()
        if (session.headers.containsKey("transfer-encoding") || length == null || length !in 1..DesktopAvatar.MAX_BYTES)
            return text(Response.Status.PAYLOAD_TOO_LARGE, "Photo too large").apply { closeConnection(true) }
        val saved = runCatching { DesktopAvatar.import(context, session.inputStream, length) }.getOrDefault(false)
        if (saved) onMain { ops.settingsChanged() }
        return json(state().put("saved", saved)).apply {
            if (!saved) closeConnection(true)
        }
    }

    private fun familyUpload(session: IHTTPSession): Response {
        if (tooLarge(session)) return text(Response.Status.PAYLOAD_TOO_LARGE, "too large").apply { closeConnection(true) }
        val files = HashMap<String, String>()
        session.parseBody(files)
        val batch = FamilyAlbum.uploads(files)
        return json(JSONObject().put("added", FamilyAlbum.receive(context, batch)))
    }

    private fun upload(session: IHTTPSession): Response {
        if (tooLarge(session)) return text(Response.Status.PAYLOAD_TOO_LARGE, "too large").apply { closeConnection(true) }
        val files = HashMap<String, String>()
        session.parseBody(files)
        var added = 0
        // NanoHTTPD keeps each part in a temp file; several photos arrive as photo, photo1, photo2...
        files.values.forEach { path ->
            val f = File(path)
            if (f.exists() && f.length() > 0 && f.inputStream().use { Wallpapers.addPhoto(it) } != null) added++
        }
        if (added > 0) {
            Wallpapers.rebuildList()
            onMain { ops.wallpaperChanged(rebake = false) }
        }
        val receipt = if (session.parameters["receipt"]?.firstOrNull() == "1") JSONObject() else state()
        return json(receipt.put("added", added))
    }

    private fun checkVideo(session: IHTTPSession): Response {
        val length = session.parameters["size"]?.firstOrNull()?.toLongOrNull() ?: 0L
        val name = session.parameters["name"]?.firstOrNull().orEmpty()
        val error = ScreensaverVideos.uploadError(context, name, length)
        return json(JSONObject().put("error", error?.key ?: JSONObject.NULL))
    }

    /**
     * One film per request, its bytes as the body and its name in the address. Not through
     * [IHTTPSession.parseBody]: that writes the body to the cache, copies the file part out again and
     * maps the whole body into memory, which a 2 GB film on a 32-bit TV cannot afford (#1164).
     */
    private fun video(session: IHTTPSession): Response {
        val length = session.headers["content-length"]?.toLongOrNull() ?: 0L
        val name = session.parameters["name"]?.firstOrNull().orEmpty()
        val result = ScreensaverVideos.receive(context, session.inputStream, length, name)
        // Send the disk result independently of any desktop or phone state refresh.
        return json(JSONObject().put("saved", result.video != null)
            .put("error", result.error?.key ?: JSONObject.NULL)
            .put("videoId", result.video?.id ?: JSONObject.NULL)).apply { closeConnection(true) }
    }

    private fun guardDiagnostics(): String =
        "Home Guard: supported=${LiteHomeGuard.supported()}, default_home=${LiteHomeGuard.isDefaultHome(context)}, " +
            "authorized=${LiteHomeGuard.authorized(context)}, connected=${LiteHomeGuard.connected()}"

    private fun diagnostics(): String = buildString {
        appendLine("Halo TV     ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) lite, package ${context.packageName}")
        appendLine("Device      ${Build.MANUFACTURER} / ${Build.MODEL} (device ${Build.DEVICE})")
        appendLine("Android     ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})")
        appendLine("Screen      ${Ui.screenW}x${Ui.screenH}")
        appendLine(guardDiagnostics())
        appendLine("Wallpaper   ${Wallpapers.selectedId}  screensaver=${Wallpapers.screensaver.key}  after=${LiteSettings.screensaverMinutes}")
        appendLine("Settings    focus=${LiteSettings.focusStyle.key} one_row=${LiteSettings.oneRowHome} columns=${LiteSettings.homeColumns} peek=${LiteSettings.peekNextRow} plate=${LiteSettings.homePlate} names=${LiteSettings.showAllNames} boot_app=${LiteSettings.bootApp}")
        appendLine("Apps        ${loaded().size}")
    }

    // NanoHTTPD writes the whole body to the cache before we see it; keep a stray upload from filling the TV.
    private fun tooLarge(session: IHTTPSession): Boolean {
        val length = session.headers["content-length"]?.toLongOrNull() ?: return true
        return length <= 0 || length > MAX_UPLOAD
    }

    private fun form(session: IHTTPSession): Map<String, String> {
        session.parseBody(HashMap())
        return session.parameters.mapValues { it.value.firstOrNull().orEmpty() }
    }

    /** As the full app: five wrong PINs in a row and none is taken for a minute. */
    @Synchronized
    private fun pinOk(pin: String?): Boolean = !pin.isNullOrEmpty() && LiteSettings.pinMatches(pin, remote = true)

    private fun kidsState(): JSONObject {
        val now = System.currentTimeMillis()
        return JSONObject()
            .put("enabled", Kids.enabled)
            .put("active", Kids.active)
            .put("kind", Kids.kind.key)
            .put("startupKind", Kids.startupKind?.key.orEmpty())
            .put("pinSet", LiteSettings.pinSet)
            .put("pinArrows", LiteSettings.pinArrows)
            .put("usedMin", Kids.usage.usedMs / 60_000L)
            .put("limitMin", Kids.limitToday(now))
            .put("allowUntil", Kids.usage.allowUntil.takeIf { it > now } ?: 0L)
            .put("lock", when (Kids.lock) {
                is KidsLock.Break -> "break"; KidsLock.Quiz -> "quiz"; KidsLock.QuizLimit -> "quiz_limit"
                KidsLock.DayUsed -> "day"; KidsLock.Late -> "late"; null -> ""
            })
            .put("startMinute", Kids.rules.startMinute)
            .put("endMinute", Kids.rules.endMinute)
            // The whole setup, for the page's editor, as in the full app.
            .put("blockOthers", Kids.blockOthers)
            .put("kidsBlockOthers", Kids.blockOthersFor(KidsKind.Kids))
            .put("guard", Build.VERSION.SDK_INT < 21 || LiteHomeGuard.connected())
            .put("weekdayMinutes", Kids.rules.weekdayMinutes)
            .put("weekendMinutes", Kids.rules.weekendMinutes)
            .put("breakEvery", Kids.rules.breakEvery)
            .put("breakMinutes", Kids.rules.breakMinutes)
            .put("breakRequiresQuiz", Kids.rules.breakRequiresQuiz)
            .put("quizDailyLimit", Kids.rules.quizDailyLimit)
            .put("allowed", JSONArray(Kids.allowed))
            .put("kidsAllowed", JSONArray(Kids.allowedFor(KidsKind.Kids)))
            .put("eldersAllowed", JSONArray(Kids.allowedFor(KidsKind.Elders)))
            .put("quizStage", Kids.quizStage)
            .put("quizSubject", Kids.quizSubject)
            .put("quizStages", JSONArray().apply { QuizOptions.stages.forEach { (id, label) -> put(JSONArray().put(id).put(context.getString(label))) } })
            .put("quizSubjects", JSONArray().apply { QuizOptions.subjects.forEach { (id, label) -> put(JSONArray().put(id).put(context.getString(label))) } })
            .put("quizRewardMax", Kids.quizRewardMax)
            .put("quizQuestionCount", Kids.quizQuestionCount)
            .put("quizPassCount", Kids.quizPassCount)
            .put("elderReminderMinutes", Kids.elderReminderMinutes)
            .put("kidsDockColumns", Kids.desktop.kidsColumns)
            .put("eldersDockColumns", Kids.desktop.eldersColumns)
            .put("followApp", Kids.desktop.followApp)
            .put("petDefault", Kids.desktop.pets)
            .put("desktopLock", Kids.desktop.locked)
            .put("candidates", JSONArray().apply {
                ops.kidsCandidates().forEach { put(JSONObject().put("key", it.key).put("label", it.label).put("source", false)) }
            })
    }

    /** The full app's PhoneServer.kidsConfig: the mode set up from the phone, all of it valid or nothing. */
    private fun kidsConfig(f: Map<String, String>, pin: String?): Response {
        if ("quizStage" in f && QuizOptions.stages.none { it.first == f["quizStage"]?.toIntOrNull() } ||
            "quizSubject" in f && QuizOptions.subjects.none { it.first == f["quizSubject"]?.toIntOrNull() })
            return json(state().put("saved", false))
        val numeric = setOf("weekday", "weekend", "start", "end", "breakEvery", "elderReminderMinutes")
        if (numeric.any { it in f && f[it]?.toIntOrNull() == null } ||
            ("startup" in f && (f["startup"] !in setOf("0", "1") || "kind" !in f)) ||
            ("kind" in f && KidsKind.entries.none { it.key == f["kind"] }) ||
            ("elderReminderMinutes" in f && f["elderReminderMinutes"]?.toIntOrNull()?.let { it in 0..1440 } != true) ||
            listOf("enabled", "editOnly", "block").any { it in f && f[it] !in setOf("0", "1") } ||
            "breakRequiresQuiz" in f && f["breakRequiresQuiz"] !in setOf("0", "1") ||
            "breakMinutes" in f && f["breakMinutes"]?.toIntOrNull()?.let { it in 0..120 } != true ||
            "quizDailyLimit" in f && f["quizDailyLimit"]?.toIntOrNull()?.let { it in QuizRenewals.UNLIMITED..QuizRenewals.MAX } != true ||
            "quizRewardMax" in f && f["quizRewardMax"]?.toIntOrNull()?.let { it in 1..120 } != true ||
            "quizQuestionCount" in f && f["quizQuestionCount"]?.toIntOrNull()?.let { it in 1..QuizRenewals.MAX_QUESTIONS } != true ||
            "quizPassCount" in f && f["quizPassCount"]?.toIntOrNull()?.let { it in 1..QuizRenewals.MAX_QUESTIONS } != true
        ) return json(state().put("saved", false))
        fun int(key: String, default: Int) = f[key]?.trim()?.toIntOrNull() ?: default
        var kidsLocked = false
        val ok = onMain {
            val kind = KidsKind.of(f["kind"] ?: Kids.kind.key)
            val startup = f["startup"]
            // Changing the other profile must not silently override a parent's startup choice.
            val replacesKids = startup == "1" && Kids.startupKind == KidsKind.Kids
            if ((kind == KidsKind.Kids || Kids.kidsActive || replacesKids) && !pinOk(pin)) {
                kidsLocked = true
                return@onMain false
            }
            val current = Kids.rules
            val rules = KidsRules(
                int("weekday", current.weekdayMinutes), int("weekend", current.weekendMinutes),
                int("start", current.startMinute).let { start ->
                    val end = int("end", current.endMinute)
                    if (end > 0) start.coerceAtMost(end - 1) else start
                }, int("end", current.endMinute),
                int("breakEvery", current.breakEvery), int("breakMinutes", current.breakMinutes),
                f["breakRequiresQuiz"]?.let { it == "1" } ?: current.breakRequiresQuiz,
                int("quizDailyLimit", current.quizDailyLimit),
            )
            val known = ops.kidsCandidates().mapTo(HashSet()) { it.key }
            val allowed = f["allowed"]?.lines()?.map { it.trim() }?.filter { it in known }?.distinct() ?: Kids.allowedFor(kind)
            val enter = f["editOnly"] == "0" && f["enabled"] == "1"
            if ((kind == KidsKind.Kids && !rules.valid) || (enter && allowed.isEmpty())) return@onMain false
            if (!enter && Kids.active && Kids.kind == kind && allowed.isEmpty()) return@onMain false
            if (startup == "1" && allowed.isEmpty()) return@onMain false
            val elders = kind == KidsKind.Elders
            val questions = int("quizQuestionCount", Kids.quizQuestionCount)
            val passCount = int("quizPassCount", Kids.quizPassCount)
            if (!elders && passCount !in 1..questions) return@onMain false
            val desktop = Kids.desktop.edit(f, elders) ?: return@onMain false
            if (elders && Kids.desktop.locked && allowed != Kids.allowedFor(kind)) return@onMain false
            Kids.chooseDesktop(desktop)
            if (kind == KidsKind.Kids) {
                f["block"]?.let { Kids.chooseBlockOthers(it == "1", kind) }
                Kids.chooseRules(rules)
                f["quizStage"]?.toIntOrNull()?.let(Kids::chooseQuizStage)
                f["quizSubject"]?.toIntOrNull()?.let(Kids::chooseQuizSubject)
                f["quizRewardMax"]?.toIntOrNull()?.let(Kids::chooseQuizRewardMax)
                if ("quizQuestionCount" in f || "quizPassCount" in f) Kids.chooseQuizFormat(questions, passCount)
            } else Kids.chooseElderReminder(int("elderReminderMinutes", Kids.elderReminderMinutes))
            Kids.chooseAllowed(allowed, kind)
            if (startup == "1") Kids.chooseStartup(kind)
            else if (startup == "0" && Kids.startupKind == kind) Kids.chooseStartup(null)
            if (enter) {
                Kids.chooseKind(kind)
                Kids.chooseEnabled(true)
                Kids.start()
            }
            Kids.changedElsewhere()
            true
        }
        return json(state().put("saved", ok).put("kidsLocked", kidsLocked))
    }

    private fun json(o: JSONObject) = newFixedLengthResponse(Response.Status.OK, "application/json; charset=utf-8", o.toString())

    private fun text(status: Response.Status, msg: String) = newFixedLengthResponse(status, "text/plain; charset=utf-8", msg)

    companion object {
        const val PORT = 8790
        private const val TAG = "AerialLite"
        private const val MAX_UPLOAD = 200L * 1024 * 1024
        private val main = Handler(Looper.getMainLooper())

        @Volatile
        private var running: PhoneServer? = null

        // Recheck the new URL on each request, keeping the port and server alive.
        @Synchronized fun resetPhoneLink(context: Context): Boolean {
            val next = runCatching { PhoneAccess.replace(context.applicationContext) }.getOrNull() ?: return false
            running?.token = next
            return true
        }
        private var listeningOps: Ops? = null

        /** Runs [block] on the main thread and waits for it, as the full app's runBlocking(Dispatchers.Main). */
        fun <T> onMain(block: () -> T): T {
            if (Looper.myLooper() == Looper.getMainLooper()) return block()
            return MainThreadCall.run(post = { main.post(it) }, timeoutMs = 15_000L, block = block)
        }

        /**
         * Listens for as long as Lite runs, so a phone or computer can open the page at any time.
         * On the full app's port, or the next free one: a TV with both (trying Lite beside the
         * full app) has the full app's page there already.
         */
        @Synchronized
        fun listen(context: Context, ops: Ops): PhoneServer? {
            listeningOps = ops
            running?.let { server ->
                if (server.isAlive) {
                    server.ops = ops
                    return server
                }
            }
            running = null
            val token = runCatching { PhoneAccess.token(context) }.getOrElse {
                Log.w(TAG, "could not prepare the phone link", it)
                return null
            }
            for (port in PORT until PORT + 10) {
                val server = PhoneServer(context.applicationContext, token, ops, port)
                if (runCatching { server.start(ScreensaverVideos.UPLOAD_IDLE_MS, true) }.isSuccess) {
                    running = server
                    return server
                }
                runCatching { server.stop() }
            }
            Log.w(TAG, "phone page: no free port")
            return null
        }

        @Synchronized
        fun stop(ops: Ops) {
            if (listeningOps !== ops) return
            listeningOps = null
            running?.stop()
            running = null
        }

        /** The stable LAN address shared by every phone settings screen. */
        fun address(context: Context): String? {
            val ip = lanAddress() ?: return null
            val server = liveServer(context) ?: return null
            return "http://$ip:${server.listeningPort}/${server.token}/"
        }

        @Synchronized private fun liveServer(context: Context): PhoneServer? =
            running?.takeIf { it.isAlive } ?: listeningOps?.let { listen(context, it) }

        /** An unauthenticated, read-only guide distinct from the management QR. */
        @Suppress("UNUSED_PARAMETER")
        fun guardGuideUrl(context: Context): String? {
            val server = running?.takeIf { it.isAlive } ?: return null
            return GuardSetupHelp.guideUrl(lanAddress(), server.listeningPort)
        }

        /**
         * The TV's address on the home network: Ethernet or Wi-Fi first, never a proxy app's tunnel
         * (198.18.0.0/15, the full app's issue #667). ConnectivityManager's networks are Android
         * 5.0; the interfaces work everywhere.
         */
        fun lanAddress(): String? = runCatching {
            val candidates = NetworkInterface.getNetworkInterfaces().toList()
                .filter { it.isUp && !it.isLoopback && isPhysicalLanName(it.name) }
                .flatMap { iface -> iface.inetAddresses.toList().map { iface.name to it } }
            selectLanAddress(candidates)
        }.getOrNull()

        internal fun selectLanAddress(candidates: List<Pair<String, java.net.InetAddress>>): String? = candidates
            .filter { isPhysicalLanName(it.first) }
            .sortedBy { if (it.first.lowercase(java.util.Locale.ROOT).startsWith("eth")) 0 else 1 }
            .map { it.second }
            .firstOrNull { it is Inet4Address && !it.isLoopbackAddress && !it.isLinkLocalAddress && !isBenchmark(it) }
            ?.hostAddress

        /** Interface names are an imperfect fallback; reject known virtual and hotspot-only names. */
        internal fun isPhysicalLanName(name: String): Boolean {
            val n = name.lowercase(java.util.Locale.ROOT)
            return listOf("eth", "wlan", "wifi", "en").any { n.startsWith(it) } &&
                !n.startsWith("wifi-aware")
        }

        private fun isBenchmark(address: java.net.InetAddress): Boolean {
            val b = address.address
            return b.size == 4 && (b[0].toInt() and 0xff) == 198 && (b[1].toInt() and 0xfe) == 18
        }

        /** A QR code, dark modules on white, each module [scale] pixels square. */
        fun qr(text: String, scale: Int = 8, margin: Int = 0): Bitmap {
            val hints = buildMap<EncodeHintType, Any> {
                put(EncodeHintType.MARGIN, margin)
                put(EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.M)
                if (text.any { it.code > 127 }) put(EncodeHintType.CHARACTER_SET, "UTF-8")
            }
            val matrix = QRCodeWriter().encode(
                text, BarcodeFormat.QR_CODE, 0, 0, hints,
            )
            val n = matrix.width
            val size = n * scale
            val px = IntArray(size * size)
            for (y in 0 until size) for (x in 0 until size) px[y * size + x] = if (matrix[x / scale, y / scale]) Color.BLACK else Color.WHITE
            return Bitmap.createBitmap(px, size, size, Bitmap.Config.RGB_565)
        }
    }
}

// A fixed file resource, unlike ic_launcher, which may resolve to adaptive XML.
// Serve the packaged PNG bytes without decoding, scaling or recompressing them. PhoneBrandTest
// exercises this same read. As with phoneFont, openRawResource also accepts file-backed images.
@android.annotation.SuppressLint("ResourceType")
internal fun openPhoneLogo(context: android.content.Context) =
    context.resources.openRawResource(R.mipmap.halo_phone)
