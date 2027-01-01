package com.fadcam.looks;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Rect;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMuxer;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.media3.common.Player;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.ui.faditor.effects.EffectStack;
import com.fadcam.ui.faditor.effects.LutManager;
import com.fadcam.ui.faditor.keyframe.Easing;
import com.fadcam.ui.faditor.keyframe.KeyframeSet;
import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * STATE walk (STU-pipwaits): a small film that the playing project comes to. It is sent to its place once and then left to load; it is seen
 * while it is due, and in step with the playhead after that. So too with its sound, at double speed, two at a time, one right after
 * another, and when the project is paused, jumps or loops while it loads. How long its first picture takes is told.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkPipWaitsTest {
    /** As far off as the editor lets a playing small film be before it is sent to its place again. */
    /** Looser bars for the emulator ONLY: it decodes some 15 to 20 pictures a second. A real phone must reach 90 % and 300 ms. */
    private static final boolean EMULATOR = android.os.Build.HARDWARE.equals("ranchu") || android.os.Build.HARDWARE.equals("goldfish");
    /** Of a hundred looks in which it is there and the playhead moves, it plays in so many. */
    static final int PLAYS_OF_100 = EMULATOR ? 80 : 90;
    /** The longest stop of a small film at a seam, while the playhead moves, in ms. */
    static final long SEAM_STOP = EMULATOR ? 600 : 300;
    private static final long STEP = 150;
    /** "At once": some ticks of the playhead on a slow emulator. */
    private static final long AT_ONCE = 400;
    private static final long FROM = 1000, TO = 5000, FILM = 7000;

    interface Mid { void run(Watch w) throws Exception; }

    // -- the project ------------------------------------------------------------------------------------------------

    /** One picture, cut near its end: two clips are played by the player. */
    static FaditorProject film(String name) throws Exception { return cut(still(name), 6500); }

    static FaditorProject cut(FaditorProject p, long at) throws Exception {
        p.getTimeline().getClip(0).setOutPointMs(at);
        Clip rest = still("rest").getTimeline().getClip(0);
        rest.setOutPointMs(FILM - at);
        p.getTimeline().addClip(rest);
        return p;
    }

    /** One picture alone: the editor's own timer plays it, and no player does. */
    static FaditorProject still(String name) throws Exception {
        FaditorProject p = new FaditorProject("TEST walk waits " + name);
        Clip c = new Clip(Uri.fromFile(StateWalkMaskHand.flat("green", StateWalkMaskHand.GREEN)), 3_600_000);
        c.setImageClip(true);
        c.setOutPointMs(FILM);
        p.getTimeline().addClip(c);
        p.setTrueLayerOrder(true);
        return p;
    }

    /** A small film on a lane: orange block (A), blue block (B), or A with a tone that is heard (S). */
    static Clip small(FaditorProject p, char film, String lane, float x, long from, long to, float speed) throws Exception {
        Clip c = film == 'S' ? heard() : StateWalkShapeHand.clip(film, (int) ((to - from) * speed));
        if (film == 'S') c.setOutPointMs(to - from);
        c.setAudioMuted(film != 'S');
        c.setOverlayAudioEnabled(film == 'S');
        c.setSpeedMultiplier(speed);
        c.setLayerId(lane);
        c.setOverlayStartMs(from);
        KeyframeSet at = new KeyframeSet();
        at.getOrCreate(KeyframeSet.X).put(0, x, Easing.LINEAR);
        at.getOrCreate(KeyframeSet.Y).put(0, 0.5f, Easing.LINEAR);
        at.getOrCreate(KeyframeSet.SCALE).put(0, 0.45f, Easing.LINEAR);
        c.setOverlayTransform(at);
        p.getTimeline().addOverlayClip(c);
        p.getTimeline().getOrCreateTrackFlags(lane).zIndex = lane.equals("second") ? 5 : 3;
        return c;
    }

    /** It plays this part of a film as Studio's own recorders write it: 30 pictures a second, a whole one every two seconds. */
    private static void recorded(Clip c, long in, long out) throws Exception {
        c.setSourceUri(Uri.fromFile(StateWalkPipHoldsTest.block(30, 2, 8)));
        c.setSourceDurationMs(8000);
        c.setOutPointMs(out);
        c.setInPointMs(in);
    }

    private static void warm(Clip c) {
        EffectStack s = c.getEffectStack();
        s.setLutEnabled(true);
        s.setLutId(LutManager.BUILTIN_WARM);
        s.setLutIntensity(1);
    }

    /** Film A with a tone beside its pictures. */
    private static Clip heard() throws Exception {
        File with = new File(Look.app().getFilesDir(), "TEST_walk_waits_sound.mp4");
        int ms = StateWalkShapeHand.LONG;
        if (!with.exists()) tone(with, new File(StateWalkShapeHand.clip('A', ms).getSourceUri().getPath()), ms);
        return new Clip(Uri.fromFile(with), ms);
    }

    /** A tone as AAC, {@code ms} long, and the pictures of {@code film} beside it, if there is one. */
    private static void tone(File to, File film, long ms) throws Exception {
        int rate = 44100;
        File part = new File(to.getPath() + ".part");
        MediaFormat f = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, rate, 1);
        f.setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC);
        f.setInteger(MediaFormat.KEY_BIT_RATE, 64_000);
        MediaCodec encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC);
        MediaMuxer muxer = new MediaMuxer(part.getPath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
        MediaExtractor pictures = new MediaExtractor();
        boolean started = false;
        try {
            int from = -1, into = -1;
            if (film != null) {
                pictures.setDataSource(film.getPath());
                pictures.selectTrack(0);
                from = 0;
            }
            encoder.configure(f, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
            encoder.start();
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            long all = ms * rate / 1000, sent = 0, until = SystemClock.uptimeMillis() + 240_000;
            int sound = -1;
            for (boolean over = false; !over; ) {
                if (SystemClock.uptimeMillis() > until) throw new AssertionError("the test's sound was not made in four minutes");
                int in = sent <= all ? encoder.dequeueInputBuffer(1000) : -1;
                if (in >= 0) {
                    ByteBuffer b = encoder.getInputBuffer(in).order(ByteOrder.nativeOrder());
                    int n = (int) Math.min(b.remaining() / 2, all - sent);
                    for (int i = 0; i < n; i++) b.putShort((short) (5000 * Math.sin(2 * Math.PI * 440 * ((sent + i) % rate) / rate)));
                    encoder.queueInputBuffer(in, 0, n * 2, sent * 1_000_000L / rate, n == 0 ? MediaCodec.BUFFER_FLAG_END_OF_STREAM : 0);
                    sent = n == 0 ? all + 1 : sent + n;
                }
                int o = encoder.dequeueOutputBuffer(info, 1000);
                if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    sound = muxer.addTrack(encoder.getOutputFormat());
                    if (from >= 0) into = muxer.addTrack(pictures.getTrackFormat(from));
                    muxer.start();
                    started = true;
                } else if (o >= 0) {
                    if (info.size > 0 && (info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) muxer.writeSampleData(sound, encoder.getOutputBuffer(o), info);
                    encoder.releaseOutputBuffer(o, false);
                    over = (info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0;
                }
            }
            if (into >= 0) {
                ByteBuffer b = ByteBuffer.allocate(1 << 20);
                for (int n; (n = pictures.readSampleData(b, 0)) >= 0; pictures.advance()) {
                    info.set(0, n, pictures.getSampleTime(), (pictures.getSampleFlags() & MediaExtractor.SAMPLE_FLAG_SYNC) != 0 ? MediaCodec.BUFFER_FLAG_KEY_FRAME : 0);
                    muxer.writeSampleData(into, b, info);
                }
            }
        } finally {
            encoder.release();
            pictures.release();
            if (started) muxer.stop();
            muxer.release();
        }
        if (!part.renameTo(to)) throw new AssertionError("the test's sound was not put in place");
    }

    // -- the eye ----------------------------------------------------------------------------------------------------

    /** The small film was sent to a place of its source. */
    static final class Sent {
        long wall, clock, to, want;
        boolean loading;
        Clip clip;
    }

    static final class Moment {
        long wall, clock;
        boolean plays, told, stands;    // the project plays; the small films were told so; its playhead has not moved for a quarter of a second
        final Map<Clip, Long> off = new IdentityHashMap<>();    // playing small films: their place less the one they should have
        final Map<Clip, Integer> state = new IdentityHashMap<>(), voices = new IdentityHashMap<>();    // how many players sound it now
        final Map<Clip, Float> loud = new IdentityHashMap<>(), pace = new IdentityHashMap<>();    // its player's speed
    }

    static final class Shot {
        long wall, clock;
        Bitmap is;
        boolean a, b;
    }

    /** Looks at the small films' players on every turn of the main thread, and at the screen beside that. */
    static final class Watch {
        final Object layer, editor;
        final List<Moment> moments = Collections.synchronizedList(new ArrayList<>());
        final List<Sent> sent = Collections.synchronizedList(new ArrayList<>());
        final List<Shot> shots = Collections.synchronizedList(new ArrayList<>());
        /** When a player put a first picture on its surface (told anew after each sending), and when it had loaded enough to play. */
        final Map<Clip, List<Long>> drew = new IdentityHashMap<>(), loaded = new IdentityHashMap<>();
        private final Map<ExoPlayer, Integer> known = new IdentityHashMap<>();
        private final Map<ExoPlayer, Clip> clips = new IdentityHashMap<>();
        private final Handler main = new Handler(Looper.getMainLooper());
        private volatile boolean end;
        private long lastClock = -1, movedAt;
        private final Thread eye = new Thread(() -> {
            while (!end) {
                Shot s = new Shot();
                s.wall = SystemClock.uptimeMillis();
                try { s.is = Look.ins().getUiAutomation().takeScreenshot(); } catch (RuntimeException ignored) { }
                if (s.is != null) {
                    Bitmap soft = s.is.copy(Bitmap.Config.ARGB_8888, false);
                    s.is = Bitmap.createScaledBitmap(soft, soft.getWidth() / 4, soft.getHeight() / 4, true);
                    shots.add(s);
                }
                Look.sleep(20);
            }
        });
        private final Runnable look = new Runnable() {
            @Override public void run() {
                if (end) return;
                Moment m = new Moment();
                m.wall = SystemClock.uptimeMillis();
                m.clock = clock();
                m.told = (Boolean) Look.get(layer, "masterPlaying");
                if (m.clock != lastClock) { lastClock = m.clock; movedAt = m.wall; }
                m.stands = m.wall > movedAt + 250;
                m.plays = m.told || (Boolean) Look.get(editor, "imagePlaybackActive") || (Boolean) Look.get(editor, "transitionPlaybackActive");
                see((ExoPlayer) Look.get(layer, "player"), (Clip) Look.get(layer, "active"), m);
                Object[] more = (Object[]) Look.get(layer, "extraLive");
                if (more != null) for (Object e : more) if (e != null) see((ExoPlayer) Look.get(e, "player"), (Clip) Look.get(e, "clip"), m);
                Object tier = Look.get(layer, "soundTier");
                Object[] beside = tier == null ? null : (Object[]) Look.get(tier, "voices");
                if (beside != null) for (Object v : beside) if (v != null) heard((ExoPlayer) Look.get(v, "player"), (Clip) Look.get(v, "clip"), m);
                moments.add(m);
                main.postDelayed(this, 8);
            }
        };

        Watch(StateWalkMaskHand h) {
            editor = h.a;
            layer = Look.get(h.a, "overlayVideoLayer");
        }

        long clock() { return (Long) Look.get(layer, "currentTimeMs"); }

        private void see(ExoPlayer p, Clip c, Moment m) {
            if (p == null || c == null) return;
            clips.put(p, c);
            if (!known.containsKey(p)) {
                known.put(p, p.getPlaybackState());
                p.addListener(new Player.Listener() {
                    @Override public void onPositionDiscontinuity(@NonNull Player.PositionInfo was, @NonNull Player.PositionInfo is, int why) {
                        if (why != Player.DISCONTINUITY_REASON_SEEK) return;
                        Sent s = new Sent();
                        s.wall = SystemClock.uptimeMillis();
                        s.clock = clock();
                        s.clip = holds(p);     // it may have been given the next small film since the last look
                        s.to = is.positionMs;
                        s.want = s.clip.overlaySourceMsAt(s.clock);
                        s.loading = known.get(p) == Player.STATE_BUFFERING;     // told before the new state is
                        sent.add(s);
                    }
                    @Override public void onPlaybackStateChanged(int state) {
                        known.put(p, state);
                        if (state == Player.STATE_READY) note(loaded);
                    }
                    @Override public void onRenderedFirstFrame() { note(drew); }
                    private void note(Map<Clip, List<Long>> in) { in.computeIfAbsent(clips.get(p), x -> new ArrayList<>()).add(SystemClock.uptimeMillis()); }
                });
            }
            heard(p, c, m);
            m.state.put(c, p.getPlaybackState());
            m.pace.put(c, p.getPlaybackParameters().speed);
            if (p.isPlaying()) m.off.put(c, p.getCurrentPosition() - c.overlaySourceMsAt(m.clock));
        }

        /** The small film this player holds at this moment. */
        private Clip holds(ExoPlayer p) {
            if (p == Look.get(layer, "player")) return (Clip) Look.get(layer, "active");
            Object[] more = (Object[]) Look.get(layer, "extraLive");
            if (more != null) for (Object e : more) if (e != null && p == Look.get(e, "player") && Look.get(e, "clip") != null) return (Clip) Look.get(e, "clip");
            return clips.get(p);
        }

        private static void heard(ExoPlayer p, Clip c, Moment m) {
            if (p == null || c == null || !p.isPlaying() || p.getVolume() <= 0) return;
            m.voices.merge(c, 1, Integer::sum);
            m.loud.put(c, p.getVolume());
        }

        void start() {
            eye.start();
            main.post(look);
        }

        void stop() throws Exception {
            end = true;
            eye.join(10_000);
            Look.sleep(100);
        }

        /** The moment the playhead is in {@code c} while all plays, and {@code c} still loads. */
        long untilItLoads(Clip c) {
            for (long t = SystemClock.uptimeMillis(); SystemClock.uptimeMillis() - t < 15_000; Look.sleep(2)) {
                Moment m = last();
                if (m != null && m.plays && m.clock >= c.getOverlayStartMs() && Integer.valueOf(Player.STATE_BUFFERING).equals(m.state.get(c))) return m.wall;
            }
            throw new AssertionError("NOT TRIED: it was never seen loading");
        }

        void until(long clock) {
            for (long t = SystemClock.uptimeMillis(); SystemClock.uptimeMillis() - t < 15_000; Look.sleep(2)) {
                Moment m = last();
                if (m != null && m.plays && m.clock >= clock) return;
            }
            throw new AssertionError("NOT TRIED: the playhead did not come to " + clock);
        }

        private Moment last() { synchronized (moments) { return moments.isEmpty() ? null : moments.get(moments.size() - 1); } }

        Moment at(long wall) {
            Moment is = moments.get(0);
            for (Moment m : moments) { if (m.wall > wall) break; is = m; }
            return is;
        }
    }


    static Watch play(StateWalkMaskHand h, FaditorProject p, long ms, Mid mid) throws Exception {
        h.open(p);
        h.letGo();
        h.playhead(0);
        Look.sleep(2000);
        Watch w = new Watch(h);
        long from = SystemClock.uptimeMillis();
        w.start();
        try {
            press(h);
            if (mid != null) try { mid.run(w); } catch (AssertionError e) { h.look.step("what-is-done-in-between", () -> { throw e; }); }
            while (SystemClock.uptimeMillis() - from < ms) Look.sleep(50);
        } finally { w.stop(); }
        Rect c = h.canvas();
        for (Shot s : w.shots) {
            s.clock = w.at(s.wall).clock;
            int a = 0, b = 0;
            for (int y = c.top / 4 + 1; y < c.bottom / 4 - 1; y++) for (int x = c.left / 4 + 1; x < c.right / 4 - 1; x++) {
                int is = s.is.getPixel(x, y), r = Color.red(is), g = Color.green(is), bl = Color.blue(is);
                if (r - bl > 90 && r - g > 30) a++;
                if (bl - r > 60 && bl - g > 30) b++;
            }
            s.a = a >= 8;
            s.b = b >= 8;
        }
        return w;
    }

    static void press(StateWalkMaskHand h) {
        View play = h.a.findViewById(R.id.btn_play_pause);
        Look.main(play::performClick);
    }

    // -- what is judged ---------------------------------------------------------------------------------------------

    /** The project's own small film {@code n}: what is saved and opened is not the clip made here. */
    static Clip its(StateWalkMaskHand h, int n) { return h.project().getTimeline().getOverlayClips().get(n); }

    /**
     * From {@code after} on: it plays from the moment it has loaded, without a stop, is seen while due, and comes nearer to its place
     * until it is there. Level from the start is not asked: that took a second loading, longer than some small films are.
     * {@code loads}: sendings while loading that a pause or a jump of the playhead asks for.
     */
    static void judge(StateWalkMaskHand h, Watch w, String name, int n, boolean orange, long after, int loads) {
        Clip c = its(h, n);
        long start = c.getOverlayStartMs(), to = start + Math.round((c.getOutPointMs() - c.getInPointMs()) / (double) c.getSpeedMultiplier());
        h.look.step(name, () -> {
            long due = -1, ready = -1, seen = -1, seenAt = -1;
            int looks = 0, untold = 0;
            for (Moment m : w.moments) {
                if (m.wall < after || !m.plays || m.clock < start || m.clock >= to) continue;
                if (due < 0) due = m.wall;
                looks++;
                if (!m.told) untold++;
                if (ready < 0 && m.off.containsKey(c)) ready = m.wall;
            }
            if (due < 0) throw new AssertionError("NOT TRIED: the playhead never came to it in play");
            for (Shot s : w.shots) if (s.wall >= due && (orange ? s.a : s.b) && s.clock < to) {
                seen = s.wall;
                seenAt = s.clock;
                h.save(s.is, name + "-first-seen");
                break;
            }
            int all = 0, loading = 0;
            for (Sent s : w.sent) if (s.clip == c && s.wall >= due - 50) {
                all++;
                if (s.loading) loading++;
            }
            // How late, in ms of the film: as it begins, and in its last half second. And what it plays of the time it is there for.
            List<Long> first = new ArrayList<>(), last = new ArrayList<>();
            int there = 0, goes = 0;
            long began = -1, ends = -1;
            float fastest = 0, paceAtEnd = 0;
            for (Moment m : w.moments) {
                if (ready < 0 || m.wall < ready || !m.plays || m.stands || m.clock >= to) continue;
                ends = m.wall;
                there++;
                if (!m.off.containsKey(c)) continue;
                if (began < 0) began = m.wall;
                goes++;
                if (m.wall <= began + 200) first.add(Math.round(Math.abs(m.off.get(c)) / (double) c.getSpeedMultiplier()));
                fastest = Math.max(fastest, m.pace.get(c));
                paceAtEnd = m.pace.get(c);
            }
            for (Moment m : w.moments) if (ready >= 0 && m.wall >= Math.max(ready, ends - 500) && m.wall <= ends && m.plays && m.clock < to && m.off.containsKey(c)) last.add(Math.round(Math.abs(m.off.get(c)) / (double) c.getSpeedMultiplier()));
            Collections.sort(first);
            Collections.sort(last);
            long began0 = first.isEmpty() ? -1 : first.get(first.size() / 2), middle = last.isEmpty() ? -1 : last.get(last.size() / 2), had = ends - began;
            StringBuilder line = new StringBuilder();
            for (Shot s : w.shots) if (s.clock >= start - 300 && s.clock < to + 600) line.append(s.clock).append(s.a && s.b ? "ab " : s.a ? "a " : s.b ? "b " : ". ");
            h.look.info(name + ": plays after " + (ready < 0 ? "never" : ready - due + " ms") + ", first seen after " + (seen < 0 ? "never" : seen - due + " ms, at " + seenAt)
                    + "; sent " + all + " times, " + loading + " while it loaded; plays in " + goes + " of " + there + " looks; off by " + began0 + " ms as it begins, by " + middle + " in its last half second, " + had + " ms later; speed up to " + fastest + ", at its end " + paceAtEnd + "; screens: " + line);
            StringBuilder told = new StringBuilder();
            for (Sent s : w.sent) if (s.clip == c && told.length() < 1500) told.append(s.wall - due).append(s.loading ? "L" : "").append(">").append(s.to).append("(").append(s.want).append(") ");
            h.look.info(name + ": sent, ms after it was due > to (should be): " + told);
            h.look.info(name + ": told that nothing plays in " + untold + " of " + looks + " looks while the project played");
            h.look.info(name + ": loaded, ms after it was due: " + since(w.loaded.get(c), due) + "; its first picture drawn: " + since(w.drew.get(c), due));
            int jumps = 0, waits = 0, soon = 0;
            long wait = 0, since = -1;
            for (Sent s : w.sent) if (s.clip == c && ready >= 0 && s.wall > ready && s.wall <= ready + 2000 && s.clock < to) jumps++;
            for (Moment m : w.moments) {
                if (ready < 0 || m.wall <= ready) continue;
                boolean stands = m.plays && m.clock < to - 100 && !m.off.containsKey(c) && Integer.valueOf(Player.STATE_READY).equals(m.state.get(c));
                if (stands && since < 0) {
                    since = m.wall;
                    waits++;
                    if (m.wall <= ready + 2000) soon++;
                }
                if (since >= 0) wait = Math.max(wait, m.wall - since);
                if (!stands) since = -1;
            }
            if (there > 0) h.look.info(name + ": by the former bar (90 %): " + (goes < there * 9 / 10 ? "RED" : "green"));
            h.look.info(name + ": in its first two seconds sent on " + jumps + " times and waited " + soon + " times; waited " + waits + " times in all, " + wait + " ms at the longest");
            if (untold > looks / 10) throw new AssertionError("it was told that nothing plays in " + untold + " of " + looks + " looks while the project played");
            if (seen < 0) throw new AssertionError("it was not seen while it was due, sent " + all + " times");
            if (loading > 1 + loads) throw new AssertionError("it was sent " + loading + " times while it loaded");
            if (loads == 0 && (jumps > 1 || soon > 1)) throw new AssertionError("in its first two seconds it was sent on " + jumps + " times and waited " + soon + " times");
            if (middle < 0) throw new AssertionError("NOT TRIED: it did not play after it was seen");
            if (goes < there * PLAYS_OF_100 / 100) throw new AssertionError("once there, it plays in " + goes + " of " + there + " looks only");
            if (middle > Math.max(STEP, began0 + 50)) throw new AssertionError("it falls behind: off by " + began0 + " ms as it began, by " + middle + " at its end");
            // A quarter faster makes up 250 ms in a second.
            if (had > began0 * 4 + 1000 && middle > STEP) throw new AssertionError("it had " + had + " ms to make up " + began0 + " and is off by " + middle + " ms");
            for (Sent s : w.sent) if (s.clip == c && (s.to < Math.min(s.want, c.getSourceDurationMs()) - 2 || s.to > s.want + 3000)) throw new AssertionError("it was sent to " + s.to + " when " + s.want + " was due");
        });
    }

    private static String since(List<Long> walls, long due) {
        StringBuilder s = new StringBuilder();
        if (walls != null) for (long wall : walls) if (wall >= due - 50 && s.length() < 600) s.append(wall - due).append(' ');
        return s.length() == 0 ? "never" : s.toString();
    }

    /** All stood still after {@code from} and plays again: the small film was sent to its new place at once. */
    private static void atOnce(StateWalkMaskHand h, Watch w, String name, int n, long from) {
        Clip c = its(h, n);
        h.look.step(name + "-at-once", () -> {
            long again = -1, stands = -1;
            boolean stood = false;
            int ranOn = 0;
            for (Moment m : w.moments) {
                if (m.wall < from) continue;
                if (!m.plays) {
                    if (!stood) stands = m.wall;
                    stood = true;
                    if (m.wall > stands + 300 && m.off.containsKey(c)) ranOn++;
                }
                else if (stood && m.clock >= c.getOverlayStartMs()) { again = m.wall; break; }
            }
            if (ranOn > 0) throw new AssertionError("it played on while the project stood still, in " + ranOn + " looks");
            if (again < 0) throw new AssertionError("NOT TRIED: it did not stand still and play again");
            for (Moment m : w.moments) if (m.wall >= again && m.wall <= again + AT_ONCE && m.off.containsKey(c) && Math.abs(m.off.get(c)) <= STEP) {
                h.look.info(name + ": " + (m.wall - again) + " ms after all played again it plays in its place");
                return;
            }
            for (Sent s : w.sent) if (s.clip == c && s.wall >= from && s.wall < again && Math.abs(s.to - s.want) <= STEP) {
                h.look.info(name + ": sent there " + (again - s.wall) + " ms before all played again");
                return;
            }
            for (Sent s : w.sent) if (s.clip == c && s.wall >= again - 100) {
                h.look.info(name + ": sent " + (s.wall - again) + " ms after all played again");
                if (s.wall - again > AT_ONCE) throw new AssertionError("it was sent only " + (s.wall - again) + " ms after all played again");
                return;
            }
            throw new AssertionError("it was not sent anew");
        });
    }

    // -- the walks --------------------------------------------------------------------------------------------------

    @Test public void itComesWhileAllPlays() throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-waits")) {
            new StateWalkEditHand(h).s.ownFilms();

            FaditorProject p = film("one");
            small(p, 'A', "first", 0.5f, FROM, TO, 1);
            judge(h, play(h, p, 9000, null), "one", 0, true, 0, 0);

            p = still("one still");
            small(p, 'A', "first", 0.5f, FROM, TO, 1);
            judge(h, play(h, p, 9000, null), "one-over-a-still", 0, true, 0, 0);

            p = still("sound still");
            small(p, 'S', "first", 0.5f, FROM, TO, 1);
            judge(h, play(h, p, 9000, null), "with-sound-over-a-still", 0, true, 0, 0);

            p = film("sound");
            small(p, 'S', "first", 0.5f, FROM, TO, 1);
            judge(h, play(h, p, 9000, null), "with-sound", 0, true, 0, 0);

            p = film("fast");
            small(p, 'A', "first", 0.5f, FROM, FROM + 2000, 2);
            judge(h, play(h, p, 9000, null), "double-speed", 0, true, 0, 0);

            p = film("two");
            small(p, 'A', "first", 0.25f, FROM, TO, 1);
            small(p, 'B', "second", 0.75f, FROM, TO, 1);
            Watch two = play(h, p, 9000, null);
            judge(h, two, "two-the-lower", 0, true, 0, 0);
            judge(h, two, "two-the-upper", 1, false, 0, 0);

            p = film("shorter than its file");
            recorded(small(p, 'A', "first", 0.5f, FROM, FILM, 1), 1000, 7000);
            judge(h, play(h, p, 9000, null), "shorter-than-its-file", 0, true, 0, 0);

            p = film("longer than its file");
            small(p, 'A', "first", 0.5f, FROM, FROM + StateWalkShapeHand.LONG + 1500, 1);
            judge(h, play(h, p, 9000, null), "longer-than-its-file", 0, true, 0, 0);
            h.end();
        }
    }

    /** What the loop of a marked range does at its end is done here: the same call, to a chosen place. */
    @Test public void pausedJumpedAndLoopedWhileItLoads() throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-waits-moved")) {
            new StateWalkEditHand(h).s.ownFilms();
            long[] when = {0};

            FaditorProject p;
            Watch w;
            for (String as : new String[]{"paused-while-loading", "paused-over-a-still"}) {
                p = as.endsWith("still") ? still(as) : film(as);
                small(p, 'A', "first", 0.5f, FROM, TO, 1);
                w = play(h, p, 11_000, x -> {
                    x.untilItLoads(its(h, 0));
                    when[0] = SystemClock.uptimeMillis();
                    press(h);
                    Look.sleep(700);
                    press(h);
                });
                judge(h, w, as, 0, true, when[0] + 700, 1);
                atOnce(h, w, as, 0, when[0]);
            }

            p = film("dragged");
            recorded(small(p, 'A', "first", 0.5f, FROM, FILM, 1), 0, 6000);
            w = play(h, p, 11_000, x -> {
                x.untilItLoads(its(h, 0));
                when[0] = SystemClock.uptimeMillis();
                press(h);
                for (long ms = 1400; ms <= 2600; ms += 200) {
                    Look.call(h.a, "seekMarkerPosition", ms);
                    Look.sleep(60);
                }
                when[0] = SystemClock.uptimeMillis();
                press(h);
            });
            // The drag has sent it there already; the last place is the only one that counts.
            judge(h, w, "dragged-while-loading", 0, true, when[0], 1);

            p = film("jumped");
            recorded(small(p, 'A', "first", 0.5f, FROM, FILM, 1), 0, 6000);
            w = play(h, p, 9000, x -> {
                x.untilItLoads(its(h, 0));
                when[0] = SystemClock.uptimeMillis();
                Look.call(h.a, "startMarkerPlaybackAt", 2500L);
            });
            judge(h, w, "jumped-while-loading", 0, true, when[0], 2);
            atOnce(h, w, "jumped-while-loading", 0, when[0]);

            p = film("looped");
            small(p, 'A', "first", 0.5f, FROM, TO, 1);
            w = play(h, p, 14_000, x -> {
                x.until(3500);
                when[0] = SystemClock.uptimeMillis();
                Look.call(h.a, "startMarkerPlaybackAt", 500L);
            });
            judge(h, w, "looped-to-the-start", 0, true, when[0], 1);
            atOnce(h, w, "looped-to-the-start", 0, when[0]);

            p = film("looped inside");
            small(p, 'A', "first", 0.5f, FROM, TO, 1);
            w = play(h, p, 14_000, x -> {
                x.until(3500);
                when[0] = SystemClock.uptimeMillis();
                Look.call(h.a, "startMarkerPlaybackAt", 1500L);
            });
            judge(h, w, "looped-inside", 0, true, when[0], 1);
            atOnce(h, w, "looped-inside", 0, when[0]);
            h.end();
        }
    }

    /** Paused while it still makes up its time: the picture is the one of that place, and played on it has its own speed again. */
    @Test public void pausedWhileItCatchesUp() throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-waits-faster")) {
            new StateWalkEditHand(h).s.ownFilms();
            FaditorProject p = film("faster");
            small(p, 'A', "first", 0.5f, FROM, TO, 1);
            long[] at = {-1, -1, -1};
            Watch w = play(h, p, 16_000, x -> {
                Clip c = its(h, 0);
                for (long t = SystemClock.uptimeMillis(); at[0] < 0; Look.sleep(2)) {
                    Moment m = x.last();
                    if (m != null && m.plays && m.off.containsKey(c) && m.pace.get(c) > 1) at[0] = m.wall;
                    else if (SystemClock.uptimeMillis() - t > 12_000) throw new AssertionError("NOT TRIED: it never ran faster than its own speed");
                }
                press(h);
                at[1] = SystemClock.uptimeMillis();
                Look.sleep(6000);
                at[2] = SystemClock.uptimeMillis();
                press(h);
            });
            Clip c = its(h, 0);
            h.look.step("paused-in-its-place", () -> {
                if (at[2] < 0) throw new AssertionError("NOT TRIED: it was not paused while it caught up");
                Moment m = w.at(at[2] - 50);
                Sent s = null;
                for (Sent one : w.sent) if (one.clip == c && one.wall >= at[0] && one.wall < at[2]) s = one;
                long should = c.overlaySourceMsAt(m.clock);
                h.look.info("faster: paused at " + m.clock + ", sent " + (s == null ? "nowhere" : "to " + s.to) + ", should be " + should + "; its speed " + m.pace.get(c));
                if (m.plays) throw new AssertionError("NOT TRIED: the pause did not take");
                if (s == null || Math.abs(s.to - should) > 34) throw new AssertionError("the paused picture is not the one of its place");
                if (m.pace.get(c) != 1) throw new AssertionError("paused, it keeps the speed " + m.pace.get(c));
            });
            h.look.step("played-on-at-its-own-speed", () -> {
                long on = -1, off = -1;
                float fastest = 0, end = 0;
                for (Moment m : w.moments) {
                    if (at[2] < 0 || m.wall < at[2] || !m.plays || m.clock >= TO || !m.off.containsKey(c)) continue;
                    if (on < 0) { on = m.wall; off = m.off.get(c); }
                    if (m.wall <= on + 200) fastest = Math.max(fastest, m.pace.get(c));
                    end = m.pace.get(c);
                }
                h.look.info("faster: played on " + (on - at[2]) + " ms after the press, off by " + off + " ms, speed up to " + fastest + " in its first 200 ms, at its end " + end);
                if (on < 0) throw new AssertionError("NOT TRIED: it did not play on");
                if (Math.abs(off) <= STEP && fastest != 1) throw new AssertionError("in its place, it has the speed " + fastest);
                if (Math.abs(off) > STEP) throw new AssertionError("it is off by " + off + " ms as it plays on");
            });
            h.end();
        }
    }

    /**
     * One right after the other: on one lane, without and with looks, and on two lanes where the film itself is cut. The second is there in
     * its time, and the first one's last picture does not stand on into it: on today's app it stood for two seconds (run 53111836732).
     */
    @Test public void oneRightAfterTheOther() throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-waits-after")) {
            new StateWalkEditHand(h).s.ownFilms();
            for (String as : new String[]{"plain", "looks", "over-a-cut"}) {
                FaditorProject p = as.equals("over-a-cut") ? still("after " + as) : film("after " + as);
                boolean cut = as.equals("over-a-cut");
                Clip first = small(p, 'A', "first", cut ? 0.25f : 0.5f, FROM, 3000, 1), second = small(p, 'B', cut ? "second" : "first", cut ? 0.75f : 0.5f, 3000, 6000, 1);
                if (cut) cut(p, 3000);

                if (as.equals("looks")) { warm(first); warm(second); }
                Watch w = play(h, p, 9000, null);
                judge(h, w, "after-" + as + "-the-first", 0, true, 0, 0);
                judge(h, w, "after-" + as + "-the-second", 1, false, 0, 0);
                int still = 0;
                for (Shot s : w.shots) if (s.a && s.clock >= 3150 && s.clock < 6000 && still++ < 2) h.save(s.is, "after-" + as + "-still-the-first-" + s.clock);
                long longest = 0;
                for (Shot s : w.shots) if (s.a && s.clock >= 3000 && s.clock < 6000) longest = Math.max(longest, s.clock - 3000);
                long stood = longest;
                // A number only: a row of its own (STU-lastpicture).
                h.look.info("after-" + as + ": the first film's picture is on " + still + " screens more than 150 ms into the second, the last " + stood + " ms into it");
            }
            h.end();
        }
    }

    /** Numbers only: a sound that the playing project comes to, a short file and the middle of a long one. */
    @Test public void aSoundThatComesInPlay() throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-waits-sound")) {
            for (long lasts : new long[]{5_000, 600_000}) {
                File f = new File(Look.app().getFilesDir(), "TEST_walk_waits_" + lasts + ".m4a");
                if (!f.exists()) tone(f, null, lasts);
                FaditorProject p = still("sound " + lasts);
                AudioClip s = new AudioClip(Uri.fromFile(f), lasts);
                long in = lasts > 10_000 ? lasts / 2 : 0;
                s.setInPointMs(in);
                s.setOutPointMs(in + 4000);
                s.setLayerId("sound");
                s.setOffsetMs(FROM);
                p.getTimeline().addAudioClip(s, false);
                h.open(p);
                h.letGo();
                h.playhead(0);
                Look.sleep(2000);
                Object sync = Look.get(h.a, "audioLayerSync");
                long[] due = {-1}, plays = {-1}, lastTry = {-1};
                StringBuilder tries = new StringBuilder();
                int[] n = {0};
                press(h);
                for (long t = SystemClock.uptimeMillis(); SystemClock.uptimeMillis() - t < 7000; Look.sleep(8)) Look.main(() -> {
                    long now = SystemClock.elapsedRealtime();
                    long clock = ((com.fadcam.ui.faditor.timeline.EditorTimelineView) Look.get(h.a, "editorTimeline")).getPlayheadPositionMs();
                    List<?> players = (List<?>) Look.get(h.a, "audioPlayers");
                    if (due[0] < 0 && clock >= FROM) due[0] = now;
                    if (due[0] >= 0 && plays[0] < 0 && !players.isEmpty() && players.get(0) != null
                            && ((com.fadcam.ui.faditor.audio.live.LanePlayer) players.get(0)).isPlaying()) plays[0] = now;
                    if (!(sync instanceof com.fadcam.ui.faditor.audio.AudioLayerSync)) return;
                    for (Object at : ((Map<?, ?>) Look.get(sync, "lastStartAttemptMs")).values()) if ((Long) at != lastTry[0]) {
                        lastTry[0] = (Long) at;
                        n[0]++;
                        tries.append(lastTry[0] - due[0]).append(' ');
                    }
                });
                h.look.info("a sound of " + lasts + " ms from " + in + ", by " + sync.getClass().getSimpleName() + ": sent " + n[0] + " times, at " + tries + "ms after it was due; it plays after "
                        + (due[0] < 0 ? "NOT TRIED" : plays[0] < 0 ? "never" : plays[0] - due[0] + " ms"));
            }
            h.end();
        }
    }
}