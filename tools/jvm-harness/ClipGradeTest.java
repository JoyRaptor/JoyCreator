import com.fadcam.ui.faditor.effects.EffectStack;
import com.fadcam.ui.faditor.fx.ClipGrade;
import com.fadcam.ui.faditor.fx.FxGradeMigration;
import com.fadcam.ui.faditor.fx.FxInstance;
import com.fadcam.ui.faditor.fx.FxStack;
import com.fadcam.ui.faditor.keyframe.Easing;
import com.fadcam.ui.faditor.keyframe.KeyframeSet;
import com.fadcam.ui.faditor.model.Clip;

/**
 * STU-filterreopen: the Filter sheet writes where the picture reads. The picture reads the effect cards always, and the clip's
 * EffectStack unless it is marked as moved: {@link #drawn} is that rule, written out here a second time.
 *
 * Usage:  bash tools/jvm-harness/run-clipgrade.sh
 */
public class ClipGradeTest {
    static int fails = 0, n = 0;
    static void check(String name, boolean ok) {
        n++;
        System.out.println((ok ? "PASS  " : "FAIL  ") + name);
        if (!ok) fails++;
    }

    static Clip clip() { return new Clip((android.net.Uri) null, 10_000L); }
    static FxInstance card(Clip c, String id) {
        if (c.getFx() != null) for (FxInstance f : c.getFx().cards()) if (f.effectId.equals(id)) return f;
        return null;
    }
    static float on(Clip c, String id, String name) {
        FxInstance f = card(c, id);
        return f == null || !f.enabled ? 0 : f.getScalar(f.def().param(name));
    }
    static boolean near(float a, float b) { return Math.abs(a - b) < 0.001f; }
    /** The exposure in the picture: the stack's own part and the card's. Both at once would be the colour twice. */
    static float drawn(Clip c) {
        EffectStack s = c.getEffectStack();
        return (s.isActive() && !s.isFxMigrated() ? s.getExposure() : 0) + on(c, "color_grade", "exposure");
    }
    static void table(Clip c, String id) { c.getEffectStack().setLutEnabled(id != null); c.getEffectStack().setLutId(id); }
    /** What ProjectStorage does with a clip of the film when a project is opened. */
    static void reopen(Clip c) {
        if (c.getEffectStack().hasGrade()) FxGradeMigration.migrate(c.getEffectStack(), c.getOrCreateFx());
    }
    static String film(Clip c) {
        EffectStack s = c.getEffectStack();
        return (s.isFxMigrated() ? "cards" : "stack") + s.isLutEnabled() + s.getLutId() + drawn(c) + (c.getFx() == null ? 0 : c.getFx().active().size());
    }

    public static void main(String[] a) {
        // without a table
        Clip c = clip();
        ClipGrade g = new ClipGrade(c, 0);
        c.getEffectStack().setExposure(0.3f);
        g.changed(0);
        check("a fresh clip: the slider is on a card", near(on(c, "color_grade", "exposure"), 0.3f) && near(drawn(c), 0.3f));
        ClipGrade.State was = g.step();
        check("the visit is a step", was != null);
        ClipGrade.State now = new ClipGrade.State(c);
        FxStack held = c.getFx();
        was.putBack(c);
        check("Undo: plain, in the same FxStack", near(drawn(c), 0) && c.getFx() == held && !ClipGrade.shows(c));
        now.putBack(c);
        check("Redo: there again", near(drawn(c), 0.3f) && ClipGrade.shows(c));
        String before = film(c);
        reopen(c);
        check("reopening changes nothing", film(c).equals(before) && c.getFx().size() == 1);

        // saved by an older version, then reopened: the fault
        Clip old = clip();
        old.getEffectStack().setExposure(0.3f);
        reopen(old);
        g = new ClipGrade(old, 0);
        check("the sheet shows the card's value", near(old.getEffectStack().getExposure(), 0.3f));
        check("a visit without a change is no step", g.step() == null);
        old.getEffectStack().setExposure(-0.4f);
        g.changed(0);
        check("after reopening the slider changes the picture", near(drawn(old), -0.4f));
        old.getEffectStack().setExposure(0);
        g.chosen();
        check("Reset all: plain, no card left", near(drawn(old), 0) && old.getFx().isEmpty() && !old.getEffectStack().isFxMigrated());
        check("Reset all is a step", g.step() != null);

        // there and back
        c = clip();
        g = new ClipGrade(c, 0);
        c.getEffectStack().setGrain(0.5f);
        g.changed(0);
        c.getEffectStack().setGrain(0);
        g.changed(0);
        check("pulled and pulled back: no step, no card", g.step() == null && c.getFx().isEmpty());

        // a card changed or switched off in the effects drawer
        c = clip();
        FxInstance f = c.getOrCreateFx().add("gaussian_blur");
        f = c.getFx().add("color_grade");
        f.set(f.def().param("exposure"), 0.6f);
        new ClipGrade(c, 0);
        check("the sheet shows what the drawer set", near(c.getEffectStack().getExposure(), 0.6f));
        reopen(c);
        check("looking does not double it when reopened", near(drawn(c), 0.6f) && c.getFx().size() == 2);
        f.enabled = false;
        g = new ClipGrade(c, 0);
        check("a card switched off shows as nothing", near(c.getEffectStack().getExposure(), 0));
        c.getEffectStack().setContrast(0.2f);
        g.changed(0);
        check("and comes back with the sheet's values only", f.enabled && near(drawn(c), 0) && near(on(c, "color_grade", "contrast"), 0.2f));
        check("other effects stay", card(c, "gaussian_blur") != null);

        // keys
        c = clip();
        f = c.getOrCreateFx().add("color_grade");
        c.getFx().keys = new KeyframeSet();
        String track = f.track(f.def().param("exposure"));
        c.getFx().keys.getOrCreate(track).put(0, 0f, Easing.LINEAR);
        c.getFx().keys.getOrCreate(track).put(1000, 1f, Easing.LINEAR);
        g = new ClipGrade(c, 500);
        check("a moving value shows as it is at the playhead", near(c.getEffectStack().getExposure(), 0.5f));
        c.getEffectStack().setExposure(-0.2f);
        g.changed(500);
        check("a slider on it sets a key there", near(c.getFx().keys.valueAt(track, 500, 9), -0.2f) && near(c.getFx().keys.valueAt(track, 1000, 9), 1));
        g.chosen();
        check("a look takes the keys with it", !c.getFx().keys.hasProperty(track) && near(drawn(c), -0.2f));

        // with a table
        c = clip();
        g = new ClipGrade(c, 0);
        c.getEffectStack().setExposure(0.3f);
        table(c, "warm");
        g.chosen();
        check("a look: the values run before the table", !c.getEffectStack().isFxMigrated() && near(drawn(c), 0.3f) && card(c, "color_grade") == null);
        before = film(c);
        reopen(c);
        check("reopening does not change its film", film(c).equals(before));
        g = new ClipGrade(c, 0);
        c.getEffectStack().setExposure(-0.4f);
        g.changed(0);
        check("its slider works after reopening", near(drawn(c), -0.4f) && card(c, "color_grade") == null);
        table(c, null);
        g.changed(0);
        check("the table taken off: the values on cards", near(on(c, "color_grade", "exposure"), -0.4f) && near(drawn(c), -0.4f));
        table(c, "cool");
        g.changed(0);
        check("a table put under cards: the values before it", card(c, "color_grade") == null && near(drawn(c), -0.4f) && !c.getEffectStack().isFxMigrated());
        c.getEffectStack().setLutIntensity(0);
        before = film(c);
        reopen(c);
        check("a table at strength 0 is still a table", film(c).equals(before));

        // moved to cards by an older version although it has a table
        c = clip();
        f = c.getOrCreateFx().add("color_grade");
        f.set(f.def().param("exposure"), 0.3f);
        c.getEffectStack().setExposure(0.3f);
        c.getEffectStack().setFxMigrated(true);
        table(c, "warm");
        before = film(c);
        reopen(c);
        g = new ClipGrade(c, 0);
        check("an older version's clip keeps its film", g.step() == null && film(c).equals(before));
        c.getEffectStack().setExposure(-0.4f);
        g.changed(0);
        check("its slider writes the card", c.getEffectStack().isFxMigrated() && near(on(c, "color_grade", "exposure"), -0.4f) && near(drawn(c), -0.4f));
        g.chosen();
        check("a look brings it to the one order", !c.getEffectStack().isFxMigrated() && card(c, "color_grade") == null && near(drawn(c), -0.4f));

        // copy
        for (int k = 0; k < 2; k++) {
            String kind = k == 0 ? "sliders" : "a look";
            Clip from = clip(), to = clip();
            to.getOrCreateFx().add("invert");
            g = new ClipGrade(from, 0);
            from.getEffectStack().setExposure(0.3f);
            if (k == 1) table(from, "warm");
            g.chosen();
            was = ClipGrade.copy(from, to, 0);
            check("copy of " + kind + ": drawn on the other clip", was != null && near(drawn(to), 0.3f) && from.getEffectStack().equals(to.getEffectStack()));
            check("copy of " + kind + ": its own effects stay", card(to, "invert") != null);
            check("copy of " + kind + " again: nothing to do", ClipGrade.copy(from, to, 0) == null);
            was.putBack(to);
            check("copy of " + kind + ": Undo", near(drawn(to), 0) && to.getFx().size() == 1 && !to.getEffectStack().isLutEnabled());
        }

        // a floating clip: only cards are drawn
        c = clip();
        c.setLayerId("L");
        g = new ClipGrade(c, 0);
        c.getEffectStack().setExposure(0.3f);
        table(c, "warm");
        g.chosen();
        check("a floating clip's colours are on cards", near(on(c, "color_grade", "exposure"), 0.3f) && c.getEffectStack().isFxMigrated());

        Clip film = clip();
        ClipGrade.copy(c, film, 0);
        check("its look on a clip of the film: the values before the table", !film.getEffectStack().isFxMigrated() && card(film, "color_grade") == null && near(drawn(film), 0.3f));

        System.out.println(n + " checks, " + fails + " failed");
        System.exit(fails == 0 ? 0 : 1);
    }
}