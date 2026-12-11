package cc.joycreator.avatar.emu;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.util.Log;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.lang.reflect.Field;

import cc.joycreator.avatar.AvatarRoomActivity;
import cc.joycreator.avatar.file.CharacterDoc;
import cc.joycreator.avatar.perform.Take;
import cc.joycreator.avatar.perform.TakeVoiceFile;
import cc.joycreator.avatar.perform.TakeVoicePlayer;
import cc.joycreator.avatar.perform.Wav;

/**
 * A take's voice plays with its take (P17): a take is recorded, a tone as long as it is put in as its voice, then Play: the room's player must
 * sound and move along, stop on Stop (the scrub's silence), and sound again when the loop comes round. The planted fault
 * ({@code -e fault rest}) leaves the voice out: nothing sounds and the test must fail.
 */
@RunWith(AndroidJUnit4.class)
public class AvatarTakeVoiceTest {

    private static Object field(Object o, String name) throws Exception {
        Field f = o.getClass().getDeclaredField(name);
        f.setAccessible(true);
        return f.get(o);
    }

    @Test
    public void aTakesVoicePlaysWithItsTake() throws Exception {
        try (ActivityScenario<AvatarRoomActivity> sc = ActivityScenario.launch(AvatarRoomActivity.class)) {
            Emu.sleep(4000);
            AvatarRoomActivity[] a = new AvatarRoomActivity[1];
            sc.onActivity(x -> a[0] = x);
            android.widget.TextView[] tabs = (android.widget.TextView[]) field(a[0], "stageTabs");
            Emu.tap(tabs[3]);
            Emu.sleep(1500);
            Emu.ins().runOnMainSync(() -> a[0].toggleRecord());
            Emu.sleep(5000);       // (was 2 s: the room clamps a frame to 0.1 s, so on the slow cloud emulator 2 s of wall time made a 1.2 s take, and the 1.3 s of sampling below wrapped past its loop)
            Emu.ins().runOnMainSync(() -> a[0].toggleRecord());
            Emu.sleep(800);
            Take t = ((cc.joycreator.avatar.perform.Inputs) field(a[0], "inputs")).recorder.take();
            assertTrue("a take was recorded", t != null && t.n > 0);
            final double secs = t.seconds();
            assertTrue("the take is long enough to sample inside its loop (" + secs + " s)", secs > 1.8);
            if (!"rest".equals(Emu.fault())) {                                   // the planted fault: the take has no voice
                Emu.ins().runOnMainSync(() -> {
                    try {
                        float[] f = new float[(int) (secs * 24000)];
                        for (int i = 0; i < f.length; i++) f[i] = (float) (0.4 * Math.sin(2 * Math.PI * 330 * i / 24000.0));
                        CharacterDoc d = (CharacterDoc) field(a[0], "character");
                        d.json.getJSONObject("take").put("voice", TakeVoiceFile.write(new Wav.Pcm(24000, f)));
                    } catch (Exception e) {
                        throw new RuntimeException(e);
                    }
                });
            }
            TakeVoicePlayer p = (TakeVoicePlayer) field(a[0], "takeVoicePlayer");
            Emu.ins().runOnMainSync(() -> a[0].togglePlay());
            Emu.sleep(900);
            double at1 = p.positionSeconds();
            boolean s1 = p.sounding();
            Emu.sleep(400);
            double at2 = p.positionSeconds();
            Log.i(Emu.TAG, "take voice: sounding " + s1 + ", at " + at1 + " then " + at2 + " of " + secs);
            assertTrue("the voice sounds while the take plays", s1);
            assertTrue("and it moves along with the clock (" + at1 + " then " + at2 + ")", at2 > at1 + 0.15);
            Emu.ins().runOnMainSync(() -> a[0].togglePlay());                         // Stop: silent
            Emu.sleep(400);
            assertFalse("Stop silences it", p.sounding());
            Emu.ins().runOnMainSync(() -> a[0].togglePlay());                         // Play again, through the loop
            Emu.sleep((long) (secs * 1000) + 1500);
            assertTrue("it sounds again after the loop comes round", p.sounding());
        }
    }
}
