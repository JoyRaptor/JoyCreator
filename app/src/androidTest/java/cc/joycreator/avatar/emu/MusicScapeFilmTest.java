package cc.joycreator.avatar.emu;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.media.AudioManager;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.net.Uri;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.joyfolder.FolderIndex;
import com.fadcam.joyfolder.JoyFolder;
import com.fadcam.joyfolder.android.JoyFolderHome;
import com.fadcam.ui.faditor.FaditorEditorActivity;
import com.fadcam.ui.faditor.project.ProjectStorage;
import com.fadcam.vislab.room.VisLabActivity;

import org.junit.Assert;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.DataOutputStream;
import java.io.File;
import java.io.FileOutputStream;

/**
 * A song in MusicScape, sent to Studio, exported and played (12-23): the whole way through the real screens, on a phone (the
 * cloud emulator's video encoder gives up on it). The song is ten seconds of quiet with short loud notes at uneven times, so
 * the film can be measured: the picture must jump where the notes are. The film is left in files/avatar-emu/music-film for
 * that. The phone is silent throughout.
 *
 * <p>On the emulator it runs at half the screen size, with the look at rest while Joybot asks: at full size, drawn in software,
 * the room never answered (12-31). So a pass there says nothing of the full size: that is a phone's to prove, and was on the
 * Note 9 (tasks/jobs/TEXT-1_textlab.md, queue entry 1381: ten seconds, 300 pictures).
 */
@RunWith(AndroidJUnit4.class)
public class MusicScapeFilmTest extends EdgeChecks {
    /** When the notes start, in ms. */
    static final int[] NOTES = {1000, 2300, 3100, 4700, 5600, 7200, 8100};

    /** 16-bit mono at 44100: a faint hum, and at each note 150 ms of loud low and high tones. */
    static void song(File f, int seconds, int[] notes) throws Exception {
        int rate = 44100, n = rate * seconds;
        try (DataOutputStream o = new DataOutputStream(new java.io.BufferedOutputStream(new FileOutputStream(f)))) {
            o.writeBytes("RIFF");
            le(o, 36 + n * 2, 4);
            o.writeBytes("WAVEfmt ");
            le(o, 16, 4); le(o, 1, 2); le(o, 1, 2); le(o, rate, 4); le(o, rate * 2, 4); le(o, 2, 2); le(o, 16, 2);
            o.writeBytes("data");
            le(o, n * 2, 4);
            for (int i = 0; i < n; i++) {
                double t = i / (double) rate, v = 0;
                for (int k : notes) {
                    double at = t - k / 1000.0;
                    if (at >= 0 && at < 0.15) v = 0.3 * (Math.sin(2 * Math.PI * 70 * t) + Math.sin(2 * Math.PI * 440 * t) + Math.sin(2 * Math.PI * 3000 * t));
                }
                le(o, (int) (v * 32000), 2);
            }
        }
    }

    private static void le(DataOutputStream o, int v, int bytes) throws Exception {
        for (int i = 0; i < bytes; i++) o.write(v >> (8 * i));
    }

    @Test
    public void aFilmFromMusicScape() throws Exception {
        out = Emu.dir("music-film");
        AvatarSendToStudioTest.chooseFolder(app, out, log);
        half();                        // (at full size the room, drawn in software, held the app for 530 s on 12-31, and the question never came)
        AudioManager am = (AudioManager) app.getSystemService(Context.AUDIO_SERVICE);
        am.setStreamVolume(AudioManager.STREAM_MUSIC, 0, 0);
        check(am.getStreamVolume(AudioManager.STREAM_MUSIC) == 0, "0: the phone is silent");
        long from = System.currentTimeMillis();
        String[] made = new String[1];

        step("film", () -> {
            File song = new File(out, "TEST ten notes.wav");
            song(song, 10, NOTES);
            VisLabActivity a = open(VisLabActivity.class, new Intent());
            Emu.sleep(2500);
            ui(() -> call(a, "useSource", 2, Uri.fromFile(song)));
            Emu.sleep(5000);
            shot("1-room");
            if (emulator()) RoomPicks.still(a);
            ui(() -> { a.useInStudio(); return null; });
            check(Emu.find("=New project", 90_000) != null, "1: Joybot asks which project");
            Emu.sleep(2500);
            for (int i = 0; i < 4 && !(front() instanceof FaditorEditorActivity); i++) {
                if (Emu.find("=New project", 1000) != null) Emu.tapText("=New project", 3000);
                until(12_000, () -> front() instanceof FaditorEditorActivity);
            }
            check(front() instanceof FaditorEditorActivity, "2: Studio opens with it");
            FaditorEditorActivity s = (FaditorEditorActivity) front();
            Emu.sleep(6000);
            shot("2-studio");
            made[0] = newest(from);
            ui(() -> { call(s, "showExportConfirmation"); return null; });
            Emu.sleep(2500);
            shot("3-export");
            Emu.clickText("=Export now", 10_000);
            long t = System.currentTimeMillis();
            until(420_000, () -> Emu.find("=Show in Library", 300) != null || Emu.find("=Export failed", 300) != null);
            log.append("INFO  export took ").append((System.currentTimeMillis() - t) / 1000).append(" s\n");
            shot("4-done");
            check(Emu.find("=Export failed", 500) == null, "3: the export does not fail");
            File film = film(from);
            check(film != null && film.length() > 20_000, "4: the film is in the folder (" + (film == null ? 0 : film.length()) + " bytes)");
            if (film == null) return;
            long[] us = lengths(film);
            check(Math.abs(us[0] - 10_000_000) < 250_000 && Math.abs(us[1] - 10_000_000) < 250_000,
                    "5: picture and sound are each the song's ten seconds (" + us[0] / 1000 + " and " + us[1] / 1000 + " ms)");
            Emu.clickText("=Watch", 10_000);
            Emu.sleep(2500);
            for (int i = 0; i < 6; i++) {
                shot("5-play-" + i);
                Emu.sleep(500);
            }
            back();
            Emu.sleep(1500);
        });
        if (made[0] != null) new ProjectStorage(app).delete(made[0]);
        Assert.assertFalse(log.toString(), log.toString().contains("FAIL"));
    }

    private static Activity front() { return Emu.resumed(); }

    /** The project the room made, so it can go again. */
    private String newest(long from) {
        for (ProjectStorage.ProjectSummary p : new ProjectStorage(app).listProjects()) if (p.createdAt >= from) return p.id;
        return null;
    }

    /** The film the export left in the folder, copied beside the pictures. */
    private File film(long from) throws Exception {
        String[] best = new String[1];
        until(30_000, () -> {
            JoyFolder jf = JoyFolderHome.open(app);
            long at = from;
            if (jf != null) for (FolderIndex.Item it : jf.index.items()) if (it.path.endsWith(".mp4") && it.modified >= at) {
                at = it.modified;
                best[0] = it.path;
            }
            return best[0] != null;
        });
        if (best[0] == null) return null;
        File f = new File(out, "film.mp4");
        try (FileOutputStream o = new FileOutputStream(f)) {
            o.write(JoyFolderHome.open(app).readAll(best[0]));
        }
        log.append("INFO  ").append(best[0]).append('\n');
        return f;
    }

    /** How long the picture and the sound are, in microseconds: the time of the last sample of each. */
    private static long[] lengths(File f) throws Exception {
        long[] out = new long[2];
        for (int kind = 0; kind < 2; kind++) {
            MediaExtractor x = new MediaExtractor();
            x.setDataSource(f.getPath());
            for (int i = 0; i < x.getTrackCount(); i++) {
                if (!x.getTrackFormat(i).getString(MediaFormat.KEY_MIME).startsWith(kind == 0 ? "video/" : "audio/")) continue;
                x.selectTrack(i);
                do out[kind] = Math.max(out[kind], x.getSampleTime()); while (x.advance());
            }
            x.release();
        }
        return out;
    }
}
