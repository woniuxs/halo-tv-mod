package app.orchard.tv.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.imageResource
import app.orchard.tv.R
import java.lang.ref.WeakReference

// One immutable nodpi resource, accessed on the UI thread. Never retain a user's wallpaper
// or a Context here. Closing the last card lets Android reclaim the preview immediately.
private var fallback = WeakReference<ImageBitmap>(null)

@Composable
internal fun settingsFallbackArtwork(): ImageBitmap {
    val resources = LocalContext.current.resources
    return remember(resources) {
        fallback.get() ?: ImageBitmap.imageResource(resources, R.drawable.halo_control_wallpaper)
            .also { fallback = WeakReference(it) }
    }
}
