package cc.joycreator.portal;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.PersistableBundle;

/**
 * Comes back by itself for a transfer that was left unfinished: Android runs this when there is a network, also
 * after the app was closed. It starts the engine, which carries on where it stopped, watches for a while, and if
 * nothing moved asks to be run again later ({@link PortalUnfinished#delayMs}). No new permission: a restart of the
 * phone forgets the request until Joy Creator is next opened.
 */
public final class PortalReturnJob extends JobService {

    private static final int ID = 7720;
    private static final String ATTEMPT = "attempt";
    /** Long enough to find the other device, also through a relay. */
    private static final long QUIET_MS = 60_000;
    /** Android ends a job at about ten minutes. */
    private static final long LONGEST_MS = 9 * 60_000;
    private static final long LOOK_MS = 2_000;

    private final Handler main = new Handler(Looper.getMainLooper());
    private PortalHub hub;
    private JobParameters params;
    private long started;
    private long movedAt;
    private boolean moved;
    private final Runnable look = this::look;

    /** Ask to be run, unless that is already asked. */
    static void ensure(Context c) {
        JobScheduler jobs = (JobScheduler) c.getSystemService(Context.JOB_SCHEDULER_SERVICE);
        if (jobs != null && jobs.getPendingJob(ID) == null) schedule(c, 0);
    }

    private static void schedule(Context c, int attempt) {
        JobScheduler jobs = (JobScheduler) c.getSystemService(Context.JOB_SCHEDULER_SERVICE);
        if (jobs == null) return;
        PersistableBundle extras = new PersistableBundle();
        extras.putInt(ATTEMPT, attempt);
        jobs.schedule(new JobInfo.Builder(ID, new ComponentName(c, PortalReturnJob.class))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setMinimumLatency(PortalUnfinished.delayMs(attempt))
                .setExtras(extras)
                .build());
    }

    @Override
    public boolean onStartJob(JobParameters p) {
        hub = PortalHub.of(this);
        if (!hub.unfinished().waiting(System.currentTimeMillis())) return false;
        params = p;
        started = movedAt = PortalHub.now();
        moved = false;
        hub.acquire();
        new Thread(() -> hub.engine.command("{\"cmd\":\"devices\",\"args\":{}}"), "portal-return").start();
        main.postDelayed(look, LOOK_MS);
        return true;
    }

    private void look() {
        long now = PortalHub.now();
        if (hub.jobs.moving()) {
            movedAt = now;
            moved = true;
        }
        boolean left = hub.unfinished().waiting(System.currentTimeMillis());
        if (left && now - movedAt < QUIET_MS && now - started < LONGEST_MS) {
            main.postDelayed(look, LOOK_MS);
            return;
        }
        JobParameters done = params;
        end();
        jobFinished(done, false);
        // Scheduling the same number replaces this finished run, so it comes after jobFinished.
        if (left) schedule(this, moved ? 0 : done.getExtras().getInt(ATTEMPT) + 1);
    }

    private void end() {
        main.removeCallbacks(look);
        if (params != null) {
            params = null;
            hub.release();
        }
    }

    @Override
    public boolean onStopJob(JobParameters p) {
        end();
        return true;                            // the network went, or Android wants the time back: try again
    }

    @Override
    public void onDestroy() {
        end();
        super.onDestroy();
    }
}
