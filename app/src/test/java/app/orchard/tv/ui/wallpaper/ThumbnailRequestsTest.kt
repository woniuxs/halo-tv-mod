package app.orchard.tv.ui.wallpaper

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class ThumbnailRequestsTest {
    @Test fun identicalRequestsSharePixelsWhileDifferentUrlsProceed() = runBlocking {
        val requests = ThumbnailRequests()
        val cache = mutableMapOf<String, Any>()
        val ready = CompletableDeferred<Unit>()
        var loads = 0
        fun fetch(url: String) = async {
            requests.get(url, { cache[url] }, { cache[url] = it; it }) {
                loads++
                if (url == "one") ready.await()
                Any()
            }
        }
        val card = fetch("one")
        val poster = fetch("one")
        val second = fetch("two")
        second.await()
        ready.complete(Unit)
        assertSame(card.await(), poster.await())
        assertEquals(2, loads)
    }

    @Test fun cancelledCardDoesNotPoisonPosterOrRetry() = runBlocking {
        val requests = ThumbnailRequests()
        val card = async { requests.get<String>("one", { null }, { it }) { awaitCancellation() } }
        yield()
        val poster = async { requests.get("one", { null }, { it }) { "ok" } }
        yield()
        card.cancelAndJoin()
        assertEquals("ok", poster.await())
        assertEquals("new", requests.get("one", { null }, { it }) { "new" })
    }
}
