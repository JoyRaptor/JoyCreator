import com.fadcam.ui.faditor.model.CompositingSpec;
import com.fadcam.ui.faditor.tools.CompositingSession;

import java.util.ArrayList;
import java.util.List;

/** What an open drawer changes on Mask, Key and Blend: one step per hand, none for what Undo or Redo did. */
public final class CompositingSessionTest {
    private static int passes, fails;

    private static void ok(String what, boolean good) {
        if (good) passes++; else { fails++; System.out.println("FAIL " + what); }
    }

    private static final class Step { String label; Runnable redo, undo; }

    /** Undo and Redo as Studio presses them with the drawer open. */
    private static final class Studio {
        final List<Step> done = new ArrayList<>(), undone = new ArrayList<>();
        final CompositingSpec spec = new CompositingSpec();
        final String[] blend = {"NORMAL"};
        int applied;
        CompositingSession open;

        void open() {
            open = new CompositingSession(spec, () -> applied++, "Mask", (label, redo, undo) -> {
                Step s = new Step();
                s.label = label; s.redo = redo; s.undo = undo;
                done.add(s);
                undone.clear();
            }).andBlend("Blend", () -> blend[0], v -> blend[0] = v);
        }
        void undo() { open.settle(); if (!done.isEmpty()) { Step s = done.remove(done.size() - 1); s.undo.run(); undone.add(s); } open.goOnFromHere(); }
        void redo() { open.settle(); if (!undone.isEmpty()) { Step s = undone.remove(undone.size() - 1); s.redo.run(); done.add(s); } open.goOnFromHere(); }
        String now() { return spec.toJson() + " " + blend[0]; }
    }

    public static void main(String[] x) {
        Studio s = new Studio();
        s.open();
        String nothing = s.now();
        ok("nothing changed", !s.open.changed());
        s.open.settle();
        ok("and no step", s.done.isEmpty());

        s.spec.addShape();
        for (int i = 0; i < 40; i++) s.spec.masks.get(0).cx = 0.5f + i / 100f;
        ok("a mask pulled about is a change", s.open.changed());
        String pulled = s.now();
        s.undo();
        ok("Undo with the drawer open takes the mask back", s.now().equals(nothing) && s.done.isEmpty());
        ok("and what Undo did is no change", !s.open.changed());
        s.open.settle();
        ok("so closing makes no step and Redo is still there", s.done.isEmpty() && s.undone.size() == 1);
        s.redo();
        ok("Redo brings it back whole", s.now().equals(pulled));

        s.spec.masks.get(0).cx = 0.1f;
        s.open.settle();
        s.spec.masks.get(0).cx = 0.2f;
        s.open.settle();
        ok("two hands, two steps", s.done.size() == 3);
        s.undo();
        ok("the later one goes first", s.spec.masks.get(0).cx == 0.1f);
        s.undo();
        ok("then the one before", s.now().equals(pulled));

        s.blend[0] = "MULTIPLY";
        s.undo();
        ok("Undo takes back a blend, not the mask before it", s.blend[0].equals("NORMAL") && s.now().equals(pulled));
        s.redo();
        ok("Redo of the blend", s.blend[0].equals("MULTIPLY"));
        s.undo();

        s.spec.keyEnabled = true;
        s.spec.keyTolerance = 0.4f;
        s.spec.maskFeather = 0.3f;
        s.spec.invertMasks = true;
        String keyed = s.now();
        s.undo();
        ok("key, soft edge and turned round go together", s.now().equals(pulled));
        s.redo();
        ok("and come back together", s.now().equals(keyed));

        int before = s.applied;
        s.undo();
        ok("the picture is told", s.applied > before);

        // What an open drawer goes on changing never reaches back into a step already made.
        s.spec.masks.get(0).w = 0.9f;
        s.open.settle();
        String wide = s.now();
        s.spec.masks.get(0).w = 0.05f;
        s.open.settle();
        s.undo(); s.undo(); s.redo();
        ok("a step keeps its own copy", s.now().equals(wide));

        System.out.println("CompositingSessionTest: " + passes + " passed, " + fails + " failed");
        System.exit(fails > 0 ? 1 : 0);
    }
}
