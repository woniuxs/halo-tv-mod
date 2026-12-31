package app.orchard.tv.ui.wallpaper

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AerialNavigationTest {
    @Test fun rightExitFollowsBothColumnsAndHandlesAnIncompleteRow() {
        assertFalse(galleryRowEndsAt(0, 5, 2))
        assertTrue(galleryRowEndsAt(1, 5, 2))
        assertFalse(galleryRowEndsAt(2, 5, 2))
        assertTrue(galleryRowEndsAt(3, 5, 2))
        assertTrue(galleryRowEndsAt(4, 5, 2))
        assertFalse(galleryRowEndsAt(5, 5, 2))
        assertFalse(galleryRowEndsAt(-1, 5, 2))
    }

    @Test fun threeColumnGalleryExitsOnlyAtRealEdges() {
        assertFalse(galleryRowEndsAt(1, 5, 3))
        assertTrue(galleryRowEndsAt(2, 5, 3))
        assertFalse(galleryRowEndsAt(3, 5, 3))
        assertTrue(galleryRowEndsAt(4, 5, 3))
        assertFalse(galleryRowEndsAt(0, 0, 3))
        assertFalse(galleryRowEndsAt(0, 1, 0))
    }
}
