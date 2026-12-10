import cc.joycreator.avatar.file.ClassicCharacter;
import cc.joycreator.avatar.file.FormatCheck;
import cc.joycreator.avatar.file.LooseCharacter;
import cc.joycreator.avatar.solve.CharacterSolver;
import cc.joycreator.avatar.solve.Pics;
import cc.joycreator.avatar.solve.Signals;
import cc.joycreator.avatar.solve.SolveOut;
import cc.joycreator.avatar.studio.VoiceMouth;

import org.json.JSONArray;
import org.json.JSONObject;

import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * A classic character's talking mouth still talks after it is brought into the new Avatar room: its viseme cells become
 * the room's mouth shapes, and a voice take (VoiceMouth, as a sound layer drives it) changes the drawing shown.
 * Run: tools/jvm-harness/run-classic-mouth.sh
 */
public class ClassicMouthTest {
    static int fails;

    static void ok(boolean c, String what, String why) {
        System.out.println((c ? "ok   " : "FAIL ") + what + (c || why == null ? "" : "  (" + why + ")"));
        if (!c) fails++;
    }

    /** Every picture is a solid 100 x 60 block (the solver only needs sizes and coverage). */
    static final class Blocks implements Pics {
        public boolean has(String img) { return true; }
        public int w(String img) { return 100; }
        public int h(String img) { return 60; }
        public int ver(String img) { return 1; }
        public byte[] alpha(String img) { byte[] a = new byte[100 * 60]; Arrays.fill(a, (byte) 255); return a; }
    }

    static LooseCharacter.Pic pic(String tag) {
        return new LooseCharacter.Pic("x", 100, 60, "data:image/png;base64," + tag);
    }

    /** A spoken stretch: silence, then vowel-like tones and a hiss, then silence (16 kHz). */
    static final int RATE = 16000;
    static final float[] VOICE;
    static {
        double[][] parts = {{0.4, 0}, {0.35, 700}, {0.35, 2600}, {0.35, 350}, {0.3, -1}, {0.4, 0}};   // -1: hiss
        int n = 0;
        for (double[] p : parts) n += (int) (p[0] * RATE);
        VOICE = new float[n];
        java.util.Random r = new java.util.Random(7);
        int i = 0;
        for (double[] p : parts) {
            int len = (int) (p[0] * RATE);
            for (int k = 0; k < len; k++, i++) {
                double t = k / (double) RATE;
                if (p[1] > 0) VOICE[i] = (float) (0.5 * Math.sin(2 * Math.PI * p[1] * t) + 0.25 * Math.sin(2 * Math.PI * 2 * p[1] * t));
                else if (p[1] < 0) VOICE[i] = (float) (0.35 * (r.nextDouble() * 2 - 1));
            }
        }
    }

    /** The mouth drawing (kid id) shown on each frame of the voice take, or null when the character has no mouth set. */
    static List<String> take(JSONObject doc, String setId) throws Exception {
        int fps = 30, frames = (int) (VOICE.length / (double) RATE * fps) - 1;
        Object[] fm = VoiceMouth.frames(new VoiceMouth.Samples() {
            public int count() { return VOICE.length; }
            public float at(int i) { return i >= 0 && i < VOICE.length ? VOICE[i] : 0f; }
        }, RATE, 0, fps, frames);
        float[] open = (float[]) fm[0];
        String[] vis = (String[]) fm[1];
        CharacterSolver sv = new CharacterSolver(doc, new Blocks());
        CharacterSolver.Opt opt = new CharacterSolver.Opt();
        opt.live = true;
        opt.dt = 1.0 / fps;
        List<String> shown = new ArrayList<>();
        for (int f = 0; f < frames; f++) {
            Signals S = new Signals();
            S.t = f / (double) fps;
            S.mouth = (double) open[f];
            S.viseme = vis[f] == null ? "Neutral" : vis[f];
            SolveOut o = sv.eval(S, opt);
            shown.add(setId == null ? null : o.picks.get(setId));
        }
        return shown;
    }

    public static void main(String[] a) throws Exception {
        // a classic character with a mouth drawn one cell per sound (as SpriteLab's "Build a rig" makes it)
        List<ClassicCharacter.Part> parts = new ArrayList<>();
        parts.add(new ClassicCharacter.Part("head", 0, pic("HEAD")));
        ClassicCharacter.Part mouth = new ClassicCharacter.Part("mouth", 1, pic("REST"),
                Arrays.asList(new float[] {0f, 0.5f}, new float[] {1f, 0.5f}));
        for (String sh : new String[] {"Aa", "Ee", "Oh", "M", "S"}) mouth.shapes.put(sh, pic(sh.toUpperCase()));
        parts.add(mouth);
        ClassicCharacter.Pose open = new ClassicCharacter.Pose("Mouth 2");
        open.parts.put("mouth", new float[] {0f, 0.05f, 1f, 0f});
        JSONObject doc = ClassicCharacter.build("Talker", "project:p/r", parts, Arrays.asList(open));

        ok(doc != null && FormatCheck.check(doc).isEmpty(), "the talking copy follows the character format", doc == null ? "null" : FormatCheck.check(doc).toString());
        JSONObject set = doc.getJSONObject("root").getJSONArray("kids").getJSONObject(0).getJSONArray("kids").getJSONObject(1);
        JSONArray kids = set.optJSONArray("kids");
        ok("set".equals(set.optString("type")) && "mouth".equals(set.optString("role")) && "viseme".equals(set.getJSONObject("pick").optString("by")),
                "the classic mouth is a mouth the voice picks from", set.toString().substring(0, Math.min(160, set.toString().length())));
        Set<String> shapes = new HashSet<>();
        for (int i = 0; kids != null && i < kids.length(); i++) shapes.add(kids.getJSONObject(i).optString("shape"));
        ok(shapes.equals(new HashSet<>(Arrays.asList("Neutral", "Aa", "Ee", "Oh", "M", "S"))), "one drawing per classic sound, the resting one as Neutral", shapes.toString());
        ok(kids != null && kids.getJSONObject(0).has("mesh") && kids.getJSONObject(3).has("mesh"), "the mouth's pins come along on every drawing", null);
        JSONObject d = doc.getJSONArray("poses").getJSONObject(0).getJSONObject("d");
        ok(d.has(set.getString("id")), "a classic pose still moves the mouth (the set kept the picture's id)", d.toString());

        String setId = set.getString("id"), rest = set.getJSONObject("pick").getString("rest");
        List<String> shown = take(doc, setId);
        int f0 = (int) (0.3 * 30), voiced0 = (int) (0.5 * 30), voiced1 = (int) (1.6 * 30);
        ok(rest.equals(shown.get(f0)), "before the voice starts the mouth rests", shown.get(f0));
        int moved = 0;
        Set<String> used = new HashSet<>();
        for (int f = voiced0; f < voiced1 && f < shown.size(); f++) {
            if (!rest.equals(shown.get(f))) moved++;
            used.add(shown.get(f));
        }
        ok(moved > (voiced1 - voiced0) / 2, "a voice take moves the mouth after the import (" + moved + " of " + (voiced1 - voiced0) + " spoken frames)", shown.toString());
        ok(used.size() >= 3, "the take shows several different mouth drawings, not one open mouth", used.toString());
        ok(rest.equals(shown.get(shown.size() - 1)), "after the voice the mouth rests again", shown.get(shown.size() - 1));

        // the old copy (no shapes): the same take never changes the mouth; this is what was broken
        List<ClassicCharacter.Part> flat = new ArrayList<>();
        flat.add(new ClassicCharacter.Part("head", 0, pic("HEAD")));
        flat.add(new ClassicCharacter.Part("mouth", 1, pic("REST")));
        JSONObject before = ClassicCharacter.build("Talker", "k", flat);
        JSONObject flatMouth = before.getJSONObject("root").getJSONArray("kids").getJSONObject(0).getJSONArray("kids").getJSONObject(1);
        ok("art".equals(flatMouth.optString("type")) && !take(before, flatMouth.getString("id")).stream().anyMatch(x -> x != null),
                "a mouth with only its resting picture stays one picture (nothing for a voice to pick)", null);

        // job 20's "Build a rig" opens the new room on the rig it made (the copy now talks there)
        String sheet = new String(Files.readAllBytes(Paths.get("app/src/main/java/com/fadcam/ui/faditor/sprite/SpriteSheetEditorActivity.java")), "UTF-8");
        ok(!sheet.contains("AvatarStudioActivity.class") && sheet.contains("AvatarRoomActivity") && sheet.contains("RoomDoor.EXTRA_RIG_ID"),
                "SpriteLab's Build a rig opens the new Avatar room on its rig", null);

        System.out.println(fails == 0 ? "ClassicMouthTest: all passed" : "ClassicMouthTest: " + fails + " failed");
        System.exit(fails == 0 ? 0 : 1);
    }
}
