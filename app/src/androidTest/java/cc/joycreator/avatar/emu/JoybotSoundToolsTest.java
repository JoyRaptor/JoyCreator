package cc.joycreator.avatar.emu;

import android.net.Uri;
import android.util.Log;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.ai.actions.StudioActions;
import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.project.ProjectStorage;

import org.json.JSONObject;
import org.junit.Assert;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Joybot's sound tools listening to real sound files on Android (R-ST2). The PC's tests put the listening in by hand;
 * here the decoder, the silence finder and the clean-up are the phone's own. The files are made here, so what is in
 * them is known: a talk with three silent seconds, a click twice a second, and one clap heard by two recorders.
 */
@RunWith(AndroidJUnit4.class)
public class JoybotSoundToolsTest extends EdgeChecks {
    private static final int RATE = 44100;

    private interface Wave { double at(double s); }

    private final List<String> made = new ArrayList<>();
    private final List<File> files = new ArrayList<>();
    private ProjectStorage st;

    private Uri wav(String name, double seconds, Wave w) throws Exception {
        File f = new File(Emu.ins().getTargetContext().getFilesDir(), "joybot-sound-" + name + ".wav");
        files.add(f);
        int n = (int) (seconds * RATE);
        ByteBuffer o = ByteBuffer.allocate(44 + n * 2).order(ByteOrder.LITTLE_ENDIAN);
        o.put("RIFF".getBytes()).putInt(36 + n * 2).put("WAVEfmt ".getBytes()).putInt(16).putShort((short) 1).putShort((short) 1)
                .putInt(RATE).putInt(RATE * 2).putShort((short) 2).putShort((short) 16).put("data".getBytes()).putInt(n * 2);
        for (int i = 0; i < n; i++) o.putShort((short) (Math.max(-1, Math.min(1, w.at(i / (double) RATE))) * 32000));
        try (FileOutputStream d = new FileOutputStream(f)) { d.write(o.array()); }
        return Uri.fromFile(f);
    }

    /** A TEST project of these sounds: name, file, seconds, where it begins (ms), four at a time. */
    private String project(Object... s) {
        FaditorProject p = new FaditorProject("TEST Joybot sound");
        for (int i = 0; i < s.length; i += 4) {
            AudioClip a = new AudioClip((String) s[i], (Uri) s[i + 1], (Integer) s[i + 2] * 1000L);
            a.setLabel((String) s[i]);
            a.setOffsetMs((Integer) s[i + 3]);
            a.setLayerId("lane-" + i);
            p.getTimeline().addAudioClip(a, false);
        }
        Assert.assertTrue(st.save(p));
        made.add(p.getId());
        return p.getId();
    }

    private String does(String pid, String tool, String args) throws Exception {
        String r = StudioActions.execute(Emu.ins().getTargetContext(), st, pid, tool, new JSONObject(args));
        Log.i(Emu.TAG, tool + " " + args + " -> " + r);
        return r;
    }

    private AudioClip sound(String pid, String id) {
        for (AudioClip c : st.load(pid).getTimeline().getAudioClips()) if (c.getId().equals(id)) return c;
        return null;
    }

    @Test
    public void hears() throws Exception {
        st = new ProjectStorage(Emu.ins().getTargetContext());
        try {
            quietStretch();
            // The converter is phone-only code; an Intel emulator's translator stops at one of its instructions (SIGILL).
            if (android.os.Build.SUPPORTED_ABIS[0].startsWith("arm")) cleanUp();
            else Log.i(Emu.TAG, "SKIP the clean-up: this is not a phone's processor");
            beats();
            clap();
            String r = does(project("gone", Uri.fromFile(new File("/data/none.wav")), 5, 0), "mark_beats", "{\"sound\":\"gone\"}");
            check(r.startsWith("Error") && r.contains("isn't there any more") && !r.contains("extractor") && !r.contains("/data"), "a missing file is told in plain words (" + r + ")");
        } finally {
            for (String id : made) st.delete(id);
            for (File f : files) f.delete();
        }
        Log.i(Emu.TAG, fails == 0 ? "all checks passed" : fails + " checks failed");
        Assert.assertEquals("checks that failed (see the FAIL lines)", 0, fails);
    }

    private Uri talk() throws Exception {
        return wav("talk", 12, s -> s >= 4 && s < 7 ? 0 : 0.5 * Math.sin(s * 2 * Math.PI * 220) * (0.6 + 0.4 * Math.sin(s * 25)));
    }

    private void quietStretch() throws Exception {
        String p = project("talk", talk(), 12, 0);
        String r = StudioActions.cutQuiet(Emu.ins().getTargetContext(), st, p, new JSONObject("{\"clipId\":\"talk\"}"));
        List<AudioClip> l = st.load(p).getTimeline().getAudioClips();
        long end = l.get(l.size() - 1).getEndOnTimelineMs();
        check(l.size() == 2 && end > 8500 && end < 10200, "three silent seconds are cut out and it closes up: " + l.size() + " pieces, " + end + " ms (" + r + ")");
        check(!r.contains("moved along"), "nothing comes after it, so he doesn't say something moved");
    }

    private void cleanUp() throws Exception {
        Uri talk = talk();
        String p = project("talk", talk, 12, 0);
        String r = does(p, "fix_audio", "{\"audioClipId\":\"talk\",\"what\":\"loudness\"}");
        AudioClip a = sound(p, "talk");
        check(a.isBakedSource() && !talk.equals(a.getSourceUri()) && new File(String.valueOf(a.getSourceUri().getPath())).length() > 1000,
                "a real cleaned copy is made and played (" + r + ")");
        r = does(p, "change_effect", "{\"item\":\"talk\",\"effect\":\"clean-up\",\"on\":false}");
        check(talk.equals(sound(p, "talk").getSourceUri()), "skipping it plays the original (" + r + ")");
    }

    private void beats() throws Exception {
        Uri clicks = wav("clicks", 16, s -> {
            double x = s % 0.5;
            return x < 0.03 ? 0.9 * Math.sin(x * 2 * Math.PI * 900) * (1 - x / 0.03) : 0;
        });
        String p = project("clicks", clicks, 16, 0);
        String r = does(p, "mark_beats", "{\"sound\":\"clicks\"}");
        List<Long> marks = com.fadcam.ui.faditor.project.BookmarkStore.load(st.projectDir(p));
        int on = 0;
        for (long m : marks) if (Math.min(m % 500, 500 - m % 500) <= 45) on++;
        check(marks.size() >= 24 && on >= marks.size() * 0.9, "the markers are on the clicks: " + on + " of " + marks.size() + " (" + r + ")");
    }

    private void clap() throws Exception {
        Random noise = new Random(3);
        double[] room = new double[1000];
        for (int i = 0; i < room.length; i++) room[i] = noise.nextDouble() * 0.15;
        Wave moment = s -> (s >= 6 && s < 6.05 ? 0.9 : room[(int) (s * 50) % room.length]) * Math.sin(s * 2 * Math.PI * 500);
        // The microphone was started 1.3 s after the phone, so it belongs 1.3 s later on the timeline.
        String p = project("phone", wav("phone", 14, moment), 14, 3000, "mic", wav("mic", 14, s -> moment.at(s + 1.3)), 14, 3000);
        String r = does(p, "align_sounds", "{\"stays\":\"phone\",\"moves\":\"mic\"}");
        long at = sound(p, "mic").getOffsetMs();
        check(Math.abs(at - 4300) <= 30, "the recorder that started 1.3 s later is set 1.3 s later: " + at + " (" + r + ")");
    }
}
