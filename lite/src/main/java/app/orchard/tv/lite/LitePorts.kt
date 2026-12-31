package app.orchard.tv.lite

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Build
import android.text.TextPaint
import android.text.TextUtils

/** Pin a stable hardware ID. A saved value can never supply a component, URI or Intent. */
internal data class LitePort(val key: String, val name: String, val intent: Intent)

internal object LitePorts {
    fun pinned(context: Context): Set<String> =
        context.getSharedPreferences("port_shortcuts", 0).getStringSet("ids", null)?.toSet().orEmpty()

    fun save(context: Context, keys: Set<String>) {
        context.getSharedPreferences("port_shortcuts", 0).edit().putStringSet("ids", keys.toSet()).apply()
    }

    fun read(context: Context): List<LitePort> = runCatching {
        if (Build.VERSION.SDK_INT >= 21) FrameworkInputs.read(context)
        else SystemIntents.xiaomiInputs(context).mapNotNull { (label, intent) ->
            if (!TclMs901Sources.isPortIntent(intent) && safeRoute(context, intent, false) == null) return@mapNotNull null
            val id = TclMs901Sources.portName(intent)?.let { "tcl:$it" }
                ?: "mi:" + if (intent.hasExtra("input")) intent.getIntExtra("input", -1).toString() else "dtmb"
            LitePort(SOURCE_KEY_PREFIX + id, label, intent)
        }
    }.getOrDefault(emptyList()).distinctBy { it.key } + listOfNotNull(usb(context))

    fun usb(context: Context): LitePort? {
        val target = TvUtilities.storage(context) ?: return null
        val label = if (target.settingsOnly) context.getString(R.string.usb_storage_settings) else "USB"
        val status = if (TvUtilities.mounted(context)) " · " + context.getString(R.string.input_connected) else ""
        return LitePort(SOURCE_KEY_PREFIX + "usb", label + status, target.intent)
    }

    /** Never send a saved input to a general content viewer or to an Android chooser. */
    internal fun safeRoute(context: Context, route: Intent, requireTv: Boolean): Intent? {
        val result = context.packageManager.resolveActivity(route, PackageManager.MATCH_DEFAULT_ONLY or
            PackageManager.GET_RESOLVED_FILTER) ?: return null
        val activity = result.activityInfo ?: return null
        val app = activity.applicationInfo ?: return null
        if (!activity.exported || !activity.enabled || !app.enabled ||
            (app.flags and (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)) == 0 ||
            activity.permission?.let { context.checkCallingOrSelfPermission(it) != PackageManager.PERMISSION_GRANTED } == true) return null
        if (requireTv) {
            val filter = result.filter ?: return null
            val tv = "android.media.tv"
            if (route.data?.authority != tv || (0 until filter.countDataAuthorities()).none {
                    filter.getDataAuthority(it).host == tv
                }) return null
        }
        return Intent(route).setComponent(ComponentName(activity.packageName, activity.name))
    }

    @android.annotation.TargetApi(21)
    private object FrameworkInputs {
        fun read(context: Context): List<LitePort> {
            val manager = context.getSystemService(Context.TV_INPUT_SERVICE) as? android.media.tv.TvInputManager ?: return emptyList()
            val inputs = manager.tvInputList
            return inputs.mapNotNull { info ->
                runCatching {
                    if (info.parentId != null || !info.isPassthroughInput ||
                        (Build.VERSION.SDK_INT >= 24 && info.isHidden(context))) return@runCatching null
                    val cec = inputs.firstOrNull { it.parentId == info.id && it.isPassthroughInput }
                    val physical = TclPassthrough.route(info.id, info.type == android.media.tv.TvInputInfo.TYPE_HDMI, Build.VERSION.SDK_INT)
                    val target = if (physical == null) cec?.id ?: info.id else info.id
                    val uri = android.media.tv.TvContract.buildChannelUriForPassthroughInput(target)
                    val route = (physical?.let { safeRoute(context, it, true) }
                        ?: safeRoute(context, Intent(Intent.ACTION_VIEW, uri), true)
                        ?: return@runCatching null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    val custom = if (Build.VERSION.SDK_INT >= 24) info.loadCustomLabel(context) else null
                    val label = custom?.toString()?.takeIf { it.isNotBlank() }
                        ?: info.loadLabel(context)?.toString()?.takeIf { it.isNotBlank() } ?: return@runCatching null
                    LitePort(SOURCE_KEY_PREFIX + "tv:" + info.id, label, route)
                }.getOrNull()
            }
        }
    }

    fun tile(res: android.content.res.Resources, key: String, name: String): AppEntry {
        val w = AppCatalog.faceW.coerceAtLeast(2)
        val h = AppCatalog.faceH.coerceAtLeast(2)
        val custom = CustomIcons.load(key)
        val art = if (custom == null) drawLabel(res, w, h, name) else
            TileFactory.fromBanner(android.graphics.drawable.BitmapDrawable(android.content.res.Resources.getSystem(), custom))
        val tile = Shapes.face(art, w, h, Ui.px(HomeView.CORNER * HomeView.FOCUS_SCALE), Ui.px(.5f * HomeView.FOCUS_SCALE))
        if (tile !== art) art.recycle()
        return AppEntry(key, name, ComponentName("input", key), false, false, tile)
    }

    private fun drawLabel(res: android.content.res.Resources, w: Int, h: Int, name: String): Bitmap {
        val art = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(art)
        val ink = TextPaint(Paint.ANTI_ALIAS_FLAG)
        ink.shader = LinearGradient(0f, 0f, w.toFloat(), h.toFloat(), 0xff4877a9.toInt(), 0xff1c2844.toInt(), Shader.TileMode.CLAMP)
        canvas.drawPaint(ink)
        ink.shader = null
        ink.color = Color.WHITE
        val size = h * .42f
        canvas.save()
        canvas.translate((w - size) / 2, h * .12f)
        Glyphs.draw(res, canvas, Glyph.Input.icon, size, ink.color)
        canvas.restore()
        ink.textAlign = Paint.Align.CENTER
        ink.typeface = Typeface.DEFAULT_BOLD
        ink.textSize = h * .215f
        canvas.drawText(TextUtils.ellipsize(name, ink, w * .85f, TextUtils.TruncateAt.END).toString(), w / 2f, h * .81f, ink)
        return art
    }
}
