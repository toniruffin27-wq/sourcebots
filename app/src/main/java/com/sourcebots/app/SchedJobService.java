package com.sourcebots.app;

import android.app.job.JobParameters;
import android.app.job.JobService;

/** v0.7: runs one scheduled bot job off the main thread (a slow brain can take a minute or more). */
public class SchedJobService extends JobService {
    @Override
    public boolean onStartJob(final JobParameters p) {
        final String id = p.getExtras().getString("id");
        Sched.RUN.execute(() -> {
            try { if (id != null) Sched.runJob(getApplicationContext(), id, false); }
            catch (Throwable ignored) {}
            jobFinished(p, false);
        });
        return true;
    }

    @Override public boolean onStopJob(JobParameters p) { return false; }
}
