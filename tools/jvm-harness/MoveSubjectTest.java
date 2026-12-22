import com.fadcam.ui.faditor.keyframe.Easing;
import com.fadcam.ui.faditor.keyframe.KeyframeSet;
import com.fadcam.ui.faditor.layers.TimedItem;
import com.fadcam.ui.faditor.model.AdjustmentLayer;
import com.fadcam.ui.faditor.model.WaveformOverlayInstance;
import com.fadcam.ui.faditor.move.MoveSubject;

/**
 * W1-P011 (12-22): the Move tab's subject for a visualiser and an adjustment layer. Real models.
 * Break test: with the MoveSubject from before (no such subjects) the first check of each fails.
 */
public class MoveSubjectTest {
    static int failed = 0;
    static final long FILM = 20_000;

    static void check(String what, boolean ok) {
        System.out.println((ok ? "ok   " : "FAIL ") + what);
        if (!ok) failed++;
    }

    static WaveformOverlayInstance viz(long s, long e) {
        WaveformOverlayInstance w = new WaveformOverlayInstance("v", "neon_bars");
        w.setTimeRange(s, e);
        return w;
    }

    static long firstKey(WaveformOverlayInstance w) {
        return w.getKeyframes().get(KeyframeSet.X).keyframes.get(0).timeMs;
    }

    static void visualiser() {
        WaveformOverlayInstance w = viz(3_000, 8_000);
        w.getKeyframes().getOrCreate(KeyframeSet.X).put(1_000, 0.5f, Easing.LINEAR);   // 4 s on the film
        MoveSubject m = MoveSubject.of(TimedItem.ofWaveform(w));
        check("a visualiser can be moved in time", m != null);
        if (m == null) return;
        MoveSubject.Step st = m.moveTo(10_000, FILM);
        check("a move keeps its length (10-15 s)", w.getStartMs() == 10_000 && w.getEndMs() == 15_000);
        check("a move carries its keys along, got " + firstKey(w), firstKey(w) == 1_000);
        st.undo();
        check("undo puts range and keys back", w.getStartMs() == 3_000 && w.getEndMs() == 8_000 && firstKey(w) == 1_000);
        st.redo();
        check("redo moves them again", w.getStartMs() == 10_000 && firstKey(w) == 1_000);
        st.undo();
        st = m.stretch(2_000, 8_000, FILM);
        check("a stretch keeps its keys on the film's clock, got " + firstKey(w), w.getStartMs() == 2_000 && firstKey(w) == 2_000);
        st.undo();
        check("undo of the stretch", w.getStartMs() == 3_000 && w.getEndMs() == 8_000 && firstKey(w) == 1_000);

        WaveformOverlayInstance open = viz(0, Long.MAX_VALUE);
        MoveSubject o = MoveSubject.of(TimedItem.ofWaveform(open));
        check("one with no end runs to the film's end", o.endMs(FILM) == FILM);
        o.stretch(5_000, FILM, FILM);
        check("pulling its front keeps it open-ended", open.getStartMs() == 5_000 && open.getEndMs() == Long.MAX_VALUE);
        o.stretch(5_000, 9_000, FILM);
        check("pulling its end sets one", open.getEndMs() == 9_000);
    }

    static void adjustment() {
        AdjustmentLayer a = new AdjustmentLayer();
        a.setStartMs(3_000);
        a.setDurationMs(5_000);
        MoveSubject m = MoveSubject.of(TimedItem.ofAdjustment(a));
        check("an adjustment layer can be moved in time", m != null);
        if (m == null) return;
        MoveSubject.Step st = m.moveTo(10_000, FILM);
        check("a move keeps its length", a.getStartMs() == 10_000 && a.getDurationMs() == 5_000);
        st.undo();
        st = m.stretch(1_000, 8_000, FILM);
        check("a stretch sets both edges", a.getStartMs() == 1_000 && a.getEndMs() == 8_000);
        st.undo();
        check("undo puts it back", a.getStartMs() == 3_000 && a.getDurationMs() == 5_000);
        a.setDurationMs(0);
        check("no length = to the film's end", m.endMs(FILM) == FILM);
        m.stretch(6_000, FILM, FILM);
        check("pulling its front keeps it open-ended", a.getStartMs() == 6_000 && a.getDurationMs() == 0);
    }

    public static void main(String[] x) {
        visualiser();
        adjustment();
        System.out.println(failed == 0 ? "ALL PASS" : failed + " FAILED");
        System.exit(failed == 0 ? 0 : 1);
    }
}
