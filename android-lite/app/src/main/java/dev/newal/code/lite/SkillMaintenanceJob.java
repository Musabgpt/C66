package dev.newal.code.lite;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import java.io.IOException;
import java.util.concurrent.TimeUnit;

/** A short, system-scheduled check independent of the chat process and foreground service. */
public final class SkillMaintenanceJob extends JobService {
    private static final int JOB_ID = 6641;
    private static final String TAG = "MusabSkillJob";
    private final Handler main = new Handler(Looper.getMainLooper());
    private Run active;

    static void schedule(Context context) {
        try {
            JobScheduler jobs = context.getSystemService(JobScheduler.class);
            if (jobs == null || jobs.getPendingJob(JOB_ID) != null) return;
            JobInfo job = new JobInfo.Builder(JOB_ID, new ComponentName(context, SkillMaintenanceJob.class))
                    .setPeriodic(TimeUnit.HOURS.toMillis(24), TimeUnit.HOURS.toMillis(3))
                    .setPersisted(true)
                    .setRequiresBatteryNotLow(true)
                    .setRequiresStorageNotLow(true)
                    .build();
            if (jobs.schedule(job) != JobScheduler.RESULT_SUCCESS) {
                Log.w(TAG, "Daily skill check could not be scheduled");
            }
        } catch (RuntimeException e) {
            Log.w(TAG, "Android deferred scheduling the daily skill check", e);
        }
    }

    @Override public boolean onStartJob(JobParameters params) {
        if (active != null) active.cancel();
        active = new Run(params);
        new Thread(active, "skill-check").start();
        return true;
    }

    @Override public boolean onStopJob(JobParameters params) {
        if (active != null) {
            active.cancel();
            active = null;
        }
        return true;
    }

    private final class Run implements Runnable {
        private final JobParameters params;
        private volatile Process child;
        private volatile boolean stopped;

        Run(JobParameters params) {
            this.params = params;
        }

        void cancel() {
            stopped = true;
            Process running = child;
            if (running != null) running.destroyForcibly();
        }

        @Override public void run() {
            boolean success = false;
            try {
                android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);
                synchronized (AgentService.class) {
                    if (stopped) return;
                    Setup setup = new Setup(getApplicationContext());
                    setup.prepare();
                    if (stopped) return;
                    child = setup.startMaintenance();
                }
                if (stopped) return;
                success = child.waitFor(45, TimeUnit.SECONDS) && child.exitValue() == 0;
                if (!stopped) Log.i(TAG, success ? "Background skill check completed" : "Background skill check failed");
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } catch (IOException | RuntimeException e) {
                Log.w(TAG, "Background skill check unavailable", e);
            } finally {
                if (child != null && child.isAlive()) child.destroyForcibly();
                boolean retry = !success;
                main.post(() -> {
                    if (active != this) return;
                    active = null;
                    jobFinished(params, retry);
                });
            }
        }
    }
}
