import com.fadcam.ui.faditor.effects.EffectStack;
import com.fadcam.ui.faditor.fx.FxInstance;
import com.fadcam.ui.faditor.fx.FxParam;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.project.ProjectStorage;

/**
 * STU-filterreopen, the update itself: a clip with a look and sliders, saved and never reopened, gives the film it gave before.
 * The export reads the project with {@link ProjectStorage#fromJson}; this does the same and writes down, in the order of the
 * film, what the picture is then made of. The wanted lines were read from the code before the row (f180928509), where this very
 * file passes too.
 *
 * Usage:  bash tools/jvm-harness/run-filterupdate.sh
 */
public class FilterUpdateTest {
    static int fails = 0;
    static void check(String name, String is, String want) {
        boolean ok = is.equals(want);
        System.out.println((ok ? "PASS  " : "FAIL  ") + name + (ok ? "" : "\n      is   " + is + "\n      want " + want));
        if (!ok) fails++;
    }

    /** EffectStack.toEffects (the ten values unless they were moved, then the table), then the effect cards. */
    static String film(Clip c) {
        EffectStack s = c.getEffectStack();
        StringBuilder b = new StringBuilder();
        if (!s.isFxMigrated() && s.hasGrade()) b.append("values in the stack > ");
        if (s.hasLut()) b.append("table ").append(s.getLutId()).append(' ').append(s.getLutIntensity());
        if (c.getFx() != null) for (FxInstance f : c.getFx().active()) {
            b.append(" > ").append(f.effectId);
            for (FxParam p : f.def().params) if (f.getScalar(p) != p.defaultScalar()) b.append(' ').append(p.name).append(' ').append(f.getScalar(p));
        }
        return b.toString();
    }

    static FaditorProject saved(boolean blur) {
        FaditorProject p = new FaditorProject("saved");
        Clip c = new Clip(android.net.Uri.parse("file:///sdcard/Movies/a.mp4"), 2000);
        EffectStack s = c.getEffectStack();
        s.setExposure(0.05f);
        s.setSaturation(0);
        s.setTemperature(0.35f);
        s.setVignette(0.1f);
        s.setLutEnabled(true);
        s.setLutId("warm");
        s.setLutIntensity(0.8f);
        if (blur) c.getOrCreateFx().add("gaussian_blur");
        p.getTimeline().addClip(c);
        return p;
    }

    public static void main(String[] a) throws Exception {
        java.io.File root = java.nio.file.Files.createTempDirectory("filter-update").toFile();
        ProjectStorage storage = new ProjectStorage(new android.content.Context() {
            @Override public java.io.File getFilesDir() { return root; }
        });
        String values = "table warm 0.8 > color_grade exposure 0.05 saturation 0.0 temperature 0.35 > film vignette 0.1";
        for (boolean blur : new boolean[]{false, true}) {
            String what = blur ? "a look, sliders and a blur" : "a look and sliders", json = storage.toJson(saved(blur));
            check(what + ": saved, not yet moved", String.valueOf(json.contains("fxMigrated")), "false");
            FaditorProject once = storage.fromJson(json);
            String film = film(once.getTimeline().getClip(0));
            check(what + ": the film of the saved project", blur ? film.substring(0, Math.min(film.length(), values.length())) : film, values);
            check(what + ": and after saving and opening it again", film(storage.fromJson(storage.toJson(once)).getTimeline().getClip(0)), film);
        }
        System.out.println(fails + " failed");
        System.exit(fails == 0 ? 0 : 1);
    }
}