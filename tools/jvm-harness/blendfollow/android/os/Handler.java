package android.os;

import java.util.ArrayList;
import java.util.List;

/** Stand-in: what is posted runs when the test's clock gets there. */
public class Handler {
    private static final List<Object[]> QUEUE = new ArrayList<>();   // {when, Runnable}

    public Handler(Looper looper) {}

    public final boolean post(Runnable r) { return postDelayed(r, 0); }

    public final boolean postDelayed(Runnable r, long ms) {
        synchronized (QUEUE) { return QUEUE.add(new Object[]{SystemClock.now + Math.max(0, ms), r}); }
    }

    public final void removeCallbacks(Runnable r) {
        synchronized (QUEUE) { QUEUE.removeIf(q -> q[1] == r); }
    }

    /** Runs what is due; how many. */
    public static int runDue() {
        List<Object[]> due = new ArrayList<>();
        synchronized (QUEUE) {
            for (Object[] q : QUEUE) if ((Long) q[0] <= SystemClock.now) due.add(q);
            QUEUE.removeAll(due);
        }
        for (Object[] q : due) ((Runnable) q[1]).run();
        return due.size();
    }
}
