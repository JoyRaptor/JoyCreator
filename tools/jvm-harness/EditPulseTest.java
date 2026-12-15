import com.fadcam.ui.faditor.model.EditPulse;

import java.util.ArrayDeque;

/**
 * STU-8 A-1: many edits in a frame give one redraw, and a redraw that edits does not loop.
 *
 *   bash tools/jvm-harness/run-editpulse.sh
 */
public class EditPulseTest {
    static int pass = 0, fail = 0;

    static void check(String name, boolean ok, String detail) {
        if (ok) { pass++; System.out.println("ok   " + name); }
        else { fail++; System.out.println("FAIL " + name + "  " + detail); }
    }

    /** A stand-in for the screen: work queued for "the coming frame", run one frame at a time. */
    static final class Frames {
        final ArrayDeque<Runnable> next = new ArrayDeque<>();
        int redraws = 0;

        void frame() {
            ArrayDeque<Runnable> now = new ArrayDeque<>(next);
            next.clear();
            for (Runnable r : now) r.run();
        }
    }

    /** The editor's edit path with the gate: what scheduleAutoSave does. */
    static void edit(EditPulse p, Frames f, Runnable duringRedraw) {
        if (!p.request()) return;
        f.next.add(() -> {
            p.begin();
            try {
                f.redraws++;
                if (duringRedraw != null) duringRedraw.run();
            } finally {
                p.end();
            }
        });
    }

    public static void main(String[] args) {
        // one drag of a slider: many writes inside one frame
        EditPulse p = new EditPulse();
        Frames f = new Frames();
        for (int i = 0; i < 100; i++) edit(p, f, null);
        check("100 edits inside one frame queue one redraw", f.next.size() == 1, "queued " + f.next.size());
        f.frame();
        check("and it runs once", f.redraws == 1 && f.next.isEmpty(), "redraws " + f.redraws);
        f.frame();
        check("nothing runs in a frame with no edit", f.redraws == 1, "redraws " + f.redraws);
        edit(p, f, null);
        f.frame();
        check("the next edit redraws again", f.redraws == 2, "redraws " + f.redraws);

        // OLD: no gate. Each site that remembered asked directly; a redraw that touched the project asked again.
        Frames old = new Frames();
        final Runnable[] naive = new Runnable[1];
        naive[0] = () -> { old.redraws++; old.next.add(naive[0]); };   // the redraw "edits", which asks for a redraw
        old.next.add(naive[0]);
        for (int i = 0; i < 50; i++) old.frame();
        check("without the gate a redraw that edits redraws every frame for ever (control: this is the trap)",
                old.redraws == 50 && !old.next.isEmpty(), "redraws " + old.redraws);

        // the same redraw behind the gate
        EditPulse g = new EditPulse();
        Frames gf = new Frames();
        final Runnable[] again = new Runnable[1];
        again[0] = () -> edit(g, gf, again[0]);                         // the redraw edits
        edit(g, gf, again[0]);
        for (int i = 0; i < 50; i++) gf.frame();
        check("behind the gate it redraws once and stops", gf.redraws == 1 && gf.next.isEmpty(),
                "redraws " + gf.redraws + " queued " + gf.next.size());
        edit(g, gf, null);
        gf.frame();
        check("and a real edit afterwards still redraws", gf.redraws == 2, "redraws " + gf.redraws);

        // a redraw that throws must not leave the gate shut
        EditPulse t = new EditPulse();
        Frames tf = new Frames();
        edit(t, tf, () -> { throw new IllegalStateException("drawing failed"); });
        try { tf.frame(); } catch (IllegalStateException expected) { /* the screen logs it */ }
        edit(t, tf, null);
        tf.frame();
        check("a redraw that failed does not stop the next one", tf.redraws == 2, "redraws " + tf.redraws);

        // the screen closed with a redraw queued
        EditPulse d = new EditPulse();
        check("an edit queues", d.request() && d.isQueued(), "");
        d.drop();
        check("a dropped redraw lets the next edit queue again", !d.isQueued() && d.request(), "");

        System.out.println((fail == 0 ? "PASS " : "FAIL ") + pass + "/" + (pass + fail));
        if (fail != 0) System.exit(1);
    }
}
