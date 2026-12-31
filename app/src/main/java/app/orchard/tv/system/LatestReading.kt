package app.orchard.tv.system

/** Main-thread handoff. Capture before a probe, publish on main after it returns.
 * A newer read or direct user action always takes priority over a slow older read. */
internal class LatestReading<T>(private val publish: (T) -> Unit) {
    private var generation = 0L
    fun start(): (T) -> Unit {
        val token = ++generation
        return { result -> if (token == generation) publish(result) }
    }
    fun update(result: T) {
        generation++
        publish(result)
    }
}
