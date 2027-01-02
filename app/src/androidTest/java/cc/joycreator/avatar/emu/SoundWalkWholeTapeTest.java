package cc.joycreator.avatar.emu;

import android.media.MediaFormat;
import android.net.Uri;
import android.os.SystemClock;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.FaditorProject;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/** STATE: a sound of five minutes, read piece by piece from where one looks, has its whole tape in the end, and it is kept. */
@RunWith(AndroidJUnit4.class)
public final class SoundWalkWholeTapeTest {
    private static final int MINUTES = 5;

    @Test public void whole() throws Exception {
        SoundWalkRig w = new SoundWalkRig("whole-tape");
        File[] old = com.fadcam.ui.faditor.util.DurableCache.dir(w.app, "waveform_bands").listFiles();
        if (old != null) for (File f : old) w.check(f.delete(), "an older reading is put away");
        List<byte[]> packets = new ArrayList<>();
        MediaFormat made = SoundWalkLongTapeTest.minute(packets);
        File song = SoundWalkLongTapeTest.longSound(w, "song", MINUTES, made, packets);
        FaditorProject p = w.project();
        for (AudioClip c : p.getTimeline().getAudioClips()) if ("song".equals(c.getLabel())) {
            c.setSourceUri(Uri.fromFile(song));
            c.setSourceDurationMs(MINUTES * 60_000L);
            c.setInPointMs(0);
            c.setOutPointMs(MINUTES * 60_000L);
        }
        SoundWalkLongTapeTest.Watch opening = new SoundWalkLongTapeTest.Watch(w, "song");
        opening.start();
        w.open(p);
        w.step("in sight first", () -> {
            opening.seen(120_000);
            w.shot("opened");
            w.check(opening.early, "the tape came " + opening.told());
        });
        w.step("then all of it", () -> {
            long from = SystemClock.uptimeMillis();
            while (opening.whole < 0 && SystemClock.uptimeMillis() - from < 420_000) Emu.sleep(250);
            opening.done();
            w.check(opening.whole >= 0, "it is read to the end");
            for (int minute = 0; minute < MINUTES; minute += 2) {
                SoundWalkLongTapeTest.goTo(w, minute);
                w.pick(w.sound("song"));
                Emu.sleep(1500);
                w.shot("minute-" + minute);
                w.check(SoundWalkLongTapeTest.tape(w, "song"), "a tape at minute " + minute);
            }
        });
        w.step("left and opened again: kept", () -> {
            SoundWalkLongTapeTest.Watch again = new SoundWalkLongTapeTest.Watch(w, "song");
            w.leaveAndReopen();
            again.start();
            again.seen(30_000);
            again.done();
            w.shot("again");
            w.check(again.first >= 0 && !SoundWalkLongTapeTest.reading(w, "song"), "the tape is there and nothing is read again: " + again.told());
        });
        w.end();
        if (!song.delete()) w.say("INFO  " + song.getName() + " stays");
    }
}
