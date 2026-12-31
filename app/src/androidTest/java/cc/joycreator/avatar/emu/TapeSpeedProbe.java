package cc.joycreator.avatar.emu;

import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.os.SystemClock;
import android.text.TextUtils;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.TextView;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** For now: where the time goes when a long sound is read behind. The decoder fed in two ways, and what runs with the editor open. */
@RunWith(AndroidJUnit4.class)
public final class TapeSpeedProbe {
    @Test public void speed() throws Exception {
        SoundWalkRig w = new SoundWalkRig("tape-speed");
        List<byte[]> packets = new ArrayList<>();
        MediaFormat made = SoundWalkLongTapeTest.minute(packets);
        File song = SoundWalkLongTapeTest.longSound(w, "song", 5, made, packets);
        w.say("MEASURED  10 s decoded, no editor: " + decode(song, false));
        w.open(w.project());
        Emu.sleep(20_000);
        quiet(w, song, "the editor open, nobody touches it");
        String title = SoundWalkRig.ui(() -> {
            StringBuilder b = new StringBuilder();
            still(w.a.getWindow().getDecorView(), b);
            return b.toString();
        });
        w.say("INFO  running titles stopped: " + title);
        Emu.sleep(2000);
        quiet(w, song, "the same with the running titles stopped");
        w.end();
        if (!song.delete()) w.say("INFO  the song stays");
    }

    private static void still(View v, StringBuilder b) {
        if (v instanceof TextView && ((TextView) v).getEllipsize() == TextUtils.TruncateAt.MARQUEE && v.isSelected()) {
            v.setSelected(false);
            b.append(name(v)).append(' ');
        }
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) still(((ViewGroup) v).getChildAt(i), b);
    }

    private static String name(View v) {
        String id = "";
        try { if (v.getId() != View.NO_ID) id = "#" + v.getResources().getResourceEntryName(v.getId()); } catch (RuntimeException ignored) { }
        return v.getClass().getSimpleName() + id;
    }

    /** The innermost views that are to be drawn anew. */
    private static boolean dirty(View v, Map<String, Integer> all) {
        if (v.getVisibility() != View.VISIBLE) return false;
        boolean below = false;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) below |= dirty(((ViewGroup) v).getChildAt(i), all);
        if (!below && v.isDirty()) {
            all.merge(name(v), 1, Integer::sum);
            return true;
        }
        return below;
    }

    private static void quiet(SoundWalkRig w, File song, String when) throws Exception {
        Map<String, Integer> all = new TreeMap<>();
        int[] frames = {0};
        View root = SoundWalkRig.ui(() -> w.a.getWindow().getDecorView());
        ViewTreeObserver.OnPreDrawListener l = () -> {
            frames[0]++;
            dirty(root, all);
            return true;
        };
        SoundWalkRig.ui(() -> { root.getViewTreeObserver().addOnPreDrawListener(l); return null; });
        long t = SystemClock.uptimeMillis();
        String top = Emu.shell("top -H -b -n 2 -d 8 -m 26");
        long ms = SystemClock.uptimeMillis() - t;
        SoundWalkRig.ui(() -> { root.getViewTreeObserver().removeOnPreDrawListener(l); return null; });
        w.say("MEASURED  " + when + ": " + frames[0] + " frames in " + ms + " ms, drawn anew: " + all);
        w.say(top.substring(top.length() / 2));
        w.say("MEASURED  10 s decoded, " + when + ": " + decode(song, false));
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
        while (at < 10_000_000) {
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