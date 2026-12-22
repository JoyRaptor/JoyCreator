package cc.joycreator.fleet;

import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.BatteryManager;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.FLog;
import com.fadcam.ui.capture.LensList;
import com.fadcam.ui.capture.LensRule;
import com.fadcam.ui.capture.LensRule.Lens;
import com.fadcam.ui.capture.Lenses;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * What a joined phone may ask of this one: {@link FleetHost.Camera} over the real camera. The calls come from the
 * server's threads; everything about the recorder happens on the main thread.
 */
final class FleetCamera implements FleetHost.Camera {

    private static final String TAG = "FleetCamera";

    private final Context app;
    private final PhoneCamera camera;
    private final FleetStore store;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService files = Executors.newSingleThreadExecutor();
    /** The take being filmed for another phone, or null. */
    @Nullable private volatile FleetStore.Mine now;

    FleetCamera(@NonNull Context c, @NonNull PhoneCamera camera) {
        app = c.getApplicationContext();
        this.camera = camera;
        store = FleetStore.of(app);
        // A take cut off by the app closing: which files were its own is no longer certain, and a recording the owner
        // made later must never be handed over by mistake. It stays in this phone's Library.
        List<FleetStore.Mine> all = store.mine();
        for (FleetStore.Mine m : all) m.done = true;
        store.saveMine(all);
    }

    @Override
    public String about() {
        JSONObject o = new JSONObject();
        FleetStore.put(o, "name", store.myName());
        FleetStore.put(o, "state", camera.filming() ? "filming" : now != null ? "finishing" : "ready");
        FleetStore.put(o, "allowed", camera.allowed());
        FleetStore.put(o, "dual", camera.dual());
        FleetStore.put(o, "battery", battery(app));
        com.fadcam.streaming.RemoteStreamManager m = com.fadcam.streaming.RemoteStreamManager.getInstance();
        FleetStore.put(o, "storage", Math.round(100 * (1f - m.getStorageAvailableFraction())) / 100.0);
        FleetStore.put(o, "memory", Math.round(100 * (1f - m.getMemoryAvailableFraction(app))) / 100.0);
        List<Lens> row = LensList.read(app);
        JSONArray a = new JSONArray();
        for (Lens l : row) {
            JSONObject q = FleetStore.put(FleetStore.put(new JSONObject(), "id", l.id), "facing", l.facing);
            try {
                q.put("mm", l.focalMm).put("diag", l.sensorDiagMm).put("can", LensRule.canSwitch(l));
            } catch (JSONException ignored) {
                // a lens that does not say its numbers is still a lens
            }
            a.put(q);
        }
        FleetStore.put(o, "lenses", a);
        FleetStore.put(o, "lens", Lenses.activeId(app, row));
        return o.toString();
    }

    @Override
    public byte[] look() {
        return camera.look();
    }

    @Override
    public boolean record(boolean start, String take, String forPhone) {
        return onMain(() -> {
            FleetStore.Mine m = now;
            if (!start) {
                if (m == null || !m.take.equals(take) || !m.phone.equals(forPhone)) return false;   // not theirs to stop
                camera.stop();
                return true;
            }
            if (m != null) return m.take.equals(take) && m.phone.equals(forPhone);                   // asked twice: the same take
            for (FleetStore.Mine old : store.mine()) if (old.take.equals(take)) return false;        // a word is used once
            m = new FleetStore.Mine();
            m.take = take;
            m.phone = forPhone;
            m.wallAt = System.currentTimeMillis();
            if (!camera.start()) return false;
            now = m;
            List<FleetStore.Mine> all = store.mine();
            all.add(m);
            store.saveMine(all);
            return true;
        });
    }

    @Override
    public boolean lens(String id) {
        return onMain(() -> {
            List<Lens> row = LensList.read(app);
            int i = LensRule.indexOf(row, id);
            if (i < 0 || !LensRule.canSwitch(row.get(i))) return false;
            boolean take = camera.filming();
            if (take && !Lenses.switchableDuringTake(Lenses.current(app, row), row.get(i))) return false;
            if (Lenses.switchTo(app, row.get(i), camera.previewOn(), take)) camera.restartPicture();
            return true;
        });
    }

    @Override
    public String files(String take, String forPhone) {
        FleetStore.Mine m = find(take, forPhone);
        if (m == null) return null;
        JSONObject o = FleetStore.put(new JSONObject(), "done", m.done);
        // How long ago it began, by this phone's own clock: two phones' clocks never agree, two stopwatches do.
        if (m.startedAt > 0) FleetStore.put(o, "agoMs", SystemClock.elapsedRealtime() - m.startedAt);
        JSONArray a = new JSONArray();
        for (String f : m.files) a.put(TakeFiles.size(app, f));
        return FleetStore.put(o, "sizes", a).toString();
    }

    @Override
    public byte[] piece(String take, int file, int n, String forPhone) {
        FleetStore.Mine m = find(take, forPhone);
        if (m == null || !m.done || file >= m.files.size()) return null;
        return TakeFiles.piece(app, m.files.get(file), n);
    }

    @Nullable
    private FleetStore.Mine find(String take, String forPhone) {
        FleetStore.Mine m = now;
        if (m != null && m.take.equals(take) && m.phone.equals(forPhone)) return m;
        for (FleetStore.Mine x : store.mine()) if (x.take.equals(take) && x.phone.equals(forPhone)) return x;
        return null;
    }

    /** The camera's state changed (main thread). */
    void onCameraChanged() {
        FleetStore.Mine m = now;
        if (m == null) return;
        if (camera.rolling() && m.startedAt == 0) {
            m.startedAt = SystemClock.elapsedRealtime();
            save(m);
        }
        // Stopped, or never started: the end of the writing is announced, but do not wait for ever for it.
        if (!camera.filming()) main.postDelayed(() -> {
            if (!camera.filming()) gather(m);
        }, 15_000L);
    }

    /** The recorder finished writing (main thread). */
    void onTakeWritten() {
        FleetStore.Mine m = now;
        if (m != null && !camera.filming()) gather(m);
    }

    /** Whether a take for another phone is running or being put away. */
    boolean busy() {
        return now != null;
    }

    private void gather(FleetStore.Mine m) {
        if (now != m) return;
        files.execute(() -> {
            if (now != m || m.done) return;
            Set<String> earlier = new HashSet<>();
            for (FleetStore.Mine x : store.mine()) if (!x.take.equals(m.take)) earlier.addAll(x.files);
            List<String> found = new ArrayList<>();
            try {
                found = TakeFiles.since(app, m.wallAt, earlier);
            } catch (Exception e) {
                FLog.w(TAG, "finding the take: " + e.getMessage());
            }
            m.files.clear();
            m.files.addAll(found);
            m.done = true;
            save(m);
            now = null;
            FLog.i(TAG, "take put away, " + found.size() + " file(s)");
        });
    }

    private void save(FleetStore.Mine m) {
        List<FleetStore.Mine> all = store.mine();
        for (int i = 0; i < all.size(); i++) if (all.get(i).take.equals(m.take)) all.set(i, m);
        store.saveMine(all);
    }

    private interface Job {
        boolean run();
    }

    /** Does it on the main thread and waits; one that is too late to be waited for is not done at all. */
    private boolean onMain(Job j) {
        if (Looper.myLooper() == Looper.getMainLooper()) return j.run();
        CountDownLatch done = new CountDownLatch(1);
        AtomicBoolean taken = new AtomicBoolean();
        boolean[] ok = new boolean[1];
        main.post(() -> {
            if (taken.compareAndSet(false, true)) {
                try {
                    ok[0] = j.run();
                } catch (RuntimeException e) {
                    FLog.w(TAG, "asked by another phone: " + e.getMessage());
                }
            }
            done.countDown();
        });
        try {
            if (!done.await(4, TimeUnit.SECONDS) && taken.compareAndSet(false, true)) return false;
            done.await(2, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        return ok[0];
    }

    static int battery(@NonNull Context c) {
        Intent i = c.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        int level = i == null ? -1 : i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
        int full = i == null ? 0 : i.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
        return level < 0 || full <= 0 ? -1 : Math.round(100f * level / full);
    }
}
