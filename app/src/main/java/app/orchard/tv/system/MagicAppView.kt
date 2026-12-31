package app.orchard.tv.system

import android.app.ActivityManager
import android.content.Context
import android.graphics.*
import android.os.Build
import android.os.SystemClock
import android.view.View
import app.orchard.tv.R
import app.orchard.tv.apps.compactArtScale
import app.orchard.tv.apps.prefilterTile
import app.orchard.tv.ui.home.MagicWeatherLayer
import kotlin.math.*

/** Focus-reactive wallpaper. The red channel contains the ribbon intensity, green the highlights.
 * The tile is borrowed from the app catalog. No media files, package lookups or full-screen buffers. */
internal class MagicAppView(context: Context) : View(context) {
    // Optional drawing between the ribbon and the badges. Lite shares the view, not the renderer.
    fun interface Atmosphere {
        fun draw(canvas: Canvas, elapsedMs: Long)
    }

    companion object {
        private val worker by lazy {
            java.util.concurrent.ThreadPoolExecutor(0,1,10L,java.util.concurrent.TimeUnit.SECONDS,
                java.util.concurrent.LinkedBlockingQueue<Runnable>())
        }
        // The old 720 ms blend kept both sets of badges alive across several key presses.
        // Spend at most twelve display ticks on the handoff, then return to sparse drift.
        internal const val HANDOFF_MS = 200L
        internal const val HANDOFF_TICKS = 12
        internal fun handoff(elapsedMs: Long, ticks: Int): Float {
            val t = maxOf(elapsedMs.toFloat() / HANDOFF_MS, ticks.toFloat() / HANDOFF_TICKS).coerceIn(0f, 1f)
            return t * t * (3f - 2f * t)
        }
        const val STILL = "magic:still"
        const val MOTION = "magic:motion"
        // During rapid navigation, skip intermediate artwork rather than delaying input.
        internal fun prepareDelay(hasTexture: Boolean, gapMs: Long): Long = when {
            !hasTexture -> 0L
            gapMs in 0L..119L -> 160L
            else -> 110L
        }

        // At rest the ribbon and badges drift by less than a pixel per tick at 1080p.
        // Preserve the original rate for changes of selection and moving weather.
        internal fun nextFrameDelay(lean: Boolean, quietMs: Long, weather: Atmosphere?, blending: Boolean,
                                    vinyl: Boolean = false): Long {
            // Sun, fog and cloud stamps drift slowly. Only precipitation and
            // unknown renderers need frequent frames while the desktop is idle.
            val fastWeather = weather != null && (weather !is MagicWeatherLayer || weather.count > 0)
            val wait = if (fastWeather || blending || quietMs < 5_000L) {
                if (lean) 77L else 42L
            } else if (lean) 90L else 64L
            return if (vinyl && !blending && !fastWeather) maxOf(80L, wait) else wait
        }

        fun reactive(id: String?) = matches(id) || id == Landscapes.VINYL || Landscapes.story(id)
        fun matches(id: String?) = id == STILL || id == MOTION
        internal fun sameArtwork(back: Int, front: Int, crop: RectF?, shownBack: Int, shownFront: Int, shownCrop: RectF?) =
            back == shownBack && front == shownFront && crop == shownCrop
        private val floats = arrayOf(
            floatArrayOf(1514f,411f,449f,-15f,1f,0f), floatArrayOf(777f,213f,177f,14f,.97f,1.3f),
            floatArrayOf(1096f,142f,86f,18f,.48f,3.5f), floatArrayOf(1862f,571f,106f,18f,.41f,2.3f),
            floatArrayOf(1086f,562f,66f,-17f,.36f,4.2f), floatArrayOf(390f,636f,111f,-17f,.54f,3.3f),
            floatArrayOf(593f,596f,54f,14f,.29f,2.1f), floatArrayOf(1208f,291f,49f,-12f,.37f,4.7f)
        )

        // Anchors in a 1920 x 1080 viewport. Reserve the whole movement envelope, including
        // crossfade lift, for the clock, weather line, music island and right-hand shortcuts.
        private fun anchors(vararg xy: Int) = Array(xy.size/3) { i ->
            floatArrayOf(xy[i*3].toFloat(),xy[i*3+1].toFloat(),xy[i*3+2].toFloat())
        }
        private val left = anchors(1556,540,370, 1080,236,148, 1284,314,76, 1858,384,63,
            1162,530,66, 1010,622,58, 1136,682,49, 1788,730,40)
        private val right = Array(left.size) { i -> left[i].clone().also { it[0] = 1920f - it[0] } }
        private val center = anchors(1626,522,309, 260,382,190, 87,635,78, 1842,365,54,
            352,626,57, 146,310,65, 1474,751,52, 1748,298,48)
        private val status = anchors(1534,540,373, 723,390,173, 1068,298,81, 1850,441,71,
            1076,612,66, 370,646,111, 614,570,59, 1237,364,48)
        internal fun anchorFor(position: Int, index: Int) = when (position) {
            1 -> right[index]
            2 -> center[index]
            3 -> status[index]
            else -> left[index]
        }

        /** Use the same shape and anchors as Home, at thumbnail resolution. */
        fun preview(context: Context, shape: Int = 0, clock: Int = 0): Bitmap? {
            val background = MagicFlow.texture(320)
            val logo = BitmapFactory.decodeResource(context.resources,R.drawable.halo_tv_icon,
                BitmapFactory.Options().apply { inSampleSize = 4; inScaled = false }) ?: return background.copy(Bitmap.Config.ARGB_8888, false)
            val picture = Bitmap.createBitmap(320,180,Bitmap.Config.ARGB_8888)
            val canvas = Canvas(picture)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            paint.colorFilter = tint(0xff307bff.toInt())
            canvas.drawBitmap(background,null,Rect(0,0,320,180),paint)
            paint.colorFilter = null
            val badge = bake(logo,null,null,96,48,shape)
            logo.recycle()
            for (i in floats.indices.reversed()) {
                val point = anchorFor(clock,i)
                val half = point[2]/12f * (if (shape == 0) 1.2f else 1f)
                val height = half * badge.face.height / badge.face.width
                canvas.save()
                canvas.translate(point[0]/6f,point[1]/6f)
                canvas.rotate(floats[i][3])
                paint.alpha = (255*floats[i][4]).toInt()
                canvas.drawBitmap(badge.face,null,RectF(-half,-height,half,height),paint)
                canvas.restore()
            }
            badge.face.recycle()
            badge.secondary.recycle()
            badge.distant.recycle()
            return picture
        }

        internal fun tint(color: Int): ColorMatrixColorFilter {
            val r = Color.red(color) / 255f
            val g = Color.green(color) / 255f
            val b = Color.blue(color) / 255f
            return ColorMatrixColorFilter(floatArrayOf(
                r, .96f-r, 0f, 0f, 2f, g, .96f-g, 0f, 0f, 2f,
                b, .98f-b, 0f, 0f, 6f, 0f, 0f, 0f, 1f, 0f))
        }

        // One 96 x 54 read shared by accent voting and optional badge detection.
        // Keep this private to a single bake: preview and focus workers may overlap.
        private fun pixelsOf(sample: Bitmap): IntArray =
            IntArray(sample.width * sample.height).also {
                sample.getPixels(it, 0, sample.width, 0, 0, sample.width, sample.height)
            }

        /** Prefer a saturated logo on a white or charcoal TV banner. Ignore transparent corners. */
        internal fun accent(sample: Bitmap): Int =
            accent(pixelsOf(sample), sample.width, sample.height)

        private fun accent(pixels: IntArray, width: Int, height: Int): Int {
            val votes = FloatArray(24)
            val best = FloatArray(24)
            val colors = IntArray(24)
            val hsv = FloatArray(3)
            for (y in 0 until 16) for (x in 0 until 24) {
                val c = pixels[((2*y+1)*height/32)*width + (2*x+1)*width/48]
                if (Color.alpha(c) < 128) continue
                Color.colorToHSV(c, hsv)
                if (hsv[1] < .18f || hsv[2] < .17f) continue
                val bin = ((hsv[0]+7.5f)/15).toInt() % 24
                val weight = hsv[1]*hsv[1]*hsv[2]
                votes[bin] += weight
                if (weight > best[bin]) { best[bin] = weight; colors[bin] = c }
            }
            val bin = votes.indices.maxByOrNull { votes[it] } ?: 0
            if (votes[bin] < .35f) return 0xff4696ed.toInt()
            Color.colorToHSV(colors[bin], hsv)
            hsv[1] = hsv[1].coerceIn(.64f,.94f)
            hsv[2] = 1f
            return Color.HSVToColor(hsv)
        }

        private fun shade(color: Int, factor: Float) = Color.rgb((Color.red(color)*factor).toInt(),
            (Color.green(color)*factor).toInt(), (Color.blue(color)*factor).toInt())

        internal class Badge(val face: Bitmap, val secondary: Bitmap, val distant: Bitmap, val color: Int, val shape: Int)

        /** Some TV banners are an entire square icon on a wide neutral plate. Only extract it
         * when all four edges are inside the banner and nearly all the enclosed box is artwork. */
        internal fun badgeBounds(sample: Bitmap): RectF? {
            if (sample.width != 96 || sample.height != 54) return null
            return badgeBounds(pixelsOf(sample))
        }

        private fun badgeBounds(pixels: IntArray): RectF? {
            var left = 96
            var right = 0
            var top = 54
            var bottom = 0
            var count = 0
            fun distance(a: Int, b: Int) = maxOf(abs(Color.red(a)-Color.red(b)),
                abs(Color.green(a)-Color.green(b)),abs(Color.blue(a)-Color.blue(b)))
            for (y in 3..50) {
                val row = y * 96
                val bg = pixels[row + 13]
                if (Color.alpha(bg) < 220 || distance(bg,pixels[row + 82]) > 26) return null
                for (x in 14..81) {
                    val c = pixels[row + x]
                    if (Color.alpha(c) < 220 || distance(c,bg) < 36) continue
                    left = min(left,x); right = max(right,x+1)
                    top = min(top,y); bottom = max(bottom,y+1)
                    count++
                }
            }
            val w = right-left
            val h = bottom-top
            if (w !in 16..46 || h !in 16..46 || abs(w-h) > 3 || count < w*h*.82f ||
                abs(left+right-96) > 4 || abs(top+bottom-54) > 4 || top <= 3 || bottom >= 51) return null
            return RectF(left/96f,top/54f,right/96f,bottom/54f)
        }

        /** A tiny, prefiltered, padded copy keeps the out-of-focus silhouettes soft even on TVs
         * where the GPU does not supply mipmaps. Never blur the entire screen. */
        private fun soften(face: Bitmap): Bitmap {
            val small = prefilterTile(face,33)
            val blur = Bitmap.createBitmap(40,40,Bitmap.Config.ARGB_8888)
            val canvas = Canvas(blur)
            val paint = Paint(Paint.FILTER_BITMAP_FLAG)
            val rect = RectF(4f,4f,36f,36f)
            paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.ADD)
            for (dy in -3..3) for (dx in -3..3) {
                paint.alpha = (15.5f*exp(-(dx*dx+dy*dy)/5.5f)).roundToInt()
                rect.offset(dx.toFloat(),dy.toFloat())
                canvas.drawBitmap(small,null,rect,paint)
                rect.offset(-dx.toFloat(),-dy.toFloat())
            }
            if (small !== face) small.recycle()
            return blur
        }

        // The small, tilted badge is especially prone to stair-stepping on a sharp TV panel.
        // Bake a feathered silhouette at its own texel scale, without a subpixel white stroke.
        // Nine nested coverages sum to 255 inside the tile. No blur pass over the artwork.
        internal const val SECONDARY_PAD = 7
        private val weights = intArrayOf(7, 16, 31, 46, 55, 46, 31, 16, 7)

        internal fun secondaryBadge(face: Bitmap, target: Int, shape: Int = 1): Bitmap {
            val desired = target.coerceIn(1, face.width)
            val src = prefilterTile(face, desired)
            // Preserve the lettering on the already prefiltered 208 px copy at 1080p.
            val n = if (src !== face && src.width <= desired * 1.25f) src.width else desired
            val pad = SECONDARY_PAD.toFloat()
            val height = (n.toFloat()*face.height/face.width).roundToInt().coerceAtLeast(1)
            val result = Bitmap.createBitmap(n + 2 * SECONDARY_PAD, height + 2 * SECONDARY_PAD, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(result)
            val pen = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            val bounds = RectF()
            val edge = n.toFloat() / face.width
            val spread = (n * .0145f).coerceIn(2.25f, 5.25f)
            pen.xfermode = PorterDuffXfermode(PorterDuff.Mode.ADD)
            for (i in weights.indices) {
                val offset = spread * (i - 4) / 4f
                val inset = edge + offset
                val radius = (height * (if (shape == 2) .5f else .234f) - offset).coerceAtLeast(0f)
                bounds.set(pad + inset, pad + inset, pad + n - inset, pad + height - inset)
                pen.alpha = weights[i]
                canvas.drawRoundRect(bounds, radius, radius, pen)
            }

            // Back the translucent fringe with the nearest interior colours. Restore the exact
            // original pixels inside the mask, including fine text. The borrowed face stays intact.
            pen.alpha = 255
            val bleed = (spread + 2f) * 1.5f
            bounds.set(pad - bleed, pad - bleed, pad + n + bleed, pad + height + bleed)
            pen.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
            canvas.drawBitmap(src, null, bounds, pen)
            pen.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP)
            bounds.set(pad, pad, pad + n, pad + height)
            canvas.drawBitmap(src, null, bounds, pen)
            if (src !== face) src.recycle()
            return result
        }

        internal fun secondaryScale(bitmap: Bitmap) =
            bitmap.width.toFloat() / (bitmap.width - 2 * SECONDARY_PAD)

        /** Compose the same two layers as the focused tile, including custom banners. */
        // The wall needs only the square face, not the two additional floating badges.
        internal class Face(val image: Bitmap, val color: Int)
        internal fun bake(back: Bitmap, front: Bitmap?, area: RectF?, side: Int, secondWidth: Int, shape: Int): Badge {
            val tile = face(back,front,area,side,shape)
            val face = tile.image
            val secondary = secondaryBadge(face, secondWidth, shape)
            val high = face.height.toFloat()
            val size = face.width.toFloat()
            val bounds = RectF(1f,1f,size-1,high-1)
            val radius = high * (if (shape == 2) .5f else .234f)
            val pen = Paint(Paint.ANTI_ALIAS_FLAG)
            pen.style = Paint.Style.STROKE
            pen.strokeWidth = high*.007f
            pen.shader = LinearGradient(0f,0f,size*.6f,high,0xbaffffff.toInt(),0x0cffffff,Shader.TileMode.CLAMP)
            bounds.inset(pen.strokeWidth/2,pen.strokeWidth/2)
            Canvas(face).drawRoundRect(bounds,radius,radius,pen)
            return Badge(face,secondary,soften(face),tile.color,shape)
        }
        internal fun face(back: Bitmap, front: Bitmap?, area: RectF?, side: Int, shape: Int, customTile: Boolean = false): Face {
            val pen = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            val sample = Bitmap.createBitmap(96,54,Bitmap.Config.ARGB_8888)
            val plane = Canvas(sample)
            plane.drawBitmap(back, null, Rect(0,0,96,54), pen)
            if (front != null && area != null) plane.drawBitmap(front,null,
                RectF(area.left*96,area.top*54,area.right*96,area.bottom*54),pen)
            val pixels = pixelsOf(sample)
            sample.recycle()
            val accent = accent(pixels, 96, 54)
            val wide = shape == 0
            val face = Bitmap.createBitmap(side,if (wide) side*9/16 else side,Bitmap.Config.ARGB_8888)
            val canvas = Canvas(face)
            val size = side.toFloat()
            val high = face.height.toFloat()
            val bounds = RectF(1f,1f,size-1,high-1)
            val radius = high * (if (shape == 2) .5f else .234f)
            pen.shader = LinearGradient(0f,0f,size*.4f,high,accent,shade(accent,.45f),Shader.TileMode.CLAMP)
            canvas.drawRoundRect(bounds,radius,radius,pen)
            pen.shader = null
            pen.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP)
            if (wide) {
                val scale = minOf(size/back.width,high/back.height)
                val dx = (size-back.width*scale)/2f
                val dy = (high-back.height*scale)/2f
                canvas.drawBitmap(back,null,RectF(dx,dy,size-dx,high-dy),pen)
                if (front != null && area != null) {
                    canvas.drawBitmap(front,null,RectF(area.left*size,area.top*high,area.right*size,area.bottom*high),pen)
                }
            } else if (front != null && area != null) {
                val fill = max(size/back.width, size/back.height)
                val left = (size - back.width*fill)*.5f
                val top = (size - back.height*fill)*.5f
                canvas.drawBitmap(back,null,RectF(left,top,size-left,size-top),pen)
                val scale = size*(if (shape == 2) .62f else .714f) / max(front.width,front.height)
                val x = front.width*scale*.5f
                val y = front.height*scale*.5f
                canvas.drawBitmap(front,null,RectF(size/2-x,size/2-y,size/2+x,size/2+y),pen)
            } else {
                // Extend the upper and lower edges of wide TV artwork instead of distorting the logo.
                val badge = if (back.width > back.height * 1.45f) badgeBounds(pixels) else null
                val transform = Matrix()
                if (badge != null) {
                    val from = RectF(badge.left*back.width,badge.top*back.height,
                        badge.right*back.width,badge.bottom*back.height)
                    from.inset(from.width()*.018f,from.height()*.018f)
                    transform.setRectToRect(from,RectF(0f,0f,size,size),Matrix.ScaleToFit.CENTER)
                } else {
                    // Photo tiles cannot extend a detailed edge into vertical streaks.
                    // Keep logo banners fitted when the margins are plain.
                    val detailed = customTile && back.width > back.height * 1.45f &&
                        listOf(2,51).all { y ->
                            (4..91 step 3).count { x ->
                                val a=pixels[y*96+x];val b=pixels[y*96+x-3]
                                abs(Color.red(a)-Color.red(b))+abs(Color.green(a)-Color.green(b))+
                                    abs(Color.blue(a)-Color.blue(b))>64
                            }>=6
                        }
                    val fit = if(detailed) size/back.height
                        else if (back.width >= back.height) compactArtScale(back,side,side,shape)
                        else size/back.height
                    transform.setScale(fit,fit)
                    transform.postTranslate((size-back.width*fit)*.5f,(size-back.height*fit)*.5f)
                }
                // Lite hands us the finished rounded tile. Extending a partly transparent top
                // pixel would turn a rounded corner into a vertical stripe. Keep the silhouette.
                if (badge == null && back.hasAlpha() && Color.alpha(back.getPixel(0,0)) < 200) {
                    canvas.drawBitmap(back,transform,pen)
                } else {
                    pen.shader = BitmapShader(back,Shader.TileMode.CLAMP,Shader.TileMode.CLAMP).apply { setLocalMatrix(transform) }
                    canvas.drawRect(bounds,pen)
                }
            }
            pen.shader = LinearGradient(0f,0f,size*.35f,high,
                intArrayOf(0x72ffffff,0x0cffffff,0x00000000,0x5500000c),floatArrayOf(0f,.25f,.54f,1f),Shader.TileMode.CLAMP)
            canvas.drawRect(bounds,pen)
            return Face(face,accent)
        }
    }

    private val lean = Build.VERSION.SDK_INT < 19 ||
        (context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager)?.isLowRamDevice == true ||
        Runtime.getRuntime().maxMemory() < 128L*1024*1024
    private val pen = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val dst = RectF()
    private var vinylMode = false
    private var vinylArt: VinylScene? = null
    private var light: VinylScene.Light? = null
    private var fadingLight: VinylScene.Light? = null
    private var drawnClock = -1
    private fun releaseVinyl() {
        vinylArt = null
        light = null
        fadingLight = null
        drawnClock = -1
    }
    private var albumPrint: VinylScene.Print? = null
    private var lastColor: Int? = null
    private val prepared get() = field != null || vinylArt != null
    private var field: Bitmap? = null
    private var back: Bitmap? = null
    private var front: Bitmap? = null
    private var area: RectF? = null
    // Compare the visible tile without retaining another pair of source bitmaps.
    private var clock = 0
    private var iconShape = 0
    private var drawnBack = 0
    private var drawnFront = 0
    private var drawnCrop: RectF? = null
    private var current: Badge? = null
    private var previous: Badge? = null
    private var palette = arrayOf(tint(0xffea1830.toInt()))
    private var blending = -1L
    private var ticks = HANDOFF_TICKS
    private var elapsed = 0L
    private var last = 0L
    private var active = false
    private var motion = false
    private var atmosphere: Atmosphere? = null
    private var attached = false
    private var previousChoice = -1L
    private var choiceGap = Long.MAX_VALUE
    private var busy = false
    private var revision = 0
    private var dirty = true
    val mist = SceneFrost(this) { render(it,true) }
    private val main = android.os.Handler(android.os.Looper.getMainLooper())
    private val prepare = Runnable { prepareLatest() }
    private val nextFrame = Runnable { if (running()) invalidate() }
    private val releaseIdle = Runnable {
        if (windowVisibility != VISIBLE) {
            revision++
            releaseVinyl()
            lastColor = null
            field = null
            previous = null
            current = null
            dirty = true
        }
    }

    fun bind(image: Bitmap?, overlay: Bitmap? = null, crop: RectF? = null,
             animated: Boolean = false, playing: Boolean = true, weather: Atmosphere? = null,
             shape: Int = 0, clockPosition: Int = 0, vinyl: Boolean = false, album: Bitmap? = null) {
        // A cover change does not rebuild the grooves, weather or app palette.
        val cover = album?.takeIf { vinyl && !it.isRecycled }
        if (albumPrint?.image !== cover) {
            if (playing && prepared) mist.refresh() else mist.cancel()
            albumPrint = cover?.let { VinylScene.Print(it) }
            invalidate()
        }
        val switched = vinylMode != vinyl
        if (switched) {
            vinylMode = vinyl
            previous = null
            current = null
            field = null
            releaseVinyl()
            lastColor = null
        }
        val repositioned = clockPosition != clock
        if (repositioned) { clock = clockPosition; invalidate(); if(playing && prepared) mist.refresh() else mist.cancel() }
        val reshaped = iconShape != shape
        iconShape = shape
        val layer = weather
        if (layer !== atmosphere) {
            // Weather changes never rebuild the focused app's texture or restart its transition.
            atmosphere = layer
            if (playing && prepared) mist.refresh() else mist.cancel()
            invalidate()
        }
        val changed = switched || back !== image || (vinyl && repositioned) ||
            (!vinyl && (reshaped || front !== overlay || crop != area))
        if (!changed && motion == animated && active == playing) return
        if (changed) {
            val now = SystemClock.uptimeMillis()
            choiceGap = if (previousChoice < 0L) Long.MAX_VALUE else now - previousChoice
            previousChoice = now
            back = image; front = overlay; area = crop
            // The grid changes the selected app while the record is suspended. On
            // returning to the same tile, resume the existing rotation and colour.
            dirty = if (vinyl) {
                vinylArt == null || clock != drawnClock || (image?.generationId ?: 0) != drawnBack
            } else {
                current?.shape != shape || image == null ||
                    !sameArtwork(image.generationId, overlay?.generationId ?: 0, crop, drawnBack, drawnFront, drawnCrop)
            }
            revision++
        }
        if (playing && !active && prepared && !dirty) mist.resume()
        val deferDraw = changed && dirty && prepared && motion == animated && active == playing
        motion = animated
        active = playing
        if (changed && animated) last = 0L
        schedule(deferDraw)
    }

    fun pauseForGrid() {
        if (!active) return
        active = false
        schedule()
    }

    private fun running() = attached && active && isShown && windowVisibility == VISIBLE
    private fun schedule(deferDraw: Boolean = false) {
        main.removeCallbacks(prepare)
        main.removeCallbacks(nextFrame)
        if (!running() || !motion) {
            // Do not pin the outgoing record lighting while the grid covers the scene.
            previous = null
            fadingLight = null
            // Once the old badge is released, the next frame must be fully opaque.
            blending = -1L
            last = 0L
        }
        if (!running()) { mist.pause(); return }
        if (dirty && !busy) main.postDelayed(prepare, prepareDelay(prepared, choiceGap))
        // A pending tile does not change a single visible pixel until its badge is ready.
        if (!deferDraw) invalidate()
    }

    private fun prepareLatest() {
        if (!running() || busy || !dirty) return
        val tile = back
        val logo = front
        val crop = area
        val ticket = revision
        val existing = field
        val disc = vinylMode
        val album = vinylArt
        val position = clock
        val baked = light
        val from = lastColor
        val shape = iconShape
        val animate = motion && !lean && from != null && (disc || current?.shape == shape)
        val compact = lean || width in 1..960
        val secondaryWidth = ((if (shape == 0) 207f else 158f) * width.coerceAtMost(1920) / 1920f).roundToInt().coerceAtLeast(64)
        busy = true
        worker.execute {
            var art = album
            var nextLight: VinylScene.Light? = null
            var color = 0xff4688ed.toInt()
            val result = runCatching {
                if (disc && art == null) art = VinylScene(if (compact) 256 else 448)
                val texture = if (disc) null else existing ?: try {
                    MagicFlow.texture(if (compact) 640 else 1280)
                } catch (lowMemory: OutOfMemoryError) {
                    MagicFlow.texture(if (compact) 320 else 640)
                }
                val icon = if (disc) null else tile?.let { bake(it,logo,crop,if (compact) 224 else 416,secondaryWidth,shape) }
                val to = if (disc) VinylScene.accent(tile) else icon?.color ?: color
                color = to
                val filters = if (animate) Array(17) { step ->
                    fun channel(shift: Int) = (((from shr shift) and 255)*(16-step) + ((to shr shift) and 255)*step)/16
                    tint(Color.rgb(channel(16),channel(8),channel(0)))
                } else arrayOf(tint(to))
                if (disc) {
                    nextLight = if (to == from && baked?.clock == position) baked else try {
                        VinylScene.bakeLight(filters.last(), position, compact)
                    } catch (_: OutOfMemoryError) {
                        null // The original shader path needs no texture.
                    }
                }
                Triple(texture,icon,filters)
            }.getOrNull()
            main.post {
                busy = false
                if (!attached) return@post
                if (ticket != revision) {
                    // The focused icon is obsolete, the untinted field is still reusable.
                    if (running() && !prepared && disc == vinylMode && result != null) {
                        field = result.first
                        vinylArt = art
                    }
                    schedule()
                    return@post
                }
                dirty = false
                if (result != null) {
                    field = result.first
                    vinylArt = art
                    val blend = animate && running() && motion
                    fadingLight = light?.takeIf {
                        blend && it.clock == position && nextLight != null && it !== nextLight
                    }
                    light = nextLight
                    drawnClock = position
                    lastColor = color
                    previous = current.takeIf { blend }
                    current = result.second
                    drawnBack = tile?.generationId ?: 0
                    drawnFront = logo?.generationId ?: 0
                    drawnCrop = crop?.let { RectF(it) }
                    palette = result.third
                    blending = if (blend) elapsed else -1L
                    ticks = 0
                    // A worker may finish after the grid has covered this view.
                    if (running()) mist.refresh() else mist.cancel()
                }
                invalidate()
            }
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w > 0 && w != oldw && back != null) {
            // Including the first layout when the focus was already bound at width zero.
            revision++
            dirty = true
            schedule()
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        attached = true
        schedule()
    }

    override fun onVisibilityChanged(changedView: android.view.View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        if (attached) {
            if (running() && prepared && !dirty) mist.resume()
            schedule()
        }
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        if (attached) {
            main.removeCallbacks(releaseIdle)
            if (visibility != VISIBLE) main.postDelayed(releaseIdle,15_000)
            else if (active && prepared && !dirty) mist.resume()
            schedule()
        }
    }

    override fun onDetachedFromWindow() {
        mist.cancel()
        attached = false
        main.removeCallbacks(releaseIdle)
        revision++
        schedule()
        dirty = true
        field = null; current = null; releaseVinyl(); lastColor = null
        albumPrint = null
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) = render(canvas,false)
    private fun render(canvas: Canvas,sample:Boolean) {
        val texture = field
        if (texture == null && vinylArt == null) { canvas.drawColor(0xff07101d.toInt()); return }
        val advancing = !sample && motion && running() && !dirty && !busy
        if (advancing) {
            val now = SystemClock.uptimeMillis()
            if (last != 0L) elapsed += (now-last).coerceIn(0L,100L)
            last = now
            main.removeCallbacks(nextFrame)
        }
        val progress = when {
            sample || !motion || blending < 0L || palette.size <= 1 -> 1f
            vinylMode -> ((elapsed - blending) / 720f).coerceIn(0f, 1f)
            else -> handoff(elapsed - blending, ticks)
        }
        if (advancing) {
            if (progress < 1f && !vinylMode && !lean && Build.VERSION.SDK_INT >= 16) {
                ticks++
                postInvalidateOnAnimation()
            } else {
                main.postDelayed(nextFrame, nextFrameDelay(lean, last - previousChoice, atmosphere, progress < 1f, vinylMode))
            }
        }
        val t = if (motion) elapsed*.001f else 0f
        canvas.save()
        canvas.scale(width/1920f,height/1080f)
        if (texture == null) {
            if (!sample && progress >= 1f) fadingLight = null
            vinylArt?.draw(canvas, palette[(progress*palette.lastIndex).roundToInt()], clock, t,
                width * 9f / (height.coerceAtLeast(1)*16f), atmosphere, if (motion) elapsed else 0L, albumPrint,
                light, fadingLight, progress)
            canvas.restore()
            return
        }
        val x = 36f*sin(t*.25f)
        val y = 27f*cos(t*.325f)
        canvas.save()
        canvas.rotate(1.45f*sin(t*.18f),960f,540f)
        canvas.scale(1f+.018f*sin(t*.29f),1.01f+.026f*sin(t*.32f),960f,540f)
        dst.set(-64f+x,-62f+y,1984f+x,1142f+y)
        pen.colorFilter = palette[(progress*palette.lastIndex).roundToInt()]
        pen.alpha = 255
        canvas.drawBitmap(texture,null,dst,pen)
        pen.colorFilter = null
        canvas.restore()
        atmosphere?.draw(canvas, if (motion) elapsed else 0L)
        if (progress < 1f) previous?.let { drawIcons(canvas,it,t,1f-progress) } else if (!sample) previous = null
        current?.let { drawIcons(canvas,it,t,progress) }
        canvas.restore()
    }

    private fun drawIcons(canvas: Canvas, icon: Badge, t: Float, opacity: Float) {
        for (i in floats.lastIndex downTo 0) {
            if (lean && i > 5) continue
            val slot = floats[i]
            val anchor = anchorFor(clock, i)
            val phase = t*(.372f+i*.014f)+slot[5]
            val half = anchor[2]*(if (icon.shape == 0) 1.2f else 1f)*
                (if (i < 2) .5f else .625f)*(1f+.023f*sin(phase*.71f))
            canvas.save()
            canvas.translate(anchor[0]+15f*sin(phase*.77f),anchor[1]+17f*cos(phase)+(1-opacity)*21f)
            // Convert the viewport's non-uniform stretch to a uniform scale before rotation.
            // The backdrop still fills the panel, while circles remain circular on a 4:3 TV.
            if (width > 0 && height > 0 && width*9 != height*16) {
                val ratio = width*9f/(height*16f)
                canvas.scale(minOf(1f,1f/ratio),minOf(1f,ratio))
            }
            canvas.rotate(slot[3]+3.6f*sin(phase*.62f))
            pen.alpha = (slot[4]*opacity*255).toInt()
            val bitmap = when (i) { 0 -> icon.face; 1 -> icon.secondary; else -> icon.distant }
            val extent = if (i == 1) half * secondaryScale(bitmap) else half
            // Keep circular badges round and banners at 16:9, including their blurred copies.
            val extentY = if (i == 1) extent*bitmap.height/bitmap.width
                else half*icon.face.height/icon.face.width
            dst.set(-extent,-extentY,extent,extentY)
            canvas.drawBitmap(bitmap,null,dst,pen)
            canvas.restore()
        }
    }
}
