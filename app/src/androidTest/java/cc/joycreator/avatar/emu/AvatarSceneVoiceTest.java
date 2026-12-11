package cc.joycreator.avatar.emu;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.graphics.Bitmap;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;

import cc.joycreator.avatar.AvatarRoomActivity;
import cc.joycreator.avatar.perform.Inputs;
import cc.joycreator.avatar.perform.Take;
import cc.joycreator.avatar.perform.TakeVoiceFile;
import cc.joycreator.avatar.perform.TakeVoicePlayer;
import cc.joycreator.avatar.perform.VoiceCapture;
import cc.joycreator.avatar.perform.Wav;
import cc.joycreator.avatar.ui.SceneRoom;

/**
 * A take recorded inside a scene keeps its Mic voice the way the room does (P17): Topps stands in a Meadow scene, Perform records a pass with
 * the Mic on (a tone is fed through the room's own capture, as the microphone would), and then
 * <ol>
 *   <li>the scene holds a voice for Topps as long as his take;</li>
 *   <li>Play sounds it, moving along with the take (the room's own player);</li>
 *   <li>Send to Studio carries it: Studio gets one audio clip.</li>
 * </ol>
 * {@code -e fault novoice} records the same pass with the Mic never heard: the scene has no voice and the test must fail.
 */
@RunWith(AndroidJUnit4.class)
public class AvatarSceneVoiceTest {

    @Test
    public void aSceneTakeKeepsItsVoicePlaysItAndSendsItToStudio() throws Exception {
        File out = Emu.dir("scene-voice");
        StringBuilder log = new StringBuilder("scene voice\n");
        Emu.turn();
        try (ActivityScenario<AvatarRoomActivity> sc = ActivityScenario.launch(AvatarRoomActivity.class)) {
            AvatarRoomActivity[] a = new AvatarRoomActivity[1];
            sc.onActivity(x -> a[0] = x);
            View root = a[0].getWindow().getDecorView();
            View chair = null;
            for (int i = 0; i < 60 && chair == null; i++) {
                chair = byDesc(root, "The director");
                if (chair == null) Emu.sleep(1000);
            }
            assertNotNull("the director's chair button", chair);
            Emu.closeFirstRunDoor(a[0]);                          // (a cleared app opens with it over the panel)
            Emu.tap(chair);
            Emu.sleep(600);
            Emu.tap(mustText(root, "Scene"));
            Emu.sleep(600);
            Emu.tap(mustText(root, "Character"));
            Emu.sleep(1000);
            Emu.tap(must(root, "Make a new scene on a set"));
            Emu.sleep(900);
            assertTrue("Meadow", click("Meadow"));
            Emu.sleep(2500);
            Emu.tap(mustText(root, "Arrange"));
            Emu.sleep(1000);
            Emu.tap(mustText(root, "+ Character"));
            Emu.sleep(1500);
            boolean ok = false;
            for (int k = 0; k < 15 && !ok; k++) {
                ok = click("Topps");
                if (!ok) Emu.sleep(1000);
            }
            assertTrue("Topps added", ok);
            Emu.sleep(3000);
            Emu.tap(mustText(root, "Perform"));
            Emu.sleep(2500);

            Inputs inputs = (Inputs) field(a[0], "inputs");
            SceneRoom room = (SceneRoom) field(a[0], "sceneRoom");
            VoiceCapture cap = (VoiceCapture) field(a[0], "voiceCap");
            final boolean heard = !"novoice".equals(Emu.fault());
            // a pass with the Mic on: the room's own Record, and a tone fed through its capture
            Emu.ins().runOnMainSync(() -> {
                if (heard) inputs.mic(true);
                a[0].toggleRecord();
                if (heard) cap.mic(true, inputs.recorder.clock(), System.nanoTime());   // the Mic is open from the start of the pass
            });
            log.append("mic on after Record: ").append(inputs.micOn()).append(", capture active: ").append(cap.active()).append('\n');
            long until = System.currentTimeMillis() + 2500;
            short[] tone = new short[2400];
            for (int i = 0; i < tone.length; i++) tone[i] = (short) (12000 * Math.sin(2 * Math.PI * 330 * i / 24000.0));
            while (System.currentTimeMillis() < until) {
                if (heard) cap.block(tone, tone.length, 24000, System.nanoTime());
                Emu.sleep(100);
            }
            Emu.ins().runOnMainSync(() -> a[0].toggleRecord());
            Emu.sleep(1500);
            Take t = inputs.recorder.take();
            assertTrue("a take was recorded in the scene", t != null && t.n > 0);
            final double secs = t.seconds();
            JSONObject v = room.handVoice();
            log.append("take ").append(secs).append(" s, voice ").append(v == null ? "none" : v.optInt("n") + " samples at " + v.optInt("rate")).append('\n');
            assertNotNull("the scene keeps the take's voice", v);
            Wav.Pcm pcm = TakeVoiceFile.read(v);
            assertNotNull("the voice can be read", pcm);
            assertEquals("the voice is as long as the take", secs, pcm.seconds(), 0.1);

            // Play: the room's own player sounds it, moving along
            TakeVoicePlayer p = (TakeVoicePlayer) field(a[0], "takeVoicePlayer");
            Emu.ins().runOnMainSync(() -> a[0].togglePlay());
            Emu.sleep(900);
            double at1 = p.positionSeconds();
            boolean s1 = p.sounding();
            Emu.sleep(400);
            double at2 = p.positionSeconds();
            log.append("sounding ").append(s1).append(" at ").append(at1).append(" then ").append(at2).append('\n');
            assertTrue("the voice sounds while the scene's take plays", s1);
            assertTrue("and moves along with the clock (" + at1 + " then " + at2 + ")", at2 > at1 + 0.15);
            Emu.ins().runOnMainSync(() -> a[0].togglePlay());
            Emu.sleep(400);

            // Send to Studio carries it as an audio clip
            Emu.ins().runOnMainSync(() -> room.sendToStudio(false));
            Object clips = null;
            long end = System.currentTimeMillis() + 60000;
            while (System.currentTimeMillis() < end && clips == null) {
                Emu.sleep(2000);
                Activity act = Emu.resumed();
                if (act == null || !act.getClass().getSimpleName().equals("FaditorEditorActivity")) continue;
                try {
                    Field pf = act.getClass().getDeclaredField("project");
                    pf.setAccessible(true);
                    Object proj = pf.get(act);
                    if (proj == null) continue;
                    Object tl = proj.getClass().getMethod("getTimeline").invoke(proj);
                    List<?> l = (List<?>) tl.getClass().getMethod("getAudioClips").invoke(tl);
                    if (!l.isEmpty()) clips = l;
                } catch (Exception e) {
                    // not ready yet
                }
            }
            shot(out, "1-studio", log);
            assertNotNull("Studio got an audio clip for Topps' voice", clips);
            assertEquals("one audio clip", 1, ((List<?>) clips).size());
        } finally {
            Log.i(Emu.TAG, log.toString());
            try (java.io.FileOutputStream f = new java.io.FileOutputStream(new File(out, "scene-voice.txt"))) { f.write(log.toString().getBytes("UTF-8")); } catch (java.io.IOException ignored) { }
        }
    }

    private static void shot(File out, String name, StringBuilder log) {
        Bitmap b = Emu.screen();
        if (b != null) {
            try { Emu.save(b, new File(out, name + ".png")); } catch (java.io.IOException e) { Log.w(Emu.TAG, "picture not saved", e); }
            b.recycle();
        }
        log.append("screenshot ").append(name).append('\n');
    }

    private static List<View> all(View v) {
        List<View> l = new ArrayList<>();
        l.add(v);
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) l.addAll(all(((ViewGroup) v).getChildAt(i)));
        return l;
    }

    private static View byDesc(View root, String prefix) {
        for (View v : all(root)) {
            CharSequence d = v.getContentDescription();
            if (d != null && d.toString().startsWith(prefix) && v.isShown()) return v;
        }
        return null;
    }

    private static View must(View root, String desc) {
        View v = byDesc(root, desc);
        assertNotNull(desc, v);
        return v;
    }

    private static View mustText(View root, String text) {
        for (View v : all(root)) if (v instanceof TextView && text.contentEquals(((TextView) v).getText()) && v.isShown() && v.isClickable()) return v;
        assertNotNull(text, null);
        return null;
    }

    private static boolean click(String text) {
        android.view.accessibility.AccessibilityNodeInfo r = Emu.ins().getUiAutomation().getRootInActiveWindow();
        if (r == null) return false;
        List<android.view.accessibility.AccessibilityNodeInfo> l = r.findAccessibilityNodeInfosByText(text);
        android.view.accessibility.AccessibilityNodeInfo n = l == null || l.isEmpty() ? null : l.get(0);
        while (n != null && !n.isClickable()) n = n.getParent();
        return n != null && n.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK);
    }

    private static Object field(Object o, String name) throws Exception {
        Field f = o.getClass().getDeclaredField(name);
        f.setAccessible(true);
        Object[] v = new Object[1];
        Emu.ins().runOnMainSync(() -> {
            try {
                v[0] = f.get(o);
            } catch (IllegalAccessException e) {
                throw new RuntimeException(e);
            }
        });
        return v[0];
    }
}
