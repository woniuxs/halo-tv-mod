package app.orchard.tv.lite

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.TextUtils
import android.util.Log
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.view.SurfaceHolder
import android.view.SurfaceView
import app.orchard.tv.lite.Ui.textPx
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicReference
import kotlin.random.Random

/**
 * The screensaver, in the full app's look (ui/home/Screensaver.kt), over everything with Home
 * hidden beneath it.
 *
 * Photos and online pictures reuse the same slideshow, with still images on low-end devices.
 * Local videos use the system player. Missing or unplayable media falls back to the flip clock.
 *
 * The time shows over the films and photos when Personalize says so.
 */
class SaverView(
    context: Context,
    private val mode: ScreensaverMode,
    private val wallpaper: Bitmap?,
    private val loader: ExecutorService = Executors.newSingleThreadExecutor(),
    private val clockFrost: Bitmap? = null,
) : FrameLayout(context) {
    private val handler = Handler(Looper.getMainLooper())
    private val time = context.label("", 33.8f, 600, 0xEBFFFFFF.toInt(), spacingEm = 0.05f)
    private val caption = LiteLabel(context)
    private val shade = Shade(context)
    private var video: SurfaceView? = null
    private var player: MediaPlayer? = null
    private var audio: SaverAudio? = null
    private var audioAllowed = false
    private var preparedVideo: MediaPlayer? = null
    private val videoLimitMs = LocalSaverSelection.videoLimitMs(context)
    private val nextVideo = Runnable { play() }
    private val photoInterval = if (mode == ScreensaverMode.Photos)
        LocalSaverSelection.seconds(context, false) * 1000L
    else OnlineSaverIntervals.seconds(context, video = false, defaultPhotoSeconds = 18) * 1000L
    private val photoFade = minOf(2_000L, photoInterval / 2)
    private var films: List<ScreensaverVideo> = emptyList()
    private var next = 0
    private var failures = 0
    @Volatile private var released = false
    private val photos = mode == ScreensaverMode.Photos || mode == ScreensaverMode.OnlinePictures
    private var flipView: FlipClockView? = null
    private val showTime = LiteSettings.screensaverClock && (photos || mode == ScreensaverMode.DesktopResume || mode == ScreensaverMode.Videos)
    private val showName = LiteSettings.screensaverCaption && (photos || mode == ScreensaverMode.Videos || mode == ScreensaverMode.DesktopResume)
    val usesDesktopLayer = mode == ScreensaverMode.DesktopResume && wallpaper == null
    private var desktopPicture: ImageView? = null

    private val pictures = when (mode) {
        ScreensaverMode.Photos -> Wallpapers.saverPictures()
        ScreensaverMode.OnlinePictures -> Wallpapers.onlineSaverPictures()
        else -> emptyList()
    }
    private val frames = arrayOfNulls<ImageView>(2)
    // Only one slide is decoded at a time. Either the UI claims it or release() discards it.
    private val pendingPhoto = AtomicReference<Bitmap?>()
    private var front = 0
    private var kenBurns: android.animation.Animator? = null
    /** No picture after [STALL_MS]: a slow network or a film the decoder never starts. */
    private val stalled = Runnable { fail() }

    private var driftSlot = Long.MIN_VALUE
    private var clockMinute = Long.MIN_VALUE
    private var clockDigits = ""
    private var clockInfo = ""
    private var clockWeather: Weather.Now? = null
    private var clockPlace: String? = null

    /** Showing seconds shouldn't rebuild the date formatters and lunar calendar every second. */
    private fun updateFlipClock(clock: FlipClockView, now: Long) {
        val minute = now / 60_000L
        val forecast = Weather.now
        val place = Weather.place
        if (minute != clockMinute || clockWeather !== forecast || clockPlace != place) {
            val instant = java.util.Date(now)
            val use24 = if (!LiteSettings.flipFollows) LiteSettings.flipClock24Hour else when (LiteSettings.clockHours) {
                ClockHours.H24 -> true
                ClockHours.H12 -> false
                ClockHours.System -> android.text.format.DateFormat.is24HourFormat(context)
            }
            clockDigits = java.text.SimpleDateFormat(if (use24) "HHmm" else "hhmm", java.util.Locale.ROOT).format(instant)
            val date = java.text.DateFormat.getDateInstance(java.text.DateFormat.FULL).format(instant)
            val weather = Weather.line(context)?.let { w -> listOfNotNull(w.place, "${w.celsius}°", w.detail).joinToString(" · ") }
            val lunar = if (LiteSettings.showLunarDate) Lunar.text(java.util.Calendar.getInstance().apply { timeInMillis = now }) else null
            clockInfo = listOfNotNull(date, lunar, weather).joinToString("    ·    ")
            clockMinute = minute
            clockWeather = forecast
            clockPlace = place
        }
        val second = if (LiteSettings.flipClockSeconds) ((now / 1000) % 60).toString().padStart(2, '0') else null
        clock.setContents(clockDigits, clockInfo, second, dimText = LiteSettings.flipClockDimText)
    }

    private val tick = object : Runnable {
        override fun run() {
            if (released) return
            val now = System.currentTimeMillis()
            val clock = flipView
            if (clock != null) updateFlipClock(clock, now)
            else if (showTime) time.text = timeText(context)
            // Every two minutes the words wander a little.
            if (now / 120_000 != driftSlot) {
                driftSlot = now / 120_000
                if (flipView != null) {
                    flipView?.translationX = Ui.px((Random.nextFloat() - 0.5f) * 12f)
                    flipView?.translationY = Ui.px((Random.nextFloat() - 0.5f) * 8f)
                } else drift()
            }
            val interval = if (flipView != null && LiteSettings.flipClockSeconds) 1_000L else 60_000L
            handler.postDelayed(this, interval - System.currentTimeMillis() % interval + 50)
        }
    }

    fun refreshTime() {
        handler.removeCallbacks(tick)
        clockMinute = Long.MIN_VALUE // Time zone or system clock format may have changed mid-minute.
        if (flipView != null || showName || showTime) tick.run()
    }

    init {
        if (!usesDesktopLayer) setBackgroundColor(0xFF000000.toInt())
        keepScreenOn = true
        time.setShadowLayer(Ui.px(4f), 0f, 0f, 0x66000000)
        caption.apply {
            setTextColor(0xEBFFFFFF.toInt())
            textPx(19f)
            typeface = Ui.font(600, 32f)
            if (Build.VERSION.SDK_INT >= 21) letterSpacing = -0.01f
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
            maxWidth = Ui.pxi(620f)
            includeFontPadding = false
            setShadowLayer(Ui.px(4f), 0f, 0f, 0x66000000)
        }
        when {
            mode == ScreensaverMode.DesktopResume -> {
                desktopPicture = ImageView(context).apply {
                    scaleType = ImageView.ScaleType.CENTER_CROP
                    addView(this, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
                }
                updateDesktopPicture(wallpaper)
                addWords()
            }
            photos -> showPhotos()
            mode == ScreensaverMode.Videos -> showFilms()
            else -> showFlipClock()
        }
        if (flipView == null) refreshTime()
    }

    private fun showFlipClock() {
        if (released || flipView != null) return
        releasePlayer()
        video = null
        clearSlides()
        removeAllViews()
        if (LiteSettings.flipClockMagic) {
            val cached = clockFrost?.takeUnless { it.isRecycled }
            if (cached != null) setClockBackground(cached)
            else loader.execute {
                val sample = BoxBlur.clockSample(wallpaper) ?: return@execute
                handler.post { if (!released && flipView != null) setClockBackground(sample) }
            }
        }
        flipView = FlipClockView(context).also {
            addView(it, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        }
        refreshTime()
    }

    @Suppress("DEPRECATION")
    private fun setClockBackground(bitmap: Bitmap) {
        setBackgroundDrawable(android.graphics.drawable.BitmapDrawable(resources, bitmap).apply {
            isFilterBitmap = true
            setColorFilter(0xff858585.toInt(), android.graphics.PorterDuff.Mode.MULTIPLY)
        })
    }

    private fun showFilms() {
        // VideoView requests audio focus even when muted on older firmware. Own the system
        // MediaPlayer directly so starting a silent screensaver can never pause a music app.
        val v = SurfaceView(context)
        video = v
        v.holder.addCallback(object : SurfaceHolder.Callback {
            override fun surfaceCreated(holder: SurfaceHolder) {
                if (video === v && player == null) play()
            }
            override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) = Unit
            override fun surfaceDestroyed(holder: SurfaceHolder) {
                if (video === v) releasePlayer()
            }
        })
        addView(v, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT, Gravity.CENTER))
        addWords()
        // The video library reads each film's metadata and may be importing a large upload.
        // Attach the video surface immediately; the UI remains responsive while the list loads.
        loader.execute {
            if (released) return@execute
            val library = ScreensaverVideos.all(context).shuffled()
            val playlist = LocalSaverSelection.filter(context, true, library) { it.id }
            handler.post {
                if (released || video !== v) return@post
                films = playlist
                if (films.isEmpty()) showFlipClock() else play()
            }
        }
    }

    /** The shade, the time (when chosen) and the caption over the pictures. */
    private fun addWords() {
        if (showTime || showName) addView(shade, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        if (showTime) addView(time, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.START).apply {
            topMargin = Ui.pxi(40f); leftMargin = Ui.pxi(56f)
        })
        if (showName) addView(caption, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.START).apply {
            leftMargin = Ui.pxi(56f); bottomMargin = Ui.pxi(44f)
        })
    }

    private var advances = 0
    private var lastPosition = -1
    private val checkProgress = object : Runnable {
        override fun run() {
            val player = preparedVideo ?: return
            if (released || flipView != null || filmStarted) return
            val position = runCatching {
                if (video?.holder?.surface?.isValid == true && player.isPlaying &&
                    player.videoWidth > 0 && player.videoHeight > 0) player.currentPosition else -1
            }.getOrDefault(-1)
            advances = if (lastPosition >= 0 && position > lastPosition) advances + 1 else 0
            if (advances >= (if (Build.VERSION.SDK_INT < 17) 1 else 3)) startedFilm()
            else {
                lastPosition = position
                handler.postDelayed(this, 500)
            }
        }
    }

    private var filmStarted = false
    private var filmStartMs = 0L

    private fun startedFilm() {
        if (filmStarted || released || preparedVideo == null) return
        filmStarted = true
        applySound()
        failures = 0
        handler.removeCallbacks(stalled)
        handler.removeCallbacks(checkProgress)
        videoLimitMs?.takeIf { films.size > 1 }?.let { handler.postDelayed(nextVideo, it) }
    }

    private fun releasePlayer() {
        handler.removeCallbacks(checkProgress)
        handler.removeCallbacks(nextVideo)
        handler.removeCallbacks(stalled)
        val old = player
        player = null
        preparedVideo = null
        filmStarted = false
        lastPosition = -1
        advances = 0
        audioAllowed = false
        runCatching { old?.setVolume(0f, 0f) }
        runCatching { old?.release() }
        audio?.release()
        audio = null
    }

    private fun applySound() {
        val volume = if (!released && filmStarted && audioAllowed && LiteSettings.saverSound) 1f else 0f
        runCatching { preparedVideo?.setVolume(volume, volume) }
    }

    internal fun refreshSound() {
        val mp = preparedVideo ?: return
        if (!LiteSettings.saverSound) {
            audioAllowed = false
            audio?.release()
            audio = null
        } else if (audio == null && (Build.VERSION.SDK_INT < 16 || runCatching {
                mp.trackInfo.any { it.trackType == MediaPlayer.TrackInfo.MEDIA_TRACK_TYPE_AUDIO }
            }.getOrDefault(true))) {
            val gate = SaverAudio(context) {
                if (player === mp) {
                    audioAllowed = false
                    applySound()
                }
            }
            audio = gate
            audioAllowed = gate.acquire()
        }
        applySound()
    }

    private fun fitVideo(v: SurfaceView, w: Int, h: Int) {
        if (w <= 0 || h <= 0) return
        val scale = minOf(Ui.screenW.toFloat() / w, Ui.screenH.toFloat() / h)
        val width = (w * scale).toInt().coerceAtLeast(1)
        val height = (h * scale).toInt().coerceAtLeast(1)
        if (v.layoutParams.width != width || v.layoutParams.height != height) {
            v.layoutParams = LayoutParams(width, height, Gravity.CENTER)
        }
    }

    private fun play() {
        if (released || films.isEmpty()) return
        val v = video ?: return
        releasePlayer()
        handler.postDelayed(stalled, STALL_MS)
        if (!v.holder.surface.isValid) return
        val film = films[next % films.size]
        next++
        setCaption(film.name)
        runCatching {
            val mp = MediaPlayer()
            player = mp
            mp.setDisplay(v.holder)
            mp.setOnVideoSizeChangedListener { current, width, height ->
                if (player === current) fitVideo(v, width, height)
            }
            mp.setOnPreparedListener { current ->
                if (released || player !== current) return@setOnPreparedListener
                // Do not let a broken volume control start at MediaPlayer's default gain.
                if (runCatching { current.setVolume(0f, 0f) }.isFailure) {
                    fail()
                    return@setOnPreparedListener
                }
                preparedVideo = current
                fitVideo(v, current.videoWidth, current.videoHeight)
                refreshSound()
                filmStartMs = SystemClock.uptimeMillis()
                if (runCatching { current.start() }.isFailure) {
                    fail()
                } else if (!filmStarted && current === preparedVideo) {
                    // Some vendor players never send RENDERING_START. Allow that callback
                    // priority, then require sustained progress before the existing watchdog.
                    handler.postDelayed(checkProgress, if (Build.VERSION.SDK_INT < 17) 500L else 1_000L)
                }
            }
            if (Build.VERSION.SDK_INT >= 17) {
                mp.setOnInfoListener { current, what, _ ->
                    if (current === preparedVideo && what == MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START) startedFilm()
                    false
                }
            }
            mp.setOnCompletionListener { current ->
                if (released || current !== preparedVideo) return@setOnCompletionListener
                // A short clip can finish before the progress fallback. Count proven playback
                // only at completion; never unmute it on this path.
                if (filmStarted || (Build.VERSION.SDK_INT >= 26 && v.holder.surface?.isValid == true &&
                        ShortFilmMetrics.confirm(current, SystemClock.uptimeMillis() - filmStartMs))) {
                    failures = 0
                    play()
                } else fail()
            }
            mp.setOnErrorListener { current, what, extra ->
                if (current === player) {
                    Log.i("AerialLite", "film failed: $what/$extra")
                    fail()
                }
                true
            }
            mp.setDataSource(context, Uri.fromFile(film.file))
            mp.prepareAsync()
        }.onFailure { fail() }
    }

    // ---- photos ----

    private fun clearSlide(frame: ImageView) {
        val bitmap = (frame.drawable as? android.graphics.drawable.BitmapDrawable)?.bitmap ?: return
        frame.setImageDrawable(null)
        if (bitmap !== wallpaper && !bitmap.isRecycled) bitmap.recycle()
    }

    private fun clearSlides() {
        kenBurns?.cancel()
        kenBurns = null
        for (i in frames.indices) {
            val frame = frames[i] ?: continue
            frame.animate().setListener(null).cancel()
            clearSlide(frame)
            frames[i] = null
        }
    }

    private fun showPhotos() {
        if (pictures.isEmpty()) { showFlipClock(); return }
        for (i in 0..1) {
            val f = ImageView(context).apply { scaleType = ImageView.ScaleType.CENTER_CROP; alpha = 0f }
            frames[i] = f
            addView(f, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        }
        addWords()
        nextPhoto()
    }

    /** The next picture, decoded off the main thread, faded in over the last. */
    private fun nextPhoto() {
        if (released || flipView != null || pictures.isEmpty()) return
        val wp = pictures[next % pictures.size]
        next++
        loader.execute {
            if (released) return@execute
            val (width, height) = wallpaperBitmapSize(context, Ui.screenW, Ui.screenH, static = true)
            val decoded = wallpaperPictureOrNull(width, height, { Log.w("AerialLite", "photo saver decode failed", it) }) { w, h ->
                Wallpapers.picture(wp, w, h, whole = true)
            }
            pendingPhoto.set(decoded)
            if (released) {
                pendingPhoto.getAndSet(null)?.recycle()
                return@execute
            }
            val posted = handler.post {
                // A decode may finish after Home removes this saver; never revive its timer or views.
                val b = pendingPhoto.getAndSet(null)
                if (released) { b?.recycle(); return@post }
                if (b == null) {
                    failures++
                    if (failures >= pictures.size) { showFlipClock(); return@post }
                    handler.postDelayed(::nextPhoto, 1000); return@post
                }
                failures = 0
                val back = frames[front]
                front = 1 - front
                val f = frames[front] ?: run { b.recycle(); return@post }
                // A stretched system animation can still be running when this slot is reused.
                f.animate().setListener(null).cancel()
                clearSlide(f)
                f.setImageBitmap(b)
                if (showName) setCaption(if (wp.kind == WallpaperKind.Photo)
                    wp.caption?.takeIf { it.isNotBlank() } ?: context.getString(R.string.ss_local_photo_number, (next - 1) % pictures.size + 1)
                    else wp.title)
                val smooth = LiteSettings.full(isHardwareAccelerated)
                // Over the last picture, under the words.
                removeView(f)
                addView(f, 1, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
                if (smooth) {
                    // Ken Burns: from 1.04 to 1.12 over 20 s, drifting one way or the other.
                    val dir = if (Random.nextBoolean()) 1f else -1f
                    kenBurns?.cancel()
                    kenBurns = android.animation.ObjectAnimator.ofPropertyValuesHolder(
                        f,
                        android.animation.PropertyValuesHolder.ofFloat(View.SCALE_X, 1.04f, 1.12f),
                        android.animation.PropertyValuesHolder.ofFloat(View.SCALE_Y, 1.04f, 1.12f),
                        android.animation.PropertyValuesHolder.ofFloat(View.TRANSLATION_X, -dir * Ui.px(20f), dir * Ui.px(20f)),
                    ).apply { duration = 20_000; interpolator = android.view.animation.LinearInterpolator(); start() }
                    f.alpha = 0f
                    f.animate().alpha(1f).setDuration(photoFade).start()
                    if (back?.drawable != null) {
                        // Drop the outgoing slide after the fade, before decoding another full-size image.
                        back.animate().alpha(0f).setDuration(photoFade).setListener(object : android.animation.AnimatorListenerAdapter() {
                            override fun onAnimationEnd(animation: android.animation.Animator) {
                                back.animate().setListener(null)
                                if (back !== frames[front] && back.alpha == 0f) clearSlide(back)
                            }
                        }).start()
                    }
                } else {
                    f.alpha = 1f
                    back?.let { it.alpha = 0f; clearSlide(it) }
                }
                if (pictures.size > 1) handler.postDelayed(::nextPhoto, photoInterval)
            }
            if (!posted) pendingPhoto.getAndSet(null)?.recycle()
        }
    }

    /** One name after the other, as the full app's: the old fades out, then the new fades in. */
    private fun setCaption(text: String) {
        if (!showName || caption.text.toString() == text) return
        if (!caption.isHardwareAccelerated || caption.text.isNullOrEmpty()) { caption.text = text; return }
        caption.animate().alpha(0f).setDuration(400).setListener(object : android.animation.AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: android.animation.Animator) {
                caption.animate().setListener(null)
                caption.text = text
                caption.animate().alpha(1f).setStartDelay(0).setDuration(600).start()
            }
        }).start()
    }

    /** The full app's saverDrift: up to 24 across and 14 down, eased over six seconds. */
    private fun drift() {
        val dx = Ui.px(24f * (Random.nextFloat() * 2 - 1))
        val dy = Ui.px(14f * (Random.nextFloat() * 2 - 1))
        for ((v, sign) in listOf(time to 1f, caption to -1f)) {
            if (v.isHardwareAccelerated) v.animate().translationX(dx).translationY(sign * dy).setDuration(6000).start()
            else { v.translationX = dx; v.translationY = sign * dy }
        }
    }

    private fun fail() {
        if (released || flipView != null) return
        handler.removeCallbacks(stalled)
        failures++
        if (failures >= 3) showFlipClock() else play()
    }


    /** Borrow the desktop bitmap; Home owns its lifetime. */
    fun updateDesktopPicture(picture: Bitmap?) {
        desktopPicture?.setImageBitmap(picture)
        if (showName && mode == ScreensaverMode.DesktopResume) {
            val wp = Wallpapers.resolve()
            setCaption(wp?.caption?.takeIf { it.isNotBlank() } ?: wp?.title.orEmpty())
        }
    }

    fun release() {
        if (released) return
        released = true
        handler.removeCallbacksAndMessages(null)
        // Removing the queued delivery also removes its opportunity to recycle a decoded slide.
        pendingPhoto.getAndSet(null)?.recycle()
        releasePlayer()
        video = null
        loader.shutdownNow()
        clearSlides()
        caption.animate().setListener(null).cancel()
        time.animate().cancel()
        desktopPicture?.setImageDrawable(null)
    }

    /** Just enough shade under the words to read them over bright sky or snow. */
    private inner class Shade(context: Context) : View(context) {
        private val top = Paint()
        private val bottom = Paint()
        override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
            top.shader = LinearGradient(0f, 0f, 0f, h * 0.18f, 0x4D000000, 0, Shader.TileMode.CLAMP)
            bottom.shader = LinearGradient(0f, h * 0.7f, 0f, h.toFloat(), 0, 0x73000000, Shader.TileMode.CLAMP)
        }
        override fun onDraw(canvas: Canvas) {
            if (showTime) canvas.drawRect(0f, 0f, width.toFloat(), height * 0.18f, top)
            if (showName) canvas.drawRect(0f, height * 0.7f, width.toFloat(), height.toFloat(), bottom)
        }
    }

    private companion object {
        const val STALL_MS = 20_000L
    }
}

// Keep the API 26 metrics calls out of SaverView on older TVs.
private object ShortFilmMetrics {
    fun confirm(player: MediaPlayer, elapsedMs: Long): Boolean = runCatching {
        if (Build.VERSION.SDK_INT < 26) return false
        val metrics = player.metrics ?: return false
        shortFilmCompleted(
            durationMs = player.duration,
            elapsedMs = elapsedMs,
            hasVideo = player.videoWidth > 0 && player.videoHeight > 0,
            frames = metrics.getInt(MediaPlayer.MetricsConstants.FRAMES, 0),
            dropped = metrics.getInt(MediaPlayer.MetricsConstants.FRAMES_DROPPED, 0),
            hasError = metrics.getInt(MediaPlayer.MetricsConstants.ERRORS, 0) != 0 ||
                metrics.getInt(MediaPlayer.MetricsConstants.ERROR_CODE, 0) != 0
        )
    }.getOrDefault(false)
}

internal fun shortFilmCompleted(
    durationMs: Int, elapsedMs: Long, hasVideo: Boolean, frames: Int, dropped: Int, hasError: Boolean
): Boolean = durationMs in 250..2_500 && elapsedMs in (durationMs * 9L / 10)..(durationMs + 1_000L) &&
    hasVideo && !hasError && dropped >= 0 && frames.toLong() - dropped >= 2L
