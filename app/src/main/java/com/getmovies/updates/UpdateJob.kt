package com.getmovies.updates

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import kotlin.concurrent.thread

/** Android wakes this up from time to time to look for new updates. */
class UpdateJob : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        thread {
            try {
                Refresher.run(applicationContext, true)
            } catch (_: Exception) {
                // The next scheduled check tries again.
            } finally {
                jobFinished(params, false)
            }
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean = false

    companion object {
        private const val ID = 71

        fun schedule(c: Context, replace: Boolean = false) {
            val scheduler = c.getSystemService(JobScheduler::class.java) ?: return
            if (!Prefs.notifications(c)) {
                scheduler.cancel(ID)
                return
            }
            if (!replace && scheduler.getPendingJob(ID) != null) return
            val job = JobInfo.Builder(ID, ComponentName(c, UpdateJob::class.java))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setPeriodic(Prefs.interval(c) * 60_000L)
                .setPersisted(true)
                .build()
            scheduler.schedule(job)
        }
    }
}
