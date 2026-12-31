package app.orchard.tv.ui.wallpaper

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** A visible card and its poster may request the same URL. Keep no images or completed requests here. */
internal class ThumbnailRequests {
    private class Request {
        val mutex = Mutex()
        var users = 0
    }
    private val requests = mutableMapOf<String, Request>()

    suspend fun <T : Any> get(key: String, cached: () -> T?, publish: (T) -> T?, load: suspend () -> T?): T? {
        cached()?.let { return it }
        val request = synchronized(requests) { requests.getOrPut(key) { Request() }.also { it.users++ } }
        try {
            // Recheck under the per-URL lock. If the first view leaves, the next
            // visible view can finish loading with its own cancellation handler.
            return request.mutex.withLock { cached() ?: load()?.let(publish) }
        } finally {
            synchronized(requests) { if (--request.users == 0) requests.remove(key) }
        }
    }
}
