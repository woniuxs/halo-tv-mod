package app.orchard.tv.ui.home

internal const val FLIP_CLOCK_DIGIT_WEIGHT = 800
internal const val FLIP_CLOCK_DIGIT_VERTICAL_STRETCH = 1.07f

/** Fit one visible height to the digit whose shape needs the most space. */
internal fun fittedFlipDigitHeight(
    cardWidth: Float,
    cardHeight: Float,
    shortestInkHeightPerEm: Float,
    widestInkAspect: Float,
): Float = minOf(
    cardHeight * 1.32f * shortestInkHeightPerEm,
    cardWidth * 0.98f * FLIP_CLOCK_DIGIT_VERTICAL_STRETCH / widestInkAspect,
    cardHeight * 0.98f,
)
