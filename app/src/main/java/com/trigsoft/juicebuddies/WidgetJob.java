package com.trigsoft.juicebuddies;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;

/** Refreshes the home screen widget every 15 minutes, the shortest time Android allows. Runs only while there is one. */
public final class WidgetJob extends JobService {
    private static final int ID = 1;
    private static final long PERIOD_MILLIS = 15 * 60_000;

    static void schedule(Context context) {
        JobScheduler scheduler = context.getSystemService(JobScheduler.class);
        if (scheduler.getPendingJob(ID) != null) return;
        scheduler.schedule(new JobInfo.Builder(ID, new ComponentName(context, WidgetJob.class))
                .setPeriodic(PERIOD_MILLIS).build());
    }

    static void cancel(Context context) {
        context.getSystemService(JobScheduler.class).cancel(ID);
    }

    @Override
    public boolean onStartJob(JobParameters params) {
        BuddyWidget.refresh(this);
        return false;
    }

    @Override
    public boolean onStopJob(JobParameters params) {
        return false;
    }
}
