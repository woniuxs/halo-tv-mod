package app.orchard.tv

import android.os.Handler

/** Only the request made by Back or "Start now". Leave the idle timer and parental locks alone. */
internal class PendingSaverStart(private val handler: Handler, private val start: () -> Unit) : Runnable {
    private var pending = false

    fun schedule() {
        cancel()
        pending = handler.postDelayed(this, 150L)
    }

    fun cancel() {
        if (!pending) return
        pending = false
        handler.removeCallbacks(this)
    }

    override fun run() {
        if (!pending) return
        pending = false
        start()
    }
}
