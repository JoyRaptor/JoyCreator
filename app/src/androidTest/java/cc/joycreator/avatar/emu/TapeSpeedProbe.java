package cc.joycreator.avatar.emu;

import android.media.MediaFormat;
import android.net.Uri;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.TextView;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.waveform.BandWaveformExtractor;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** For now: a sound read behind while the project name in the top bar scrolls, and while it rests. */
@RunWith(AndroidJUnit4.class)
public final class TapeSpeedProbe {
    @Test public void speed() throws Exception {
        SoundWalkRig w = new SoundWalkRig("tape-speed");
        List<byte[]> packets = new ArrayList<>();
        MediaFormat made = SoundWalkLongTapeTest.minute(packets);
        File song = SoundWalkLongTapeTest.longSound(w, "song", 5, made, packets);
        w.open(w.project());
        Emu.sleep(90_000);   // the transition cards are baked by then
        TextView title = SoundWalkRig.ui(() -> w.a.findViewById(com.fadcam.R.id.editor_title));
        w.say("INFO  the name: \"" + title.getText() + "\", " + title.getWidth() + " px wide, wants " + title.getPaint().measureText(title.getText().toString()));
        read(w, song, "(first, not counted)");
        boolean[] runs = {true, false, false, true};
        for (boolean run : runs) {
            SoundWalkRig.ui(() -> { title.setSelected(false); title.setMarqueeRepeatLimit(-1); title.setSelected(run); return null; });
            Emu.sleep(2500);
            read(w, song, run ? "the name scrolling" : "the name at rest");
        }
        w.end();
        if (!song.delete()) w.say("INFO  the song stays");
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

    /** The app's own reader over the first 100 s, as it reads behind: two stretches at a time, nothing kept. */
    private static void read(SoundWalkRig w, File song, String when) throws Exception {
        Map<String, Integer> all = new TreeMap<>();
        int[] frames = {0};
        View root = SoundWalkRig.ui(() -> w.a.getWindow().getDecorView());
        ViewTreeObserver.OnPreDrawListener l = () -> {
            frames[0]++;
            dirty(root, all);
            return true;
        };
        SoundWalkRig.ui(() -> { root.getViewTreeObserver().addOnPreDrawListener(l); return null; });
        BandWaveformExtractor r = new BandWaveformExtractor(w.app);
        long t = SystemClock.uptimeMillis();
        boolean whole = r.extract(Uri.fromFile(song), 0, 100_000, 200, 2000, 6000, true, null).complete;
        long ms = SystemClock.uptimeMillis() - t;
        r.shutdown();
        SoundWalkRig.ui(() -> { root.getViewTreeObserver().removeOnPreDrawListener(l); return null; });
        w.say("MEASURED  100 s of sound read, " + when + ": " + ms + " ms, whole " + whole + ", " + frames[0] + " frames, drawn anew: " + all);
    }
}
