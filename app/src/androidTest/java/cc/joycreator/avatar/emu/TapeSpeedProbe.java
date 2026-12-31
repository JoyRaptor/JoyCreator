package cc.joycreator.avatar.emu;

import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.net.Uri;
import android.os.SystemClock;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.FaditorProject;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;

/** For now: where the time goes when a long sound is read behind. The decoder fed in two ways, and what runs with the editor open. */
@RunWith(AndroidJUnit4.class)
public final class TapeSpeedProbe {
    @Test public void speed() throws Exception {
        SoundWalkRig w = new SoundWalkRig("tape-speed");
        List<byte[]> packets = new ArrayList<>();
        MediaFormat made = SoundWalkLongTapeTest.minute(packets);
        File song = SoundWalkLongTapeTest.longSound(w, "song", 5, made, packets);
        for (int i = 0; i < 2; i++) for (boolean full : new boolean[]{false, true}) w.say("MEASURED  30 s decoded alone, " + (full ? "kept full" : "one in, one out") + ": " + decode(song, full));
        String cores = Emu.shell("cat /proc/loadavg");
        w.say("INFO  " + Runtime.getRuntime().availableProcessors() + " cores, load " + cores);
        FaditorProject p = w.project();
        for (AudioClip c : p.getTimeline().getAudioClips()) if ("song".equals(c.getLabel())) {
            c.setSourceUri(Uri.fromFile(song));
            c.setSourceDurationMs(300_000);
            c.setInPointMs(0);
            c.setOutPointMs(300_000);
        }
        File[] old = com.fadcam.ui.faditor.util.DurableCache.dir(w.app, "waveform_bands").listFiles();
        if (old != null) for (File f : old) if (!f.delete()) w.say("INFO  stays: " + f.getName());
        long t = SystemClock.uptimeMillis();
        w.open(p);
        w.say("MEASURED  opened after " + (SystemClock.uptimeMillis() - t) + " ms");
        String pkg = w.app.getPackageName();
        for (int i = 0; i < 4; i++) {
            Emu.shell("dumpsys gfxinfo " + pkg + " reset");
            float was = SoundWalkLongTapeTest.read(w, "song");
            t = SystemClock.uptimeMillis();
            String top = Emu.shell("top -H -b -n 2 -d 8 -m 24 -o PID,TID,S,%CPU,TIME+,THREAD,PROCESS");
            float now = SoundWalkLongTapeTest.read(w, "song");
            w.say("MEASURED  round " + i + ": " + was + " to " + now + " read in " + (SystemClock.uptimeMillis() - t) + " ms");
            for (String l : Emu.shell("dumpsys gfxinfo " + pkg).split("\n")) if (l.contains("Total frames") || l.contains("Janky frames:")) w.say("INFO  " + l.trim());
            w.say(top.substring(top.length() / 2));
            for (boolean full : new boolean[]{false, true}) w.say("MEASURED  30 s decoded with the editor open, " + (full ? "kept full" : "one in, one out") + ": " + decode(song, full));
        }
        t = SystemClock.uptimeMillis();
        while (SoundWalkLongTapeTest.reading(w, "song") && SystemClock.uptimeMillis() - t < 300_000) Emu.sleep(250);
        w.say("MEASURED  the rest " + (SystemClock.uptimeMillis() - t) + " ms after that; quiet now");
        for (boolean full : new boolean[]{false, true}) w.say("MEASURED  30 s decoded with the editor open and quiet, " + (full ? "kept full" : "one in, one out") + ": " + decode(song, full));
        w.say(Emu.shell("top -H -b -n 1 -m 24 -o PID,TID,S,%CPU,TIME+,THREAD,PROCESS"));
        w.end();
        if (!song.delete()) w.say("INFO  the song stays");
    }

    private static String decode(File f, boolean full) throws Exception {
        long t = SystemClock.uptimeMillis();
        MediaExtractor x = new MediaExtractor();
        x.setDataSource(f.getPath());
        x.selectTrack(0);
        MediaFormat m = x.getTrackFormat(0);
        MediaCodec c = MediaCodec.createDecoderByType(m.getString(MediaFormat.KEY_MIME));
        c.configure(m, null, null, 0);
        c.start();
        String name = c.getName();
        MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
        long begun = SystemClock.uptimeMillis(), at = 0;
        int in = 0, out = 0, empty = 0;
        while (at < 30_000_000) {
            for (int i = c.dequeueInputBuffer(full ? 0 : 10_000); i >= 0; i = full ? c.dequeueInputBuffer(0) : -1) {
                ByteBuffer b = c.getInputBuffer(i);
                int n = x.readSampleData(b, 0);
                c.queueInputBuffer(i, 0, Math.max(0, n), Math.max(0, x.getSampleTime()), 0);
                x.advance();
                in++;
            }
            int o = c.dequeueOutputBuffer(info, 10_000);
            for (; o >= 0; o = full ? c.dequeueOutputBuffer(info, 0) : -1) {
                at = info.presentationTimeUs;
                c.releaseOutputBuffer(o, false);
                out++;
                if (!full) break;
            }
            if (o == MediaCodec.INFO_TRY_AGAIN_LATER) empty++;
        }
        long end = SystemClock.uptimeMillis();
        c.stop();
        c.release();
        x.release();
        return (end - begun) + " ms (made ready in " + (begun - t) + "), " + in + " in, " + out + " out, " + empty + " times nothing, " + name;
    }
}