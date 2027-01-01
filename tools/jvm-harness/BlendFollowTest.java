import android.os.Handler;
import android.os.SystemClock;

import com.fadcam.ui.faditor.compositor.AudioClipPreviewPlayer;
import com.fadcam.ui.faditor.compositor.BlendHeadSound;
import com.fadcam.ui.faditor.model.BlendSound;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.PreviewClock;
import com.fadcam.ui.faditor.model.Timeline;
import com.fadcam.ui.faditor.model.Transition;

import java.util.List;

/**
 * STU-transfade: how the preview keeps the second clip's sound beside the film under a transition. The real BlendHeadSound
 * against a player that keeps what it was told and what was heard: where both clocks agree it is started once and never
 * touched; where it is ahead it waits in its place, so no word is heard twice; where it is behind it jumps.
 */
public class BlendFollowTest {
    static final long BLEND = 3000;
    static int fails, total;

    static void check(boolean ok, String what) {
        total++;
        if (!ok) { fails++; System.out.println("FAIL  " + what); }
    }

    /** One blend: the film's place goes on by itself unless it is held. */
    static final class Walk {
        final float speed;
        final BlendHeadSound sound = new BlendHeadSound(new android.content.Context());
        final Clip next = new Clip((android.net.Uri) null, 60_000L);
        final AudioClipPreviewPlayer p;
        long film = -200;
        boolean held, plays = true;

        Walk(float speed) throws Exception {
            this.speed = speed;
            next.setOutPointMs(20_000);
            next.setInPointMs(1000);
            next.setSpeedMultiplier(speed);
            sound.ready(next, BLEND, 0, null, false, () -> 1f);
            for (int i = 0; i < 500 && Handler.runDue() == 0; i++) Thread.sleep(10);   // the file is read on another thread
            p = AudioClipPreviewPlayer.last;
        }

        /** The playhead ticks twenty times a second; the editor lets the sound go where the blend is over. */
        Walk run(long ms) {
            for (long i = 0; i < ms; i++) {
                SystemClock.now++;
                if (plays && !held) film++;
                Handler.runDue();
                p.step();
                if (SystemClock.now % 50 != 0) continue;
                if (film >= BLEND) sound.stop();
                else sound.follow(film, plays && film >= 0);
            }
            return this;
        }

        /** How far the sound is ahead of the film, in the timeline's ms. */
        long ahead() { return PreviewClock.editorSpan(speed, p.getCurrentPosition() - next.getInPointMs()) - film; }

        int twice() {
            int n = 0;
            for (int h : p.heard) if (h > 1) n++;
            return n;
        }

        int heardMs() {
            int n = 0;
            for (int h : p.heard) if (h > 0) n++;
            return n;
        }

        long count(String call) { return p.calls.stream().filter(c -> c.startsWith(call)).count(); }
    }

    public static void main(String[] args) throws Exception {
        // 1. Both clocks agree: started once and let go at the end, as before the distance grew with each jump.
        for (float speed : new float[]{1f, 2f}) {
            Walk w = new Walk(speed).run(4000);
            System.out.println("no drift, " + speed + "x: " + w.p.calls);
            check(w.p.calls.equals(List.of("start", "pause")), "no drift at " + speed + "x: one start, one stop, no jump " + w.p.calls);
            check(w.twice() == 0 && w.heardMs() >= (BLEND - 60) * speed, "no drift at " + speed + "x: all of it once, " + w.heardMs() + " ms");
        }
        // A little off, either way: left alone.
        for (boolean ahead : new boolean[]{true, false}) {
            Walk w = new Walk(1f).run(1000);
            if (ahead) w.held = true; else w.p.stuck = true;
            w.run(200);
            w.held = w.p.stuck = false;
            w.run(3500);
            check(w.p.calls.equals(List.of("start", "pause")) && w.twice() == 0, "200 ms " + (ahead ? "ahead" : "behind") + ": left alone " + w.p.calls);
        }

        // 2. The film was held 400 ms in the middle and the sound went on.
        for (float speed : new float[]{1f, 2f}) {
            Walk w = new Walk(speed).run(1200);
            w.held = true;
            w.run(400);
            w.held = false;
            w.run(3500);
            System.out.println("400 ahead, " + speed + "x: " + w.p.calls + ", heard twice " + w.twice() + " ms");
            check(w.count("seek") == 0, "400 ahead at " + speed + "x: it does not go back " + w.p.calls);
            check(w.twice() == 0, "400 ahead at " + speed + "x: nothing is heard twice, " + w.twice() + " ms");
            check(w.p.calls.equals(List.of("start", "pause", "start", "pause")), "400 ahead at " + speed + "x: it waits and starts once " + w.p.calls);
            check(w.heardMs() >= (BLEND - 60) * speed, "400 ahead at " + speed + "x: nothing is left out, " + w.heardMs() + " ms");
        }
        Walk s = new Walk(1f).run(1200);
        s.held = true;
        s.run(400);
        s.held = false;
        int before = s.heardMs();
        long aheadBy = s.ahead();
        s.run(aheadBy - 20);
        check(s.heardMs() == before, "silent until the film arrives");
        s.run(100);
        check(s.heardMs() > before && Math.abs(s.ahead()) <= 5, "then beside the film, " + s.ahead() + " ms off");

        // 3. Ahead when the blend is nearly over: left alone, it ends where the film's own player goes on, and does not start again.
        Walk e = new Walk(1f).run(2950);
        e.held = true;
        e.run(600);
        e.held = false;
        int calls = e.p.calls.size();
        e.run(2000);
        check(e.twice() == 0 && e.count("seek") == 0 && e.count("start") == 1, "ahead at the end: it stays still " + e.p.calls);
        check(e.p.calls.size() <= calls + 1 && !e.p.getPlayWhenReady(), "ahead at the end: nothing starts after it " + e.p.calls);
        for (float speed : new float[]{1f, 1.5f, 2f, 0.5f}) {
            Timeline tl = new Timeline();
            for (float v : new float[]{1f, speed}) {
                Clip c = new Clip((android.net.Uri) null, 60_000L);
                c.setOutPointMs(20_000);
                c.setInPointMs(1000);
                c.setSpeedMultiplier(v);
                tl.addClip(c);
            }
            tl.addTransition(new Transition(Transition.Type.values()[0], 1001, 0));
            tl.setClipsOverlapAtTransitions(true);
            long ends = BlendSound.headSound(tl.getClip(1), 1001, 0, null).getOutPointMs(), goesOn = 1000 + PreviewClock.headMediaMs(tl, 1);
            check(Math.abs(ends - goesOn) <= 1, "at " + speed + "x the second sound ends where the film goes on: " + ends + ", " + goesOn);
        }

        // 4. The person pauses while it waits, and plays again: it goes on waiting, and then from where it was.
        Walk q = new Walk(1f).run(1200);
        q.held = true;
        q.run(400);
        q.held = false;
        q.run(100);
        int soFar = q.heardMs();
        q.plays = false;
        q.run(1500);
        check(q.heardMs() == soFar && !q.p.getPlayWhenReady(), "paused while it waits: it does not start by itself " + q.p.calls);
        q.plays = true;
        q.run(3500);
        System.out.println("paused while it waits: " + q.p.calls + ", heard twice " + q.twice() + " ms");
        check(q.twice() == 0 && q.count("seek") == 0 && q.count("start") == 2 && q.heardMs() >= BLEND - 60, "played again: nothing twice, nothing left out " + q.p.calls);

        // 5. The person drags the playhead away while it waits, and plays from there: it is sent there.
        for (long to : new long[]{300, 2200}) {
            Walk d = new Walk(1f).run(1200);
            d.held = true;
            d.run(400);
            d.held = false;
            d.run(100);
            d.plays = false;
            d.run(100);
            d.film = to;
            int had = d.heardMs();
            d.run(500);
            check(d.heardMs() == had, "dragged to " + to + ": silent while it stands");
            d.plays = true;
            d.run(400);
            System.out.println("dragged to " + to + ": " + d.p.calls + ", " + d.ahead() + " ms off");
            check(d.count("seek") == 1 && Math.abs(d.ahead()) <= 60 && d.p.isPlaying(), "dragged to " + to + ": it plays there, " + d.ahead() + " ms off " + d.p.calls);
            d.run(4000);
            check(!d.p.getPlayWhenReady(), "dragged to " + to + ": let go at the end");
        }
        // Dragged away with nothing waiting, and back to the start: from the start again.
        Walk b = new Walk(1f).run(1700);
        b.plays = false;
        b.run(100);
        b.film = 0;
        b.plays = true;
        b.run(500);
        check(b.count("seek") == 1 && Math.abs(b.ahead()) <= 60, "back to the start: from the start, " + b.ahead() + " ms off");

        // 6. The sound was held 400 ms: it jumps to the film, once, and that much is left out.
        Walk h = new Walk(1f).run(1200);
        h.p.stuck = true;
        h.run(400);
        h.p.stuck = false;
        h.run(300);
        check(h.count("seek") == 1 && Math.abs(h.ahead()) <= 60 && h.twice() == 0, "400 behind: one jump, beside the film, " + h.ahead() + " ms off " + h.p.calls);

        System.out.println(fails == 0 ? "ALL PASS (" + total + ")" : fails + " FAILED of " + total);
        System.exit(fails == 0 ? 0 : 1);
    }
}
