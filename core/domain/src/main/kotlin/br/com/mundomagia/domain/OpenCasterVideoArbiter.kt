package br.com.mundomagia.domain

/** One optional video surface at a time. Audio, gestures and grants remain owned elsewhere.
 * All calls must be made by the same presentation thread. A revocation callback must
 * synchronously stop its renderer or throw. A failure blocks replacement, never overlaps.
 */
class OpenCasterVideoArbiter {
    enum class Priority { PREVIEW, DUEL, SPELL }
    class Lease internal constructor(val priority: Priority)
    private data class Active(val lease: Lease, val stop: () -> Unit)
    private val owner = Thread.currentThread()
    private var active: Active? = null
    private var transitioning = false

    private fun checkThread() = check(Thread.currentThread() === owner)
    fun acquire(priority: Priority, stop: () -> Unit): Lease? {
        checkThread()
        if (transitioning) return null
        val previous = active
        if (previous != null) {
            if (priority <= previous.lease.priority) return null
            transitioning = true
            try {
                previous.stop()
            } catch (_: Exception) {
                return null
            } finally { transitioning = false }
        }
        return Lease(priority).also { active = Active(it, stop) }
    }
    fun current(lease: Lease?): Boolean {
        checkThread()
        return lease != null && active?.lease === lease && !transitioning
    }
    /** Release only after the renderer has actually been stopped. Stale callbacks are harmless. */
    fun release(lease: Lease?) {
        checkThread()
        if (lease != null && active?.lease === lease) active = null
    }
}
