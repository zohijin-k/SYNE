package ai.syne.app.engine

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job

/** A stopped output owns its track until release, even when WRITE_BLOCKING stalls. */
internal class PlaybackQueue(private val onFailure: (Exception) -> Unit) {
    private class Session(val play: (() -> Boolean) -> Unit) {
        @Volatile var stopping = false
        val done = CompletableDeferred<Unit>()
    }

    private var active: Session? = null
    private var pending: Session? = null

    @Synchronized
    fun start(play: (() -> Boolean) -> Unit): Job {
        val current = active
        if (current != null && !current.stopping) return current.done
        pending?.let { return it.done }
        val next = Session(play)
        if (current == null) {
            active = next
            Thread({ drain(next) }, "SYNE-audio").start()
        } else {
            pending = next
        }
        return next.done
    }

    fun stop() {
        val cancelled = synchronized(this) {
            active?.stopping = true
            pending.also { pending = null }
        }
        cancelled?.done?.complete(Unit)
    }

    private fun drain(session: Session) {
        var current = session
        while (true) {
            val run = current
            val next: Session?
            try {
                if (!run.stopping) run.play { run.stopping }
            } catch (e: Exception) {
                onFailure(e)
            } finally {
                next = synchronized(this) {
                    active = pending
                    pending = null
                    active
                }
                run.done.complete(Unit)
            }
            current = next ?: return
        }
    }
}
