package cc.joycreator.tape;

import android.content.Context;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.os.SystemClock;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.FLog;
import com.fadcam.ui.faditor.model.AudioParams;
import com.fadcam.ui.faditor.model.BandedWaveformData;
import com.fadcam.ui.faditor.waveform.BandWaveformExtractor;
import com.fadcam.ui.faditor.waveform.BandedTimelineWaveformCache;
import com.fadcam.ui.faditor.waveform.BandedTimelineWaveformCache.Shaped;
import com.fadcam.ui.faditor.waveform.TapeWaveformStyle;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * The second tape of a sound: what one hears, through the cards that are on now. There are never more than two, the recording's and
 * this one. The recording's shows at once, and this one takes its place stretch by stretch: first what is in sight, the rest behind.
 *
 * <p>When a card changes, reading behind stops at once; what is in sight is read through the new cards over the tape that was there,
 * in steps while a knob is moved, and the rest once the finger rests. The last chains are kept ({@link HeardStore}, and a few in
 * memory), so that off and on again compare at once. Everything here is asked and told on the screen's thread, but the reading.</p>
 */
public final class HeardTapes {
    private static final String TAG = "HeardTapes";
    /** A card that has not moved for this long is let go of. */
    private static final long REST_MS = 350;
    /** Whole tapes in memory: this many frames together (at 44.1 kHz more than an hour), but for those on the screen. */
    private static final long FRAMES = 1_500_000;
    private static final long SPAN_MS = 10_000;
    private static final int READERS = Math.max(2, Math.min(4, Runtime.getRuntime().availableProcessors() - 2)), BEHIND = 2, TRIES = 3;

    private static final class Row {
        HeardSound want;
        long changedAt, seenAt, failedAt;
        /** Where one looks, {from, to} in ms of the recording. */
        volatile long[] look;
        volatile Shaped recording;
        /** What is read now, for the recording's frames from {@link #from}; and the chain it was last read through. */
        volatile TapeGrowth live;
        volatile String liveKey;
        int from;
        Shaped shown;
        /** The last whole one, to begin the next from. */
        Done last;
        Job job;
        String failed;
        int tries;
    }

    private static final class Done {
        final TapeGrowth growth;
        final int from;
        final boolean partly;   // made against a recording that was not read to its end
        Shaped shown;
        long usedAt;

        Done(TapeGrowth growth, int from, boolean partly, Shaped shown) {
            this.growth = growth;
            this.from = from;
            this.partly = partly;
            this.shown = shown;
        }
    }

    private final Context context;
    private final TapeWaveformStyle style;
    private final Runnable redraw;
    private final HeardStore store;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Map<String, Row> rows = new HashMap<>();
    private final Map<String, long[]> looks = new HashMap<>();
    private final LinkedHashMap<String, Done> done = new LinkedHashMap<>(16, 0.75f, true);
    private final Map<Uri, Boolean> middle = new java.util.concurrent.ConcurrentHashMap<>();
    private final ThreadPoolExecutor turns = new ThreadPoolExecutor(1, 1, 0, TimeUnit.SECONDS, new LinkedBlockingQueue<>(), r -> thread(r, "heard-tape"));
    private final ExecutorService readers = Executors.newFixedThreadPool(READERS, r -> thread(r, "heard-tape-reader"));
    private boolean suspended, waking;

    private static Thread thread(Runnable r, String name) {
        Thread t = new Thread(() -> {
            Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND);
            r.run();
        }, name);
        t.setDaemon(true);
        return t;
    }

    public HeardTapes(@NonNull Context context, @NonNull TapeWaveformStyle style, @NonNull Runnable redraw) {
        this.context = context.getApplicationContext();
        this.style = style;
        this.redraw = redraw;
        store = new HeardStore(this.context);
    }

    /** The sound's bar shows the recording from {@code from} to {@code to} ms where the screen is. */
    public void look(@NonNull String id, long from, long to) {
        long[] l = {from, to};
        looks.put(id, l);
        Row r = rows.get(id);
        if (r != null) r.look = l;
    }

    /** What to draw of a sound now, given the recording's own tape: that one, as long as there is nothing better. */
    @Nullable
    public Shaped get(@NonNull AudioParams clip, @Nullable Shaped recording) {
        Row r = rows.get(clip.getId());
        if (!HeardSound.any(clip)) {
            if (r != null) forget(clip.getId(), r);
            return recording;
        }
        if (recording == null || recording.raw.envRate <= 1) return recording;
        long now = SystemClock.uptimeMillis();
        if (r == null) {
            tidy(now);
            rows.put(clip.getId(), r = new Row());
            r.look = looks.get(clip.getId());
        }
        r.seenAt = now;
        r.recording = recording;
        if (r.want == null || !r.want.still(clip)) {
            HeardSound w = new HeardSound(clip);
            if (r.want != null) r.changedAt = now;
            if (r.job != null && (!w.kind.equals(r.want.kind) || r.job.behind || r.job.told)) r.job.stop = true;
            r.want = w;
        }
        BandedWaveformData rec = recording.raw;
        long end = (clip.getOutPointMs() + SPAN_MS - 1) / SPAN_MS * SPAN_MS;   // a little more, so that a trim at the end asks for nothing new
        double perMs = rec.envRate / 1000.0;
        int from = (int) Math.max(0, Math.floor((clip.getInPointMs() - rec.startOffsetMs) * perMs));
        int to = (int) Math.min(rec.frameCount(), Math.ceil((end - rec.startOffsetMs) * perMs));
        if (to <= from) return recording;

        String key = r.want.key + "_" + from + "-" + to + "_" + rec.crossoversHz[0] + "-" + rec.crossoversHz[1] + "-" + rec.crossoversHz[2] + (rec.presenceOn ? "p" : "");
        Done d = done.get(key);
        if (d != null && d.partly && rec.growing == null) {   // the recording is known in full now: against that
            done.remove(key);
            if (r.last == d) r.last = null;
            d = null;
        }
        if (d != null) {
            d.usedAt = now;
            r.last = d;
            r.shown = d.shown;
            if (r.job != null && !key.equals(r.job.key)) r.job.stop = true;
            return d.shown;
        }
        boolean gaveUp = key.equals(r.failed) && (r.tries >= TRIES || now - r.failedAt < 10_000);
        boolean rests = now - r.changedAt >= REST_MS;
        if (r.job == null && !suspended && !gaveUp) {
            TapeGrowth live = r.live;
            boolean same = live != null && r.from == from && live.frames() == to - from;
            boolean sight = !same || !key.equals(r.liveKey) || live.wants(r.look);
            // Another length of it (a trim) waits for the finger to rest: all that is there would have to be laid out anew.
            if (rests || same && sight || live == null && r.last != null && r.last.from == from && r.last.growth.frames() == to - from) {
                r.job = new Job(r, clip.getId(), key, r.want, from, to, rests);
                turns.execute(r.job);
            }
        }
        if (!rests && !waking) {
            waking = true;
            main.postDelayed(() -> {
                waking = false;
                redraw.run();
            }, REST_MS + 20);
        }
        if (gaveUp || r.shown == null) return recording;
        BandedWaveformData s = r.shown.raw;
        boolean covers = s.startOffsetMs <= clip.getInPointMs() + 3 && s.startOffsetMs + s.frameCount() / perMs >= Math.min(clip.getOutPointMs(), rec.startOffsetMs + rec.frameCount() / perMs) - 3;
        return covers ? r.shown : recording;
    }

    /** While the film plays nothing is read: the player needs the decoders. What is read stays. */
    public void setSuspended(boolean s) {
        suspended = s;
        if (s) for (Row r : rows.values()) if (r.job != null) r.job.stop = true;
    }

    /** Another contrast or smoothness: those on the screen are worked out again, the others when they are asked for. */
    public void restyle() {
        long now = SystemClock.uptimeMillis(), frames = 0;
        List<TapeGrowth> all = new ArrayList<>();
        for (Iterator<Done> i = done.values().iterator(); i.hasNext(); ) {
            Done d = i.next();
            if (now - d.usedAt > 2000) i.remove();
            else all.add(d.growth);
        }
        for (Row r : rows.values()) if (r.shown != null && r.live != null && r.shown.raw == r.live.raw) all.add(r.live);
        for (TapeGrowth g : all) frames += g.frames();
        if (frames <= BandedTimelineWaveformCache.AT_ONCE) {
            for (TapeGrowth g : all) g.shape(style.smooth, style.contrast, style.perBandNormalize);
        } else if (styles) {
            again = true;
        } else {   // long ones behind, so that the knob and the screen go on
            styles = true;
            again = false;
            styler.execute(() -> {
                for (TapeGrowth g : all) while (!g.shape(style.smooth, style.contrast, style.perBandNormalize) && !styler.isShutdown()) Thread.yield();
                main.post(() -> {
                    styles = false;
                    if (again) restyle();
                    else renew();
                    redraw.run();
                });
            });
        }
        renew();
    }

    private final ExecutorService styler = Executors.newSingleThreadExecutor(r -> thread(r, "heard-tape-style"));
    private boolean styles, again;

    /** All that is shown is to be drawn anew. */
    private void renew() {
        Map<Shaped, Shaped> fresh = new HashMap<>();
        for (Done d : done.values()) {
            Shaped s = new Shaped(d.shown.raw, d.growth.tape);
            fresh.put(d.shown, s);
            d.shown = s;
        }
        for (Row r : rows.values()) {
            TapeGrowth live = r.live;
            if (r.shown == null) continue;
            if (live != null && r.shown.raw == live.raw) {
                r.shown = new Shaped(live.raw, live.tape);
            } else {
                r.shown = fresh.get(r.shown);
            }
            if (r.last != null && !done.containsValue(r.last)) r.last = null;
        }
    }

    /** The bands are split elsewhere: nothing of what is there holds. */
    public void clear() {
        for (Row r : rows.values()) if (r.job != null) r.job.stop = true;
        rows.clear();
        done.clear();
    }

    public void shutdown() {
        clear();
        turns.shutdownNow();
        readers.shutdownNow();
        styler.shutdownNow();
        main.removeCallbacksAndMessages(null);
    }

    private void forget(@NonNull String id, @NonNull Row r) {
        if (r.job != null) r.job.stop = true;
        rows.remove(id);
    }

    /** Sounds that are gone, or have not been drawn for a while. */
    private void tidy(long now) {
        for (Iterator<Row> i = rows.values().iterator(); i.hasNext(); ) {
            Row r = i.next();
            if (now - r.seenAt < 60_000 || r.job != null) continue;
            i.remove();
        }
    }

    private void keep(@NonNull String key, @NonNull Done d) {
        done.put(key, d);
        long sum = 0, now = SystemClock.uptimeMillis();
        for (Done x : done.values()) sum += x.growth.frames();
        for (Iterator<Done> i = done.values().iterator(); i.hasNext() && sum > FRAMES; ) {
            Done x = i.next();
            if (x == d || now - x.usedAt < 2000) continue;
            sum -= x.growth.frames();
            i.remove();
            for (Row r : rows.values()) if (r.last == x) r.last = null;
        }
    }

    /** One sound's turn: what is in sight, and with {@link #behind} all the rest. Sounds with something in sight go before. */
    private final class Job implements Runnable {
        final Row row;
        final String id, key, sound;
        final HeardSound heard;
        final int from, to;
        final boolean behind;
        /** Something of it was drawn. */
        volatile boolean told;
        volatile boolean stop;
        private boolean partly;
        private long shownAt;

        Job(Row row, String id, String key, HeardSound heard, int from, int to, boolean behind) {
            this.row = row;
            this.id = id;
            this.key = key;
            this.heard = heard;
            this.from = from;
            this.to = to;
            this.behind = behind;
            sound = HeardSound.hash(heard.uri + "|" + from).substring(0, 12);
        }

        @Override public void run() {
            boolean later = false;
            try {
                if (!stop) later = read();
            } catch (Exception e) {
                if (!stop) {
                    FLog.w(TAG, "the sound cannot be read through its cards; the recording's tape stays", e);
                    failed();
                }
            } finally {
                if (later) turns.execute(this);   // behind the ones that wait
                else main.post(() -> {
                    if (row.job == this) row.job = null;
                    redraw.run();
                });
            }
        }

        private void failed() {
            main.post(() -> {
                row.tries = key.equals(row.failed) ? row.tries + 1 : 1;
                row.failed = key;
                row.failedAt = SystemClock.uptimeMillis();
            });
        }

        /** True when it is to go on after the others. */
        private boolean read() throws Exception {
            Shaped rec = row.recording;
            TapeGrowth g = row.live;
            if (g == null || row.from != from || g.frames() != to - from) {
                Done last = row.last;
                partly = rec.raw.growing != null;
                if (last != null && last.from == from && last.growth.frames() == to - from && !last.partly) g = TapeGrowth.over(last.growth);
                else g = TapeGrowth.over(rec.raw, rec.tape, new TapeGrowth.Beside(rec.raw), from, to, style.smooth, style.contrast, style.perBandNormalize);
                row.from = from;
                row.liveKey = null;
                row.live = g;
            }
            if (!key.equals(row.liveKey)) {
                if (store.read(sound, key, g)) {
                    row.liveKey = key;
                    whole(g, false);
                    return false;
                }
                g.again();
                row.liveKey = key;
            }
            Uri uri = BandWaveformExtractor.resolveDecodeUri(context, heard.uri);
            Boolean opens = middle.get(uri);
            if (opens == null) middle.put(uri, opens = HeardReader.opensInTheMiddle(context, uri));
            HeardReader reader = new HeardReader(context, uri, heard, rec.raw);
            long first = Math.round(rec.raw.startOffsetMs * (double) rec.raw.envRate * HeardReader.HOP / 1000) + from * (long) HeardReader.HOP;
            for (boolean did = false; !stop; did = true) {
                boolean sight = g.wants(row.look);
                if (!sight && !behind || g.whole()) break;
                if (!sight && (did && !turns.getQueue().isEmpty() || othersLook())) return true;
                int many = !opens ? 1 : sight ? READERS : BEHIND;
                TapeGrowth growth = g;
                boolean middle = opens;
                List<Future<?>> all = new ArrayList<>();
                for (int i = 0; i < many; i++) all.add(readers.submit(() -> {
                    some(growth, reader, first, middle, sight);
                    return null;
                }));
                Exception wrong = null;
                for (Future<?> f : all) try {
                    f.get();
                } catch (Exception e) {
                    wrong = e;
                }
                if (wrong != null) throw wrong;
                if (sight && !stop) {   // two that were ready at once: one of them may not be drawn yet
                    shape(g);
                    show(g);
                }
            }
            if (g.whole() && !stop) whole(g, true);
            return false;
        }

        /** Whether a sound that waits has something in sight that is not read. */
        private boolean othersLook() {
            for (Runnable w : turns.getQueue()) {
                Job j = (Job) w;
                TapeGrowth g = j.row.live;
                if (!j.stop && j.row.look != null && (g == null || !j.key.equals(j.row.liveKey) || g.wants(j.row.look))) return true;
            }
            return false;
        }

        /** One stretch after another, as long as there is more of the kind: in sight, or behind. */
        private void some(TapeGrowth g, HeardReader reader, long first, boolean middle, boolean sight) throws Exception {
            boolean before = sight && middle;   // all else stands still for it; not for a whole recording that has to be read from its start
            for (boolean did = false; !stop && !Thread.currentThread().isInterrupted(); did = true) {
                if (sight && !g.wants(row.look) || !sight && (g.wants(row.look) || did && !turns.getQueue().isEmpty())) return;
                int[] s = middle ? g.next(row.look, READERS) : g.rest();
                if (s == null) return;
                int[] at = {s[0]};
                if (before) SightFirst.begin();
                try {
                    reader.read(first + s[0] * (long) HeardReader.HOP, first + s[1] * (long) HeardReader.HOP, g.per, () -> {
                        if (!before) SightFirst.giveWay();
                        // One that is behind makes room for what has come into sight, its own or another sound's.
                        return stop || !sight && middle && (g.wants(row.look) || othersLook()) || !behind && !middle && g.has(row.look);
                    }, (bands, peak, n, last) -> {
                        int to = last ? s[1] : at[0] + n;
                        g.put(at[0], to, bands, peak, n, 0, true);
                        at[0] = to;
                        tell(g, g.seen(row.look, s[0], s[1]));
                    });
                } finally {
                    if (before) SightFirst.end();
                    if (at[0] < s[1]) g.back(at[0], s[1]);
                }
            }
        }

        /** What is in sight as soon as it is all there, or now and then on the way. */
        private void tell(TapeGrowth g, boolean seen) {
            long now = SystemClock.uptimeMillis();
            synchronized (this) {
                if (!(seen && g.has(row.look)) && now - shownAt < (seen ? 250 : 700)) return;
                shownAt = now;
            }
            if (g.shape(style.smooth, style.contrast, style.perBandNormalize)) show(g);
        }

        private void show(TapeGrowth g) {
            main.post(() -> {
                if (rows.get(id) != row || row.live != g) return;
                told = true;
                row.shown = new Shaped(g.raw, g.tape);
                redraw.run();
            });
        }

        private void shape(TapeGrowth g) {
            while (!g.shape(style.smooth, style.contrast, style.perBandNormalize)) Thread.yield();
        }

        private void whole(TapeGrowth g, boolean read) {
            shape(g);
            BandedWaveformData d = g.done();
            Done made = new Done(g, from, partly || row.recording.raw.growing != null, new Shaped(d, g.tape));
            main.post(() -> {
                made.usedAt = SystemClock.uptimeMillis();
                keep(key, made);
                row.live = null;
                row.last = made;
                if (rows.get(id) != row) return;
                row.shown = made.shown;
                redraw.run();
            });
            if (read) store.write(sound, key, d);
        }
    }
}
