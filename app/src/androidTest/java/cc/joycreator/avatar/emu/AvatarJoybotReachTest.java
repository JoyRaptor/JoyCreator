package cc.joycreator.avatar.emu;

import static org.junit.Assert.assertEquals;

import android.content.Context;
import android.content.pm.PackageManager;
import android.util.Log;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.ai.actions.AppActions;
import com.fadcam.ui.faditor.avatar.MicVisemeSource;

import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.lang.reflect.Field;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import cc.joycreator.avatar.AvatarRoomActivity;
import cc.joycreator.avatar.file.CharacterDoc;
import cc.joycreator.avatar.perform.JoybotReach;

/**
 * BOT4-f: Joybot's four Avatar tools driven through the same door the chat uses ({@link AppActions#execute}) against Topps in the
 * real room: avatar_characters lists Topps and Pip and says who is on the stage; avatar_open opens Pip and the built-in Topps back,
 * and refuses a name it does not know; avatar_pose refuses outside Motion and Perform, then presses Topps' stance All fours, his
 * smile button and Laugh, and holds the head left and back to the centre; avatar_mic refuses outside Motion and Perform and, before
 * the microphone is allowed, refuses telling the person to tap Mic once; then, with the permission granted and a recorded
 * speech-like sound fed to the mic in place of the microphone ({@link MicVisemeSource#useTestSource}), the mouth opens and changes
 * shape while it is on and closes when it is switched off. A real voice is NOT checked here (owner-owed on a phone).
 *
 * <p>Every check logs a plain-words PASS or FAIL line to {@code AvatarEmu}. The planted fault ({@code -e fault reach}) never presses
 * All fours, so its check must FAIL. Picture: pictures/joybot-reach/perform.png.</p>
 */
@RunWith(AndroidJUnit4.class)
public class AvatarJoybotReachTest {

    private int fails;

    private void check(boolean ok, String what, String detail) {
        if (ok) Log.i(Emu.TAG, "PASS " + what);
        else {
            fails++;
            Log.e(Emu.TAG, "FAIL " + what + " (got: " + detail + ")");
        }
    }

    private static String run(String tool, JSONObject args) {
        String r = AppActions.execute(Emu.ins().getTargetContext(), null, tool, args);
        Log.i(Emu.TAG, tool + " " + args + " -> " + r);
        return r;
    }

    private static Object field(Object o, String name) throws Exception {
        Field f = o.getClass().getDeclaredField(name);
        f.setAccessible(true);
        return f.get(o);
    }

    private static String nameOnStage(AvatarRoomActivity room) {
        final String[] n = {null};
        Emu.ins().runOnMainSync(() -> n[0] = room.characterName());
        return n[0];
    }

    @SuppressWarnings("unchecked")
    private static double signal(AvatarRoomActivity room, String lane) throws Exception {
        Map<String, Object> sig = (Map<String, Object>) field(room, "lastSignals");
        Object v = sig == null ? null : sig.get(lane);
        return v instanceof Number ? ((Number) v).doubleValue() : Double.NaN;
    }

    @SuppressWarnings("unchecked")
    private static String vis(AvatarRoomActivity room) throws Exception {
        Map<String, Object> sig = (Map<String, Object>) field(room, "lastSignals");
        Object v = sig == null ? null : sig.get("vis");
        return v == null ? "" : v.toString();
    }

    /** The key (button id) of a pose of the character on the stage, found by the same rules the tool uses. */
    private static String keyOf(AvatarRoomActivity room, String name) throws Exception {
        CharacterDoc doc = (CharacterDoc) field(room, "character");
        List<JoybotReach.Pose> poses = JoybotReach.poses(doc.json, null, null);
        JoybotReach.Pick p = JoybotReach.pickPose(name, poses);
        return p.index < 0 ? null : poses.get(p.index).key;
    }

    /**
     * A speech-like sound, 16 kHz mono, looping: "ah" (energy at 700 and 1200 Hz), "ee" (300 and 2300 Hz), "oo" (300 and 650 Hz)
     * and an "s" hiss, each followed by a short silence, on a 130 Hz voice. The mic hears it as it would a person.
     */
    private static MicVisemeSource.PcmSource speech() {
        final double[][] vowels = {{700, 1200}, {300, 2300}, {300, 650}};
        final int seg = 16000 * 3 / 10, gap = 16000 * 15 / 100, hiss = 16000 / 5, cycle = 3 * (seg + gap) + hiss + gap;
        final java.util.Random rnd = new java.util.Random(7);
        final long[] at = {0};
        return into -> {
            for (int i = 0; i < into.length; i++, at[0]++) {
                int t = (int) (at[0] % cycle);
                double s = 0, sec = at[0] / 16000.0;
                int v = t / (seg + gap), in = t % (seg + gap);
                if (v < 3 && in < seg) {
                    double voice = 0.5 + 0.5 * Math.sin(2 * Math.PI * 130 * sec);
                    s = 0.22 * voice * (Math.sin(2 * Math.PI * vowels[v][0] * sec) + 0.7 * Math.sin(2 * Math.PI * vowels[v][1] * sec));
                } else if (v == 3 && in < hiss) {
                    s = 0.25 * (rnd.nextDouble() * 2 - 1);
                }
                into[i] = (short) Math.max(-32767, Math.min(32767, Math.round(s * 32767)));
            }
            return into.length;
        };
    }

    @Test
    public void joybotReachesTheAvatarRoom() throws Exception {
        File out = Emu.dir("joybot-reach");
        Context ctx = Emu.ins().getTargetContext();
        boolean micAllowedAtStart = ctx.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
        Emu.turn();
        ActivityScenario.launch(AvatarRoomActivity.class);
        Emu.sleep(4000);
        final AvatarRoomActivity room = Emu.resumed(AvatarRoomActivity.class, 60_000);
        try {
            // avatar_characters
            String list = run("avatar_characters", new JSONObject());
            check(list.contains("Built in: Topps, ") && list.contains(", Pip.") && list.contains("On the stage: Topps"),
                    "avatar_characters lists Topps and Pip as built in and says Topps is on the stage", list);

            // avatar_open
            String r = run("avatar_open", new JSONObject().put("name", "built-in pip"));   // (built-in: the folder may hold a Pip of its own from another test)
            Emu.sleep(1500);
            check(!r.startsWith("Error") && "Pip".equals(nameOnStage(room)), "avatar_open built-in pip puts Pip on the stage", r + " / " + nameOnStage(room));
            r = run("avatar_open", new JSONObject().put("name", "zebra"));
            check(r.startsWith("Error") && r.contains("No character called zebra") && "Pip".equals(nameOnStage(room)),
                    "avatar_open zebra is refused in words and Pip stays", r);
            r = run("avatar_open", new JSONObject().put("name", "built-in Topps"));
            Emu.sleep(1500);
            check(!r.startsWith("Error") && "Topps".equals(nameOnStage(room)), "avatar_open built-in Topps puts Topps back", r + " / " + nameOnStage(room));
            String describe = run("avatar_describe", new JSONObject());
            check(describe.contains("Stances: All fours") && describe.contains("Laugh") && describe.contains("Head: left, right"),
                    "avatar_describe names Topps' poses and the head turns", describe);

            // outside Motion and Perform: pose and mic are refused in words
            run("avatar_stage", new JSONObject().put("stage", "set up"));
            Emu.sleep(800);
            r = run("avatar_pose", new JSONObject().put("pose", "All fours"));
            check(r.startsWith("Error") && r.contains("Motion or Perform"), "avatar_pose in Set up is refused, naming Motion or Perform", r);
            r = run("avatar_mic", new JSONObject().put("on", true));
            check(r.startsWith("Error") && r.contains("Motion or Perform") && !room.inputs().micOn(), "avatar_mic in Set up is refused and the mic stays off", r);

            // avatar_pose in Perform
            run("avatar_stage", new JSONObject().put("stage", "perform"));
            Emu.sleep(1200);
            String fours = keyOf(room, "All fours"), smile = keyOf(room, "smile");
            if (!"reach".equals(Emu.fault())) run("avatar_pose", new JSONObject().put("pose", "All fours"));   // the planted fault: never pressed
            Emu.sleep(300);
            check(fours != null && room.inputs().isOn(fours), "avatar_pose All fours turns Topps' All fours stance on", "button " + fours);
            r = run("avatar_pose", new JSONObject().put("pose", "smile"));
            check(!r.startsWith("Error") && smile != null && room.inputs().isOn(smile), "avatar_pose smile turns his smile button on", r);
            r = run("avatar_pose", new JSONObject().put("pose", "laugh"));
            check(!r.startsWith("Error") && room.inputs().laughing(System.currentTimeMillis()), "avatar_pose laugh starts a laugh", r);
            r = run("avatar_pose", new JSONObject().put("pose", "moonwalk"));
            check(r.startsWith("Error") && r.contains("no pose called moonwalk"), "avatar_pose moonwalk is refused in words", r);
            r = run("avatar_pose", new JSONObject().put("head", "left"));
            Emu.sleep(900);
            double left = signal(room, "turnX");
            check(!r.startsWith("Error") && left < -0.6, "avatar_pose head left holds the head turned left", r + " turnX " + left);
            Emu.save(Emu.screen(), new File(out, "perform.png"));
            r = run("avatar_pose", new JSONObject().put("head", "centre"));
            Emu.sleep(900);
            double mid = signal(room, "turnX");
            check(!r.startsWith("Error") && Math.abs(mid) < 0.25, "avatar_pose head centre brings the head back", r + " turnX " + mid);
            r = run("avatar_pose", new JSONObject().put("head", "sideways"));
            check(r.startsWith("Error"), "avatar_pose head sideways is refused in words", r);
            run("avatar_pose", new JSONObject().put("pose", "All fours"));                   // pressed again: off, as a second tap
            run("avatar_pose", new JSONObject().put("pose", "smile"));
            Emu.sleep(1500);                                                                 // (the laugh's mouth is over)

            // avatar_mic: no permission yet
            if (micAllowedAtStart) Log.i(Emu.TAG, "SKIP the no-permission refusal: the microphone was already allowed when this test started");
            else {
                r = run("avatar_mic", new JSONObject().put("on", true));
                check(r.startsWith("Error") && r.contains("Tap Mic once") && !room.inputs().micOn(),
                        "avatar_mic without the microphone allowed is refused, telling the person to tap Mic once, and asks nothing", r);
            }

            // avatar_mic with the permission and a recorded speech-like sound
            Emu.ins().getUiAutomation().grantRuntimePermission(ctx.getPackageName(), android.Manifest.permission.RECORD_AUDIO);
            Emu.sleep(500);
            MicVisemeSource.useTestSource(speech());
            r = run("avatar_mic", new JSONObject().put("on", true));
            check(!r.startsWith("Error") && r.contains("The mic is on") && r.contains("Lip match") && room.inputs().micOn(),
                    "avatar_mic on switches the mic on and says whether Lip match is set up", r);
            double most = 0;
            Set<String> shapes = new HashSet<>();
            long end = android.os.SystemClock.uptimeMillis() + 4000;
            while (android.os.SystemClock.uptimeMillis() < end) {
                double m = signal(room, "mouth");
                if (!Double.isNaN(m)) most = Math.max(most, m);
                shapes.add(vis(room));
                Emu.sleep(30);
            }
            check(most > 0.3, "while the mic hears speech the mouth opens", "most open " + most);
            check(shapes.size() >= 2, "while the mic hears speech the mouth changes shape", "shapes " + shapes);
            r = run("avatar_mic", new JSONObject().put("on", false));
            Emu.sleep(1000);
            double after = 0;
            end = android.os.SystemClock.uptimeMillis() + 1000;
            while (android.os.SystemClock.uptimeMillis() < end) {
                double m = signal(room, "mouth");
                if (!Double.isNaN(m)) after = Math.max(after, m);
                Emu.sleep(30);
            }
            check(!r.startsWith("Error") && r.contains("The mic is off") && !room.inputs().micOn() && after < 0.08,
                    "avatar_mic off stops it and the mouth closes", r + " mouth " + after);
        } finally {
            MicVisemeSource.useTestSource(null);
        }
        Log.i(Emu.TAG, "joybot reach: " + (fails == 0 ? "all checks passed" : fails + " checks failed") + " (fault=" + Emu.fault() + ")");
        assertEquals("checks that failed (see the FAIL lines in AvatarEmu)", 0, fails);
    }
}
