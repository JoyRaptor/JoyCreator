package com.fadcam.looks;

import android.graphics.Bitmap;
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
            w.step("3-playing", () -> playing(w.h, w.e, looks[1], looks[0]));
            w.h.end();
        }
    }

    /** Where the player is: its clip's place in the film, and how long it has run on past that clip's end (late over the cut). */
    private static final class Player {
        int in;
        long over;
    }

    private static Player player(StateWalkMaskHand h, StateWalkEditHand e) {
        FaditorPlayerManager m = (FaditorPlayerManager) Look.get(h.a, "playerManager");
        Player p = new Player();
        Look.main(() -> {
            Timeline t = e.s.timeline();
            String id = clipId(m);
            p.in = -1;
            for (int i = 0; i < t.getClipCount(); i++) if (t.getClip(i).getId().equals(id)) p.in = i;
            if (p.in >= 0) p.over = m.getCurrentTimelineMs(t) - t.getClipStartMs(p.in) - t.getClip(p.in).getVisualDurationMs();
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

        Ahead(StateWalkMaskHand h, StateWalkEditHand e) {
            this.h = h;
            film = e.s.timeline();
            m = (FaditorPlayerManager) Look.get(h.a, "playerManager");
        }

        @Override public void run() {
            if (over) return;
            long at = m.getCurrentTimelineMs(film);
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
     * Played from the start: the screen always has the paused colours of one of the looks, whichever frame a slow decoder has come to;
     * all four are met; and each stands on its own clip, the one the PLAYER is in (STU-cutskip: the playhead moved on one clip too
     * many and the look went with it, film B under Vivid).
     *
     * <p>The player is asked before the picture and after it. One case is let through and said in the log ("LATE"): a player that has
     * run 150 ms or more past its clip's end is still in that clip, and the next one's look is on by then, as the playhead is over the cut.
     * At most one such picture at a cut and never two in a row: more is red, and red by another word than a look that is simply wrong.</p>
     *
     * <p>Pictures come about one a second on the emulator, so a look that is wrong for a moment is easily missed. {@link Ahead} asks the
     * editor itself all the time: the clip it has brought on, with its look, is never ahead of the player's moment.</p>
     */
    private static void playing(StateWalkMaskHand h, StateWalkEditHand e, Bitmap[] seen, Bitmap[] plain) throws Exception {
        View play = h.a.findViewById(R.id.btn_play_pause);
        h.letGo();
        h.playhead(0);
        Look.sleep(2000);
        Ahead ahead = new Ahead(h, e);
        Look.main(() -> { play.performClick(); ahead.main.postDelayed(ahead, 10); });
        List<String> wrong = new ArrayList<>();
        java.util.Set<String> met = new java.util.TreeSet<>();
        int[] lateAt = new int[seen.length];
        boolean lateBefore = false;
        StringBuilder lates = new StringBuilder();
        // Judged once the film is over: comparing pictures takes longer than taking them.
        List<Object[]> taken = new ArrayList<>();
        long end = e.s.timeline().getTotalDurationMs();
        for (int i = 0; i < 60; i++) {
            long from = e.s.head();
            if (from > end - 400) break;
            Player was = player(h, e);
            Look.sleep(100);   // what the screen shows was drawn a little before it is read
            Bitmap b = e.s.now("3-playing-" + i);
            Player now = player(h, e);
            taken.add(new Object[]{b, was, now, from, e.s.head()});
        }
        Look.main(() -> { ahead.over = true; if (ahead.m.isPlaying()) play.performClick(); });
        for (int i = 0; i < taken.size(); i++) {
            Bitmap b = (Bitmap) taken.get(i)[0];
            Player was = (Player) taken.get(i)[1], now = (Player) taken.get(i)[2];
            long from = (Long) taken.get(i)[3], to = (Long) taken.get(i)[4];
            int is = 0;
            for (int k = 1; k < seen.length; k++) if (StateWalkLookHand.apart(b, seen[k], StateWalkLookHand.CLEAR) < StateWalkLookHand.apart(b, seen[is], StateWalkLookHand.CLEAR)) is = k;
            String line = String.format(java.util.Locale.ROOT, "playing %d, the playhead at %d to %d ms, %s: %.1f of 255 from the paused look, %.1f from the plain clip",
                    i, from, to, StateWalkLookHand.LOOKS[is], StateWalkLookHand.apart(b, seen[is], StateWalkLookHand.CLEAR), StateWalkLookHand.apart(b, plain[is], StateWalkLookHand.CLEAR));
            boolean own = is >= was.in && is <= now.in;
            boolean late = !own && is == now.in + 1 && now.over >= 150;
            line += String.format(java.util.Locale.ROOT, "; the player in clip %d (%d ms past its end) to clip %d (%d ms), the look is clip %d's%s",
                    was.in + 1, Math.max(0, was.over), now.in + 1, Math.max(0, now.over), is + 1, own ? "" : late ? ", LATE" : ", NOT ITS OWN");
            h.look.info(line);
            if (!own && !late) wrong.add("WRONG LOOK: " + line);
            if (late) {
                lates.append(String.format(java.util.Locale.ROOT, " cut %d by %d ms;", is, now.over));
                if (++lateAt[is] > 1 || lateBefore) wrong.add("LATE TOO OFTEN: " + line);
            }
            lateBefore = late;
            if (StateWalkLookHand.apart(b, seen[is], StateWalkLookHand.CLEAR) > StateWalkLookHand.NEAR) wrong.add(line);
            else met.add(StateWalkLookHand.LOOKS[is]);
        }
        for (String s : ahead.found) h.look.info("AHEAD: " + s);
        h.look.info("asked " + ahead.asked + " times while playing: " + ahead.ahead + " times a clip was on before its time");
        if (ahead.ahead > 0) wrong.add("WRONG CLIP: " + ahead.ahead + " of " + ahead.asked + " times a clip was on before its time, first: " + ahead.found.get(0));
        h.look.info("looks met while playing: " + met + "; late pictures: " + java.util.Arrays.stream(lateAt).sum() + "," + (lates.length() == 0 ? " none" : lates));
        if (met.size() < StateWalkLookHand.LOOKS.length) wrong.add("only these looks were met while playing: " + met);
        if (!wrong.isEmpty()) throw new AssertionError(wrong.toString());
    }
}
