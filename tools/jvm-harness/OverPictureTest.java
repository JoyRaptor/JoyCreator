import android.content.Context;
import android.content.SharedPreferences;

import com.fadcam.gadgets.GadgetPrefs;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.TreeMap;

import cc.joycreator.over.OverRule;

/** "Over the picture": the saved choices, what a row may offer, and where on the picture a finger means them. */
public final class OverPictureTest {
    private static int ok, bad;

    public static void main(String[] a) {
        choices();
        rows();
        place();
        System.out.println(ok + " passed, " + bad + " failed");
        if (bad > 0) System.exit(1);
    }

    /** A person's switches of today must still be theirs: the file and the names in it never change. */
    private static void choices() {
        Shelf c = new Shelf();
        String[] ids = {GadgetPrefs.COMPASS, GadgetPrefs.SOUND_METER, GadgetPrefs.LEVEL, GadgetPrefs.METAL};
        String[] keys = {"on_compass", "on_sound_meter", "on_clinometer", "on_metal_detector"};
        for (int i = 0; i < 4; i++) {
            check("off before anyone ticks " + ids[i], !GadgetPrefs.isOn(c, ids[i]));
            GadgetPrefs.setOn(c, ids[i], true);
            Map<String, Boolean> want = new TreeMap<>();
            want.put(keys[i], true);
            check(ids[i] + " is kept as " + keys[i] + " and changes only itself: " + c.files, c.files.equals(Map.of("capture_gadgets", want)));
            c.files.clear();
        }
        for (String k : ids) GadgetPrefs.setOn(c, k, true);
        for (String off : ids) {
            GadgetPrefs.setOn(c, off, false);
            for (String k : ids) check(k + " with " + off + " off", GadgetPrefs.isOn(c, k) != k.equals(off));
            GadgetPrefs.setOn(c, off, true);
        }
        check("four of them, and no more: " + Arrays.toString(GadgetPrefs.ALL), GadgetPrefs.ALL.length == 4
                && Arrays.asList(GadgetPrefs.ALL).containsAll(Arrays.asList(ids)));
    }

    private static void rows() {
        check("a phone that can offers it", OverRule.box(false, true));
        check("a phone that can lets it go", OverRule.box(true, true));
        check("a phone that can't has no box to tick", !OverRule.box(false, false));
        check("one brought back on by a backup can still be taken off there", OverRule.box(true, false));
    }

    private static void place() {
        // A 9:16 film fills a 900 x 1600 picture: the marks lie from 3.5% to 18.5% of its height.
        check("on them", OverRule.on(450, 160, 900, 1600, 9, 16, 0));
        check("at the side", OverRule.on(5, 290, 900, 1600, 9, 16, 0));
        check("under them it is the picture's", !OverRule.on(450, 330, 900, 1600, 9, 16, 0));
        check("in the middle too", !OverRule.on(450, 800, 900, 1600, 9, 16, 0));
        // A wide film in a tall picture stands in the middle: 900 x 506 from 547.
        check("a wide film's own top", OverRule.on(450, 600, 900, 1600, 16, 9, 0));
        check("not the top of the screen", !OverRule.on(450, 160, 900, 1600, 16, 9, 0));
        // The film lies turned on the screen: its top is at the right, the bottom, the left.
        check("turned right", OverRule.on(800, 800, 900, 1600, 9, 16, 90) && !OverRule.on(100, 800, 900, 1600, 9, 16, 90));
        check("upside down", OverRule.on(450, 1440, 900, 1600, 9, 16, 180) && !OverRule.on(450, 160, 900, 1600, 9, 16, 180));
        check("turned left", OverRule.on(100, 800, 900, 1600, 9, 16, 270) && !OverRule.on(800, 800, 900, 1600, 9, 16, 270));
        check("no picture yet", !OverRule.on(0, 0, 0, 0, 9, 16, 0) && !OverRule.on(5, 5, 900, 1600, 0, 0, 0));
    }

    private static void check(String what, boolean is) {
        if (is) ok++; else { bad++; System.out.println("FAIL  " + what); }
    }

    /** Saved choices kept in memory, one map for each file. */
    private static final class Shelf extends Context {
        final Map<String, Map<String, Boolean>> files = new HashMap<>();

        @Override public SharedPreferences getSharedPreferences(String name, int mode) {
            return new SharedPreferences() {
                @Override public String getString(String k, String d) { return d; }

                @Override public boolean getBoolean(String k, boolean d) {
                    return files.containsKey(name) ? files.get(name).getOrDefault(k, d) : d;
                }

                @Override public Editor edit() {
                    return new Editor() {
                        @Override public Editor putString(String k, String v) { return this; }

                        @Override public Editor putBoolean(String k, boolean v) {
                            files.computeIfAbsent(name, n -> new TreeMap<>()).put(k, v);
                            return this;
                        }

                        @Override public void apply() { }
                    };
                }
            };
        }
    }
}
