package com.fadcam.looks;

import android.accessibilityservice.AccessibilityService;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.SystemClock;
import android.view.View;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.looks.StateWalkPipWaitsTest.Moment;
import com.fadcam.looks.StateWalkPipWaitsTest.Sent;
import com.fadcam.looks.StateWalkPipWaitsTest.Watch;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.Transition;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * STATE walk (STU-pipwaits): a small film with a sound over a photo, which the editor plays by its own timer and not by a player. It plays
 * as over a film: on over the seam to a film and back, as loud as it is set, and silent as soon as the project stops, however that comes.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkPipPhotoTest {
    private static final long FROM = 1000, TO = 5000;
    /** The tone in the small film, by its making: 5000 high. */
    private static final double TONE = 5000 / Math.sqrt(2);

    interface Until { boolean is(Moment m); }

    /** In how many looks from {@code from} to {@code to} (wall) it is so. */
    static int looks(Watch w, long from, long to, Until is) {
        int n = 0;
        for (Moment m : w.moments) if (m.wall >= from && m.wall <= to && is.is(m)) n++;
        return n;
    }

    /** The longest time {@code c} did not play while the project did, from when it first played on. */
    private static long gap(Watch w, Clip c) { return gap(w, c, false); }

    /** Each stop of the small film and each standstill of the playhead itself, longer than 250 ms: where, and how long. */
    private static String stops(Watch w, Clip c) {
        StringBuilder small = new StringBuilder(), film = new StringBuilder();
        long off = -1, since = -1, clock = -1, last = -1;
        boolean began = false;
        for (Moment m : w.moments) {
            if (!m.plays || m.clock < c.getOverlayStartMs() || m.clock >= TO - 200) continue;
            boolean on = m.off.containsKey(c);
            if (on) {
                if (began && off >= 0 && m.wall - off > 250) small.append(m.clock).append(':').append(m.wall - off).append(' ');
                began = true;
                off = -1;
            } else if (off < 0) off = m.wall;
            if (m.clock != clock) {
                if (since >= 0 && last - since > 250) film.append(clock).append(':').append(last - since).append(' ');
                clock = m.clock;
                since = m.wall;
            }
            last = m.wall;
        }
        return "stops of the small film, at:ms " + (small.length() == 0 ? "none" : small) + "; standstills of the playhead itself " + (film.length() == 0 ? "none" : film);
    }

    private static long gap(Watch w, Clip c, boolean all) {
        long longest = 0, since = -1;
        boolean began = false;
        for (Moment m : w.moments) {
            boolean due = m.plays && (all || !m.stands) && m.clock >= c.getOverlayStartMs() && m.clock < TO - 200;
            if (m.off.containsKey(c)) { began = true; since = -1; }
            else if (began && due) {
                if (since < 0) since = m.wall;
                longest = Math.max(longest, m.wall - since);
            } else since = -1;
        }
        return longest;
    }

    private static void louder(StateWalkMaskHand h, Watch w, String name, Clip c, float least, float most) {
        h.look.step(name + "-as-loud-as-it-is-set", () -> {
            float low = 9, high = 0;
            int n = 0, plays = 0, twice = 0, early = 0;
            for (Moment m : w.moments) {
                if (!m.plays || !m.off.containsKey(c)) continue;
                plays++;
                if (m.clock < (c.getOverlayStartMs() + TO) / 2) early++;
                if (m.voices.containsKey(c) && m.voices.get(c) > 1) twice++;
                if (!m.loud.containsKey(c)) continue;
                n++;
                low = Math.min(low, m.loud.get(c));
                high = Math.max(high, m.loud.get(c));
            }
            h.look.info(name + ": it plays in " + plays + " looks, heard in " + n + ", volume " + low + " to " + high + ", by two players at once in " + twice);
            if (twice > 0) throw new AssertionError("two players sound it at once, in " + twice + " looks");
            // A look reads the volume of one instant, so a few are enough if they lie in both halves of its time: a volume that changes is seen at both its levels.
            if (plays < 8 || early < 2 || plays - early < 2) throw new AssertionError("it played in " + plays + " looks only, " + early + " of them in its first half");
            h.look.info(name + ": by the former bar (20 looks): " + (plays < 20 ? "RED" : "green"));
            if (most == 0 ? n > 0 : n < plays / 2) throw new AssertionError("heard in " + n + " of " + plays + " looks");
            if (most > 0 && (high > most + 0.02f || high < most - 0.1f || low < least - 0.02f)) throw new AssertionError("its volume goes from " + low + " to " + high + ", should be " + least + " to " + most);
        });
    }

    /** As loud as it is set, muted, two at once. */
    @Test public void asLoudAsItIsSet() throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-photo-loud")) {
            new StateWalkEditHand(h).s.ownFilms();

            FaditorProject p = StateWalkPipWaitsTest.still("photo quiet");
            StateWalkPipWaitsTest.small(p, 'S', "first", 0.5f, FROM, TO, 1).setVolumeLevel(0.3f);
            louder(h, StateWalkPipWaitsTest.play(h, p, 9000, null), "quiet", StateWalkPipWaitsTest.its(h, 0), 0.3f, 0.3f);

            p = StateWalkPipWaitsTest.still("photo muted");
            StateWalkPipWaitsTest.small(p, 'S', "first", 0.5f, FROM, TO, 1).setAudioMuted(true);
            louder(h, StateWalkPipWaitsTest.play(h, p, 9000, null), "muted", StateWalkPipWaitsTest.its(h, 0), 0, 0);

            p = StateWalkPipWaitsTest.still("photo two");
            StateWalkPipWaitsTest.small(p, 'S', "first", 0.25f, FROM, TO, 1);
            StateWalkPipWaitsTest.small(p, 'B', "second", 0.75f, FROM, TO, 1);
            Watch w = StateWalkPipWaitsTest.play(h, p, 9000, null);
            StateWalkPipWaitsTest.judge(h, w, "two-the-lower", 0, true, 0, 0);
            StateWalkPipWaitsTest.judge(h, w, "two-the-upper", 1, false, 0, 0);
            louder(h, w, "two-the-lower", StateWalkPipWaitsTest.its(h, 0), 1, 1);
            louder(h, w, "two-the-upper", StateWalkPipWaitsTest.its(h, 1), 0, 0);
            h.end();
        }
    }

    /** A photo, a film, a photo, and one small film over both seams: cut, and with a blend, where the editor's timer and the player take turns. */
    @Test public void overTheSeams() throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-photo-seams")) {
            new StateWalkEditHand(h).s.ownFilms();
            for (String as : new String[]{"cut", "blend"}) {
                FaditorProject p = StateWalkPipWaitsTest.still("photo seams " + as);
                p.getTimeline().getClip(0).setOutPointMs(2400);
                p.getTimeline().addClip(StateWalkShapeHand.clip('B', 2000));
                Clip last = StateWalkPipWaitsTest.still("last").getTimeline().getClip(0);
                last.setOutPointMs(3000);
                p.getTimeline().addClip(last);
                if (as.equals("blend")) for (int seam = 0; seam < 2; seam++) p.getTimeline().addTransition(new Transition(Transition.Type.CROSS_DISSOLVE, 400, seam));
                StateWalkPipWaitsTest.small(p, 'S', "first", 0.5f, FROM, TO, 1);
                Watch w = StateWalkPipWaitsTest.play(h, p, 11_000, null);
                Clip c = StateWalkPipWaitsTest.its(h, 0);
                StateWalkPipWaitsTest.judge(h, w, "seams-" + as, 0, true, 0, 0);
                louder(h, w, "seams-" + as, c, 1, 1);
                h.look.step("seams-" + as + "-it-plays-on", () -> {
                    long began = -1;
                    for (Moment m : w.moments) if (m.off.containsKey(c)) { began = m.wall; break; }
                    if (began < 0) throw new AssertionError("it never played");
                    int again = 0;
                    StringBuilder at = new StringBuilder();
                    for (Sent s : w.sent) if (s.clip == c && s.wall > began + 1000 && s.clock < TO) { again++; at.append(s.clock).append(' '); }
                    long gap = gap(w, c);
                    h.look.info("seams-" + as + ": " + stops(w, c) + "; by the former bar (300 ms, a standing playhead counted too): " + (gap(w, c, true) > 300 ? "RED, " : "green, ") + gap(w, c, true) + " ms");
                    h.look.info("seams-" + as + ": the longest stop " + gap + " ms; sent again " + again + " times after its first second, at " + at);
                    if (gap > StateWalkPipWaitsTest.SEAM_STOP) throw new AssertionError("it stood still for " + gap + " ms while the playhead moved");    // up to 400 ms ahead it runs on, and waits that long
                    if (again > 1) throw new AssertionError("it was sent again " + again + " times, at " + at);
                });
            }
            h.end();
        }
    }

    /** From 400 ms after {@code from} until {@code to} nothing plays and nothing is heard. */
    static void silent(StateWalkMaskHand h, Watch w, String name, Clip c, long from, long to) {
        h.look.step(name, () -> {
            int before = looks(w, 0, from, m -> m.loud.containsKey(c)), all = looks(w, from + 400, to, m -> true),
                    on = looks(w, from + 400, to, m -> m.off.containsKey(c)), heard = looks(w, from + 400, to, m -> m.loud.containsKey(c));
            h.look.info(name + ": heard in " + before + " looks before; after it, of " + all + " looks: it plays in " + on + ", is heard in " + heard);
            if (on > 0 || heard > 0) throw new AssertionError("it goes on: it plays in " + on + " looks, is heard in " + heard);
            if (before < 4) throw new AssertionError("NOT TRIED: it was heard in " + before + " looks before");
            if (all < 20) throw new AssertionError("NOT TRIED: looked only " + all + " times after");
        });
    }

    /** Paused and played on, the app left and come back to, and an export begun, each while the photo plays. */
    @Test public void itStopsWithTheProject() throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-photo-stops")) {
            new StateWalkEditHand(h).s.ownFilms();
            long[] at = new long[3];

            FaditorProject p = StateWalkPipWaitsTest.still("photo paused");
            StateWalkPipWaitsTest.small(p, 'S', "first", 0.5f, FROM, TO, 1);
            Watch w = StateWalkPipWaitsTest.play(h, p, 12_000, x -> {
                x.until(2500);
                at[0] = SystemClock.uptimeMillis();
                StateWalkPipWaitsTest.press(h);
                Look.sleep(2000);
                at[1] = SystemClock.uptimeMillis();
                StateWalkPipWaitsTest.press(h);
            });
            silent(h, w, "paused", StateWalkPipWaitsTest.its(h, 0), at[0], at[1]);
            StateWalkPipWaitsTest.judge(h, w, "played-on", 0, true, at[1], 1);

            p = StateWalkPipWaitsTest.still("photo left");
            StateWalkPipWaitsTest.small(p, 'S', "first", 0.5f, FROM, TO, 1);
            w = StateWalkPipWaitsTest.play(h, p, 14_000, x -> {
                x.until(2500);
                at[0] = SystemClock.uptimeMillis();
                Look.ins().getUiAutomation().performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME);
                Look.sleep(3000);
                at[1] = SystemClock.uptimeMillis();
                Look.app().startActivity(new Intent(Look.app(), h.a.getClass()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT));
                Look.sleep(3000);
                at[2] = SystemClock.uptimeMillis();
            });
            Clip c = StateWalkPipWaitsTest.its(h, 0);
            silent(h, w, "left", c, at[0], at[1]);
            Watch left = w;
            h.look.step("come-back", () -> {
                int plays = looks(left, at[1], at[2], m -> m.plays), on = looks(left, at[1], at[2], m -> m.off.containsKey(c)), heard = looks(left, at[1], at[2], m -> m.loud.containsKey(c));
                h.look.info("come back: in front " + (Look.resumed() == h.a) + "; the project plays in " + plays + " looks, the small film in " + on + ", heard in " + heard);
                if (Look.resumed() != h.a) throw new AssertionError("NOT TRIED: the editor did not come back");
                if (on > 0 || heard > 0) throw new AssertionError("it plays by itself: in " + on + " looks, heard in " + heard);
            });

            p = StateWalkPipWaitsTest.still("photo exported");
            StateWalkPipWaitsTest.small(p, 'S', "first", 0.5f, FROM, TO, 1);
            w = StateWalkPipWaitsTest.play(h, p, 12_000, x -> {
                x.until(1800);
                View export = h.a.findViewById(R.id.btn_export);
                Look.main(export::performClick);
                View now = h.look.want("Export now", 15_000);
                Look.main(now::performClick);
                at[0] = SystemClock.uptimeMillis();
                for (long t = at[0]; SystemClock.uptimeMillis() - t < 20_000 && looks(x, at[0] + 2000, Long.MAX_VALUE, m -> true) < 30; ) Look.sleep(200);
                at[1] = SystemClock.uptimeMillis();
            });
            Clip e = StateWalkPipWaitsTest.its(h, 0);
            Watch during = w;
            h.look.step("export-begun", () -> {
                int all = looks(during, at[0] + 2000, at[1], m -> true), plays = looks(during, at[0] + 2000, at[1], m -> m.plays), heard = looks(during, at[0] + 2000, at[1], m -> m.loud.containsKey(e));
                h.look.info("export begun: of " + all + " looks the project plays in " + plays + ", the small film is heard in " + heard);
                if (heard > 0) throw new AssertionError("it is heard in " + heard + " looks while the film is made");
                if (all < 20) throw new AssertionError("NOT TRIED: looked only " + all + " times");
            });
            h.look.waitFor("Export complete", v -> Look.says(v, "Export complete", false), 400_000);
            h.end();
        }
    }

    /** How loud the film is, each 100 ms. */
    private static List<Double> loud(String film) throws Exception {
        MediaExtractor x = new MediaExtractor();
        List<Double> all = new ArrayList<>();
        MediaCodec d = null;
        try {
            if (film.startsWith("content:") || film.startsWith("file:")) x.setDataSource(Look.app(), Uri.parse(film), null); else x.setDataSource(film);
            MediaFormat f = null;
            for (int i = 0; i < x.getTrackCount() && f == null; i++) if (x.getTrackFormat(i).getString(MediaFormat.KEY_MIME).startsWith("audio/")) {
                x.selectTrack(i);
                f = x.getTrackFormat(i);
            }
            if (f == null) throw new AssertionError("the film has no sound");
            d = MediaCodec.createDecoderByType(f.getString(MediaFormat.KEY_MIME));
            d.configure(f, null, null, 0);
            d.start();
            int per = f.getInteger(MediaFormat.KEY_SAMPLE_RATE) / 10 * f.getInteger(MediaFormat.KEY_CHANNEL_COUNT), n = 0;
            double sum = 0;
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            long until = SystemClock.uptimeMillis() + 120_000;
            for (boolean in = true, over = false; !over; ) {
                if (SystemClock.uptimeMillis() > until) throw new AssertionError("the film's sound was not read in two minutes");
                int i = in ? d.dequeueInputBuffer(1000) : -1;
                if (i >= 0) {
                    int got = x.readSampleData(d.getInputBuffer(i), 0);
                    d.queueInputBuffer(i, 0, Math.max(0, got), Math.max(0, x.getSampleTime()), got < 0 ? MediaCodec.BUFFER_FLAG_END_OF_STREAM : 0);
                    in = got >= 0;
                    if (in) x.advance();
                }
                int o = d.dequeueOutputBuffer(info, 1000);
                if (o < 0) continue;
                ByteBuffer b = d.getOutputBuffer(o).order(ByteOrder.nativeOrder());
                b.position(info.offset).limit(info.offset + info.size);
                while (b.remaining() >= 2) {
                    double v = b.getShort();
                    sum += v * v;
                    if (++n == per) {
                        all.add(Math.sqrt(sum / n));
                        n = 0;
                        sum = 0;
                    }
                }
                d.releaseOutputBuffer(o, false);
                over = (info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0;
            }
        } finally {
            if (d != null) d.release();
            x.release();
        }
        return all;
    }

    /** The middle of the orange block, as parts of the picture; -1 with none. */
    private static float[] block(Bitmap b) {
        long sx = 0, sy = 0, n = 0;
        for (int y = 0; y < b.getHeight(); y += 2) for (int x = 0; x < b.getWidth(); x += 2) {
            int p = b.getPixel(x, y);
            if (Color.red(p) - Color.blue(p) > 90 && Color.red(p) - Color.green(p) > 30) { sx += x; sy += y; n++; }
        }
        return n < 20 ? new float[]{-1, -1} : new float[]{sx / (float) n / b.getWidth(), sy / (float) n / b.getHeight()};
    }

    /** The film made of it, as it is today: the small film moves over the photo, and its tone is there just as long and as loud. */
    @Test public void theFilmPlaysIt() throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-photo-film")) {
            new StateWalkEditHand(h).s.ownFilms();
            FaditorProject p = StateWalkPipWaitsTest.still("photo film");
            StateWalkPipWaitsTest.small(p, 'S', "first", 0.5f, FROM, TO, 1);
            h.open(p);
            h.letGo();
            String film = h.export();
            h.look.step("the-film-moves", () -> {
                MediaMetadataRetriever r = new MediaMetadataRetriever();
                try {
                    if (film.startsWith("content:")) r.setDataSource(Look.app(), Uri.parse(film));
                    else r.setDataSource(film.startsWith("file:") ? Uri.parse(film).getPath() : film);
                    StringBuilder said = new StringBuilder();
                    List<float[]> at = new ArrayList<>();
                    for (long ms : new long[]{500, 1500, 2500, 3500, 4500, 5800}) {
                        Bitmap b = r.getFrameAtTime(ms * 1000, MediaMetadataRetriever.OPTION_CLOSEST);
                        float[] is = block(b);
                        at.add(is);
                        said.append(String.format(Locale.ROOT, "%d ms: %.3f %.3f; ", ms, is[0], is[1]));
                        h.save(b, "film-" + ms);
                    }
                    h.look.info("the block in the film: " + said);
                    if (at.get(0)[0] >= 0 || at.get(5)[0] >= 0) throw new AssertionError("it is there outside its time: " + said);
                    for (int i = 1; i < 5; i++) if (at.get(i)[0] < 0) throw new AssertionError("it is not there: " + said);
                    for (int i = 2; i < 5; i++) if (Math.hypot(at.get(i)[0] - at.get(i - 1)[0], at.get(i)[1] - at.get(i - 1)[1]) < 0.005) throw new AssertionError("it stands still: " + said);
                } finally { r.release(); }
            });
            h.look.step("the-film-sounds", () -> {
                List<Double> l = loud(film);
                StringBuilder said = new StringBuilder();
                List<String> wrong = new ArrayList<>();
                for (int i = 0; i < l.size(); i++) {
                    double is = l.get(i) / TONE;
                    said.append(Math.round(is * 100)).append(' ');
                    if (i >= 12 && i < 48 && Math.abs(is - 1) > 0.15) wrong.add(i * 100 + " ms: " + Math.round(is * 100) + "%");
                    if ((i < 8 || i >= 53) && is > 0.05) wrong.add(i * 100 + " ms, outside its time: " + Math.round(is * 100) + "%");
                }
                h.look.info("how loud the film is, in % of the small film's tone, each 100 ms: " + said);
                if (l.size() < 48) wrong.add("only " + l.size() + " tenths of a second of sound");
                if (!wrong.isEmpty()) throw new AssertionError(String.join("; ", wrong));
            });
            h.end();
        }
    }
}