package com.fadcam.looks;

import android.os.SystemClock;

import androidx.media3.common.Player;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.looks.StateWalkPipWaitsTest.Moment;
import com.fadcam.looks.StateWalkPipWaitsTest.Sent;
import com.fadcam.looks.StateWalkPipWaitsTest.Shot;
import com.fadcam.looks.StateWalkPipWaitsTest.Watch;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.Transition;
import com.fadcam.ui.faditor.player.FaditorPlayerManager;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * MEASURING BRANCH ONLY: today's rule for playing small films and the new one in ONE app on ONE machine, in turn: today, new, new, today.
 * No case may be worse than today's, and no small film that plays may be never seen.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkPipBesideTest {
    private static final long FROM = 1000, TO = 5000, FILM = 7000;
    /** In its place, as an eye and an ear take it. */
    private static final long PLACE = 300;

    private interface Make { FaditorProject project(String name) throws Exception; }

    /** What one playing gave for one small film. */
    private static final class Did {
        double plays, place;     // of the time it is due for, from the playhead's first look at it: it plays; it plays within 300 ms of its place
        long first, stop, standstill, beyond, atEnd;
        int seen, shots, sent, drawn, dry, heard;
    }

    private static Field today() throws Exception {
        Field f = Class.forName("com.fadcam.ui.faditor.compositor.OverlayVideoPreviewView").getDeclaredField("TODAY");
        f.setAccessible(true);
        return f;
    }

    /** How long the same sum takes here and now, in ms, the best and the worst of five: the machine's speed. */
    private static String speed() {
        long best = Long.MAX_VALUE, worst = 0;
        double x = 1;
        for (int n = 0; n < 5; n++) {
            long t = SystemClock.elapsedRealtimeNanos();
            for (int i = 1; i < 3_000_000; i++) x += Math.sqrt(i) / x;
            long took = (SystemClock.elapsedRealtimeNanos() - t) / 1000;
            best = Math.min(best, took);
            worst = Math.max(worst, took);
        }
        return String.format(Locale.US, "the machine's sum takes %.1f to %.1f ms%s", best / 1000d, worst / 1000d, x == 0 ? " " : "");
    }

    private static Did did(Watch w, Clip c, boolean orange, long to) {
        Did d = new Did();
        long start = c.getOverlayStartMs(), due = -1, last = -1, off = -1, clock = -1, since = -1, went = 0, was = 0, in = 0;
        int drew = -1, dry = -1;
        d.first = -1;
        for (Moment m : w.moments) {
            if (!m.plays || m.clock < start || m.clock >= to) { last = -1; off = -1; since = -1; continue; }
            if (due < 0) due = m.wall;
            long step = last < 0 ? 0 : m.wall - last;
            last = m.wall;
            went += step;
            if (m.clock != clock) { clock = m.clock; since = m.wall; }
            if (since >= 0) d.standstill = Math.max(d.standstill, m.wall - since);
            if (m.drawn.containsKey(c)) { if (drew < 0) drew = m.drawn.get(c); d.drawn = Math.max(0, m.drawn.get(c) - drew); }
            if (m.starved.containsKey(c)) { if (dry < 0) dry = m.starved.get(c); d.dry = m.starved.get(c) - dry; }
            if (m.loud.containsKey(c)) d.heard++;
            if (m.off.containsKey(c)) {
                if (d.first < 0) d.first = m.wall - due;
                off = -1;
                was += step;
                d.atEnd = m.off.get(c);
                if (Math.abs(m.off.get(c)) <= PLACE) in += step;
            } else if (d.first >= 0 && !m.stands && m.clock < to - 200) {
                if (off < 0) off = m.wall;
                d.stop = Math.max(d.stop, m.wall - off);
            } else off = -1;
        }
        if (d.first < 0) d.first = went;     // it never came: as long as it was waited for
        d.plays = went == 0 ? -1 : 100d * was / went;
        d.place = went == 0 ? -1 : 100d * in / went;
        for (Shot s : w.shots) if (due >= 0 && s.wall >= due && s.clock >= start && s.clock < to) { d.shots++; if (orange ? s.a : s.b) d.seen++; }
        for (Sent s : w.sent) if (s.clip == c && due >= 0 && s.wall >= due - 50 && s.clock < to) d.sent++;
        return d;
    }

    /** Every 100 ms: the playhead, how far the small film is from its place, the speed asked for, and how often its sound ran dry. */
    private static String trace(Watch w, Clip c) {
        StringBuilder s = new StringBuilder();
        long next = -1;
        for (Moment m : w.moments) {
            if (!m.off.containsKey(c) || m.wall < next) continue;
            next = m.wall + 100;
            s.append(m.clock).append(':').append(m.off.get(c)).append('@').append(m.pace.get(c)).append('/').append(m.starved.get(c)).append(' ');
        }
        return s.toString();
    }

    private static double middle(List<Did> of, java.util.function.ToDoubleFunction<Did> is) {
        double sum = 0;
        for (Did d : of) sum += is.applyAsDouble(d);
        return sum / of.size();
    }

    private static void beside(StateWalkMaskHand h, String name, Make make, long ms, StateWalkPipWaitsTest.Mid mid, boolean[] orange) throws Exception {
        Field today = today();
        int films = orange.length;
        List<List<Did>> was = new ArrayList<>(), is = new ArrayList<>();
        for (int i = 0; i < films; i++) { was.add(new ArrayList<>()); is.add(new ArrayList<>()); }
        try {
            for (int turn = 0; turn < 4; turn++) {
                boolean old = turn == 0 || turn == 3;
                today.setBoolean(null, old);
                h.look.info(name + ", turn " + (turn + 1) + ", " + (old ? "TODAY" : "NEW") + ": " + speed());
                Watch w = StateWalkPipWaitsTest.play(h, make.project(name), ms, mid);
                for (int i = 0; i < films; i++) {
                    Clip c = StateWalkPipWaitsTest.its(h, i);
                    long to = Math.min(c.getOverlayStartMs() + Math.round((c.getOutPointMs() - c.getInPointMs()) / (double) c.getSpeedMultiplier()), FILM);
                    Did d = did(w, c, orange[i], to);
                    (old ? was : is).get(i).add(d);
                    h.look.info(String.format(Locale.US, "%s, small film %d, %s: plays after %d ms, plays %.0f %% of its time, in its place %.0f %%; longest stop %d ms (the playhead itself %d); at its end off by %d; seen on %d of %d screens, %d pictures put out; sent %d times; heard in %d looks, ran dry %d times",
                            name, i, old ? "TODAY" : "NEW", d.first, d.plays, d.place, d.stop, d.standstill, d.atEnd, d.seen, d.shots, d.drawn, d.sent, d.heard, d.dry));
                    if (c.isOverlayAudioEnabled()) h.look.info(name + ", small film " + i + ", " + (old ? "TODAY" : "NEW") + ", playhead:off@speed/dry " + trace(w, c));
                }
            }
        } finally { today.setBoolean(null, false); }
        for (int i = 0; i < films; i++) {
            List<Did> o = was.get(i), n = is.get(i);
            int at = i;
            h.look.step(name.replace(' ', '-') + "-" + at + "-no-worse-than-today", () -> {
                List<String> worse = new ArrayList<>();
                for (Did d : n) if (d.plays < 0) throw new AssertionError("NOT TRIED: the playhead did not come to it");
                for (Did d : o) if (d.plays < 0) throw new AssertionError("NOT TRIED: the playhead did not come to it in today's turn");
                h.look.info(String.format(Locale.US, "%s, small film %d, TODAY | NEW: plays %.0f | %.0f %%; in its place %.0f | %.0f %%; comes after %.0f | %.0f ms; longest stop %.0f | %.0f ms; seen on %.0f | %.0f screens",
                        name, at, middle(o, d -> d.plays), middle(n, d -> d.plays), middle(o, d -> d.place), middle(n, d -> d.place), middle(o, d -> d.first), middle(n, d -> d.first),
                        middle(o, d -> d.stop), middle(n, d -> d.stop), middle(o, d -> d.seen), middle(n, d -> d.seen)));
                if (middle(n, d -> d.plays) < middle(o, d -> d.plays) - 10) worse.add("it plays less");
                if (middle(n, d -> d.place) < middle(o, d -> d.place) - 10) worse.add("it is less in its place");
                if (middle(n, d -> d.first) > middle(o, d -> d.first) + 300) worse.add("it comes later");
                // Today's may never have played on, and so never have stopped: then there is nothing to hold this against.
                if (middle(o, d -> d.plays) >= 30 && middle(n, d -> d.stop) > middle(o, d -> d.stop) + 150) worse.add("it stands longer");
                int unseen = 0, before = 0;
                for (Did d : n) if (d.seen == 0 && d.shots >= 3) unseen++;
                for (Did d : o) if (d.seen == 0 && d.shots >= 3) before++;
                if (unseen > before) worse.add("never seen in " + unseen + " of 2 turns, today's in " + before);
                if (!worse.isEmpty()) throw new AssertionError("WORSE THAN TODAY: " + String.join("; ", worse));
            });
        }
    }

    private static final boolean[] A = {true}, AB = {true, false};

    /** They come, one, two at once, part of a recorded film, and one right after the other. */
    @Test public void theyCome() throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-beside-come")) {
            new StateWalkEditHand(h).s.ownFilms();
            beside(h, "one", name -> {
                FaditorProject p = StateWalkPipWaitsTest.film(name);
                StateWalkPipWaitsTest.small(p, 'A', "first", 0.5f, FROM, TO, 1);
                return p;
            }, 9000, null, A);
            beside(h, "two", name -> {
                FaditorProject p = StateWalkPipWaitsTest.film(name);
                StateWalkPipWaitsTest.small(p, 'A', "first", 0.25f, FROM, TO, 1);
                StateWalkPipWaitsTest.small(p, 'B', "second", 0.75f, FROM, TO, 1);
                return p;
            }, 9000, null, AB);
            beside(h, "recorded", name -> {
                FaditorProject p = StateWalkPipWaitsTest.film(name);
                StateWalkPipWaitsTest.recorded(StateWalkPipWaitsTest.small(p, 'A', "first", 0.5f, FROM, FILM, 1), 1000, 7000);
                return p;
            }, 9000, null, A);
            beside(h, "one after the other", name -> {
                FaditorProject p = StateWalkPipWaitsTest.film(name);
                StateWalkPipWaitsTest.small(p, 'A', "first", 0.5f, FROM, 3000, 1);
                StateWalkPipWaitsTest.small(p, 'B', "first", 0.5f, 3000, 6000, 1);
                return p;
            }, 9000, null, AB);
            h.end();
        }
    }

    private static FaditorProject sounding(String name) throws Exception {
        FaditorProject p = StateWalkPipWaitsTest.film(name);
        StateWalkPipWaitsTest.small(p, 'S', "first", 0.5f, FROM, TO, 1);
        return p;
    }

    /** With a sound: alone, under a silent one, and, in the new app alone, held at its own speed: does hurrying starve it? */
    @Test public void theySound() throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-beside-sound")) {
            new StateWalkEditHand(h).s.ownFilms();
            beside(h, "sounding", StateWalkPipBesideTest::sounding, 9000, null, A);
            beside(h, "sounding under a silent one", name -> {
                FaditorProject p = StateWalkPipWaitsTest.film(name);
                StateWalkPipWaitsTest.small(p, 'S', "first", 0.25f, FROM, TO, 1);
                StateWalkPipWaitsTest.small(p, 'B', "second", 0.75f, FROM, TO, 1);
                return p;
            }, 9000, null, AB);
            for (boolean held : new boolean[]{true, false, true}) {
                h.look.info("sounding, " + (held ? "held at 1x" : "hurried") + ": " + speed());
                Watch w = StateWalkPipWaitsTest.play(h, sounding("held"), 9000, x -> {
                    for (long t = SystemClock.uptimeMillis(); held && SystemClock.uptimeMillis() - t < 6500; Look.sleep(4)) Look.main(() -> {
                        // As on a phone that refuses another speed: the rule then leaves it at its own.
                        for (Object seek : ((Map<?, ?>) Look.get(x.layer, "playingSeeks")).values()) refuse(seek);
                    });
                });
                Clip c = StateWalkPipWaitsTest.its(h, 0);
                long wall = -1, begun = 0;
                double real = -1;
                float fastest = 0;
                for (Moment m : w.moments) {
                    if (!m.plays || m.clock >= TO || !m.off.containsKey(c)) continue;
                    if (wall < 0) { wall = m.wall; begun = m.off.get(c) + m.clock; }     // at its own speed 1 its place in the file goes with the playhead
                    fastest = Math.max(fastest, m.pace.get(c));
                    if (m.wall > wall) real = (m.off.get(c) + m.clock - begun) / (double) (m.wall - wall);
                }
                h.look.info(String.format(Locale.US, "sounding, %s: asked for at most %.2fx, went at %.2fx; playhead:off@speed/dry %s", held ? "held at 1x" : "hurried", fastest, real, trace(w, c)));
            }
            h.end();
        }
    }

    private static void refuse(Object seek) {
        try {
            Field f = seek.getClass().getDeclaredField("refused");
            f.setAccessible(true);
            f.setBoolean(seek, true);
        } catch (ReflectiveOperationException e) { throw new AssertionError("NOT TRIED: " + e); }
    }

    /** A photo, a film, a photo, one sounding small film over both seams; and the film under it hangs for two and a half seconds. */
    @Test public void overTheSeams() throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-beside-seams")) {
            new StateWalkEditHand(h).s.ownFilms();
            for (String as : new String[]{"cut", "blend"}) beside(h, "seams " + as, name -> {
                FaditorProject p = StateWalkPipWaitsTest.still(name);
                p.getTimeline().getClip(0).setOutPointMs(2400);
                p.getTimeline().addClip(StateWalkShapeHand.clip('B', 2000));
                Clip last = StateWalkPipWaitsTest.still("last").getTimeline().getClip(0);
                last.setOutPointMs(3000);
                p.getTimeline().addClip(last);
                if (as.equals("blend")) for (int seam = 0; seam < 2; seam++) p.getTimeline().addTransition(new Transition(Transition.Type.CROSS_DISSOLVE, 400, seam));
                StateWalkPipWaitsTest.small(p, 'S', "first", 0.5f, FROM, TO, 1);
                return p;
            }, 11_000, null, A);

            for (boolean old : new boolean[]{true, false}) {
                long[] at = new long[2];
                today().setBoolean(null, old);
                Watch w;
                try {
                    FaditorProject p = StateWalkShapeHand.films("beside hangs", "A4000 B4000");
                    StateWalkPipWaitsTest.small(p, 'S', "first", 0.5f, FROM, TO, 1);
                    w = StateWalkPipWaitsTest.play(h, p, 14_000, x -> {
                        x.until(3000);
                        at[0] = SystemClock.uptimeMillis();
                        while (SystemClock.uptimeMillis() - at[0] < 2500) {
                            Look.main(() -> {
                                ExoPlayer m = ((FaditorPlayerManager) Look.get(h.a, "playerManager")).getPlayer();
                                if (m.getPlaybackState() == Player.STATE_READY) m.seekTo(m.getCurrentPosition());
                            });
                            Look.sleep(10);
                        }
                        at[1] = SystemClock.uptimeMillis();
                    });
                } finally { today().setBoolean(null, false); }
                Clip c = StateWalkPipWaitsTest.its(h, 0);
                h.look.step("hangs-" + (old ? "today" : "new"), () -> {
                    int all = 0, late = 0, beyond = 0;
                    long most = 0;
                    for (Moment m : w.moments) {
                        if (m.wall < at[0] + 600 || m.wall > at[1]) continue;
                        all++;
                        if (!m.loud.containsKey(c)) continue;
                        most = Math.max(most, m.off.get(c));
                        if (m.off.get(c) > 100) beyond++; else late++;
                    }
                    h.look.info("hangs, " + (old ? "TODAY" : "NEW") + ": of " + all + " looks from 0.6 s on, heard while behind or level in " + late + ", heard beyond the playhead by more than 100 ms in " + beyond + ", at most " + most + " ms ahead; the playhead went on by "
                            + (w.at(at[1]).clock - w.at(at[0]).clock) + " ms");
                    if (all < 20) throw new AssertionError("NOT TRIED: " + all + " looks");
                    if (!old && beyond > 0) throw new AssertionError("heard beyond the standing playhead in " + beyond + " looks, by up to " + most + " ms");
                });
            }
            h.end();
        }
    }
}
