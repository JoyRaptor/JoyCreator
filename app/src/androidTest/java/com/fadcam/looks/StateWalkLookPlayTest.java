package com.fadcam.looks;

import android.graphics.Bitmap;
import android.graphics.Rect;
import android.graphics.RectF;
import android.view.View;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.ui.faditor.model.Timeline;
import com.fadcam.ui.faditor.player.FaditorPlayerManager;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.ArrayList;
import java.util.List;

/** STATE walk, the looks' colour tables (STU-lookprev), beside StateWalkLookTablesTest: the looks while the film plays over its cuts. */
@RunWith(AndroidJUnit4.class)
public final class StateWalkLookPlayTest {
    @Test public void eachLookWhilePlaying() throws Exception {
        try (StateWalkLookHand w = new StateWalkLookHand("walk-tables-playing")) {
            Bitmap[][] looks = w.eachLookChosen("A4000 B4000 A4000 B4000", 2000, 6000, 10_000, 14_000);   // long enough for a slow machine's pictures
            w.step("3-playing", () -> playing(w.h, w.e, looks[1], false));
            w.step("4-held-back", () -> playing(w.h, w.e, looks[1], true));
            w.h.end();
        }
    }

    /** Where the player is: its clip's place in the film, how long it has been in it, and how long it has run on past its end (late over the cut). */
    private static final class Player {
        int in;
        long at, since, over;
        /** The time in its own film of the last frame the player handed to the screen; -1 when nobody listens. */
        long handed = -1;
    }

    /**
     * The film a picture shows and which of its frames, by the place of its square: A's runs to the right in the middle, B's to the left at
     * the top. The colours do not serve, Vintage takes them out.
     */
    private static final class Shown {
        final char film;
        final int frame;

        Shown(Bitmap b) {
            long[] best = {Long.MIN_VALUE, Long.MIN_VALUE};
            int[] at = {0, 0};
            for (int f = 0; f < 2; f++) {
                long[] sum = new long[321];
                for (int x = 0; x < 320; x++) {
                    int q = b.getPixel(x, 150), off = 0;
                    for (int y = f == 0 ? 72 : 22, n = 0; n < 3; n++, y += 20) {
                        int c = b.getPixel(x, y);
                        off += Math.abs(android.graphics.Color.red(c) - android.graphics.Color.red(q)) + Math.abs(android.graphics.Color.green(c) - android.graphics.Color.green(q))
                                + Math.abs(android.graphics.Color.blue(c) - android.graphics.Color.blue(q));
                    }
                    sum[x + 1] = sum[x] + off;
                }
                for (int x = 0; x <= 260; x++) {
                    long v = 2 * (sum[x + 60] - sum[x]) - sum[320];
                    if (v > best[f]) { best[f] = v; at[f] = x; }
                }
            }
            film = best[0] > best[1] ? 'A' : 'B';
            frame = film == 'A' ? at[0] - 10 : 230 - at[1];
        }
    }

    private static androidx.media3.exoplayer.ExoPlayer exo(FaditorPlayerManager m) {
        return (androidx.media3.exoplayer.ExoPlayer) Look.get(Look.get(m, "gaplessEngine"), "player");
    }

    private static Player player(StateWalkMaskHand h, StateWalkEditHand e) {
        FaditorPlayerManager m = (FaditorPlayerManager) Look.get(h.a, "playerManager");
        Player p = new Player();
        Look.main(() -> {
            Timeline t = e.s.timeline();
            String id = clipId(m);
            p.in = -1;
            for (int i = 0; i < t.getClipCount(); i++) if (t.getClip(i).getId().equals(id)) p.in = i;
            p.at = m.getCurrentTimelineMs(t);
            com.fadcam.ui.faditor.player.DrawnFrame drawn = com.fadcam.ui.faditor.player.DrawnFrame.peek(exo(m));
            if (drawn != null) p.handed = (Long) Look.get(drawn, "lastUs") / 1000;
            if (p.in >= 0) p.since = p.at - t.getClipStartMs(p.in);
            if (p.in >= 0) p.over = p.since - t.getClip(p.in).getVisualDurationMs();
        });
        if (p.in < 0) throw new AssertionError("the player does not say which clip it is in");
        return p;
    }

    /** getPlayingClipId came with STU-cutskip; before it the engine behind it is asked, so that the walk can be seen red there. On the main thread. */
    private static String clipId(FaditorPlayerManager m) {
        try {
            try {
                return (String) FaditorPlayerManager.class.getMethod("getPlayingClipId").invoke(m);
            } catch (NoSuchMethodException before) {
                java.lang.reflect.Field f = FaditorPlayerManager.class.getDeclaredField("gaplessEngine");
                f.setAccessible(true);
                java.lang.reflect.Method get = f.getType().getDeclaredMethod("getCurrentClipId");
                get.setAccessible(true);
                return (String) get.invoke(f.get(m));
            }
        } catch (ReflectiveOperationException no) {
            throw new AssertionError(no);
        }
    }

    /** Asked on every turn of the main thread while the film plays: is the clip the editor has brought on ahead of the player's own moment? */
    private static final class Ahead implements Runnable {
        final StateWalkMaskHand h;
        final Timeline film;
        final FaditorPlayerManager m;
        final android.os.Handler main = new android.os.Handler(android.os.Looper.getMainLooper());
        final List<String> found = new ArrayList<>();
        int asked, ahead;
        boolean before, over;
        /** How late the player came over each cut, and the cut it is being held back at: a slow machine is late by itself, a quick one is not. */
        final long[] late;
        final android.os.Handler player;
        final long[] heldSince;
        final boolean held;
        volatile boolean hold;

        Ahead(StateWalkMaskHand h, StateWalkEditHand e, boolean held) {
            this.h = h;
            this.held = held;
            film = e.s.timeline();
            m = (FaditorPlayerManager) Look.get(h.a, "playerManager");
            late = new long[film.getClipCount()];
            heldSince = new long[film.getClipCount()];
            player = new android.os.Handler(exo(m).getPlaybackLooper());
            for (int i = 0; held && i < Runtime.getRuntime().availableProcessors() + 1; i++) {
                Thread t = new Thread(this::busy, "walk-slow-machine");
                t.setDaemon(true);
                t.start();
            }
        }

        /** What made the player late when it was first seen: pictures compared while it plays. */
        private void busy() {
            while (!over) {
                if (!hold) { Look.sleep(20); continue; }
                Bitmap a = Bitmap.createBitmap(StateWalkMaskHand.W, StateWalkMaskHand.H, Bitmap.Config.ARGB_8888);
                StateWalkLookHand.apart(a, a, 0);
                a.recycle();
            }
        }

        /** The player's own thread gets a turn only now and then. */
        private final Runnable slow = new Runnable() {
            @Override public void run() {
                if (!hold || over) return;
                android.os.SystemClock.sleep(150);
                player.postDelayed(this, 5);
            }
        };

        /** From a second and a half before a cut until the player is 250 ms late over it, or is over it, or four seconds are gone. */
        private void holdBack(long at) {
            String id = clipId(m);
            int in = -1;
            for (int i = 0; i < film.getClipCount(); i++) if (film.getClip(i).getId().equals(id)) in = i;
            boolean now = false;
            if (in >= 0 && in < film.getClipCount() - 1) {
                long cut = film.getClipStartMs(in + 1), clock = android.os.SystemClock.uptimeMillis();
                late[in + 1] = Math.max(late[in + 1], at - cut);
                if (at > cut - 1500 && heldSince[in + 1] == 0) heldSince[in + 1] = clock;
                now = held && heldSince[in + 1] > 0 && late[in + 1] < 250 && clock - heldSince[in + 1] < 4000;
            }
            if (now && !hold) { hold = true; player.post(slow); }
            hold = now;
        }

        @Override public void run() {
            if (over) return;
            long at = m.getCurrentTimelineMs(film);
            holdBack(at);
            int on = (Integer) Look.get(h.a, "selectedClipIndex"), due = com.fadcam.ui.faditor.model.PreviewClock.clipAt(film, at + 50);   // a player's clock may step back a little at a cut
            asked++;
            if (on > due) {
                ahead++;
                if (!before && found.size() < 12) found.add("clip " + (on + 1) + " is on, the player is at " + at + " ms of the film, in clip " + (due + 1));
            }
            before = on > due;
            main.postDelayed(this, 10);
        }
    }

    /**
     * Played from the start, twice. The editor itself is asked all the time ({@link Ahead}): the clip it has brought on, with its look, is
     * never ahead of the player's moment (STU-cutskip: the playhead moved on one clip too many and the look went with it).
     *
     * <p>The pictures are taken at planned moments after each cut, the same on every machine, and judged once the film is over. Each is
     * written with its moment, the film and the frame it shows, where the player stood and the last frame it had handed to the screen.
     * MIXED: a film under another clip's look, the very fault a person sees. Red.
     * LATE: MIXED while the player has run 150 ms or more past its clip's end and is still in it, and the next one's look is on by then.
     * BEHIND: a picture from before the cut, that film under its own look; right, but old.</p>
     *
     * <p>First the film runs freely. All four looks are met; LATE at most once at a cut and never at two pictures running; BEHIND the same,
     * and none taken more than 600 ms after the cut.
     * Then the player is held back at every cut, as the fault comes only where it is late; a play in which it never was has tried nothing
     * and is red. The load that does it makes the pictures old too, so there BEHIND is counted and not red; LATE is red there like any MIXED.</p>
     */
    private static void playing(StateWalkMaskHand h, StateWalkEditHand e, Bitmap[] seen, boolean held) throws Exception {
        View play = h.a.findViewById(R.id.btn_play_pause);
        String called = held ? "held back" : "playing";
        h.letGo();
        h.playhead(0);
        Look.sleep(2000);
        Rect on = Look.placeNow((View) Look.get(h.a, "overlayLayer"));
        RectF canvas = (RectF) Look.call(h.a, "computeCanvasRect");
        Ahead ahead = new Ahead(h, e, held);
        List<Long> planned = new ArrayList<>();
        planned.add(2000L);
        for (int k = 1; k < seen.length; k++) for (int after : new int[]{200, 600, 1000, 1500, 2000, 3400}) planned.add(e.s.timeline().getClipStartMs(k) + after);
        List<Object[]> taken = new ArrayList<>();
        Look.main(() -> { play.performClick(); ahead.main.postDelayed(ahead, 10); });
        try {
            long until = android.os.SystemClock.uptimeMillis() + 90_000;
            for (long due : planned) {
                Player shot = player(h, e);
                while (shot.at < due) {
                    if (android.os.SystemClock.uptimeMillis() > until) throw new AssertionError("the film did not come to " + due + " ms, the player is at " + shot.at);
                    Look.sleep(15);
                    shot = player(h, e);
                }
                Bitmap screen = Look.ins().getUiAutomation().takeScreenshot().copy(Bitmap.Config.ARGB_8888, false);
                Player now = player(h, e);
                Bitmap b = Bitmap.createScaledBitmap(Bitmap.createBitmap(screen, on.left + Math.round(canvas.left), on.top + Math.round(canvas.top),
                        Math.round(canvas.width()), Math.round(canvas.height())), StateWalkMaskHand.W, StateWalkMaskHand.H, true);
                screen.recycle();
                taken.add(new Object[]{b, shot, now, due});
            }
        } finally {
            Look.main(() -> { ahead.over = true; if (ahead.m.isPlaying()) play.performClick(); });
        }

        List<String> wrong = new ArrayList<>();
        java.util.Set<String> met = new java.util.TreeSet<>();
        int[] lateAt = new int[seen.length], behindAt = new int[seen.length];
        boolean lateBefore = false, behindBefore = false;
        int mixed = 0, lates = 0, behinds = 0;
        StringBuilder latesTold = new StringBuilder(), behindsTold = new StringBuilder();
        for (int i = 0; i < taken.size(); i++) {
            Bitmap b = (Bitmap) taken.get(i)[0];
            Player shot = (Player) taken.get(i)[1], now = (Player) taken.get(i)[2];
            h.save(b, (held ? "4-held-" : "3-playing-") + i);
            int is = 0;
            for (int k = 1; k < seen.length; k++) if (StateWalkLookHand.apart(b, seen[k], StateWalkLookHand.CLEAR) < StateWalkLookHand.apart(b, seen[is], StateWalkLookHand.CLEAR)) is = k;
            double off = StateWalkLookHand.apart(b, seen[is], StateWalkLookHand.CLEAR);
            Shown shows = new Shown(b);
            boolean pair = shows.film == (is % 2 == 0 ? 'A' : 'B');
            boolean own = pair && is >= shot.in && is <= now.in, behind = pair && is == shot.in - 1;
            boolean late = !pair && is == now.in + 1 && now.over >= 150;
            String kind = own ? "its own" : behind ? "BEHIND" : late ? "MIXED, LATE" : pair ? "NOT ITS OWN" : "MIXED";
            String line = String.format(java.util.Locale.ROOT, "%s %d, planned %d: film %c frame %d (%d ms) under clip %d's look %s (%.1f of 255 off), %s; "
                            + "before the picture the player was at %d ms in clip %d and had handed over %d ms of its film, after it at %d ms in clip %d and %d ms%s",
                    called, i, (Long) taken.get(i)[3], shows.film, shows.frame, shows.frame * 1000L / 30, is + 1, StateWalkLookHand.LOOKS[is], off, kind,
                    shot.at, shot.in + 1, shot.handed, now.at, now.in + 1, now.handed,
                    pair ? "; the picture is " + (shot.at - e.s.timeline().getClipStartMs(is) - shows.frame * 1000L / 30) + " ms old" : "");
            h.look.info(line);
            if (!pair) mixed++;
            if (!pair && (held || !late) || kind.equals("NOT ITS OWN")) wrong.add(kind + ": " + line);
            if (late) {
                lates++;
                latesTold.append(String.format(java.util.Locale.ROOT, " cut %d by %d ms;", is, now.over));
                if (!held && (++lateAt[is] > 1 || lateBefore)) wrong.add("LATE TOO OFTEN: " + line);
            }
            if (behind) {
                behinds++;
                behindsTold.append(String.format(java.util.Locale.ROOT, " cut %d, %d ms after it;", shot.in, shot.since));
                if (!held && (++behindAt[shot.in] > 1 || behindBefore || shot.since > 600)) wrong.add("BEHIND TOO OFTEN OR TOO LONG: " + line);
            }
            lateBefore = late;
            behindBefore = behind;
            if (off > StateWalkLookHand.NEAR) wrong.add("NO LOOK KNOWN: " + line);
            else met.add(StateWalkLookHand.LOOKS[is]);
        }
        for (String s : ahead.found) h.look.info("AHEAD: " + s);
        StringBuilder cuts = new StringBuilder();
        long most = 0;
        for (int i = 1; i < ahead.late.length; i++) { cuts.append(" cut ").append(i).append(" by ").append(Math.max(0, ahead.late[i])).append(" ms;"); most = Math.max(most, ahead.late[i]); }
        h.look.info(called + ": asked " + ahead.asked + " times, " + ahead.ahead + " times a clip was on before its time; the player was late over" + cuts);
        h.look.info(called + ": " + taken.size() + " pictures; MIXED: " + mixed + ", of them LATE: " + lates + "," + (lates == 0 ? " none;" : latesTold) + " BEHIND: " + behinds + "," + (behinds == 0 ? " none;" : behindsTold) + " looks met: " + met);
        if (ahead.ahead > 0) wrong.add("WRONG CLIP: " + ahead.ahead + " of " + ahead.asked + " times a clip was on before its time, first: " + ahead.found.get(0));
        if (held && most < 150) wrong.add("NOT TRIED: the player was not late over any cut," + cuts);
        if (!held && met.size() < StateWalkLookHand.LOOKS.length) wrong.add("only these looks were met: " + met);
        if (!wrong.isEmpty()) throw new AssertionError(wrong.toString());
    }
}
