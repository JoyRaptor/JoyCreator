package cc.joycreator.portal;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * What is moving, and so whether the phone must be kept awake for Portal. No Android here, so the rules are tested
 * on the PC. A job that only waits for the other device counts for a minute, not for ever.
 */
final class PortalJobs {

    static final long WAIT_GRACE_MS = 60_000;
    static final long FETCH_HELD_MS = 30 * 60_000;
    private static final int KEPT = 30;

    static final class Job {
        final String id;
        String name = "";
        String state = "";
        String dir = "out";
        long done;
        long total;
        private long waitingSince;

        private Job(String id) {
            this.id = id;
        }

        boolean over() {
            return "done".equals(state) || "failed".equals(state);
        }
    }

    /** One line for the notification. {@code percent} is -1 while the size is not known. */
    static final class Summary {
        final int count;
        final String name;
        final int percent;
        final boolean waiting;

        private Summary(int count, String name, int percent, boolean waiting) {
            this.count = count;
            this.name = name;
            this.percent = percent;
            this.waiting = waiting;
        }
    }

    private final Map<String, Job> jobs = new LinkedHashMap<>();

    synchronized void put(String id, String name, long done, long total, String state, String dir, long now) {
        Job j = jobs.get(id);
        if (j == null) {
            j = new Job(id);
            jobs.put(id, j);
        }
        if (!"waiting".equals(j.state) && "waiting".equals(state)) j.waitingSince = now;
        if (name != null && !name.isEmpty()) j.name = name;
        j.done = done;
        j.total = total;
        j.state = state;
        j.dir = dir;
        for (Iterator<Job> i = jobs.values().iterator(); jobs.size() > KEPT && i.hasNext(); ) {
            if (i.next().over()) i.remove();
        }
    }

    synchronized void remove(String id) {
        jobs.remove(id);
    }

    private static boolean active(Job j, long now) {
        return "moving".equals(j.state) || "waiting".equals(j.state) && now - j.waitingSince < WAIT_GRACE_MS;
    }

    synchronized List<String> active(long now) {
        List<String> out = new ArrayList<>();
        for (Job j : jobs.values()) if (active(j, now)) out.add(j.id);
        return out;
    }

    synchronized boolean busy(long now) {
        return !active(now).isEmpty();
    }

    /**
     * Something coming in waits for the other device. The engine goes on with a cut fetch by itself, but not after it
     * was stopped, so it is kept for half an hour.
     */
    synchronized boolean fetchWaiting(long now) {
        for (Job j : jobs.values()) {
            if ("in".equals(j.dir) && "waiting".equals(j.state) && now - j.waitingSince < FETCH_HELD_MS) return true;
        }
        return false;
    }

    synchronized boolean moving() {
        for (Job j : jobs.values()) if ("moving".equals(j.state)) return true;
        return false;
    }

    /** While true, files in the inbox may still be being written. */
    synchronized boolean receiving() {
        for (Job j : jobs.values()) if ("in".equals(j.dir) && "moving".equals(j.state)) return true;
        return false;
    }

    synchronized Summary summary(long now) {
        int count = 0;
        long done = 0, total = 0;
        String name = "";
        boolean waiting = true;
        for (Job j : jobs.values()) {
            if (!active(j, now)) continue;
            count++;
            done += j.done;
            total += j.total;
            name = j.name;
            if ("moving".equals(j.state)) waiting = false;
        }
        int percent = total > 0 ? (int) Math.min(100, done * 100 / total) : -1;
        return new Summary(count, name, percent, count > 0 && waiting);
    }

    /** For a page that opens in the middle of things: the same shape as the {@code job} event. */
    synchronized JSONArray json() {
        JSONArray out = new JSONArray();
        for (Job j : jobs.values()) {
            try {
                out.put(new JSONObject().put("job", j.id).put("name", j.name).put("done", j.done)
                        .put("total", j.total).put("state", j.state).put("dir", j.dir));
            } catch (JSONException e) {
                throw new IllegalStateException(e);
            }
        }
        return out;
    }
}
