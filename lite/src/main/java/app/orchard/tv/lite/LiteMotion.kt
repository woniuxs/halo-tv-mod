package app.orchard.tv.lite

import android.content.Context
import android.os.Build
import android.provider.Settings
import android.view.View

@Suppress("DEPRECATION")
internal fun liteMotion(context: Context): TvMotion {
    val scale = runCatching {
        if (Build.VERSION.SDK_INT >= 17)
            Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        else Settings.System.getFloat(context.contentResolver, "animator_duration_scale", 1f)
    }.getOrDefault(1f)
    return if (scale == 0f) TvMotion.Off else TvMotion.Light
}

internal fun View.enterPanel(side: Boolean = false, page: Boolean = false, fromAlpha: Float = 0f) {
    addOnLayoutChangeListener(object : View.OnLayoutChangeListener {
        override fun onLayoutChange(view: View, l: Int, t: Int, r: Int, b: Int,
                                    oldL: Int, oldT: Int, oldR: Int, oldB: Int) {
            removeOnLayoutChangeListener(this)
            beginEntrance(side, page, fromAlpha)
        }
    })
}

private fun View.beginEntrance(side: Boolean, page: Boolean, fromAlpha: Float) {
    if (windowToken == null || ResourceBudget.current.staticGlass(isHardwareAccelerated)) return
    val motion = liteMotion(context)
    if (motion == TvMotion.Off) return
    if (side) {
        if (fromAlpha >= 1f) return
        translationX = width * .018f * (1f - fromAlpha)
        alpha = fromAlpha
    }
    else if (page) translationY = height / 34f
    else { scaleX = .964f; scaleY = .964f }
    val anim = animate().setDuration((if (side) TvMotion.Natural.openControls else if (page) TvMotion.Natural.category else TvMotion.Natural.release).toLong())
        .setInterpolator(android.view.animation.DecelerateInterpolator(1.6f))
    if (side) anim.translationX(0f).alpha(1f)
    else if (page) anim.translationY(0f)
    else anim.scaleX(1f).scaleY(1f)
    anim.start()
}
