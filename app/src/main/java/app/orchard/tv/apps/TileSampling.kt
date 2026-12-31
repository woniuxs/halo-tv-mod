package app.orchard.tv.apps

import android.graphics.Bitmap

/** Bilinear filtering alone skips most pixels when drawing a tiny folder tile or a rotated badge.
 * Halve on the artwork worker until one final filtered draw is sufficient. The source is borrowed. */
internal fun prefilterTile(source: Bitmap, targetWidth: Int): Bitmap {
    var image = source
    val target = targetWidth.coerceAtLeast(1)
    while (image.width >= 2 * target && image.height > 1) {
        val next = Bitmap.createScaledBitmap(image, image.width / 2, image.height / 2, true)
        if (image !== source) image.recycle()
        image = next
    }
    return image
}
