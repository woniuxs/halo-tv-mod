package app.orchard.tv.ui.home

internal enum class PosterRead { Reuse, Software, System }

/** Android's retriever may open another hardware decoder, even for a single frame. */
internal fun aerialPosterRead(
    behindApp: Boolean, lowMemory: Boolean, usablePicture: Boolean, systemAllowed: Boolean,
): PosterRead = when {
    behindApp && (lowMemory || usablePicture) -> PosterRead.Reuse
    behindApp || !systemAllowed -> PosterRead.Software
    else -> PosterRead.System
}
