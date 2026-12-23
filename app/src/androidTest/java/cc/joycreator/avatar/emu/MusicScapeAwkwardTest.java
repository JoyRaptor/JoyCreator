package cc.joycreator.avatar.emu;

import android.content.Context;
import android.content.Intent;
import android.media.AudioManager;
import android.net.Uri;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.project.ProjectStorage;
import com.fadcam.ui.faditor.roomsend.RoomSend;
import com.fadcam.vislab.audio.PcmRing;
import com.fadcam.vislab.audio.SoundSource;
import com.fadcam.vislab.room.VisLabActivity;

import org.junit.Assert;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileOutputStream;

/**
 * MusicScape with awkward sound (12-23): a file with nothing in it, silence, an hour of music, recordings kept finer than a
 * phone's own sound (24-bit, float), a MIDI file sent to Studio, and a call or another player in the middle.
 */
@RunWith(AndroidJUnit4.class)
public class MusicScapeAwkwardTest extends EdgeChecks {
    private static final int PCM = 1, FLOAT = 3;

    /** A mono WAV; {@code level} 0 is silence, anything else a 440 Hz tone of that height. */
    private static File wav(File f, int rate, int bits, int kind, int seconds, double level) throws Exception {
        long n = (long) rate * seconds, bytes = n * bits / 8;
        try (DataOutputStream o = new DataOutputStream(new BufferedOutputStream(new FileOutputStream(f), 1 << 16))) {
            o.writeBytes("RIFF");
            le(o, 36 + bytes, 4);
            o.writeBytes("WAVEfmt ");
            le(o, 16, 4);
            le(o, kind, 2);
            le(o, 1, 2);
            le(o, rate, 4);
            le(o, rate * bits / 8, 4);
            le(o, bits / 8, 2);
            le(o, bits, 2);
            o.writeBytes("data");
            le(o, bytes, 4);
            ByteArrayOutputStream b = new ByteArrayOutputStream();   // one second: every second is the same, 440 whole waves
            DataOutputStream d = new DataOutputStream(b);
            for (int i = 0; i < rate; i++) {
                double v = level * Math.sin(2 * Math.PI * 440 * i / rate);
                if (kind == FLOAT) le(d, Float.floatToIntBits((float) v), 4);
                else le(d, Math.round(v * ((1L << (bits - 1)) - 1)), bits / 8);
            }
            byte[] second = b.toByteArray();
            for (int s = 0; s < seconds; s++) o.write(second);
        }
        return f;
    }

    private static void le(DataOutputStream o, long v, int bytes) throws Exception {
        for (int i = 0; i < bytes; i++) o.write((int) (v >> (8 * i)));
    }

    /** A MIDI file: one piano note, four beats long, at the usual 120 beats a minute (two seconds). */
    private static File midi(File f) throws Exception {
        try (DataOutputStream o = new DataOutputStream(new FileOutputStream(f))) {
            o.writeBytes("MThd");
            o.writeInt(6);
            o.writeShort(0);
            o.writeShort(1);
            o.writeShort(480);
            byte[] t = {0, (byte) 0x90, 60, 100, (byte) 0x8F, 0, (byte) 0x80, 60, 0, 0, (byte) 0xFF, 0x2F, 0};
            o.writeBytes("MTrk");
            o.writeInt(t.length);
            o.write(t);
        }
        return f;
    }

    private int source(VisLabActivity a) {
        try {
            return ui(() -> get(a, "source") == null ? -1 : (Integer) get(a, "sourceKind"));
        } catch (Exception e) {
            return -2;
        }
    }

    private void play(VisLabActivity a, File f) throws Exception { ui(() -> call(a, "useSource", 2, Uri.fromFile(f))); }

    /** What the picture hears: how loud (1 = full), and how many waves a second. */
    private static double[] heard(VisLabActivity a) throws Exception {
        PcmRing ring = (PcmRing) get(a, "ring");
        float[] l = new float[8192];
        ring.readLatest(l, null, l.length);
        double sum = 0;
        int up = 0;
        for (int i = 0; i < l.length; i++) {
            sum += l[i] * l[i];
            if (i > 0 && l[i - 1] <= 0 && l[i] > 0) up++;
        }
        return new double[]{Math.sqrt(2 * sum / l.length), up * (double) ring.sampleRate() / l.length};
    }

    /** The speaker stands still. */
    private boolean resting(VisLabActivity a) {
        try {
            SoundSource s = ui(() -> (SoundSource) get(a, "source"));
            long was = s.playheadFrame();
            Emu.sleep(700);
            return s.playheadFrame() == was;
        } catch (Exception e) {
            return false;
        }
    }

    private static boolean pausedButton(VisLabActivity a) throws Exception { return ui(() -> (Boolean) get(a, "paused")); }

    @Test
    public void awkwardSongs() throws Exception {
        out = Emu.dir("awkward-songs");
        AvatarSendToStudioTest.chooseFolder(app, out, log);
        half();
        AudioManager am = (AudioManager) app.getSystemService(Context.AUDIO_SERVICE);
        am.setStreamVolume(AudioManager.STREAM_MUSIC, 0, 0);
        VisLabActivity a = open(VisLabActivity.class, new Intent());
        Emu.sleep(2000);

        step("1: a sound file with nothing in it", () -> {
            play(a, wav(new File(out, "TEST nothing.wav"), 44100, 16, PCM, 0, 0));
            check(until(25_000, () -> source(a) == 0), "1: an empty sound file gives way to the demo song (source " + source(a) + ")");
        });
        step("2: silence", () -> {
            play(a, wav(new File(out, "TEST silence.wav"), 44100, 16, PCM, 3, 0));
            Emu.sleep(5000);
            check(source(a) == 2 && !resting(a), "2: three seconds of silence plays round and round");
            shot("2-silence");
        });
        Object[][] fine = {{"16-bit", 16, PCM}, {"24-bit", 24, PCM}, {"32-bit", 32, PCM}, {"float", 32, FLOAT}};
        for (Object[] k : fine) step("3: " + k[0], () -> {
            play(a, wav(new File(out, "TEST " + k[0] + ".wav"), 48000, (Integer) k[1], (Integer) k[2], 4, 0.5));
            Emu.sleep(4000);
            double[] h = heard(a);
            check(source(a) == 2 && Math.abs(h[0] - 0.5) < 0.05 && Math.abs(h[1] - 440) < 15,
                    "3: a " + k[0] + " recording is heard as it is (height " + Math.round(h[0] * 100) + " of 50, " + Math.round(h[1]) + " waves of 440)");
        });
        step("4: a call in the middle", () -> {
            play(a, new File(out, "TEST silence.wav"));
            Emu.sleep(2000);
            AudioManager.OnAudioFocusChangeListener call = c -> { };
            am.requestAudioFocus(call, AudioManager.STREAM_VOICE_CALL, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT);
            Emu.sleep(1500);
            check(until(8000, () -> resting(a)), "4: a call comes: the song waits");
            am.abandonAudioFocus(call);
            Emu.sleep(1500);
            check(!resting(a) && !pausedButton(a), "4: the call ends: it goes on");
            ui(() -> call(a, "setPaused", true));
            am.requestAudioFocus(call, AudioManager.STREAM_VOICE_CALL, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT);
            Emu.sleep(800);
            am.abandonAudioFocus(call);
            Emu.sleep(1500);
            check(resting(a) && pausedButton(a), "4: paused by you, it stays paused after a call");
            ui(() -> call(a, "setPaused", false));
            Emu.sleep(1500);
            check(!resting(a), "4: and Play plays");
            am.requestAudioFocus(call, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN);
            Emu.sleep(1500);
            check(until(8000, () -> resting(a)) && pausedButton(a), "5: another player starts: the song pauses, and the button says so");
            ui(() -> call(a, "setPaused", false));
            Emu.sleep(1500);
            check(!resting(a), "5: Play takes the sound back");
            am.abandonAudioFocus(call);
        });
        step("6: a MIDI file to Studio", () -> {
            File note = midi(new File(out, "TEST one note.mid"));
            play(a, note);
            Emu.sleep(2500);
            check(source(a) == 2, "6: the MIDI file plays");
            sent(note, "6: a MIDI file", 2000);
        });
        step("7: an hour of music", () -> {
            File hour = wav(new File(out, "TEST an hour.wav"), 8000, 16, PCM, 3600, 0.3);
            long t = System.currentTimeMillis();
            play(a, hour);
            check(until(15_000, () -> {
                try {
                    return heard(a)[0] > 0.2;
                } catch (Exception e) {
                    return false;
                }
            }), "7: an hour-long song is playing after " + (System.currentTimeMillis() - t) + " ms");
            sent(hour, "7: an hour-long song", 3_600_000);
            hour.delete();
        });
        ui(() -> { a.finish(); return null; });
        Assert.assertFalse(log.toString(), log.toString().contains("FAIL"));
    }

    /**
     * The song as Send to Studio puts it in a project: {@code ms} long, and something Studio can read. (Without the flight and
     * Studio's screen: twice the cloud emulator's graphics died there. MusicScapeFilmTest walks all of it on a phone.)
     */
    private void sent(File song, String what, long ms) throws Exception {
        ProjectStorage store = new ProjectStorage(app);
        FaditorProject p = com.fadcam.ui.faditor.compositor.lane.StudioLayerOrder.newProject(app, "TEST awkward song");
        Assert.assertTrue(store.save(p));
        try {
            java.lang.reflect.Method m = RoomSend.class.getDeclaredMethod("addSong", Context.class, ProjectStorage.class, FaditorProject.class, RoomSend.Song.class);
            m.setAccessible(true);
            m.invoke(null, app, store, p, new RoomSend.Song(Uri.fromFile(song), "vislab/demo/vislab_demo.m4a", "TEST"));
            AudioClip c = p.getTimeline().getAudioClips().isEmpty() ? null : p.getTimeline().getAudioClips().get(0);
            check(c != null && Math.abs(c.getOutPointMs() - c.getInPointMs() - ms) < 1500,
                    what + " is the project's music, whole (" + (c == null ? "none" : c.getOutPointMs() - c.getInPointMs() + " ms") + ")");
            if (c != null && what.contains("MIDI")) check(starts(c.getSourceUri(), "RIFF"), what + ": as a recording (Studio's player reads no notes)");
            if (c != null) check(decodes(c.getSourceUri()), what + ": and Studio can read it as sound");
        } finally {
            store.delete(p.getId());
        }
    }

    private boolean starts(Uri u, String s) throws Exception {
        try (java.io.InputStream in = app.getContentResolver().openInputStream(u)) {
            for (int i = 0; i < s.length(); i++) if (in.read() != s.charAt(i)) return false;
            return true;
        }
    }

    private boolean decodes(Uri u) {
        android.media.MediaExtractor x = new android.media.MediaExtractor();
        try {
            x.setDataSource(app, u, null);
            for (int i = 0; i < x.getTrackCount(); i++) {
                String mime = x.getTrackFormat(i).getString(android.media.MediaFormat.KEY_MIME);
                if (mime == null || !mime.startsWith("audio/")) continue;
                android.media.MediaCodec.createDecoderByType(mime).release();
                return true;
            }
        } catch (Exception e) {
            log.append("INFO  ").append(e).append('\n');
        } finally {
            x.release();
        }
        return false;
    }
}
