package io.github.samolego.canta.ops

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

/** Tracks each running reconciliation job by id: Android can stop and restart one, and the delayed job that
 * older releases scheduled can still run once beside it after an update. */
internal class ReconcileWork(private val scope: CoroutineScope, private val again: AtomicBoolean = requested) {
    // Accessed on the service's Main dispatcher, including completion callbacks.
    private val jobs = mutableMapOf<Int, Job>()
    fun start(id: Int, execute: suspend () -> Unit, finished: () -> Unit) {
        stop(id)
        lateinit var job: Job
        job = scope.launch(start = CoroutineStart.LAZY) {
            // A request that arrives while a pass runs (a late installer result, say) gets one more pass.
            try { do { again.set(false); execute() } while (again.get()) }
            finally {
                if (jobs[id] === job) {
                    jobs.remove(id)
                    if (!job.isCancelled) finished()
                }
            }
        }
        jobs[id] = job
        job.start()
    }
    fun stop(id: Int) { jobs.remove(id)?.cancel() }

    companion object {
        /** Set when reconciliation is requested while a job is already scheduled or running. */
        val requested = AtomicBoolean(false)
    }
}
