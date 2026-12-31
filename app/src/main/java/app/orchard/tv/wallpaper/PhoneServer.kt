package app.orchard.tv.wallpaper

import app.orchard.tv.settings.ControlSymbols

import android.content.Context
import app.orchard.tv.R
import app.orchard.tv.system.MagicAppView
import android.graphics.Bitmap
import android.graphics.Color
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import app.orchard.tv.feedback.GithubFeedback
import app.orchard.tv.feedback.WeChatAppreciation
import android.util.Log
import androidx.core.content.getSystemService
import app.orchard.tv.island.IslandPreferences
import app.orchard.tv.settings.ClockHours
import app.orchard.tv.settings.DesktopShortcut
import app.orchard.tv.ui.home.QuizOptions
import app.orchard.tv.apps.AppCatalog
import app.orchard.tv.island.IslandTask
import app.orchard.tv.island.islandTransfers
import app.orchard.tv.apps.FOLDER_KEY_PREFIX
import app.orchard.tv.apps.FOLDER_NAME_MAX
import app.orchard.tv.apps.AppEntry
import app.orchard.tv.apps.AppNames
import app.orchard.tv.apps.CustomIcons
import app.orchard.tv.apps.IconLibrary
import app.orchard.tv.apps.SourceDevice
import app.orchard.tv.apps.SourceLooks
import app.orchard.tv.apps.SOURCE_KEY_PREFIX
import app.orchard.tv.apps.TileArtFactory
import app.orchard.tv.settings.AerialSettings
import app.orchard.tv.settings.KidsLock
import app.orchard.tv.settings.QuizRenewals
import app.orchard.tv.settings.Restricted
import app.orchard.tv.settings.RestrictedKind
import app.orchard.tv.settings.RestrictedRules
import app.orchard.tv.guard.HomeGuardService
import app.orchard.tv.guard.KidsWatch
import app.orchard.tv.system.GuardSetupHelp
import app.orchard.tv.system.DeviceCapacityDisplay
import app.orchard.tv.system.Diagnostics
import app.orchard.tv.system.currentNetwork
import app.orchard.tv.settings.UiSounds
import app.orchard.tv.settings.Effects
import app.orchard.tv.settings.FocusStyle
import app.orchard.tv.weather.Weather
import app.orchard.tv.weather.WeatherDisplay
import androidx.core.graphics.createBitmap
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import app.orchard.tv.update.PhoneUpdate
import app.orchard.tv.ui.home.twelveHour
import java.io.File
import java.net.Inet4Address
import app.orchard.tv.ui.home.ParentQuizStore
import app.orchard.tv.ui.home.VoicePacks
import java.net.NetworkInterface
import fi.iki.elonen.NanoHTTPD

/**
 * The page a phone opens after scanning the TV's QR code: choose a wallpaper and the screensaver,
 * send photos, give an app's tile a picture of one's own, and name the weather's city. Choosing
 * pictures or typing a place with a remote is slow; with a phone it is not.
 *
 * It listens on the local network while Aerial runs (see [listen]), and every address carries a
 * random token shown only on the TV (the QR code and the address under it), so another device on
 * the network cannot use it by guessing. The token stays the same from one start to the next.
 */
class PhoneServer private constructor(private val context: Context, @Volatile private var token: String, port: Int) : NanoHTTPD(port) {

    override fun serve(session: IHTTPSession): Response {
        val prefix = "/$token"
        val uri = session.uri
        // This standalone guide can only display instructions. Management routes still require the token.
        if (uri == GuardSetupHelp.PATH && session.method == Method.GET) {
            val page = GuardSetupHelp.page(context, lanAddress(context), session.parameters["for"]?.firstOrNull() == "home")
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
        return runCatching {
            // This endpoint stages only a verified Halo TV APK. It never opens the installer.
            if (session.method == Method.POST && path == "/api/halo/update-apk") {
                return receiveUpdate(session)
            }
            val pin = session.headers["x-aerial-pin"]
            val profileCommand = path in setOf("/api/kids/unlock", "/api/kids/config", "/api/kids/start", "/api/kids/leave")
            val parentCommand = path == "/api/kids/allow" || path == "/api/kids/questions" || path == PhoneVoiceUpload.PATH
            if (session.method == Method.POST && !profileCommand && (parentCommand || Restricted.kidsActive) && !pinOk(pin)
            ) {
                val info = if (path == "/api/videos/send" || path == "/api/videos/check" || path == "/api/kids/questions" || path == PhoneVoiceUpload.PATH) JSONObject() else state()
                return json(info.put("saved", false).put("kidsLocked", true)).apply {
                    // The rejected POST body was not consumed; do not reuse this socket for the next request.
                    closeConnection(true)
                }
            }
            if (session.method == Method.POST && DesktopEdits.changesDesktop(path) && onMain { AerialSettings.homeAppearanceLocked }) {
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

                session.method == Method.GET && path == "/logo.png" ->
                    newChunkedResponse(Response.Status.OK, "image/png", openPhoneLogo(context))
                        .apply { addHeader("Cache-Control", "private, max-age=86400") }
                session.method == Method.GET && path == "/inter.ttf" ->
                    newChunkedResponse(Response.Status.OK, "font/ttf", phoneFont())
                        .apply { addHeader("Cache-Control", "private, max-age=86400") }
                session.method == Method.GET && path == "/api/halo/donate-wechat.png" -> {
                    val mark = WeChatAppreciation.markPng(context.resources, app.orchard.tv.R.drawable.donate_wechat)
                    if (mark == null) text(Response.Status.INTERNAL_ERROR, "Image unavailable") else bytesResponse("image/png", mark)
                }
                session.method == Method.GET && path == "/api/halo/wechat-appreciation.jpg" ->
                    bytesResponse("image/jpeg", donationPoster())
                session.method == Method.GET && path == "/api/halo/home-preview.jpg" -> {
                    val desktop = runBlocking { PhoneHomePreview.capture() }
                    val bytes = desktop ?: Wallpapers.previewPicture(Wallpapers.selectedId)?.let { bitmap ->
                        ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.JPEG, 85, it) }.toByteArray()
                    }
                    if (bytes == null) text(Response.Status.NOT_FOUND, "preview unavailable") else
                        newFixedLengthResponse(Response.Status.OK, "image/jpeg", ByteArrayInputStream(bytes), bytes.size.toLong()).apply {
                            addHeader("X-Halo-Preview", if (desktop != null) "desktop" else "wallpaper")
                        }
                }
                path in listOf("/halo.js", "/parent-quiz.js") -> newFixedLengthResponse(Response.Status.OK, "application/javascript; charset=utf-8", context.assets.open("web$path").bufferedReader().use { it.readText() })
                session.method == Method.GET && path == "/api/halo/bing" -> json(PhoneOnlineLibrary.page(context, session.parameters["page"]?.firstOrNull()?.toIntOrNull() ?: 0, session.parameters["category"]?.firstOrNull().orEmpty()))
                session.method == Method.GET && path == "/api/halo/bing/original" -> json(PhoneOnlineLibrary.original(session.parameters["date"]?.firstOrNull().orEmpty()))
                session.method == Method.POST && path == "/api/halo/bing/apply" -> {
                    val f = form(session)
                    val request = runBlocking(Dispatchers.Main) { Wallpapers.beginBingRequest() }
                        ?: return text(Response.Status.CONFLICT, "Wallpaper change in progress")
                    val saved = try {
                        PhoneOnlineLibrary.withPicture(context, f["date"].orEmpty()) { file, credit ->
                            runBlocking(Dispatchers.Main) {
                                Wallpapers.applyBingFile(file, credit, request) {
                                    !AerialSettings.homeAppearanceLocked
                                }.also { applied ->
                                    if (applied) OnlineRotation.markBingApplied(Wallpapers.BING_ROTATION, f["category"], f["date"].orEmpty())
                                }
                            }
                        }
                    } finally { Wallpapers.finishBingRequest(request) }
                    json(state().put("saved", saved))
                }
                session.method == Method.GET && path == "/api/halo/avatar" -> avatar()
                session.method == Method.POST && path == "/api/halo/avatar" -> receiveAvatar(session)
                session.method == Method.POST && path == "/api/halo/avatar/remove" -> {
                    val saved = DesktopAvatar.remove(context)
                    if (saved) onMain { AerialSettings.refreshHomeAvatar() }
                    json(state().put("saved", saved))
                }
                session.method == Method.POST && path == "/api/halo/settings" -> haloSetting(form(session))
                session.method == Method.GET && path == "/api/halo/videos" -> json(JSONObject().put("items", JSONArray().apply {
                    Aerials.all(context).forEach { put(JSONObject().put("id", it.id).put("label", it.label).put("category", it.category).put("preview", it.preview).put("url", it.url)) }
                }))
                session.method == Method.POST && path == "/api/halo/video" -> {
                    val id = form(session)["id"]
                    val saved = Wallpapers.videoEnabled && id != null && (id.isEmpty() || Aerials.all(context).any { it.id == id }) && onMain {
                        if (AerialSettings.homeAppearanceLocked || !Wallpapers.chooseAerial(id.ifEmpty { null })) false
                        else { OnlineRotation.markVideoApplied(); true }
                    }
                    json(state().put("saved", saved).put("onlineVideoOff", !Wallpapers.videoEnabled))
                }
                path == "/" -> newFixedLengthResponse(Response.Status.OK, "text/html; charset=utf-8", page())
                session.method == Method.POST && path == "/api/kids/unlock" -> {
                    val ok = pinOk(form(session)["pin"])
                    json(state().put("saved", ok).put("pinRight", ok))
                }
                session.method == Method.POST && path == "/api/kids/allow" -> {
                    val minutes = form(session)["minutes"]?.toIntOrNull()
                    onMain { Restricted.allow(minutes?.takeIf { it > 0 }); KidsWatch.poke() }
                    json(state().put("saved", true))
                }
                session.method == Method.POST && path == PhoneVoiceUpload.PATH -> {
                    val result = PhoneVoiceUpload.receive(context.cacheDir, session.headers, session.inputStream) { file ->
                        prefix == "/$token" && VoicePacks.importFile(context, file)
                    }
                    json(JSONObject().put("saved", result == "ready").put("reason", result)).apply {
                        closeConnection(true)
                    }
                }
                session.method == Method.POST && path == "/api/kids/questions" -> {
                    if (!ParentQuizStore.acceptsLength(session.headers["content-length"])) {
                        json(JSONObject().put("error", "invalid")).apply { closeConnection(true); addHeader("Cache-Control", "no-store") }
                    } else json(ParentQuizStore.manage(context, form(session))).apply { addHeader("Cache-Control", "no-store") }
                }
                session.method == Method.POST && path == "/api/kids/config" -> kidsConfig(form(session), pin)
                session.method == Method.POST && path == "/api/kids/leave" -> {
                    val saved = onMain {
                        if (Restricted.kidsActive && !pinOk(pin)) return@onMain false
                        Restricted.suspend()
                        KidsWatch.poke()
                        true
                    }
                    json(state().put("saved", saved).put("kidsLocked", !saved)).apply { if (!saved) closeConnection(true) }
                }
                session.method == Method.POST && path == "/api/kids/start" -> {
                    val active = onMain {
                        if (!Restricted.active && Restricted.enabled && Restricted.canEnter(Restricted.kind)) {
                            Restricted.start()
                            KidsWatch.poke()
                        }
                        Restricted.active
                    }
                    json(state().put("saved", active))
                }
                path == "/api/state" -> json(state())
                session.method == Method.GET && path == "/api/diagnostics/summary" -> {
                    val display = context.resources.displayMetrics
                    val guard = app.orchard.tv.guard.GuardHealth.read(context)
                    json(GithubFeedback.summary(
                        app.orchard.tv.BuildConfig.VERSION_NAME, app.orchard.tv.update.Updates.edition,
                        "${display.widthPixels}x${display.heightPixels}",
                        "Home Guard: configured=${guard.configured}, enabled=${guard.enabled}, running=${guard.running}\n" +
                            "Weather: ${Weather.diagnostics()}",
                    ))
                }
                path == "/api/diagnostics" -> text(Response.Status.OK, GithubFeedback.sanitize(Diagnostics.report(context)))
                path.startsWith("/thumb/") -> thumb(path.removePrefix("/thumb/"))
                session.method == Method.POST && path == "/api/wallpaper" -> {
                    val fields = form(session)
                    val id = fields["id"].orEmpty()
                    if (fields["review"] == "1" && !AerialSettings.homeAppearanceLocked) {
                        val detail = app.orchard.tv.ui.home.VideoSpec.inspect(id)
                        if (detail != null) return json(JSONObject().put("advice", detail))
                    }
                    val (saved, locked) = onMain {
                        when {
                            AerialSettings.homeAppearanceLocked -> false to true
                            !Wallpapers.selectable(id) -> false to false
                            Wallpapers.isVideo(id) && Wallpapers.items.none { it.id == id } -> false to false
                            Wallpapers.resolve(id) == null && id !in listOf(Wallpapers.LATEST_DAILY,
                                Wallpapers.ROTATE_PHOTOS, Wallpapers.BING_ROTATION) -> false to false
                            else -> { Wallpapers.select(id); true to false }
                        }
                    }
                    json(state().put("saved", saved).put("desktopLocked", locked)
                        .put("onlineVideoOff", Wallpapers.moves(id) && !Wallpapers.videoEnabled))
                }
                session.method == Method.POST && path == "/api/screensaver" -> {
                    val key = form(session)["mode"]
                    val mode = ScreensaverMode.entries.firstOrNull { it.key == key && it != ScreensaverMode.Clock && it != ScreensaverMode.System }
                    if (mode != null) onMain { Wallpapers.chooseScreensaver(mode) }
                    json(state())
                }
                session.method == Method.POST && path == "/api/setting" -> {
                    // The few on/off settings the phone page shows, as Personalize does.
                    val f = form(session)
                    val on = f["on"] == "1"
                    val known = when (f["key"]) {
                        "wallpaperAlwaysMoves" -> { onMain { AerialSettings.chooseWallpaperAlwaysMoves(on) }; true }
                        "showWeather" -> { onMain { AerialSettings.chooseShowWeather(on) }; true }
                        "screensaverClock" -> { onMain { AerialSettings.chooseScreensaverClock(on) }; true }
                        "screensaverCaption" -> { onMain { AerialSettings.chooseScreensaverCaption(on) }; true }
                        else -> false
                    }
                    json(state().put("saved", known))
                }
                session.method == Method.POST && path == "/api/focus" -> {
                    val style = FocusStyle.of(form(session)["style"])
                    onMain { AerialSettings.chooseFocusStyle(style) }
                    json(state())
                }
                session.method == Method.POST && path == "/api/delete" -> {
                    val id = form(session)["id"].orEmpty()
                    if (!runBlocking(Dispatchers.Main) { Wallpapers.deletePhoto(id) })
                        return text(Response.Status.CONFLICT, "Photo not removed")
                    json(state())
                }
                session.method == Method.POST && path == "/api/family" -> familyUpload(session)
                session.method == Method.POST && path == "/api/upload" -> upload(session)
                session.method == Method.POST && path == "/api/videos/check" -> checkVideo(session)
                session.method == Method.POST && path == "/api/videos/send" -> video(session)
                session.method == Method.POST && path == "/api/videos/poster" -> videoPoster(session)
                session.method == Method.POST && path == "/api/videos/delete" -> {
                    val id = form(session)["id"].orEmpty()
                    val removed = runBlocking(Dispatchers.Main) { Wallpapers.deleteVideo(id) }
                    json(state().put("removed", removed))
                }
                path.startsWith("/tile/") -> tile(path.removePrefix("/tile/"), artMode = session.parameters["art"]?.firstOrNull())
                session.method == Method.POST && path == "/api/icon" -> icon(session)
                session.method == Method.POST && path == "/api/source/name" -> {
                    val f = form(session)
                    val source = AppCatalog.pinnedSources.firstOrNull { it.key == f["app"] }?.source
                    // On the main thread before answering, so the state sent back has the new name.
                    if (source != null) runBlocking(Dispatchers.Main) { SourceLooks.rename(source.id, f["name"]) }
                    json(state())
                }
                session.method == Method.POST && path == "/api/app/name" -> {
                    val f = form(session)
                    val key = f["app"].orEmpty()
                    val source = AppCatalog.pinnedSources.firstOrNull { it.key == key }?.source
                    // On the main thread before answering, so the state sent back has the new name.
                    val saved = when {
                        source != null -> { runBlocking(Dispatchers.Main) { SourceLooks.rename(source.id, f["name"]) }; true }
                        AppCatalog.loaded.any { it.key == key } -> { runBlocking(Dispatchers.Main) { AppNames.rename(key, f["name"]) }; true }
                        else -> false
                    }
                    json(state().put("saved", saved))
                }
                session.method == Method.POST && path == "/api/layout" -> layout(form(session))
                session.method == Method.POST && path == "/api/source/device" -> {
                    val f = form(session)
                    val source = AppCatalog.pinnedSources.firstOrNull { it.key == f["app"] }?.source
                    // As from the tile's menu: a device names the tile after it, "" goes back to the plain input.
                    if (source != null) runBlocking(Dispatchers.Main) { SourceLooks.chooseDevice(source.id, SourceDevice.of(f["device"])) }
                    json(state().put("saved", source != null))
                }
                session.method == Method.POST && path == "/api/source/pin" -> {
                    val f = form(session)
                    val id = f["id"].orEmpty()
                    val pin = AppCatalog.pinSource
                    val saved = onMain {
                        if (AerialSettings.homeAppearanceLocked || pin == null || f["pinned"] !in setOf("0", "1") ||
                            AppCatalog.sources.none { it.id == id }) return@onMain false
                        pin(id, f["pinned"] == "1")
                        (id in AerialSettings.pinnedSources) == (f["pinned"] == "1")
                    }
                    json(state().put("saved", saved))
                }
                session.method == Method.POST && path == "/api/folder/name" -> {
                    val f = form(session)
                    val id = f["id"].orEmpty()
                    val name = f["name"].orEmpty().trim().take(FOLDER_NAME_MAX)
                    val rename = AppCatalog.renameFolder
                    val known = AppCatalog.folders.any { it.folder?.id == id }
                    // On the main thread before answering, so the state sent back has the new name.
                    if (known && name.isNotEmpty() && rename != null) runBlocking(Dispatchers.Main) { rename(id, name) }
                    json(state().put("saved", known && name.isNotEmpty() && rename != null))
                }
                session.method == Method.POST && path == "/api/icon/pick" -> {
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
                        runBlocking(Dispatchers.Main) { CustomIcons.changed(); IconLibrary.changed() }
                    }
                    json(state().put("saved", ok))
                }
                session.method == Method.POST && path == "/api/icon/reset" -> {
                    val pkg = form(session)["app"].orEmpty()
                    if (installed(pkg)) { CustomIcons.clear(pkg); onMain { CustomIcons.changed() } }
                    json(state())
                }
                session.method == Method.POST && path == "/api/weather/city" -> {
                    val name = form(session)["name"].orEmpty().trim()
                    val found = name.isNotBlank() && name.length <= 96 && runBlocking { Weather.choose(name) }
                    json(state().put("found", found))
                }
                session.method == Method.POST && path == "/api/weather/auto" -> {
                    onMain { Weather.useNetworkLocation() }
                    json(state())
                }
                else -> text(Response.Status.NOT_FOUND, "Not found")
            }
        }.getOrElse {
            Log.w(TAG, "request failed", it)
            text(Response.Status.INTERNAL_ERROR, "error")
        }.apply {
            if (session.method == Method.POST) PhoneHomePreview.invalidate()
            if (path == "/" || path == "/halo.js" || path == "/parent-quiz.js" || path.startsWith("/api/")) addHeader("Cache-Control", "no-store")
            addHeader("X-Content-Type-Options", "nosniff")
        }
    }

    private fun receiveUpdate(session: IHTTPSession): Response {
        val length = session.headers["content-length"]?.toLongOrNull() ?: 0L
        // A cross-site form cannot send this header, and the LAN server does not allow CORS.
        val result = if (session.headers["x-halo-update"] != "1" ||
            session.headers["content-type"] != "application/vnd.android.package-archive") {
            "transfer_failed"
        } else {
            PhoneUpdate.receive(context, length, session.inputStream)
        }
        return json(JSONObject().put("result", result)).apply {
            addHeader("Cache-Control", "no-store")
            closeConnection(true)
        }
    }

    private fun page(): String = context.assets.open("web/index.html").bufferedReader().use { it.readText() }
        .replace("<!-- HALO_SYMBOLS -->", ControlSymbols.sprite(context.resources))
        .replace("{{DEVICE}}", Build.MODEL.replace("_", " "))

    private fun state(): JSONObject {
        val videoLibrary = ScreensaverVideos.library(context)
        val list = JSONArray()
        val effects = listOfNotNull(Wallpapers.resolve(MagicAppView.MOTION), Wallpapers.resolve(MagicAppView.STILL))
        effects.forEach { effect ->
            val hint = if (effect.id == MagicAppView.MOTION) R.string.magic_label_motion else R.string.magic_label_still
            list.put(JSONObject().put("id", effect.id).put("kind", "builtin")
                .put("title", effect.title).put("caption", context.getString(hint)))
        }
        val selected = Wallpapers.selectedId
        Wallpapers.orderedItems.forEach { w ->
            if (Wallpapers.moves(w.id) && !Wallpapers.videoEnabled) return@forEach
            list.put(JSONObject().put("id", w.id).put("kind", w.kind.name.lowercase()).put("title", w.title).put("caption", w.caption ?: "").put("version", Wallpapers.contentRevision(w.id)))
        }
        return JSONObject()
            .put("halo", haloState())
            .put("selected", selected)
            .put("wallpaperVersion", Wallpapers.contentRevision(selected))
            .put("latestDaily", Wallpapers.LATEST_DAILY)
            .put("rotatePhotos", Wallpapers.ROTATE_PHOTOS)
            .put("screensaver", Wallpapers.screensaver.key)
            .put("screensaverFollows", Wallpapers.screensaverFollows)
            .put("videos", JSONArray().apply {
                LocalVideoOrder.library(videoLibrary.films, OnlineRotation.localVideoOrder).forEach { put(JSONObject().put("id", it.id).put("name", it.name)) }
            })
            .put("videoEnabled", Wallpapers.videoEnabled)
            .put("videoRoom", videoLibrary.room)
            .put("focusStyle", AerialSettings.focusStyle.key)
            .put("kids", kidsState())
            .put("wallpaperAlwaysMoves", AerialSettings.wallpaperAlwaysMoves).put("smartPlayback", AerialSettings.smartPlayback)
            .put("showWeather", AerialSettings.showWeather)
            .put("simpleWeather", AerialSettings.simpleWeather)
            .put("screensaverClock", AerialSettings.screensaverClock)
            .put("screensaverCaption", AerialSettings.screensaverCaption)
            .put("wallpapers", list)
            .put("apps", JSONArray().apply {
                // Pinned inputs first, then apps by the name Home shows. [default] is the name a
                // blank one goes back to; [name] is the one typed on this page, if any.
                val apps = AppCatalog.loaded.map { it to (AppNames.of(it.key) ?: it.label) }.sortedBy { it.second }
                AppCatalog.pinnedSources.forEach { a ->
                    val src = a.source ?: return@forEach
                    // An input's label as Home will show it once it has arranged the new look.
                    val look = SourceLooks.of(src.id)
                    val label = look?.let { it.name ?: it.device?.let { d -> context.getString(d.label) } } ?: src.label
                    // The stamp makes the phone fetch the tile again once its picture changes.
                    put(JSONObject().put("key", a.key).put("label", label).put("default", src.label).put("custom", CustomIcons.has(a.key)).put("stamp", CustomIcons.stamp(a.key))
                        .put("source", true).put("port", src.label).put("name", look?.name ?: "").put("device", look?.device?.key ?: "").put("look", look.hashCode()))
                }
                apps.forEach { (a, label) ->
                    val custom = CustomIcons.has(a.key)
                    val hasLibrary = IconLibrary.has(a.key)
                    val icon = when {
                        custom -> "custom"
                        hasLibrary && AppCatalog.usesLibrary(a.key) -> "library"
                        else -> "own"
                    }
                    put(JSONObject().put("key", a.key).put("label", label).put("default", a.label).put("name", AppNames.of(a.key) ?: "")
                        .put("custom", custom).put("icon", icon).put("hasLibrary", hasLibrary)
                        .put("stamp", CustomIcons.stamp(a.key) + IconLibrary.stamp(a.key) + icon.hashCode()))
                }
            })
            .put("layout", layoutState())
            .put("devices", JSONArray().apply { SourceDevice.entries.forEach { put(JSONObject().put("key", it.key).put("label", context.getString(it.label))) } })
            .put("inputs", JSONArray().apply {
                // Every input Home knows of, for pinning to Home from the phone.
                AppCatalog.sources.forEach { src ->
                    val look = SourceLooks.of(src.id)
                    put(JSONObject().put("id", src.id).put("port", src.label).put("device", src.deviceName ?: "")
                        .put("name", look?.let { it.name ?: it.device?.let { d -> context.getString(d.label) } } ?: "")
                        .put("pinned", src.id in AerialSettings.pinnedSources))
                }
            })
            .put("folders", JSONArray().apply {
                AppCatalog.folders.forEach { e ->
                    val f = e.folder ?: return@forEach
                    put(JSONObject().put("id", f.id).put("key", e.key).put("name", f.name).put("count", f.apps.size).put("stamp", e.art.hashCode()))
                }
            })
            .put("weather", JSONObject().apply {
                put("place", Weather.place ?: "")
                put("chosen", Weather.chosen)
                Weather.now?.let { put("celsius", it.celsius); put("kind", it.kind.name.lowercase()); put("day", it.day) }
            })
    }

    /** Home in order, each folder's apps and the hidden apps, by the names Home shows. */
    private fun layoutState(): JSONObject {
        fun tile(e: AppEntry) = JSONObject().put("key", e.key).put("label", e.label)
            .put("kind", when { e.folder != null -> "folder"; e.source != null -> "source"; else -> "app" })
            // Folder and input art changes without a picture from the phone (contents, chosen
            // device), an app's with the icon library too.
            .put("stamp", if (e.folder != null || e.source != null) e.art.hashCode().toLong() else CustomIcons.stamp(e.key) + IconLibrary.stamp(e.key, e.label))
            .apply { e.folder?.let { put("id", it.id) }; e.source?.let { put("port", it.label) } }
        val folders = JSONObject()
        AppCatalog.folderApps.forEach { (id, apps) -> folders.put(id, JSONArray().apply { apps.forEach { put(tile(it)) } }) }
        // With the parental PIN on, hidden apps stay hidden from here: on the TV, seeing them takes the PIN.
        val locked = Restricted.kidsActive && AerialSettings.locked
        return JSONObject()
            .put("home", JSONArray().apply { AppCatalog.home.forEach { put(tile(it)) } })
            .put("folders", folders)
            .put("hidden", JSONArray().apply { if (!locked) AppCatalog.hiddenApps.forEach { put(tile(it)) } })
            .put("hiddenCount", AppCatalog.hiddenApps.size)
            .put("columns", AerialSettings.homeColumns)
            .put("locked", locked)
            .put("ready", AppCatalog.layout != null)
    }

    /**
     * One step of arranging Home from the phone: [op] is move, movein, hide, unhide, folder (into
     * [folder], or a new one when it is empty), unfolder or ungroup. Done on the main thread before
     * answering, so the state sent back shows it.
     */
    private fun layout(f: Map<String, String>): Response {
        val key = f["key"].orEmpty()
        val target = f["target"].orEmpty()
        val folder = f["folder"].orEmpty()
        val (saved, locked) = onMain {
            if (AerialSettings.homeAppearanceLocked) return@onMain false to true
            val ops = AppCatalog.layout ?: return@onMain false to false
            val home = AppCatalog.home
            val folders = AppCatalog.folderApps
            val hidden = AppCatalog.hiddenApps
            fun contains(list: List<AppEntry>, id: String) = list.any { it.key == id }
            fun known() = contains(home, key) || folders.values.any { contains(it, key) } || contains(hidden, key)
            val saved = when (f["op"]) {
                "move" -> contains(home, key) && contains(home, target) && ops.move(key, target)
                "movein" -> folders.values.any { contains(it, key) && contains(it, target) } && ops.moveInFolder(key, target)
                "hide" -> known().also { if (it) ops.hide(key) }
                "unhide" -> (contains(hidden, key) && !(Restricted.kidsActive && AerialSettings.locked)).also { if (it) ops.unhide(key) }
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

    /** An app on the TV or a pinned input: the only tiles a picture may be sent for. */
    /** An app, a firmware shortcut such as Xiaomi's children's mode (issue #530), or a pinned input. */
    private fun installed(pkg: String) =
        pkg.isNotEmpty() && (AppCatalog.loaded.any { it.key == pkg } || AppCatalog.pinnedSources.any { it.key == pkg })

    /** The tile as Home shows it; with [own], as the app's own art would draw it. */
    private fun tile(pkg: String, artMode: String?): Response {
        val own = artMode == "own"
        val app = (AppCatalog.pinnedSources + AppCatalog.loaded + AppCatalog.folders).firstOrNull { it.key == pkg } ?: return text(Response.Status.NOT_FOUND, "")
        // An upload or a pick replies before Home's asynchronous reload has finished. Draw from the
        // saved picture or the pick directly, so the phone cannot cache the old tile under the new
        // versioned URL (a library pick showed the previous picture until the next change).
        val isApp = app.source == null && app.folder == null
        val library = isApp && !own && IconLibrary.has(pkg)
        val picked = when {
            own || !isApp -> null
            artMode == "library" -> IconLibrary.load(pkg, preview = true)
            else -> CustomIcons.load(pkg) ?: if (library && AppCatalog.usesLibrary(pkg)) IconLibrary.load(pkg) else null
        }
        val bmp = picked ?: run {
            // The app's own art when asked for, or when the library has a picture it does not use.
            val art = if (isApp && (own || library)) AppCatalog.ownArt(context, app) ?: app.art else app.art
            TileArtFactory.flatten(art)
        }
        val out = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.JPEG, 85, out)
        bmp.recycle()
        val bytes = out.toByteArray()
        return newFixedLengthResponse(Response.Status.OK, "image/jpeg", ByteArrayInputStream(bytes), bytes.size.toLong()).apply {
            addHeader("Cache-Control", "no-store")
        }
    }

    // Resources.openRawResource also exposes the original bytes of packaged drawable images.
    // The phone browser needs the original TTF bytes, not an Android Typeface. R.font.inter
    // is a file resource (not a font-family XML or a downloadable font).
    @android.annotation.SuppressLint("ResourceType")
    private fun phoneFont() = context.resources.openRawResource(app.orchard.tv.R.font.inter)

    @android.annotation.SuppressLint("ResourceType")
    private fun donationPoster(): ByteArray = context.resources
        .openRawResource(app.orchard.tv.R.drawable.donate_wechat).use { it.readBytes() }

    private fun icon(session: IHTTPSession): Response {
        if (tooLarge(session)) return text(Response.Status.BAD_REQUEST, "too large")
        val files = HashMap<String, String>()
        session.parseBody(files)
        val pkg = session.parameters["app"]?.firstOrNull().orEmpty()
        if (!installed(pkg)) return text(Response.Status.BAD_REQUEST, "unknown app")
        val f = files.values.map(::File).firstOrNull { it.exists() && it.length() > 0 }
            ?: return text(Response.Status.BAD_REQUEST, "no picture")
        val saved = f.inputStream().use { CustomIcons.save(pkg, it, context.cacheDir) }
        if (saved) onMain { CustomIcons.changed() }
        return json(state().put("saved", saved))
    }

    private fun thumb(id: String): Response {
        val bmp = Wallpapers.thumbnail(id) ?: return text(Response.Status.NOT_FOUND, "")
        val out = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.JPEG, 82, out)
        val bytes = out.toByteArray()
        return newFixedLengthResponse(Response.Status.OK, "image/jpeg", ByteArrayInputStream(bytes), bytes.size.toLong()).apply {
            addHeader("Cache-Control", "max-age=600")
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
        if (saved) onMain { AerialSettings.refreshHomeAvatar() }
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
        val transfer = islandTransfers.begin(IslandTask.Photos)
        var added = 0
        try {
            val files = HashMap<String, String>()
            session.parseBody(files)
            val batch = files.entries.sortedBy { it.key.removePrefix("photo").toIntOrNull() ?: 0 }
                .map { File(it.value) }
            if (batch.isNotEmpty()) added = runBlocking(Dispatchers.Main) { Wallpapers.addPhotos(batch) }
        } finally {
            transfer?.finish(added > 0)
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
        val transfer = islandTransfers.begin(IslandTask.Video)
        val input = session.inputStream
        var saved = false
        val result = try {
            ScreensaverVideos.receive(context, transfer?.track(input, length) ?: input, length, name).also {
                saved = it.video != null
            }
        } finally {
            if (!saved) transfer?.finish(false)
        }
        if (saved) Wallpapers.scheduleVideoRefresh { transfer?.finish(true) }
        // Send the disk result independently of any desktop or phone state refresh.
        return json(JSONObject().put("saved", result.video != null)
            .put("error", result.error?.key ?: JSONObject.NULL)
            .put("advice", result.video?.let { app.orchard.tv.ui.home.VideoSpec.warning(it.file) } ?: JSONObject.NULL)
            .put("videoId", result.video?.id ?: JSONObject.NULL)).apply { closeConnection(true) }
    }

    private fun videoPoster(session: IHTTPSession): Response {
        val id = session.parameters["id"]?.firstOrNull().orEmpty()
        val length = session.headers["content-length"]?.toLongOrNull() ?: 0L
        val saved = ScreensaverVideos.savePoster(context, id, session.inputStream, length)
        if (saved) onMain { Wallpapers.videoPosterChanged(id) }
        return json(JSONObject().put("saved", saved)).apply { if (!saved) closeConnection(true) }
    }

    // NanoHTTPD writes the whole body to the cache before we see it; keep a stray or hostile
    // upload from filling the TV's storage (#57).
    private fun tooLarge(session: IHTTPSession): Boolean {
        val length = session.headers["content-length"]?.toLongOrNull() ?: return true
        return length <= 0 || length > MAX_UPLOAD
    }

    private fun form(session: IHTTPSession): Map<String, String> {
        session.parseBody(HashMap())
        return session.parameters.mapValues { it.value.firstOrNull().orEmpty() }
    }

    private fun <T> onMain(block: () -> T): T = runBlocking(Dispatchers.Main) { block() }

    private data class FamilyChoice(val key: String, val label: String, val source: Boolean)

    /** The phone needs labels and keys even when Home has not built tiles for a family profile. */
    private fun familyChoices(): List<FamilyChoice> {
        val folders = AppCatalog.folderApps
        val ordered = AppCatalog.home.flatMap { entry ->
            entry.folder?.let { folders[it.id].orEmpty() } ?: listOf(entry)
        }
        return buildList {
            for (entry in ordered + AppCatalog.hiddenApps) {
                add(FamilyChoice(entry.key, entry.label, entry.source != null))
            }
            val pinned = AerialSettings.pinnedSources
            for (source in AppCatalog.sources) {
                if (source.id in pinned) continue
                val look = SourceLooks.of(source.id)
                val label = look?.name ?: look?.device?.let { context.getString(it.label) } ?: source.label
                add(FamilyChoice(SOURCE_KEY_PREFIX + source.id, label, true))
            }
        }
    }

    /**
     * The parental PIN, from the phone. Five wrong in a row and none is taken for a minute, so that
     * the 10 000 four-digit PINs cannot be tried from a phone in a few minutes.
     */
    @Synchronized
    private fun pinOk(pin: String?): Boolean = !pin.isNullOrEmpty() && AerialSettings.pinMatches(pin, remote = true)

    /** Kids and Elders mode as the page shows it: on or not, the day's time, a lock. */
    private fun kidsState(): JSONObject {
        val r = Restricted
        val now = System.currentTimeMillis()
        return JSONObject()
            .put("enabled", r.enabled)
            .put("active", r.active)
            .put("kind", r.kind.key)
            .put("startupKind", r.startupKind?.key.orEmpty())
            .put("pinSet", AerialSettings.pinSet)
            .put("pinArrows", AerialSettings.pinArrows)
            .put("usedMin", r.usage.usedMs / 60_000L)
            .put("limitMin", r.limitToday(now))
            .put("allowUntil", r.usage.allowUntil.takeIf { it > now } ?: 0L)
            .put("lock", when (r.lock) {
                is KidsLock.Break -> "break"; KidsLock.QuizLimit -> "quiz_limit"
                KidsLock.DayUsed -> "day"; KidsLock.Late -> "late"; null -> ""
            })
            .put("startMinute", r.rules.startMinute)
            .put("endMinute", r.rules.endMinute)
            // The whole setup, for the page's editor; changing it takes the PIN.
            .put("blockOthers", r.blockOthers)
            .put("kidsBlockOthers", r.blockOthersFor(RestrictedKind.Kids))
            .put("guard", HomeGuardService.isRunning)
            .put("weekdayMinutes", r.rules.weekdayMinutes)
            .put("weekendMinutes", r.rules.weekendMinutes)
            .put("breakEvery", r.rules.breakEvery)
            .put("breakMinutes", r.rules.breakMinutes)
            .put("breakRequiresQuiz", r.rules.breakRequiresQuiz)
            .put("quizDailyLimit", r.rules.quizDailyLimit)
            .put("allowed", JSONArray(r.allowed))
            .put("kidsAllowed", JSONArray(r.allowedFor(RestrictedKind.Kids)))
            .put("eldersAllowed", JSONArray(r.allowedFor(RestrictedKind.Elders)))
            .put("quizStage", r.quizStage)
            .put("quizSubject", r.quizSubject)
            .put("quizStages", JSONArray().apply { QuizOptions.stages.forEach { (id, label) -> put(JSONArray().put(id).put(context.getString(label))) } })
            .put("quizSubjects", JSONArray().apply { QuizOptions.subjects.forEach { (id, label) -> put(JSONArray().put(id).put(context.getString(label))) } })
            .put("quizRewardMax", r.quizRewardMax)
            .put("quizQuestionCount", r.quizQuestionCount)
            .put("quizPassCount", r.quizPassCount)
            .put("elderReminderMinutes", r.elderReminderMinutes)
            .put("kidsDockColumns", Restricted.desktop.kidsColumns)
            .put("eldersDockColumns", Restricted.desktop.eldersColumns)
            .put("followApp", Restricted.desktop.followApp)
            .put("petDefault", Restricted.desktop.pets)
            .put("desktopLock", Restricted.desktop.locked)
            .put("candidates", JSONArray().apply {
                familyChoices().forEach { choice ->
                    put(JSONObject().put("key", choice.key).put("label", choice.label).put("source", choice.source))
                }
            })
    }

    /**
     * The mode set up from the phone, all at once: who it is for, other apps, any number of
     * minutes, any window, the break, the tiles in order (keys one per line) and on or off.
     * Turned on here it starts at once: the parent is not at the TV. Nothing is kept unless all
     * of it is valid.
     */
    private fun kidsConfig(f: Map<String, String>, pin: String?): Response {
        if ("quizStage" in f && QuizOptions.stages.none { it.first == f["quizStage"]?.toIntOrNull() } ||
            "quizSubject" in f && QuizOptions.subjects.none { it.first == f["quizSubject"]?.toIntOrNull() })
            return json(state().put("saved", false))
        val numeric = setOf("weekday", "weekend", "start", "end", "breakEvery", "breakMinutes", "quizRewardMax", "elderReminderMinutes",
            "quizDailyLimit", "quizQuestionCount", "quizPassCount")
        if (numeric.any { it in f && f[it]?.toIntOrNull() == null } ||
            ("startup" in f && (f["startup"] !in setOf("0", "1") || "kind" !in f)) ||
            ("block" in f && f["block"] !in setOf("0", "1")) ||
            ("editOnly" in f && f["editOnly"] !in setOf("0", "1")) ||
            ("kind" in f && RestrictedKind.entries.none { it.key == f["kind"] }) ||
            ("breakRequiresQuiz" in f && f["breakRequiresQuiz"] !in setOf("0", "1")) ||
            (f["quizDailyLimit"]?.toIntOrNull()?.let { it !in QuizRenewals.UNLIMITED..QuizRenewals.MAX } == true) ||
            ("enabled" in f && f["enabled"] !in setOf("0", "1"))) return json(state().put("saved", false))
        fun int(key: String, default: Int) = f[key]?.trim()?.toIntOrNull() ?: default
        val current = Restricted.rules
        val rules = RestrictedRules(
            weekdayMinutes = int("weekday", current.weekdayMinutes),
            weekendMinutes = int("weekend", current.weekendMinutes),
            startMinute = int("start", current.startMinute),
            endMinute = int("end", current.endMinute),
            breakEvery = int("breakEvery", current.breakEvery),
            breakMinutes = int("breakMinutes", current.breakMinutes),
            breakRequiresQuiz = f["breakRequiresQuiz"]?.let { it == "1" } ?: current.breakRequiresQuiz,
            quizDailyLimit = int("quizDailyLimit", current.quizDailyLimit),
        )
        val kind = f["kind"]?.let { RestrictedKind.of(it) } ?: Restricted.kind
        val known = familyChoices().mapTo(HashSet()) { it.key }
        val allowed = f["allowed"]?.split('\n')?.map { it.trim() }?.filter { it in known }?.distinct() ?: Restricted.allowedFor(kind)
        val on = f["enabled"]?.let { it == "1" } ?: Restricted.enabled
        if (!rules.valid || (on && f["editOnly"] != "1" && allowed.isEmpty()) || f["quizRewardMax"]?.toIntOrNull()?.let { it !in 1..120 } == true || f["elderReminderMinutes"]?.toIntOrNull()?.let { it !in 0..1440 } == true) return json(state().put("saved", false))
        var kidsLocked = false
        val saved = onMain {
            val startup = f["startup"]
            // Changing the other profile must not silently override a parent's startup choice.
            val replacesKids = startup == "1" && Restricted.startupKind == RestrictedKind.Kids
            if ((kind == RestrictedKind.Kids || Restricted.kidsActive || replacesKids) && !pinOk(pin)) {
                kidsLocked = true
                return@onMain false
            }
            if (allowed.isEmpty() && (startup == "1" || (Restricted.active && Restricted.kind == kind))) return@onMain false
            val elders = kind == RestrictedKind.Elders
            val questions = int("quizQuestionCount", Restricted.quizQuestionCount)
            val passCount = int("quizPassCount", Restricted.quizPassCount)
            if (!elders && (questions !in 1..QuizRenewals.MAX_QUESTIONS || passCount !in 1..questions)) return@onMain false
            val desktop = Restricted.desktop.edit(f, elders) ?: return@onMain false
            if (elders && Restricted.desktop.locked && allowed != Restricted.allowedFor(kind)) return@onMain false
            Restricted.chooseDesktop(desktop)
            val editingOnly = f["editOnly"] == "1"
            if (!editingOnly) Restricted.chooseKind(kind)
            f["block"]?.let { Restricted.chooseBlockOthers(it == "1", kind) }
            if (kind == RestrictedKind.Kids) {
                Restricted.chooseRules(rules)
                f["quizStage"]?.toIntOrNull()?.let(Restricted::chooseQuizStage)
                f["quizSubject"]?.toIntOrNull()?.let(Restricted::chooseQuizSubject)
                f["quizRewardMax"]?.toIntOrNull()?.let(Restricted::chooseQuizRewardMax)
                if ("quizQuestionCount" in f || "quizPassCount" in f) Restricted.chooseQuizFormat(questions, passCount)
            } else f["elderReminderMinutes"]?.toIntOrNull()?.let(Restricted::chooseElderReminder)
            Restricted.chooseAllowedFor(kind, allowed)
            if (startup == "1") Restricted.chooseStartup(kind)
            else if (startup == "0" && Restricted.startupKind == kind) Restricted.chooseStartup(null)
            if (!editingOnly && on != Restricted.enabled) {
                Restricted.chooseEnabled(on)
                if (on) Restricted.start()
            }
            KidsWatch.poke()
            true
        }
        return json(state().put("saved", saved).put("kidsLocked", kidsLocked))
    }

    private val island by lazy { IslandPreferences.shared(context) }

    private fun haloState(): JSONObject = JSONObject()
        .put("desktopLocked", AerialSettings.homeAppearanceLocked)
        .put("homeLayout", AerialSettings.homeLayout)
        .put("oneRowHome", AerialSettings.oneRowHome)
        .put("peekNextRow", AerialSettings.peekNextRow)
        .put("showAllNames", AerialSettings.showAllNames).put("appNameStyle", AerialSettings.appNameStyle)
        .put("showHomeGreeting", AerialSettings.showHomeGreeting)
        .put("showHomeAvatar", AerialSettings.showHomeAvatar)
        .put("useCustomGreeting", AerialSettings.useCustomGreeting).put("customGreeting", AerialSettings.customGreeting)
        .put("hasAvatar", DesktopAvatar.bitmap != null)
        .put("avatarRevision", DesktopAvatar.file(context).lastModified())
        .put("showHomeTime", AerialSettings.showHomeTime)
        .put("showHomeDate", AerialSettings.showHomeDate)
        .put("iconShape", AerialSettings.iconShape)
        .put("clockHours", AerialSettings.clockHours.key)
        .put("islandEnabled", island.options.enabled)
        .put("islandMusic", island.options.music)
        .put("islandTransfers", island.options.enabled)
        .put("islandUpdates", island.options.enabled)
        .put("islandPackages", JSONArray(island.options.musicPackages.sorted()))
        .put("clock24Hour", !twelveHour(context, AerialSettings.clockHours))
        .put("flipClock24Hour", AerialSettings.flipClock24Hour).put("flipFollows", AerialSettings.flipFollows)
        .apply { PhoneSaverSettings.append(context, this, lite = false) }
        .put("localPhotoMinutes", if (Wallpapers.selectedId == Wallpapers.ROTATE_PHOTOS) AerialSettings.photoMinutes else 0)
        .put("flipClockDimText", AerialSettings.flipClockDimText)
        .put("flipClockSeconds", AerialSettings.flipClockSeconds)
        .put("saverSound", AerialSettings.saverSound)
        .put("flipClockMagic", AerialSettings.flipClockMagic)
        .put("showWeather", AerialSettings.showWeather)
        .put("simpleWeather", AerialSettings.simpleWeather)

        .put("magicFollowShape", AerialSettings.magicFollowShape)
        .put("builtinWeather", AerialSettings.builtinWeather)
        .put("weatherDisplay", AerialSettings.weatherDisplay.key)
        .put("showLunarDate", AerialSettings.showLunarDate)
        .put("desktopShortcuts", JSONArray(AerialSettings.desktopShortcuts.map { it.key }))
        .put("shortcutOptions", JSONArray().apply { DesktopShortcut.configurable.forEach { put(JSONArray().put(it.key).put(context.getString(it.label))) } })
        .put("showNetworkSpeed", AerialSettings.showNetworkSpeed)
        .put("showDeviceCapacity", AerialSettings.showDeviceCapacity)
        .put("deviceCapacityPosition", AerialSettings.deviceCapacityDisplay.position)
        .put("wallpaperAlwaysMoves", AerialSettings.wallpaperAlwaysMoves).put("smartPlayback", AerialSettings.smartPlayback)
        .put("screensaverClock", AerialSettings.screensaverClock)
        .put("screensaverCaption", AerialSettings.screensaverCaption)
        .put("backStartsScreensaver", AerialSettings.backStartsScreensaver)
        .put("videoWallpaperMuted", AerialSettings.videoWallpaperMuted)
        .put("videoWallpaperFit", AerialSettings.videoWallpaperFit)
        .put("homeColumns", AerialSettings.homeColumns)
        .put("dockSize", AerialSettings.dockSize)
        .put("plateStyle", AerialSettings.plateStyle)
        .put("settingsIconVisibility", AerialSettings.settingsIconVisibility)
        .put("clockTextColor", AerialSettings.clockTextColor)
        .put("clockPosition", AerialSettings.clockPosition)
        .put("clockSizeMode", AerialSettings.clockSizeMode)
        .put("clockLight", AerialSettings.clockLight)
        .put("clockMaterial", AerialSettings.clockMaterial.key)
        .put("screensaverMinutes", AerialSettings.screensaverMinutes)
        .put("uiSounds", AerialSettings.uiSounds.key)
        .put("effects", AerialSettings.effects.key)
        .put("focusStyle", AerialSettings.focusStyle.key)
        .put("aerialQuality", AerialSettings.aerialQuality.key)
        .put("bingMinutes", OnlineRotation.bingMinutes)
        .put("onlineVideoEnabled", Wallpapers.videoEnabled)
        .put("videoMinutes", OnlineRotation.videoMinutes)
        .put("localVideoOrder", OnlineRotation.localVideoOrder)
        .put("localVideoRandom", OnlineRotation.localVideoRandom)
        .put("localVideoByName", OnlineRotation.localVideoOrder == LocalVideoOrder.FILENAME)
        .put("localVideoMinutes", if (Wallpapers.selectedId.startsWith(Wallpapers.VIDEO_PREFIX)) OnlineRotation.localVideoMinutes else 0)
        .put("version", app.orchard.tv.BuildConfig.VERSION_NAME)
        .put("edition", app.orchard.tv.update.Updates.edition)

    private fun parseShortcuts(raw: String): List<DesktopShortcut>? {
        if (raw.isEmpty()) return emptyList()
        val keys = raw.split(',')
        if (keys.size > DesktopShortcut.LIMIT || keys.distinct().size != keys.size) return null
        return keys.map { key -> DesktopShortcut.configurable.firstOrNull { it.key == key } ?: return null }
    }

    private fun haloSetting(f: Map<String, String>): Response {
        val raw = f["value"].orEmpty()
        fun boolean(): Boolean? = when (raw) { "true" -> true; "false" -> false; else -> null }
        val change: (() -> Unit)? = when (f["key"]) {
            "oneRowHome" -> boolean()?.let { value -> { AerialSettings.chooseOneRowHome(value) } }
            "peekNextRow" -> boolean()?.let { value -> { AerialSettings.choosePeekNextRow(value) } }
            "homeLayout" -> raw.toIntOrNull()?.takeIf { it in 0..2 }?.let { value -> { AerialSettings.chooseHomeLayout(value) } }
            "appNameStyle" -> raw.toIntOrNull()?.takeIf { it in 0..2 }?.let { value -> { AerialSettings.chooseAppNameStyle(value) } }
            "showAllNames" -> boolean()?.let { value -> { AerialSettings.chooseShowAllNames(value) } }
            "showHomeGreeting" -> boolean()?.let { value -> { AerialSettings.chooseShowHomeGreeting(value) } }
            "showHomeAvatar" -> boolean()?.let { value -> { AerialSettings.chooseShowHomeAvatar(value) } }
            "customGreeting" -> raw?.let { value -> { AerialSettings.chooseCustomGreeting(value) } }
            "showHomeTime" -> boolean()?.let { value -> { AerialSettings.chooseShowHomeTime(value) } }
            "showHomeDate" -> boolean()?.let { value -> { AerialSettings.chooseShowHomeDate(value) } }
            "clock24Hour" -> boolean()?.let { value -> { AerialSettings.chooseClock24Hour(value) } }
            "flipClock24Hour" -> if (raw == "auto") ({ AerialSettings.followDesktopClock() }) else boolean()?.let { value -> { AerialSettings.chooseFlipClock24Hour(value) } }
            "flipClockDimText" -> boolean()?.let { value -> { AerialSettings.chooseFlipClockDimText(value) } }
            "flipClockSeconds" -> boolean()?.let { value -> { AerialSettings.chooseFlipClockSeconds(value) } }
            "flipClockMagic" -> boolean()?.let { value -> { AerialSettings.chooseFlipClockMagic(value) } }
            "showWeather" -> boolean()?.let { value -> { AerialSettings.chooseShowWeather(value) } }
            "simpleWeather" -> boolean()?.let { value -> { AerialSettings.chooseSimpleWeather(value) } }
            "magicFollowShape" -> boolean()?.let { value -> { if (!AerialSettings.homeAppearanceLocked) AerialSettings.chooseMagicFollowShape(value) } }
            "builtinWeather", "magicWeather", "seaWeather", "treeWeather" -> boolean()?.let { value -> { if (!AerialSettings.homeAppearanceLocked) AerialSettings.chooseBuiltinWeather(value) } }
            "weatherDisplay" -> WeatherDisplay.of(raw)?.let { value -> { AerialSettings.chooseWeatherDisplay(value) } }
            "showLunarDate" -> boolean()?.let { value -> { AerialSettings.chooseShowLunarDate(value) } }
            "desktopShortcuts" -> parseShortcuts(raw)?.let { value -> { AerialSettings.chooseDesktopShortcuts(value) } }
            "clockHours" -> ClockHours.entries.firstOrNull { it.key == raw }?.let { value -> { AerialSettings.chooseClockHours(value) } }
            "iconShape" -> raw.toIntOrNull()?.takeIf { it in 0..2 }?.let { value -> { AerialSettings.chooseIconShape(value) } }
            "islandEnabled" -> boolean()?.let { value -> { island.change { it.copy(enabled = value) } } }
            "islandMusic" -> boolean()?.let { value -> { island.change { it.copy(music = value) } } }
            "islandPackages" -> {
                val packages = raw.split(',').filter(String::isNotEmpty).toSet()
                val known = AppCatalog.loaded.filter { it.source == null && it.folder == null && it.shortcut == null && it.packageName != context.packageName }.map { it.packageName }
                if (packages.all { it in known || it in island.options.musicPackages }) {
                    { island.change { it.copy(musicPackages = packages) } }
                } else null
            }
            "showNetworkSpeed" -> boolean()?.let { value -> { AerialSettings.chooseShowNetworkSpeed(value) } }
            "showDeviceCapacity" -> boolean()?.let { value -> { AerialSettings.chooseShowDeviceCapacity(value) } }
            "deviceCapacityPosition" -> raw.toIntOrNull()?.let(DeviceCapacityDisplay::fromPosition)
                ?.let { value -> { AerialSettings.chooseDeviceCapacityDisplay(value) } }
            "wallpaperAlwaysMoves" -> if (raw == "auto") ({ AerialSettings.chooseSmartVideo() }) else boolean()?.let { value -> { AerialSettings.chooseWallpaperAlwaysMoves(value) } }
            "screensaverClock" -> boolean()?.let { value -> { AerialSettings.chooseScreensaverClock(value) } }
            "screensaverCaption" -> boolean()?.let { value -> { AerialSettings.chooseScreensaverCaption(value) } }
            "backStartsScreensaver" -> boolean()?.let { value -> { AerialSettings.chooseBackStartsScreensaver(value) } }
            "videoWallpaperMuted" -> boolean()?.let { value -> { AerialSettings.chooseVideoWallpaperMuted(value) } }
            "videoWallpaperFit" -> boolean()?.let { value -> { AerialSettings.chooseVideoWallpaperFit(value) } }
            "homeColumns" -> raw.toIntOrNull()?.takeIf { it in AerialSettings.HOME_COLUMNS }?.let { value -> { AerialSettings.chooseHomeColumns(value) } }
            "dockSize" -> raw.toIntOrNull()?.takeIf { it in 0..2 }?.let { value -> { AerialSettings.chooseDockSize(value) } }
            "plateStyle" -> raw.toIntOrNull()?.takeIf { it in listOf(0, 1, 2) }?.let { value -> { AerialSettings.choosePlateStyle(value) } }
            "settingsIconVisibility" -> raw.toIntOrNull()?.takeIf { it in listOf(0, 1, 2) }?.let { value -> { AerialSettings.chooseSettingsIconVisibility(value) } }
            "clockTextColor" -> raw.toIntOrNull()?.takeIf { it in 0..DesktopText.AUTO }?.let { value -> { AerialSettings.chooseClockTextColor(value) } }
            "clockPosition" -> raw.toIntOrNull()?.takeIf { it == 0 || it == 2 || it == 3 }?.let { value -> { AerialSettings.chooseClockPosition(value) } }
            "clockMaterial" -> app.orchard.tv.settings.ClockMaterial.entries.firstOrNull { it.key == raw }
                ?.let { value -> { AerialSettings.chooseClockMaterial(value) } }
            "clockLight" -> boolean()?.let { value -> { AerialSettings.chooseClockLight(value) } }
            "saverSound" -> boolean()?.let { value -> { AerialSettings.chooseSaverSound(value) } }
            "clockSizeMode" -> raw.toIntOrNull()?.takeIf { it in listOf(0, 1, 2) }?.let { value -> { AerialSettings.chooseClockSizeMode(value) } }
            "screensaverMinutes" -> raw.toIntOrNull()?.takeIf { it in listOf(0, 2, 5, 10, 20) }?.let { value -> { AerialSettings.chooseScreensaverMinutes(value) } }
            "uiSounds" -> UiSounds.of(raw)?.let { value -> { AerialSettings.chooseUiSounds(value) } }
            "effects" -> Effects.entries.firstOrNull { it.key == raw }?.let { value -> { AerialSettings.chooseEffects(value) } }
            "focusStyle" -> FocusStyle.entries.firstOrNull { it.key == raw }?.let { value -> { AerialSettings.chooseFocusStyle(value) } }
            "aerialQuality" -> AerialQuality.entries.firstOrNull { it.key == raw }?.let { value -> { AerialSettings.chooseAerialQuality(value) } }
            "bingMinutes" -> raw.toIntOrNull()?.takeIf { it in -1..10080 }?.let { value -> { OnlineRotation.chooseBingMinutes(value, "") } }
            "videoMinutes" -> raw.toIntOrNull()?.takeIf { it in -1..10080 }?.let { value -> { OnlineRotation.chooseVideoMinutes(value) } }
            "localVideoOrder" -> raw.toIntOrNull()?.takeIf {
                it in LocalVideoOrder.DEFAULT..LocalVideoOrder.FILENAME
            }?.let { value -> { OnlineRotation.chooseLocalVideoOrder(value) } }
            // A phone tab can survive a TV update. Let it finish edits with the old keys.
            "localVideoRandom" -> boolean()?.let { value -> {
                OnlineRotation.chooseLocalVideoOrder(if (value) LocalVideoOrder.RANDOM else LocalVideoOrder.DEFAULT)
            } }
            "localVideoByName" -> boolean()?.let { value -> {
                OnlineRotation.chooseLocalVideoOrder(if (value) LocalVideoOrder.FILENAME else LocalVideoOrder.DEFAULT)
            } }
            "localPhotoMinutes" -> raw.toIntOrNull()?.takeIf {
                it in -1..10080 && (it == 0 || Wallpapers.localPhotos().isNotEmpty())
            }?.let { value -> { Wallpapers.chooseLocalPhotoRotation(value) } }
            "localVideoMinutes" -> raw.toIntOrNull()?.takeIf {
                it in -1..10080 && (it == 0 || Wallpapers.items.any { w -> w.id.startsWith(Wallpapers.VIDEO_PREFIX) })
            }?.let { value -> { OnlineRotation.chooseLocalVideoMinutes(value) } }
            else -> PhoneSaverSettings.change(context, f["key"], raw, lite = false)
        }
        val (saved, locked) = onMain {
            val blocked = AerialSettings.homeAppearanceLocked && DesktopEdits.changesSetting(f["key"])
            val allowed = !blocked && (f["key"] !in listOf("videoMinutes", "localVideoMinutes") || Wallpapers.videoEnabled)
            if (allowed) change?.invoke()
            (allowed && change != null) to blocked
        }
        return json(state().put("saved", saved).put("desktopLocked", locked)
            .put("onlineVideoOff", f["key"] in listOf("videoMinutes", "localVideoMinutes") && !Wallpapers.videoEnabled))
    }

    private fun bytesResponse(mime: String, bytes: ByteArray) = newFixedLengthResponse(Response.Status.OK, mime, ByteArrayInputStream(bytes), bytes.size.toLong())

    private fun json(o: JSONObject) = newFixedLengthResponse(Response.Status.OK, "application/json; charset=utf-8", o.toString())

    private fun text(status: Response.Status, msg: String) = newFixedLengthResponse(status, "text/plain; charset=utf-8", msg)

    companion object {
        const val PORT = 8790
        private const val TAG = "AerialPhone"
        /** Enough for a batch of phone photos at full size. */
        private const val MAX_UPLOAD = 200L * 1024 * 1024
        /** As for an input's name: Home's caption has room for about this much. */

        @Volatile
        private var running: PhoneServer? = null

        // Recheck the new URL on each request, keeping the port and server alive.
        @Synchronized fun resetPhoneLink(context: Context): Boolean {
            val next = runCatching { PhoneAccess.replace(context.applicationContext) }.getOrNull() ?: return false
            running?.token = next
            return true
        }

        /**
         * Listens for as long as Aerial runs, from Home's start (MainActivity.startWork), so a
         * computer can open the page at any time without Personalize open on the TV. On every
         * interface: the address the TV has may change, the page stays the same.
         */
        @Synchronized
        fun listen(context: Context): PhoneServer? {
            running?.let { if (it.isAlive) return it }
            val token = runCatching { PhoneAccess.token(context) }.getOrElse {
                Log.w(TAG, "could not prepare the phone link", it)
                return null
            }
            for (port in PORT..PORT + 9) {
                val server = PhoneServer(context.applicationContext, token, port)
                val started = runCatching { server.start(ScreensaverVideos.UPLOAD_IDLE_MS, true) }
                if (started.isSuccess) {
                    running = server
                    return server
                }
                runCatching { server.stop() }
                Log.w(TAG, "could not listen on $port", started.exceptionOrNull())
            }
            return null
        }

        /** The address to put in the QR code, listening first if need be, or null offline. */
        fun start(context: Context): String? {
            val ip = lanAddress(context) ?: return null
            val server = listen(context) ?: return null
            return "http://$ip:${server.listeningPort}/${server.token}/"
        }

        /** An unauthenticated, read-only guide distinct from the management QR. */
        fun guardGuideUrl(context: Context): String? {
            val server = running?.takeIf { it.isAlive } ?: return null
            return GuardSetupHelp.guideUrl(lanAddress(context), server.listeningPort)
        }

        fun lanAddress(context: Context): String? {
            val cm = context.getSystemService<ConnectivityManager>()
            val current = runCatching { cm?.currentNetwork() }.getOrNull()
            // Under a proxy app's VPN the default network is the tunnel, whose address the phone
            // cannot reach (Clash and the like use 198.18.0.1; Xiaomi S55, issue #667). The Wi-Fi
            // or Ethernet network under it is still in allNetworks: take its address first.
            val networks = runCatching { cm?.allNetworks?.toList().orEmpty() }.getOrDefault(emptyList())
            val lan = networks.filter { n ->
                val caps = runCatching { cm?.getNetworkCapabilities(n) }.getOrNull() ?: return@filter false
                !caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) &&
                    (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) || caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET))
            }.sortedByDescending { it == current }
            val safeCurrent = current?.takeIf { n ->
                runCatching { cm?.getNetworkCapabilities(n)?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == false }.getOrDefault(false)
            }
            val fromNetworks = (lan + listOfNotNull(safeCurrent)).firstNotNullOfOrNull { n ->
                runCatching { cm?.getLinkProperties(n) }.getOrNull()?.linkAddresses?.map { it.address }
                    ?.firstOrNull { it is Inet4Address && !it.isLoopbackAddress && !it.isLinkLocalAddress && !isBenchmark(it) }
            }?.hostAddress
            if (fromNetworks != null) return fromNetworks
            // Some TV firmware omits connected LANs from ConnectivityManager. Only consider
            // recognizable, active physical interfaces; never advertise a VPN or hotspot address.
            return runCatching {
                NetworkInterface.getNetworkInterfaces().toList()
                    .filter { it.isUp && !it.isLoopback && isPhysicalLanName(it.name) }
                    .sortedBy { if (it.name.startsWith("eth")) 0 else 1 }
                    .flatMap { it.inetAddresses.toList() }
                    .firstOrNull { it is Inet4Address && !it.isLoopbackAddress && !it.isLinkLocalAddress && !isBenchmark(it) }
                    ?.hostAddress
            }.onFailure { Log.w(TAG, "could not inspect network interfaces", it) }.getOrNull()
        }

        internal fun isPhysicalLanName(name: String): Boolean {
            val n = name.lowercase(java.util.Locale.ROOT)
            return listOf("eth", "wlan", "wifi", "en").any { n.startsWith(it) } &&
                !n.startsWith("wifi-aware")
        }

        /** 198.18.0.0/15, the range proxy apps put their tunnel in; never a home network. */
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
            val bmp = createBitmap(n * scale, n * scale)
            for (y in 0 until n) for (x in 0 until n) {
                if (matrix[x, y]) for (dy in 0 until scale) for (dx in 0 until scale) bmp.setPixel(x * scale + dx, y * scale + dy, Color.BLACK)
                else for (dy in 0 until scale) for (dx in 0 until scale) bmp.setPixel(x * scale + dx, y * scale + dy, Color.WHITE)
            }
            return bmp
        }
    }
}

// A fixed file resource, unlike ic_launcher, which may resolve to adaptive XML.
// Serve the packaged PNG bytes without decoding, scaling or recompressing them. PhoneBrandTest
// exercises this same read. As with phoneFont, openRawResource also accepts file-backed images.
@android.annotation.SuppressLint("ResourceType")
internal fun openPhoneLogo(context: android.content.Context) =
    context.resources.openRawResource(R.mipmap.halo_phone)
