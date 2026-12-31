package app.orchard.tv.system

import android.graphics.Bitmap
import app.orchard.tv.R
import app.orchard.tv.wallpaper.FamilyAlbum
import java.util.Calendar
import java.io.File
import kotlin.math.roundToInt

/** Scene selection and ordering shared by the TV, remote shortcut and phone picker. No player, network or independent location request. */
internal object Landscapes {
    const val FOLLOW = "auto"
    const val SEA = "land:sea"
    const val VINYL = "land:vinyl"
    const val BLOCKS = "land:blocks"
    const val DUO = "land:duo"
    const val LETTER = "land:letter"
    const val FIRE = "land:fire"
    const val WOOL = 8
    const val CAMP = 9
    fun quiet(id: String?) = id == LETTER || id == FIRE
    // Keep weather above the embroidery / fire even with a greeting and a long city name.
    // Both launchers use a 960 x 540 layout. The Dock still takes priority on multi-row homes.
    const val SCENE_TOP = 58f
    const val SCENE_FLOOR = 207f
    // The sheep starts at x=650 on the 960-wide canvas. Leave space for the left horn.
    const val LETTER_WEATHER_WIDTH = 310f
    const val WALL = 6
    const val PAWS = 7
    fun story(id: String?) = id == BLOCKS || id == DUO
    const val RECORD = 5
    const val NIGHT = 2
    const val SNOW = 3
    // Downloaded artwork is data, not plug-in code. A future official installer publishes
    // versioned JPGs in app-private storage before adding "slug-version|display title" to
    // this private index. Never scan user downloads or bind arbitrary paths from the phone.
    private data class Installed(val title: String, val file: File)
    private class Catalog(val installed: Map<String, Installed>) {
        val scenes = listOf(SEA, VINYL, BLOCKS, DUO, LETTER, FIRE) + installed.keys
        val full = listOf(MagicAppView.MOTION) + scenes
        val light = listOf(MagicAppView.STILL) + scenes
    }
    @Volatile private var catalog = Catalog(emptyMap())
    const val INDEX = "installed_scenes_v1"
    val scenes get() = catalog.scenes
    fun entries(lite: Boolean): List<String> = if (lite) catalog.light else catalog.full
    fun bindInstalled(files: File, entries: Set<String>) {
        val assets = linkedMapOf<String, Installed>()
        if (entries.isNotEmpty()) {
            val slug = Regex("[a-z0-9][a-z0-9_-]{0,63}")
            val folder = File(files, "official-scenes")
            for (entry in entries.sorted()) {
                val name = entry.substringBefore('|')
                val label = entry.substringAfter('|', "").trim()
                if (!slug.matches(name) || label.length !in 1..60 || label.any { it.isISOControl() }) continue
                assets["land:official:$name"] = Installed(label, File(folder, "$name.jpg"))
            }
        }
        catalog = Catalog(assets)
    }
    fun installedTitle(id: String): String? = catalog.installed[id]?.title
    fun installed(id: String): Boolean = id in catalog.installed

    /** Worker only. Validate even if a previous install was interrupted. */
    fun installedImage(id: String): File? {
        val file = catalog.installed[id]?.file ?: return null
        return runCatching {
            if (!file.isFile || file.canonicalFile != file.absoluteFile || file.length() !in 1L..8_388_608L) return null
            val info = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
            android.graphics.BitmapFactory.decodeFile(file.path, info)
            file.takeIf { info.outMimeType == "image/jpeg" && info.outWidth in 1..1920 && info.outHeight in 1..1080 }
        }.getOrNull()
    }

    fun title(id: String) = when (id) {
        SEA -> R.string.land_sea
        VINYL -> R.string.land_vinyl
        BLOCKS -> R.string.land_blocks
        DUO -> R.string.land_duo
        LETTER -> R.string.land_letter
        FIRE -> R.string.land_fire
        else -> R.string.magic_app_effect
    }
    fun next(id: String, lite: Boolean): String? {
        val options = entries(lite)
        val index = options.indexOf(id)
        if (id == FOLLOW) return options.first()
        if (index < 0) return if (id == MagicAppView.STILL) SEA else null
        // Follow App is a picker entry, not a downloadable scene or a weather renderer.
        return options.getOrNull(index+1) ?: FOLLOW
    }

    fun matches(id: String) = id == SEA || id == VINYL || story(id) || quiet(id) || installed(id)
    // Include the two synthetic picker entries as well as both Magic App modes.
    // This predicate must not change media selection, cache keys or rotation.
    fun weatherEligible(id: String) = id == FOLLOW || id == FamilyAlbum.ID || MagicAppView.matches(id) || matches(id)

    fun rain(kind: String?) = kind == "Rain" || kind == "Thunder"
    fun variant(id: String, kind: String?, now: Calendar = Calendar.getInstance()): Int {
        if (installed(id)) return NIGHT
        if (id == VINYL) return RECORD
        if (id == BLOCKS) return WALL
        if (id == DUO) return PAWS
        if (id == LETTER) return WOOL
        if (id == FIRE) return CAMP
        val hour = now.get(Calendar.HOUR_OF_DAY)
        return when {
            hour !in 5..18 || rain(kind) -> NIGHT
            kind == "Snow" -> SNOW
            hour < 9 -> 0
            hour >= 16 -> 1
            else -> 4
        }
    }

    // Limit only the baked scenery. Text, app artwork and personal photos retain their own budgets.
    fun size(w: Int, h: Int): Pair<Int, Int> {
        val scale = minOf(1.0, 1920.0 / maxOf(w,h), 1080.0 / minOf(w,h))
        return (w*scale).roundToInt().coerceAtLeast(1) to (h*scale).roundToInt().coerceAtLeast(1)
    }
    /** Position the brightest object outside the clock. All coordinates refer to a 1280x720 scene. */
    fun sunX(scene: Int, clock: Int): Int = when {
        clock == 2 -> 164
        scene == RECORD -> 594
        clock == 0 -> if (scene == 1) 875 else 852
        scene == 1 -> 814
        scene == NIGHT -> 864
        scene == SNOW -> 834
        else -> 722
    }
    fun sunY(scene: Int, clock: Int): Int = when {
        scene == 1 -> 269
        clock == 3 -> 240
        scene == NIGHT -> 197
        scene == SNOW -> 203
        else -> 216
    }

    /** Decode on the existing wallpaper worker. Only the final scaled bitmap survives the bake. */
    @Suppress("UseKtx") // Also compiled in the API 14 Lite target without AndroidX.
    fun still(ctx: android.content.Context, scene: Int, w: Int, h: Int, clock: Int): Bitmap? {
        val res = when (scene) {
            WOOL -> R.drawable.land_letter
            CAMP -> if (clock == 2) R.drawable.land_fire_center else R.drawable.land_fire
            else -> return null
        }
        val (width,height) = size(w,h)
        val opt = android.graphics.BitmapFactory.Options().apply {
            inScaled = false
            inJustDecodeBounds = true
        }
        android.graphics.BitmapFactory.decodeResource(ctx.resources,res,opt)
        while (opt.outWidth / (opt.inSampleSize.coerceAtLeast(1) * 2) >= width &&
            opt.outHeight / (opt.inSampleSize.coerceAtLeast(1) * 2) >= height) {
            opt.inSampleSize = opt.inSampleSize.coerceAtLeast(1) * 2
        }
        opt.inJustDecodeBounds = false
        val photo = android.graphics.BitmapFactory.decodeResource(ctx.resources,res,opt) ?: return null
        if (photo.width == width && photo.height == height) return photo
        val result = Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888)
        try {
            val canvas = android.graphics.Canvas(result)
            canvas.drawBitmap(photo,null,android.graphics.Rect(0,0,width,height),
                android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG))
        } finally { photo.recycle() }
        return result
    }

    fun picture(scene: Int, w: Int, h: Int, clock: Int = 0): Bitmap {
        val (width,height) = size(w,h)
        if (scene == RECORD) return VinylScene.preview(width, height, clock)
        return LandscapeCanvas.render(scene,width,height,clock)
    }
}
