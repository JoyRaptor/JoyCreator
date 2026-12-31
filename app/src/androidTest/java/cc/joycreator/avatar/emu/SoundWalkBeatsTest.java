package cc.joycreator.avatar.emu;

import android.net.Uri;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.FaditorProject;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;

/**
 * STATE: beats, by finger. A third sound of clicks half a second apart, ended at 6 s by a cut; Find beats has to mark the clicks that are
 * left and none after them; undo and redo; the project left and opened again; Clear beats and its Undo. Beats are marks for the hand:
 * the film sounds and looks the same with them.
 */
@RunWith(AndroidJUnit4.class)
public final class SoundWalkBeatsTest {
    @Test public void beats() throws Exception {
        SoundWalkRig w = new SoundWalkRig("beats");
        FaditorProject p = w.project();
        AudioClip c = new AudioClip(Uri.fromFile(clicks(w)), 10_000);
        c.setOutPointMs(8000);
        c.setLabel("clicks");
        c.setLayerId("audio-3");
        c.setOffsetMs(0);
        p.getTimeline().addAudioClip(c, false);
        w.open(p);
        w.cutOff("clicks", 6);
        SoundWalkRig.Film was = w.base();
        long[][] found = {new long[0]};
        w.step("Find beats", () -> {
            w.pick(w.sound("clicks"));
            for (int go = 0; go < 4 && beats(w).length == 0; go++) {   // the first times the sound may still be being read
                w.tap(R.id.tool_beats);
                w.shot("sheet");
                w.tap("=Find beats");
                Emu.sleep(3000);
            }
            found[0] = beats(w);
            w.shot("found");
            long off = 0;
            for (long b : found[0]) off = Math.max(off, Math.abs(b - Math.round(b / 500.0) * 500));
            w.check(found[0].length >= 10 && found[0].length <= 13 && off <= 40, "a mark on each click (at most " + off + " ms off): " + Arrays.toString(found[0]));
            w.check(found[0].length > 0 && found[0][found[0].length - 1] < 6100, "none after the sound's end at 6 s");
            w.undo();
            w.check(beats(w).length == 0, "one Undo takes them away: " + beats(w).length);
            w.redo();
            w.check(Arrays.equals(found[0], beats(w)), "Redo brings them back: " + beats(w).length);
        });
        w.step("left and opened again; cleared and undone", () -> {
            w.leaveAndReopen();
            w.check(Arrays.equals(found[0], beats(w)), "the same marks opened again: " + Arrays.toString(beats(w)));
            w.pick(w.sound("clicks"));
            w.tap(R.id.tool_beats);
            w.tap("=Clear beats");
            Emu.sleep(1000);
            w.check(beats(w).length == 0, "Clear beats takes them off: " + beats(w).length);
            w.undo();
            w.check(Arrays.equals(found[0], beats(w)), "one Undo brings them back: " + beats(w).length);
        });
        w.step("in the film", () -> {
            SoundWalkRig.Film f = w.film("with-beats");
            w.level(f, "song as before", SoundWalkRig.SONG, SoundWalkRig.SONG_AT, 1, 0.5, 3, 5, 7.5);
            w.level(f, "hum as before", SoundWalkRig.HUM, SoundWalkRig.HUM_AT, 1, 0.5, 3, 5, 7.5);
            double off = 0;
            for (double s = 0.25; s < 7.8; s += 0.25) off = Math.max(off, Math.abs(f.at(s, SoundWalkRig.OTHER) - was.at(s, SoundWalkRig.OTHER)));
            w.check(off < 0.02 && f.at(3, SoundWalkRig.OTHER) > 0.05 && f.at(7, SoundWalkRig.OTHER) < 0.01,
                    "the clicks sound as before and end at 6 s: at most " + off + " apart, " + f.at(3, SoundWalkRig.OTHER) + " at 3 s, " + f.at(7, SoundWalkRig.OTHER) + " at 7 s");
            w.samePicture(was, f, "beats marked");
        });
        w.end();
    }

    private static long[] beats(SoundWalkRig w) throws Exception { return SoundWalkRig.ui(() -> w.strip().getBeatMarkers()); }

    private static File clicks(SoundWalkRig w) throws Exception {
        int rate = 44100, n = rate * 10;
        ByteBuffer b = ByteBuffer.allocate(44 + n * 4).order(ByteOrder.LITTLE_ENDIAN);
        b.put("RIFF".getBytes()).putInt(36 + n * 4).put("WAVEfmt ".getBytes()).putInt(16).putShort((short) 1).putShort((short) 2)
                .putInt(rate).putInt(rate * 4).putShort((short) 4).putShort((short) 16).put("data".getBytes()).putInt(n * 4);
        for (int i = 0; i < n; i++) {
            double s = (i / (double) rate) % 0.5;
            short v = s < 0.06 ? (short) (0.35 * 32767 * (1 - s / 0.06) * Math.sin(2 * Math.PI * SoundWalkRig.OTHER * s)) : 0;
            b.putShort(v).putShort(v);
        }
        File f = new File(w.app.getFilesDir(), "TEST_clicks.wav");
        try (FileOutputStream o = new FileOutputStream(f)) { o.write(b.array()); }
        return f;
    }
}
