package com.fadcam.looks;

import android.accessibilityservice.AccessibilityService;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Rect;
import android.media.Image;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMuxer;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import androidx.media3.exoplayer.DecoderCounters;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.looks.StateWalkPipWaitsTest.Moment;
import com.fadcam.looks.StateWalkPipWaitsTest.Sent;
import com.fadcam.looks.StateWalkPipWaitsTest.Watch;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.Transition;
import com.fadcam.ui.faditor.player.FaditorPlayerManager;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * STATE walk (STU-pipwaits): a small film never goes on without the film under it. That one hangs, ends, is lost, is paused just as a photo
 * ends, or Studio is left. And a small film whose whole pictures lie far apart comes late, not never; and the film under one, two and three.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkPipHoldsTest {
    private static final long FROM = 1000, TO = 5000;

    private static ExoPlayer main(StateWalkMaskHand h) { return ((FaditorPlayerManager) Look.get(h.a, "playerManager")).getPlayer(); }

    /** The film's player is kept loading for {@code ms}: it wants to play and its clock stands. */
    private static void hang(StateWalkMaskHand h, long ms) {
        for (long t = SystemClock.uptimeMillis(); SystemClock.uptimeMillis() - t < ms; Look.sleep(10)) Look.main(() -> {
            ExoPlayer p = main(h);
            if (p.getPlaybackState() == ExoPlayer.STATE_READY) p.seekTo(p.getCurrentPosition());
        });
    }

    /** Until the project has not played for half a second; since when. */
    private static long untilItStands(Watch w) {
        for (long t = SystemClock.uptimeMillis(); SystemClock.uptimeMillis() - t < 20_000; Look.sleep(20)) {
            long last = -1;
            synchronized (w.moments) { for (Moment m : w.moments) if (m.plays) last = m.wall; }
            if (last >= 0 && SystemClock.uptimeMillis() - last > 500) return last;
        }
        throw new AssertionError("NOT TRIED: the project did not stop");
    }

    /** The film hangs for two and a half seconds under a small film with a sound; then once more, and Studio is left in it. */
    @Test public void theFilmHangs() throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-holds-hangs")) {
            new StateWalkEditHand(h).s.ownFilms();
            long[] at = new long[2];

            FaditorProject p = StateWalkShapeHand.films("holds hangs", "A4000 B4000");
            StateWalkPipWaitsTest.small(p, 'S', "first", 0.5f, FROM, TO, 1);
            Watch w = StateWalkPipWaitsTest.play(h, p, 14_000, x -> {
                x.until(3000);
                at[0] = SystemClock.uptimeMillis();
                hang(h, 2500);
                at[1] = SystemClock.uptimeMillis();
            });
            Clip c = StateWalkPipWaitsTest.its(h, 0);
            h.look.step("it-waits-too", () -> {
                long went = w.at(at[1]).clock - w.at(at[0]).clock;
                int before = StateWalkPipPhotoTest.looks(w, 0, at[0], m -> m.loud.containsKey(c)), all = StateWalkPipPhotoTest.looks(w, at[0] + 600, at[1], m -> true),
                        heard = StateWalkPipPhotoTest.looks(w, at[0] + 600, at[1], m -> m.loud.containsKey(c));
                // Behind the standing playhead it may play on until it is there; beyond it nothing is heard.
                int beyond = StateWalkPipPhotoTest.looks(w, at[0] + 600, at[1], m -> m.loud.containsKey(c) && m.off.get(c) > 100);
                long last = at[0], most = Long.MIN_VALUE;
                int again = 0;
                for (Moment m : w.moments) if (m.wall >= at[0] + 600 && m.wall <= at[1] && m.loud.containsKey(c)) most = Math.max(most, m.off.get(c));
                for (Moment m : w.moments) if (m.wall >= at[0] && m.wall <= at[1] && m.loud.containsKey(c)) last = m.wall;
                for (Sent s : w.sent) if (s.clip == c && s.wall >= at[0]) again++;
                List<Long> off = new ArrayList<>();
                for (Moment m : w.moments) if (m.wall > at[1] + 1500 && m.plays && m.clock < TO && m.off.containsKey(c)) off.add(Math.abs(m.off.get(c)));
                Collections.sort(off);
                long middle = off.isEmpty() ? -1 : off.get(off.size() / 2);
                h.look.info("the film hangs for " + (at[1] - at[0]) + " ms, the playhead goes on by " + went + " ms; the small film was heard in " + before + " looks before, last "
                        + (last - at[0]) + " ms into it, after 600 ms in " + heard + " of " + all + " looks, beyond the playhead by more than 100 ms in " + beyond + (most == Long.MIN_VALUE ? "" : " (at most " + most + " ms)") + "; sent " + again + " times from then on; after it off by " + middle + " ms, of " + off.size() + " looks");
                if (went > 700) throw new AssertionError("NOT TRIED: the film went on by " + went + " ms");
                if (before < 4 || all < 20) throw new AssertionError("NOT TRIED: heard in " + before + " looks before, " + all + " looks in it");
                if (beyond > 0) throw new AssertionError("it is heard beyond the standing playhead in " + beyond + " of " + all + " looks, by up to " + most + " ms");
                if (middle < 0) throw new AssertionError("it does not go on with the film");
                if (middle > 150) throw new AssertionError("after it, it is off by " + middle + " ms");
            });

            p = StateWalkShapeHand.films("holds left", "A4000 B4000");
            StateWalkPipWaitsTest.small(p, 'S', "first", 0.5f, FROM, TO, 1);
            Watch left = StateWalkPipWaitsTest.play(h, p, 12_000, x -> {
                x.until(3000);
                hang(h, 300);
                Look.ins().getUiAutomation().performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME);
                hang(h, 1500);
                at[0] = SystemClock.uptimeMillis();
                Look.sleep(2500);
                at[1] = SystemClock.uptimeMillis();
            });
            StateWalkPipPhotoTest.silent(h, left, "left-while-it-hangs", StateWalkPipWaitsTest.its(h, 0), at[0] - 800, at[1]);
            h.end();
        }
    }

    /** The film ends with the small film; its next clip has no file; it is paused in the moment in which a photo ends. */
    @Test public void theFilmStops() throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-holds-stops")) {
            new StateWalkEditHand(h).s.ownFilms();
            long[] at = new long[2];

            FaditorProject p = StateWalkShapeHand.films("holds ends", "A2500 B2500");
            StateWalkPipWaitsTest.small(p, 'S', "first", 0.5f, FROM, TO, 1);
            Watch w = StateWalkPipWaitsTest.play(h, p, 10_000, x -> {
                x.until(3000);
                at[0] = untilItStands(x);
                Look.sleep(2000);
                at[1] = SystemClock.uptimeMillis();
            });
            StateWalkPipPhotoTest.silent(h, w, "the-film-ends", StateWalkPipWaitsTest.its(h, 0), at[0], at[1]);

            p = StateWalkPipWaitsTest.still("holds lost");
            p.getTimeline().getClip(0).setOutPointMs(3000);
            Clip lost = new Clip(Uri.fromFile(new File(Look.app().getFilesDir(), "TEST_walk_no_such_film.mp4")), 4000);
            lost.setOutPointMs(2000);
            p.getTimeline().addClip(lost);
            p.getTimeline().addClip(StateWalkShapeHand.clip('B', 2000));
            p.getTimeline().addClip(StateWalkShapeHand.clip('A', 2000));
            p.getTimeline().addTransition(new Transition(Transition.Type.CROSS_DISSOLVE, 400, 2));
            StateWalkPipWaitsTest.small(p, 'S', "first", 0.5f, 200, TO, 1);
            w = StateWalkPipWaitsTest.play(h, p, 10_000, x -> {
                x.until(2000);
                at[0] = untilItStands(x);
                Look.sleep(2000);
                at[1] = SystemClock.uptimeMillis();
            });
            StateWalkPipPhotoTest.silent(h, w, "the-next-clip-is-lost", StateWalkPipWaitsTest.its(h, 0), at[0], at[1]);

            p = StateWalkPipWaitsTest.still("holds photo's end");
            p.getTimeline().getClip(0).setOutPointMs(3000);
            p.getTimeline().addClip(StateWalkShapeHand.clip('B', 3000));
            p.getTimeline().addClip(StateWalkShapeHand.clip('A', 2000));
            p.getTimeline().addTransition(new Transition(Transition.Type.CROSS_DISSOLVE, 400, 1));
            StateWalkPipWaitsTest.small(p, 'S', "first", 0.5f, 200, TO, 1);
            boolean[] pressed = {false};
            w = StateWalkPipWaitsTest.play(h, p, 9000, x -> {
                x.until(2000);
                Handler on = new Handler(Looper.getMainLooper());
                long until = SystemClock.uptimeMillis() + 8000;
                on.post(new Runnable() {
                    @Override public void run() {
                        if (!(Boolean) Look.get(h.a, "imagePlaybackActive")) {
                            at[0] = SystemClock.uptimeMillis();
                            h.a.findViewById(com.fadcam.R.id.btn_play_pause).performClick();
                            pressed[0] = true;
                        } else if (SystemClock.uptimeMillis() < until) on.post(this);
                    }
                });
                while (!pressed[0] && SystemClock.uptimeMillis() < until) Look.sleep(20);
                Look.sleep(2500);
                at[1] = SystemClock.uptimeMillis();
            });
            Watch end = w;
            h.look.step("paused-as-the-photo-ends", () -> {
                if (!pressed[0]) throw new AssertionError("NOT TRIED: the photo did not end");
                int on = StateWalkPipPhotoTest.looks(end, at[0] + 400, at[1], m -> m.plays);
                h.look.info("paused as the photo ends, at " + end.at(at[0]).clock + "; the project plays in " + on + " looks after it");
                if (on > 0) throw new AssertionError("NOT TRIED: the pause did not take");
            });
            StateWalkPipPhotoTest.silent(h, w, "silent-after-the-photo's-end", StateWalkPipWaitsTest.its(h, 0), at[0], at[1]);
            h.end();
        }
    }

    /** An orange block over grey that goes right by 30 in a second, 12 s of 15 pictures, and only the first of them a whole one. */
    private static File far() throws Exception { return block(15, 60, 12); }

    /** That block: {@code fps} pictures a second, a whole one every {@code every} seconds, {@code secs} seconds long. */
    static File block(int fps, int every, int secs) throws Exception {
        File to = new File(Look.app().getFilesDir(), "TEST_walk_holds_" + fps + "_" + every + "_" + secs + ".mp4"), part = new File(to.getPath() + ".part");
        if (to.exists()) return to;
        int w = 640, h = 360, all = secs * fps;
        MediaFormat f = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, w, h);
        f.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible);
        f.setInteger(MediaFormat.KEY_BIT_RATE, 4_000_000);
        f.setInteger(MediaFormat.KEY_FRAME_RATE, fps);
        f.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, every);
        MediaCodec encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC);
        MediaMuxer muxer = new MediaMuxer(part.getPath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
        int track = -1;
        try {
            encoder.configure(f, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
            encoder.start();
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            long until = SystemClock.uptimeMillis() + 180_000;
            for (int sent = 0; (info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) == 0; ) {
                if (SystemClock.uptimeMillis() > until) throw new AssertionError("the test's film was not made in three minutes");
                int in = sent <= all ? encoder.dequeueInputBuffer(10_000) : -1;
                if (in >= 0) {
                    if (sent < all) {
                        Image im = encoder.getInputImage(in);
                        for (int p = 0; p < 3; p++) {
                            Image.Plane plane = im.getPlanes()[p];
                            ByteBuffer b = plane.getBuffer();
                            int step = p == 0 ? 1 : 2, left = 20 + 30 * sent / fps;
                            for (int y = 0; y < h / step; y++) for (int x = 0; x < w / step; x++) {
                                boolean block = x * step >= left && x * step < left + 120 && y * step >= 120 && y * step < 240;
                                b.put(y * plane.getRowStride() + x * plane.getPixelStride(), (byte) (p == 0 ? (block ? 140 : x % 40 < 10 ? 110 : 64) : !block ? 128 : p == 1 ? 60 : 180));
                            }
                        }
                    }
                    encoder.queueInputBuffer(in, 0, sent < all ? w * h * 3 / 2 : 0, sent * 1_000_000L / fps, sent < all ? 0 : MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                    sent++;
                }
                int o = encoder.dequeueOutputBuffer(info, 10_000);
                if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    track = muxer.addTrack(encoder.getOutputFormat());
                    muxer.start();
                } else if (o >= 0) {
                    if (info.size > 0 && (info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) muxer.writeSampleData(track, encoder.getOutputBuffer(o), info);
                    encoder.releaseOutputBuffer(o, false);
                }
            }
        } finally {
            encoder.release();
            if (track >= 0) muxer.stop();
            muxer.release();
        }
        if (!part.renameTo(to)) throw new AssertionError("the test's film was not put in place");
        return to;
    }

    private static List<Long> whole(String film) throws Exception {
        MediaExtractor x = new MediaExtractor();
        List<Long> at = new ArrayList<>();
        try {
            x.setDataSource(film);
            x.selectTrack(0);
            for (; x.getSampleTime() >= 0; x.advance()) if ((x.getSampleFlags() & MediaExtractor.SAMPLE_FLAG_SYNC) != 0) at.add(x.getSampleTime() / 1000);
        } finally { x.release(); }
        return at;
    }

    /** Paused at 9 s of it: the orange block comes to stand where that picture has it. */
    private static void pausedInIt(StateWalkMaskHand h, File far) throws Exception {
        FaditorProject p = StateWalkPipWaitsTest.still("holds far paused");
        Clip c = StateWalkPipWaitsTest.small(p, 'A', "first", 0.5f, FROM, TO, 1);
        c.setSourceUri(Uri.fromFile(far));
        c.setSourceDurationMs(12_000);
        c.setOutPointMs(11_000);
        c.setInPointMs(7000);
        h.open(p);
        h.letGo();
        h.playhead(3000);
        long from = SystemClock.uptimeMillis();
        Rect v = h.canvas();
        double wide = 0.45 * v.width(), should = (20 + 30 * 9) / 640d, is = -1;
        for (; SystemClock.uptimeMillis() - from < 60_000 && Math.abs(is - should) > 0.03; Look.sleep(300)) {
            Bitmap b = Look.ins().getUiAutomation().takeScreenshot().copy(Bitmap.Config.ARGB_8888, false);
            is = -1;
            for (int x = v.left + 2; x < v.right - 2 && is < 0; x++) {
                int on = b.getPixel(x, v.centerY());
                if (Color.red(on) - Color.blue(on) > 90 && Color.red(on) - Color.green(on) > 30) is = (x - (v.centerX() - wide / 2)) / wide;
            }
        }
        double at = is;
        long after = SystemClock.uptimeMillis() - from;
        h.look.shot("far-paused");
        h.look.step("far-paused", () -> {
            h.look.info(String.format(java.util.Locale.US, "far-paused: the block's left edge is at %.3f of the small film, should be %.3f, after %d ms", at, should, after));
            if (Math.abs(at - should) > 0.03) throw new AssertionError("the paused picture is not the one of its place");
        });
    }

    /**
     * A film with one whole picture, its first: to begin in its middle costs the way from there. Paused, the exact picture comes, however
     * long it takes. Playing, it comes late from 3 s in; from 7 s in it is numbers only, a slow machine's way is longer than it lasts.
     */
    @Test public void wholePicturesFarApart() throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-holds-far")) {
            new StateWalkEditHand(h).s.ownFilms();
            File far = far();
            h.look.info("whole pictures at, ms: film A " + whole(new File(Look.app().getFilesDir(), "TEST_walk_shape_A2.mp4").getPath()) + "; the far one " + whole(far.getPath()));
            pausedInIt(h, far);
            for (int in : new int[]{3000, 7000}) for (boolean still : new boolean[]{true, false}) {
                FaditorProject p = still ? StateWalkPipWaitsTest.still("holds far still") : StateWalkPipWaitsTest.film("holds far film");
                Clip c = StateWalkPipWaitsTest.small(p, 'A', "first", 0.5f, FROM, in == 3000 ? 7000 : TO, 1);
                c.setSourceUri(Uri.fromFile(far));
                c.setSourceDurationMs(12_000);
                c.setOutPointMs(in == 3000 ? 9000 : 11_000);
                c.setInPointMs(in);
                Watch w = StateWalkPipWaitsTest.play(h, p, 9000, null);
                Clip its = StateWalkPipWaitsTest.its(h, 0);
                String name = (in == 3000 ? "far-3s" : "far-7s") + (still ? "-over-a-photo" : "-over-a-film");
                h.look.step(name, () -> {
                    long due = -1, plays = -1, seen = -1;
                    for (Moment m : w.moments) {
                        if (due < 0 && m.plays && m.clock >= FROM) due = m.wall;
                        if (plays < 0 && m.off.containsKey(its)) plays = m.wall;
                    }
                    for (StateWalkPipWaitsTest.Shot s : w.shots) if (due >= 0 && s.wall >= due && s.a) { seen = s.wall; h.save(s.is, name + "-first-seen"); break; }
                    StringBuilder sent = new StringBuilder(), off = new StringBuilder();
                    int times = 0, n = 0;
                    for (Sent s : w.sent) if (s.clip == its && s.wall >= due - 50) { times++; sent.append(s.wall - due).append(s.loading ? "L>" : ">").append(s.to).append(" (").append(s.want).append(") "); }
                    for (Moment m : w.moments) if (m.off.containsKey(its) && n++ % 10 == 0) off.append(m.clock).append(':').append(m.off.get(its)).append(' ');
                    h.look.info(name + ": plays after " + (plays - due) + " ms, seen after " + (seen - due) + "; plays in " + n + " looks; sent " + times + " times, ms > to (due): " + sent + "; playhead: off: " + off);
                    if (due < 0) throw new AssertionError("NOT TRIED: the playhead did not come to it");
                    if (in == 7000) return;
                    if (plays < 0 || seen < 0 || n < 4) throw new AssertionError("it did not come: it plays in " + n + " looks");
                    if (times > 4) throw new AssertionError("it was sent " + times + " times");
                });
            }
            h.end();
        }
    }

    /** Three small films with a sound, over a photo and over a film: the preview shows the lowest as stills, and its sound alone is played. */
    @Test public void theThirdOnesSound() throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-holds-third")) {
            new StateWalkEditHand(h).s.ownFilms();
            for (boolean still : new boolean[]{true, false}) {
                FaditorProject p = still ? StateWalkPipWaitsTest.still("holds third still") : StateWalkPipWaitsTest.film("holds third film");
                String[] lanes = {"first", "third", "second"};
                for (int i = 0; i < 3; i++) StateWalkPipWaitsTest.small(p, 'S', lanes[i], 0.2f + 0.3f * i, FROM, TO, 1);
                Watch w = StateWalkPipWaitsTest.play(h, p, 9000, null);
                String name = still ? "third-over-a-photo" : "third-over-a-film";
                h.look.step(name, () -> {
                    StringBuilder said = new StringBuilder();
                    List<String> wrong = new ArrayList<>();
                    int unseen = 0;
                    for (int i = 0; i < 3; i++) {
                        Clip c = StateWalkPipWaitsTest.its(h, i);
                        long due = -1, first = -1;
                        int all = 0, heard = 0, live = 0;
                        for (Moment m : w.moments) {
                            if (!m.plays || m.clock < FROM || m.clock >= TO) continue;
                            if (due < 0) due = m.wall;
                            if (first < 0 && m.loud.containsKey(c)) first = m.wall;
                            if (m.state.containsKey(c)) live++;
                            if (m.clock < FROM + 2000) continue;
                            all++;
                            if (m.loud.containsKey(c)) heard++;
                        }
                        if (live == 0) unseen++;
                        said.append(i).append(live == 0 ? " (sound only)" : "").append(": heard after ").append(first < 0 ? "never" : first - due + " ms").append(", from 2 s on in ").append(heard).append(" of ").append(all).append(" looks; ");
                        if (all < 8) wrong.add("NOT TRIED: " + all + " looks");    // three small films leave the main thread some eight a second
                        else if (heard < all / 2) wrong.add("small film " + i + " is heard in " + heard + " of " + all + " looks");
                    }
                    h.look.info(name + ": " + said);
                    if (unseen != 1) wrong.add("NOT TRIED: " + unseen + " of them are played by their sound alone");
                    if (!wrong.isEmpty()) throw new AssertionError(String.join("; ", wrong));
                });
            }
            h.end();
        }
    }
    /** Numbers only: how the film under them plays, with none, one, two and three small films that come to play. */
    @Test public void theFilmUnderThem() throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-holds-under")) {
            new StateWalkEditHand(h).s.ownFilms();
            for (int round = 0; round < 2; round++) for (int n = 0; n <= 3; n++) {
                FaditorProject p = StateWalkShapeHand.films("holds under " + n, "A4000 B3500");
                String[] lanes = {"first", "second", "third"};
                for (int i = 0; i < n; i++) StateWalkPipWaitsTest.small(p, i == 1 ? 'B' : 'A', lanes[i], 0.2f + 0.3f * i, FROM, TO, 1);
                // One that never comes in this time: without any the small films have no clock to look at.
                if (n == 0) StateWalkPipWaitsTest.small(p, 'A', lanes[0], 0.5f, 6500, 7000, 1);
                int[][] is = new int[2][];
                long[] at = new long[2];
                Watch w = StateWalkPipWaitsTest.play(h, p, 9000, x -> {
                    for (int i = 0; i < 2; i++) {
                        x.until(i == 0 ? FROM : TO);
                        int k = i;
                        Look.main(() -> {
                            DecoderCounters c = main(h).getVideoDecoderCounters();
                            if (c == null) return;
                            c.ensureUpdated();
                            is[k] = new int[]{c.renderedOutputBufferCount, c.droppedBufferCount, c.maxConsecutiveDroppedBufferCount, c.skippedOutputBufferCount};
                        });
                        at[i] = SystemClock.uptimeMillis();
                    }
                });
                long stood = 0, since = -1, clock = -1;
                int sent = 0;
                for (Moment m : w.moments) if (m.wall >= at[0] && m.wall <= at[1]) {
                    if (m.clock != clock) { clock = m.clock; since = m.wall; }
                    stood = Math.max(stood, m.wall - since);
                }
                for (Sent s : w.sent) if (s.wall >= at[0] - 50 && s.wall <= at[1]) sent++;
                h.look.info("round " + round + ", " + n + " small films: the playhead needs " + (at[1] - at[0]) + " ms for 4000, stands at most " + stood + " ms; the film's pictures "
                        + (is[0] == null || is[1] == null ? "not counted" : "shown " + (is[1][0] - is[0][0]) + ", dropped " + (is[1][1] - is[0][1]) + ", at most " + is[1][2] + " in a row")
                        + "; small films sent " + sent + " times, looks " + w.moments.size());
            }
            h.end();
        }
    }
}
