package app.orchard.tv.ui.components

import android.content.Context
import android.view.SurfaceView
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.widget.FrameLayout

/** A stable surface parent for the wallpaper and screensaver on the system compositor. */
class FilmSlot(context: Context) : FrameLayout(context) {
    val surface = SurfaceView(context)
    init { addView(surface, LayoutParams(MATCH_PARENT, MATCH_PARENT)) }
}
