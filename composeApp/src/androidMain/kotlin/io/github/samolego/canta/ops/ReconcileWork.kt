package io.github.samolego.canta.ops

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch

/** Tracks each running reconciliation job by id: Android can stop and restart one, and the delayed job that
 * older releases scheduled can still run once beside it after an update. */
internal class ReconcileWork(private val scope: CoroutineScope) {
    // Accessed on the service's Main dispatcher, including completion callbacks.
    private val jobs = mutableMapOf<Int, Job>()
    fun start(id: Int, execute: suspend () -> Unit, finished: () -> Unit) {
        stop(id)
        lateinit var job: Job
        job = scope.launch(start = CoroutineStart.LAZY) {
            try { execute() }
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
}
