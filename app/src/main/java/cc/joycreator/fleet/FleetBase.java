package cc.joycreator.fleet;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.FLog;
import com.fadcam.ui.capture.LensRule;
import com.fadcam.ui.capture.LensRule.Lens;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * This phone with others as its cameras (REM-fleet, FLD-e): who they are, what they see, one record button for the
 * ticked ones, and bringing every angle home whole. One per app; it outlives the screen, so files keep arriving while
 * the app is open. All fields are used on the main thread; the talking happens on worker threads.
 */
public final class FleetBase implements FleetFinder.Listener {

    /** The most phones in one take, this one included. */
    public static final int MOST = 4;
    private static final String TAG = "FleetBase";
    private static final long LOOK_MS = 350L, ABOUT_EVERY = 6, GONE_MS = 9000L, FETCH_AGAIN_MS = 5000L;

    public interface Listener {
        void onFleetChanged();
    }

    /** One joined phone as the screen shows it. */
    public static final class Phone {
        public final String id, name;
        public boolean films;
        @Nullable public Bitmap picture;
        /** ready, filming, finishing; or "" when it does not answer. */
        public String state = "";
        /** Why it cannot film although it answers: "camera" (not allowed there), "dual"; else "". */
        public String cannot = "";
        public int battery = -1;
        /** Used, 0 to 1. */
        public float storage, memory;
        public List<Lens> lenses = new ArrayList<>();
        @Nullable public String lens;
        /** It answered, but no longer knows this phone: it has to be asked again. */
        public boolean forgotten;
        /** How much of its last take is here, 0..100, or -1. */
        public int arriving = -1;

        private final FleetStore.Cam saved;
        private volatile FleetLine line;
        private long heardAt;
        private boolean looking;
        private long stopAskedAt = -4000L;

        Phone(FleetStore.Cam c, String myId) {
            saved = c;
            id = c.id;
            name = c.name;
            films = c.films;
            line = new FleetLine(c.host, c.port, myId, c.secret);
        }

        public boolean here() {
            return !state.isEmpty();
        }
    }

    /** A phone found on the Wi-Fi that is not one of this phone's cameras yet. */
    public static final class Near {
        public final String id, name, host;
        public final int port;

        Near(String id, String name, String host, int port) {
            this.id = id;
            this.name = name;
            this.host = host;
            this.port = port;
        }
    }

    public interface Joining {
        /** Both phones show this number now; the other phone's owner decides. */
        void onNumber(@NonNull String name, @NonNull String number);

        void onJoined(@NonNull String name);

        /** @param why closed, no, busy, late, full or away */
        void onNot(@NonNull String why);
    }

    private static FleetBase one;

    private final Context app;
    private final FleetStore store;
    private final FleetFinder finder;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService talk = Executors.newCachedThreadPool();
    private final ExecutorService fetch = Executors.newSingleThreadExecutor();
    private final Map<String, Near> near = new LinkedHashMap<>();
    private final List<Phone> phones = new ArrayList<>();
    private final List<FleetStore.Take> takes;
    @Nullable private Listener listener;
    @Nullable private PhoneCamera mine;
    private boolean open, fetching;
    private int beat, joinNumber;

    private FleetBase(Context c) {
        app = c.getApplicationContext();
        store = FleetStore.of(app);
        finder = new FleetFinder(app);
        for (FleetStore.Cam x : store.cams()) phones.add(new Phone(x, store.myId()));
        takes = store.takes();
        for (FleetStore.Take t : takes) {
            t.filming = false;                               // the app was closed during it; each phone still has its file
            for (FleetStore.Angle a : t.angles) {
                if (a.phone.isEmpty() && FleetStore.Angle.WAITING.equals(a.state)) a.state = FleetStore.Angle.NONE;
            }
        }
    }

    public static FleetBase of(@NonNull Context c) {
        if (one == null) one = new FleetBase(c);
        return one;
    }

    // ---- the screen comes and goes ----

    public void open(@NonNull Listener l) {
        listener = l;
        if (!open) {
            open = true;
            finder.listen(this);
            main.post(looks);
        }
        fetchSoon(0);
    }

    public void close(@NonNull Listener l) {
        if (listener != l) return;
        listener = null;
        open = false;
        finder.deaf();
        near.clear();
        main.removeCallbacks(looks);
    }

    /** This phone's own camera, for its angle; null when its tile is gone. */
    void setMine(@Nullable PhoneCamera camera) {
        mine = camera;
    }

    @NonNull
    public List<Phone> phones() {
        return new ArrayList<>(phones);
    }

    /** Phones that could join now. */
    @NonNull
    public List<Near> near() {
        List<Near> out = new ArrayList<>();
        for (Near n : near.values()) {
            Phone p = phone(n.id);
            if (p == null || p.forgotten) out.add(n);
        }
        return out;
    }

    public boolean full() {
        return phones.size() >= MOST - 1;
    }

    // ---- joining ----

    @Override
    public void onPhone(@NonNull String id, @NonNull String name, @NonNull String host, int port) {
        if (id.equals(store.myId())) return;
        Phone p = phone(id);
        if (p != null && !(host.equals(p.line.host) && port == p.line.port) && !p.here()) p.line = lineTo(p, host, port);
        if (near.size() < 32 || near.containsKey(id)) near.put(id, new Near(id, name, host, port));
        changed();
    }

    @Override
    public void onGone(@NonNull String id) {
        near.remove(id);
        changed();
    }

    private FleetLine lineTo(Phone p, String host, int port) {
        return new FleetLine(host, port, store.myId(), p.saved.secret);
    }

    /** Ask the phone at this number to join; its owner sees the same four figures and decides. */
    public void join(@NonNull String host, int port, @NonNull Joining j) {
        int me = ++joinNumber;
        FleetLine line = new FleetLine(host, port, store.myId(), null);
        talk.execute(() -> {
            try {
                FleetLine.Meeting m = line.meet(store.myName());
                main.post(() -> {
                    if (me == joinNumber) j.onNumber(m.name, m.number);
                });
                long until = SystemClock.elapsedRealtime() + 60_000L;
                while (me == joinNumber && SystemClock.elapsedRealtime() < until) {
                    SystemClock.sleep(700L);
                    try {
                        line.get("/fleet/about");
                        main.post(() -> {
                            if (me != joinNumber) return;
                            j.onNumber(m.name, m.number);
                            if (add(new FleetStore.Cam(m.id, m.name, m.secret, host, port))) j.onJoined(m.name);
                            else j.onNot("full");
                        });
                        return;
                    } catch (FleetLine.Refused r) {
                        if (!r.waiting()) throw r;
                    }
                }
                main.post(() -> {
                    if (me == joinNumber) j.onNot("late");
                });
            } catch (FleetLine.Refused r) {
                main.post(() -> {
                    if (me == joinNumber) j.onNot(r.code == 409 ? "busy" : r.stranger() ? "no" : "closed");
                });
            } catch (IOException e) {
                FLog.w(TAG, "join: " + e.getMessage());
                main.post(() -> {
                    if (me == joinNumber) j.onNot("away");
                });
            }
        });
    }

    public void stopJoining() {
        joinNumber++;
    }

    private boolean add(FleetStore.Cam c) {
        Phone old = phone(c.id);
        if (old == null && full()) return false;
        Phone fresh = new Phone(c, store.myId());
        if (old != null) phones.set(phones.indexOf(old), fresh); else phones.add(fresh);
        savePhones();
        changed();
        return true;
    }

    public void remove(@NonNull Phone p) {
        phones.remove(p);
        savePhones();
        changed();
    }

    public void setFilms(@NonNull Phone p, boolean on) {
        p.films = on;
        p.saved.films = on;
        savePhones();
        changed();
    }

    public boolean iFilm() {
        return store.iFilm();
    }

    public void setIFilm(boolean on) {
        store.setIFilm(on);
        changed();
    }

    // ---- what each phone sees ----

    private final Runnable looks = new Runnable() {
        @Override
        public void run() {
            if (!open) return;
            boolean all = beat++ % ABOUT_EVERY == 0;
            for (Phone p : phones) look(p, all);
            main.postDelayed(this, LOOK_MS);
        }
    };

    private void look(Phone p, boolean about) {
        long now = SystemClock.elapsedRealtime();
        if (p.here() && now - p.heardAt > GONE_MS) {
            p.state = "";
            p.picture = null;
            changed();
        }
        if (p.looking || (!p.here() && !about)) return;           // one question at a time; an absent phone rarely
        p.looking = true;
        FleetLine line = p.line;
        talk.execute(() -> {
            JSONObject said = null;
            Bitmap seen = null;
            boolean forgotten = false;
            try {
                if (about) said = new JSONObject(new String(line.get("/fleet/about"), StandardCharsets.UTF_8));
                byte[] jpeg = line.get("/fleet/look");
                BitmapFactory.Options o = new BitmapFactory.Options();
                o.inPreferredConfig = Bitmap.Config.RGB_565;
                seen = jpeg.length > 400_000 ? null : BitmapFactory.decodeByteArray(jpeg, 0, jpeg.length, o);
            } catch (FleetLine.Refused r) {
                forgotten = r.stranger();
            } catch (IOException | JSONException e) {
                // not here just now
            }
            JSONObject fSaid = said;
            Bitmap fSeen = seen;
            boolean fForgotten = forgotten;
            main.post(() -> {
                p.looking = false;
                if (p.line != line) return;
                if (fSaid != null) heard(p, fSaid);
                if (fSeen != null) {
                    p.picture = fSeen;
                    p.heardAt = SystemClock.elapsedRealtime();
                }
                p.forgotten = fForgotten;
                if (fSaid != null || fSeen != null || fForgotten) changed();
            });
        });
    }

    private void heard(Phone p, JSONObject o) {
        boolean back = !p.here();
        p.heardAt = SystemClock.elapsedRealtime();
        p.state = o.optString("state", "ready");
        p.cannot = !o.optBoolean("allowed", true) ? "camera" : o.optBoolean("dual") ? "dual" : "";
        p.battery = o.optInt("battery", -1);
        p.lens = o.isNull("lens") ? null : o.optString("lens");
        JSONArray a = o.optJSONArray("lenses");
        List<Lens> raw = new ArrayList<>();
        for (int i = 0; a != null && i < Math.min(a.length(), 12); i++) {
            JSONObject q = a.optJSONObject(i);
            if (q == null) continue;
            String id = q.optString("id");
            int facing = q.optInt("facing");
            float mm = (float) q.optDouble("mm", 0), diag = (float) q.optDouble("diag", 0);
            // One it cannot open is shown dimmed, as on that phone.
            raw.add(q.optBoolean("can", true) ? new Lens(id, facing, mm, diag) : new Lens(id, facing, mm, diag, null, true));
        }
        p.lenses = LensRule.arrange(raw, "0");
        p.storage = (float) o.optDouble("storage", 0);
        p.memory = (float) o.optDouble("memory", 0);
        // Still filming a take that ended here (this app was closed during it, or the Stop was lost): stop it now.
        FleetStore.Take last = takes.isEmpty() ? null : takes.get(takes.size() - 1);
        if (last != null && !last.filming && "filming".equals(p.state) && SystemClock.elapsedRealtime() - p.stopAskedAt > 4000L) {
            for (FleetStore.Angle x : last.angles) {
                if (!x.phone.equals(p.id) || !FleetStore.Angle.WAITING.equals(x.state)) continue;
                p.stopAskedAt = SystemClock.elapsedRealtime();
                talk.execute(() -> stop(p, last.id));
            }
        }
        if (back) {
            p.saved.host = p.line.host;
            p.saved.port = p.line.port;
            savePhones();
            fetchSoon(0);
        }
    }

    public void pickLens(@NonNull Phone p, @NonNull String id) {
        FleetLine line = p.line;
        talk.execute(() -> {
            try {
                boolean ok = yes(line.post("/fleet/lens?lens=" + URLEncoder.encode(id, "UTF-8")));
                main.post(() -> {
                    if (ok) p.lens = id;
                    changed();
                });
            } catch (IOException e) {
                main.post(this::changed);
            }
        });
    }

    // ---- one record button ----

    /** The take running now, or null. */
    @Nullable
    private FleetStore.Take running() {
        FleetStore.Take t = takes.isEmpty() ? null : takes.get(takes.size() - 1);
        return t != null && t.filming ? t : null;
    }

    public boolean filming() {
        return running() != null;
    }

    public long filmingSince() {
        FleetStore.Take t = running();
        return t == null ? 0 : t.at;
    }

    /** How many phones the record button would start. */
    public int ready() {
        int n = iFilm() && mine != null && mine.allowed() && !mine.dual() ? 1 : 0;
        for (Phone p : phones) if (p.films && canFilm(p)) n++;
        return n;
    }

    private static boolean canFilm(Phone p) {
        return "ready".equals(p.state) && p.cannot.isEmpty();
    }

    /** Start every ticked phone that is here. False when there is none, or a take is running. */
    public boolean start() {
        if (filming() || ready() == 0) return false;
        FleetStore.Take t = new FleetStore.Take();
        t.id = FleetKey.randomId();
        t.at = System.currentTimeMillis();
        t.filming = true;
        if (iFilm() && mine != null && mine.start()) {
            FleetStore.Angle a = new FleetStore.Angle();
            a.name = t.unusedName(store.myName());
            t.angles.add(a);
        }
        for (Phone p : phones) {
            if (!p.films || !canFilm(p)) continue;
            FleetStore.Angle a = new FleetStore.Angle();
            a.phone = p.id;
            a.name = t.unusedName(p.name);
            t.angles.add(a);
            p.arriving = -1;
            FleetLine line = p.line;
            talk.execute(() -> {
                boolean ok = false;
                try {
                    ok = yes(line.post("/fleet/record?want=start&take=" + t.id));
                } catch (FleetLine.Refused r) {
                    FLog.w(TAG, "start refused: " + r.code);
                } catch (IOException e) {
                    ok = true;                  // the answer was lost, not the question: it may well be filming
                }
                if (!ok) main.post(() -> none(t, a));
            });
        }
        if (t.angles.isEmpty()) return false;
        takes.add(t);
        store.saveTakes(takes);
        changed();
        return true;
    }

    public void stop() {
        FleetStore.Take t = running();
        if (t == null) return;
        t.filming = false;
        for (FleetStore.Angle a : t.angles) {
            if (a.phone.isEmpty()) {
                if (mine != null) mine.stop();
                main.postDelayed(() -> gatherMine(t), 20_000L);   // the end of the writing is announced before this
                continue;
            }
            Phone p = phone(a.phone);
            if (p != null) talk.execute(() -> stop(p, t.id));
        }
        store.saveTakes(takes);
        changed();
        fetchSoon(1500L);
    }

    /** A phone that missed its Stop would film until its battery is empty: ask a few times. */
    private void stop(Phone p, String take) {
        for (int i = 0; i < 6; i++) {
            try {
                p.line.post("/fleet/record?want=stop&take=" + take);
                return;
            } catch (FleetLine.Refused r) {
                return;
            } catch (IOException e) {
                SystemClock.sleep(1000L);
            }
        }
    }

    private void none(FleetStore.Take t, FleetStore.Angle a) {
        a.state = FleetStore.Angle.NONE;
        boolean any = false;
        for (FleetStore.Angle x : t.angles) if (!FleetStore.Angle.NONE.equals(x.state)) any = true;
        if (!any) t.filming = false;
        store.saveTakes(takes);
        changed();
    }

    // ---- this phone's own angle ----

    void onMineChanged() {
        FleetStore.Take t = running();
        FleetStore.Angle a = t == null ? null : myAngle(t);
        if (a != null && a.startedAt == 0 && mine != null && mine.rolling()) {
            a.startedAt = SystemClock.elapsedRealtime();
            store.saveTakes(takes);
        }
        changed();
    }

    void onMineWritten() {
        FleetStore.Take t = takes.isEmpty() ? null : takes.get(takes.size() - 1);
        if (t == null) return;
        if (t.filming) stop();                                     // stopped on Capture or the notification: all stop
        gatherMine(t);
    }

    @Nullable
    private static FleetStore.Angle myAngle(FleetStore.Take t) {
        for (FleetStore.Angle a : t.angles) if (a.phone.isEmpty()) return a;
        return null;
    }

    private void gatherMine(FleetStore.Take t) {
        FleetStore.Angle a = myAngle(t);
        if (a == null || !FleetStore.Angle.WAITING.equals(a.state)) return;
        Set<String> known = new HashSet<>();
        for (FleetStore.Take x : takes) for (FleetStore.Angle y : x.angles) known.addAll(y.files);
        talk.execute(() -> {
            List<String> found = TakeFiles.since(app, t.at, known);
            main.post(() -> {
                if (!FleetStore.Angle.WAITING.equals(a.state)) return;
                // An angle from another phone may have landed meanwhile; it is not this phone's own.
                for (FleetStore.Angle y : t.angles) found.removeAll(y.files);
                a.files.addAll(found);
                a.state = found.isEmpty() ? FleetStore.Angle.NONE : FleetStore.Angle.HOME;
                store.saveTakes(takes);
                changed();
            });
        });
    }

    // ---- bringing the angles home ----

    private final Runnable fetchNow = this::fetchNow;

    private void fetchSoon(long ms) {
        main.removeCallbacks(fetchNow);
        main.postDelayed(fetchNow, ms);
    }

    private void fetchNow() {
        if (fetching) return;
        FleetStore.Take take = null;
        FleetStore.Angle angle = null;
        Phone from = null;
        for (int i = takes.size() - 1; i >= 0 && from == null; i--) {
            FleetStore.Take t = takes.get(i);
            if (t.filming) continue;
            for (FleetStore.Angle a : t.angles) {
                Phone p = a.phone.isEmpty() || !FleetStore.Angle.WAITING.equals(a.state) ? null : phone(a.phone);
                if (p != null && (p.here() || !open)) {
                    take = t;
                    angle = a;
                    from = p;
                    break;
                }
            }
        }
        if (from == null) {
            if (waiting()) fetchSoon(FETCH_AGAIN_MS);
            return;
        }
        fetching = true;
        FleetStore.Take t = take;
        FleetStore.Angle a = angle;
        Phone p = from;
        fetch.execute(() -> {
            boolean whole = false;
            try {
                whole = bring(t, a, p);
            } catch (IOException | JSONException e) {
                FLog.w(TAG, "an angle is not home yet: " + e.getMessage());
            }
            boolean more = whole;
            main.post(() -> {
                fetching = false;
                if (waiting()) fetchSoon(more ? 0 : FETCH_AGAIN_MS);
                changed();
            });
        });
    }

    private boolean waiting() {
        for (FleetStore.Take t : takes) {
            if (t.filming) continue;
            for (FleetStore.Angle a : t.angles) {
                if (!a.phone.isEmpty() && FleetStore.Angle.WAITING.equals(a.state) && phone(a.phone) != null) return true;
            }
        }
        return false;
    }

    /** One phone's files of one take. What already arrived is kept, so a dropped Wi-Fi goes on where it was. */
    private boolean bring(FleetStore.Take t, FleetStore.Angle a, Phone p) throws IOException, JSONException {
        byte[] said;
        try {
            said = p.line.get("/fleet/files?take=" + t.id);
        } catch (FleetLine.Refused r) {
            // "nothing" is that phone's own word for a take it never made. A closed screen or a busy phone is not that.
            if (!"nothing".equals(r.getMessage())) throw r;
            main.post(() -> none(t, a));
            return true;
        }
        JSONObject o = new JSONObject(new String(said, StandardCharsets.UTF_8));
        long now = SystemClock.elapsedRealtime();
        if (!o.optBoolean("done")) return false;
        JSONArray sizes = o.getJSONArray("sizes");
        long total = 0;
        for (int i = 0; i < sizes.length(); i++) total += Math.max(0, sizes.getLong(i));
        File dir = new File(app.getExternalFilesDir(null) != null ? app.getExternalFilesDir(null) : app.getFilesDir(), "fleet_in");
        if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("no room to receive");
        // Twice: the piece-by-piece copy, then the one in the Joy Creator folder.
        if (dir.getUsableSpace() < total * 2 + 200L * 1024 * 1024) throw new IOException("this phone is too full");
        List<File> got = new ArrayList<>();
        long done = 0;
        for (int i = 0; i < sizes.length(); i++) {
            long size = sizes.getLong(i);
            if (size <= 0) continue;
            File part = new File(dir, t.id + "_" + p.id + "_" + i + ".part");
            long have = part.length() / FleetHost.PIECE * FleetHost.PIECE;     // whole pieces only
            if (part.length() == size) have = size;
            try (java.io.RandomAccessFile f = new java.io.RandomAccessFile(part, "rw")) {
                if (have > size) have = 0;
                f.setLength(have);
                f.seek(have);
                while (have < size) {
                    byte[] b = p.line.get("/fleet/piece?take=" + t.id + "&file=" + i + "&n=" + have / FleetHost.PIECE);
                    if (b.length != Math.min(FleetHost.PIECE, size - have)) throw new IOException("a piece of the wrong size");
                    f.write(b);
                    have += b.length;
                    int percent = (int) Math.min(99, (done + have) * 100 / Math.max(1, total));
                    main.post(() -> {
                        p.arriving = percent;
                        p.heardAt = SystemClock.elapsedRealtime();
                        changed();
                    });
                }
                f.getFD().sync();
            }
            done += size;
            got.add(part);
        }
        List<String> home = new ArrayList<>();
        for (int i = 0; i < got.size(); i++) home.add(TakeFiles.keep(app, got.get(i), a.name, got.size() > 1 ? i + 1 : 0));
        long ago = o.optLong("agoMs", -1);
        main.post(() -> {
            a.files.clear();
            a.files.addAll(home);
            a.startedAt = ago < 0 ? 0 : now - ago;
            a.state = home.isEmpty() ? FleetStore.Angle.NONE : FleetStore.Angle.HOME;
            p.arriving = home.isEmpty() ? -1 : 100;
            store.saveTakes(takes);
            changed();
        });
        return true;
    }

    // ---- to Studio ----

    /** The last take with angles, when none is still on its way and there are at least two here; else null. */
    @Nullable
    public ArrayList<String> anglesForStudio() {
        FleetStore.Take t = takes.isEmpty() ? null : takes.get(takes.size() - 1);
        if (t == null || !t.settled() || t.home() < 2) return null;
        ArrayList<String> out = new ArrayList<>();
        for (FleetStore.Angle a : t.angles) {
            if (!FleetStore.Angle.HOME.equals(a.state)) continue;
            JSONObject o = FleetStore.put(FleetStore.put(new JSONObject(), "name", a.name), "started", a.startedAt);
            out.add(FleetStore.put(o, "files", new JSONArray(a.files)).toString());
        }
        return out;
    }

    /** This phone was asked for the last take and is not filming it, or filmed nothing: say so, before the show is over. */
    public boolean missed(@NonNull Phone p) {
        FleetStore.Take t = takes.isEmpty() ? null : takes.get(takes.size() - 1);
        if (t == null) return false;
        for (FleetStore.Angle a : t.angles) {
            if (!a.phone.equals(p.id)) continue;
            if (FleetStore.Angle.NONE.equals(a.state)) return true;
            return t.filming && System.currentTimeMillis() - t.at > 8000L
                    && ("ready".equals(p.state) || "finishing".equals(p.state));
        }
        return false;
    }

    /** What the last take still waits for, by name: a phone that is not here any more. */
    @NonNull
    public List<String> stillAway() {
        List<String> out = new ArrayList<>();
        FleetStore.Take t = takes.isEmpty() ? null : takes.get(takes.size() - 1);
        if (t == null || t.filming) return out;
        for (FleetStore.Angle a : t.angles) {
            Phone p = phone(a.phone);
            if (FleetStore.Angle.WAITING.equals(a.state) && !a.phone.isEmpty() && (p == null || !p.here())) out.add(a.name);
        }
        return out;
    }

    // ---- small helpers ----

    @Nullable
    private Phone phone(String id) {
        for (Phone p : phones) if (p.id.equals(id)) return p;
        return null;
    }

    private void savePhones() {
        List<FleetStore.Cam> all = new ArrayList<>();
        for (Phone p : phones) all.add(p.saved);
        store.saveCams(all);
    }

    private void changed() {
        if (listener != null) listener.onFleetChanged();
    }

    private static boolean yes(byte[] b) {
        return "yes".equals(new String(b, StandardCharsets.UTF_8));
    }
}
