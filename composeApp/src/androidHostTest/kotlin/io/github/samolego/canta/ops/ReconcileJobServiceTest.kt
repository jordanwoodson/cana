package io.github.samolego.canta.ops

import android.app.job.JobScheduler
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Cana does not start at boot. Interrupted history records, the usage-access self-grant and pending
 * package recoveries are settled by this job, which [CanaServices.onAppStart] (MainActivity.onCreate),
 * Shizuku's binder and a late installer result schedule.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ReconcileJobServiceTest {
    @Test fun appStartSchedulesOneReconciliationThatNeedsNoBootPermission() {
        val context = RuntimeEnvironment.getApplication()
        val scheduler = context.getSystemService(JobScheduler::class.java)
        ReconcileJobService.schedule(context)
        // Shizuku's sticky binder arrives during the same start and asks again.
        ReconcileJobService.schedule(context)
        val job = scheduler.allPendingJobs.single()
        assertEquals(ReconcileJobService.JOB_ID, job.id)
        assertEquals(ReconcileJobService::class.java.name, job.service.className)
        // A persisted job needs the boot permission, which Cana no longer holds: scheduling one would throw.
        assertFalse(job.isPersisted)
    }
}
