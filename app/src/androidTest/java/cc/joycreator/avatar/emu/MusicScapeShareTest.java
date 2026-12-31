package cc.joycreator.avatar.emu;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.media.AudioManager;
import android.media.MediaMetadataRetriever;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.joyfolder.FolderIndex;
import com.fadcam.joyfolder.JoyFolder;
import com.fadcam.joyfolder.android.JoyFolderHome;
import com.fadcam.vislab.room.VisLabActivity;

import org.json.JSONObject;
import org.junit.Assert;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;

import cc.joycreator.textlab.LookExport;

/**
 * MusicScape's "Share a video" through its real card, on a phone (the cloud emulator's encoder gives up on these films):
 * wide, tall and square, fifteen seconds of the demo song each; the picture fills every shape. And TitleScreen's Dark Steel
 * as a wide video. Both wide ones are the lobby boxes' loops (tools/lobby-demos/make_clip.py). The phone is silent throughout.
 */
// ("MusicScape" in this class's name is what has the cloud run wait for a slow picture: avatar-emulator.yml marks such a class as being debugged.)
@RunWith(AndroidJUnit4.class)
public class MusicScapeShareTest extends EdgeChecks {

    @Test
    public void share() throws Exception {
        out = Emu.dir("music-share");
        AvatarSendToStudioTest.chooseFolder(app, out, log);
        AudioManager am = (AudioManager) app.getSystemService(Context.AUDIO_SERVICE);
        am.setStreamVolume(AudioManager.STREAM_MUSIC, 0, 0);
        check(am.getStreamVolume(AudioManager.STREAM_MUSIC) == 0, "0: the phone is silent");

        step("title loop", () -> {
            String json;
            try (java.io.InputStream in = app.getAssets().open("textlab/looks/dark-steel.text.json")) {
                java.io.ByteArrayOutputStream b = new java.io.ByteArrayOutputStream();
                byte[] buf = new byte[8192];
                for (int n; (n = in.read(buf)) > 0; ) b.write(buf, 0, n);
                json = b.toString("UTF-8");
            }
            File f = new File(out, "titan.png");
            String[] back = {null};
            JSONObject look = new JSONObject(json);
            Emu.ins().runOnMainSync(() -> LookExport.heroClip(app, look, "TITAN", 1280, 720, 9.5, f, where -> back[0] = where == null ? "" : where));
            check(until(300_000, () -> back[0] != null) && new File(back[0]).length() > 50_000, "title: Dark Steel as a video (" + back[0] + ")");
        });

        String[] shapes = {"Wide", "Tall", "Square"};
        int[][] want = {{16, 9}, {9, 16}, {1, 1}};
        for (int k = 0; k < 3; k++) {
            final int at = k;
            step(shapes[k], () -> {
                long from = System.currentTimeMillis();
                VisLabActivity a = open(VisLabActivity.class, new Intent());
                Emu.sleep(4000);
                if (at == 0) shot("room");
                Emu.clickText("=Share a video", 10_000);
                Emu.sleep(1500);
                Emu.clickText("=" + shapes[at], 10_000);
                Emu.sleep(700);
                Emu.clickText("=15 s", 10_000);
                Emu.sleep(700);
                if (at == 2) Emu.clickText("Now, ", 10_000);   // a piece from the middle of the song
                Emu.sleep(700);
                shot(shapes[at] + "-card");
                Emu.clickText("=Make the video", 10_000);
                Emu.sleep(5000);
                shot(shapes[at] + "-making");
                boolean[] ready = {false};
                until(300_000, () -> {
                    ready[0] = Emu.find("=Your video is ready", 500) != null;
                    return ready[0] || Emu.find("=The video wasn't made", 300) != null;
                });
                log.append("INFO  ").append(shapes[at]).append(" took ").append((System.currentTimeMillis() - from) / 1000).append(" s\n");
                check(ready[0], shapes[at] + ": your video is ready");
                Emu.sleep(700);
                shot(shapes[at] + "-ready");
                if (!ready[0]) {
                    android.content.SharedPreferences p = app.getSharedPreferences("faditor_export", Context.MODE_MULTI_PROCESS);
                    log.append("INFO  why: ").append(p.getString("last_export_error_class", "")).append(' ').append(p.getString("last_export_error", "")).append('\n');
                    return;
                }
                check(Emu.find("=Share", 8000) != null && Emu.find("=Watch", 8000) != null, shapes[at] + ": Share and Watch are on the notice");
                String[] name = new String[1];
                File film = film(from, shapes[at], name);
                check(film != null, shapes[at] + ": the film is in the folder (" + name[0] + ")");
                if (film == null) return;
                MediaMetadataRetriever r = new MediaMetadataRetriever();
                r.setDataSource(film.getPath());
                int ms = Integer.parseInt(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION));
                check(Math.abs(ms - 15_000) < 400, shapes[at] + ": fifteen seconds (" + ms + " ms)");
                Bitmap b = r.getFrameAtTime(8_000_000, MediaMetadataRetriever.OPTION_CLOSEST);
                r.release();
                Emu.save(b, new File(out, shapes[at] + "-frame.png"));
                check(b.getWidth() * want[at][1] / want[at][0] - b.getHeight() < 4 && b.getWidth() * want[at][1] / want[at][0] - b.getHeight() > -4,
                        shapes[at] + ": the shape is right (" + b.getWidth() + "x" + b.getHeight() + ")");
                check(Math.min(b.getWidth(), b.getHeight()) >= 1080, shapes[at] + ": full size");
                // the ground reaches both edges of the picture (it faded to black before them, 12-23)
                long edge = 0, in = 0;
                int y = b.getHeight() * 3 / 5, n = Math.max(1, b.getWidth() / 100);
                for (int x = 0; x < n; x++) {
                    edge += light(b.getPixel(x, y)) + light(b.getPixel(b.getWidth() - 1 - x, y));
                    in += light(b.getPixel(b.getWidth() / 10 + x, y)) + light(b.getPixel(b.getWidth() * 9 / 10 - x, y));
                }
                check(edge * 3 > in, shapes[at] + ": the look reaches the edges (" + edge / n / 2 + " beside " + in / n / 2 + ")");
                check(a.getWindow() != null && Emu.find("=Share a video", 5000) != null, shapes[at] + ": back in the room");
                ui(() -> { a.finish(); return null; });
                Emu.sleep(2500);
            });
        }
        Assert.assertEquals(log.toString(), 0, fails);
    }

    private static int light(int c) {
        return Math.max(Color.red(c), Math.max(Color.green(c), Color.blue(c)));
    }

    /** The newest film of the folder since {@code from}, copied beside the pictures. */
    private File film(long from, String as, String[] name) throws Exception {
        until(30_000, () -> {
            JoyFolder jf = JoyFolderHome.open(app);
            long at = from;
            if (jf != null) for (FolderIndex.Item it : jf.index.items()) if (it.path.endsWith(".mp4") && it.modified >= at) {
                at = it.modified;
                name[0] = it.path;
            }
            return name[0] != null;
        });
        if (name[0] == null) return null;
        File f = new File(out, as + ".mp4");
        try (FileOutputStream o = new FileOutputStream(f)) {
            o.write(JoyFolderHome.open(app).readAll(name[0]));
        }
        String file = name[0].substring(name[0].lastIndexOf('/') + 1);
        check(Emu.trashExported(app, file), as + ": the test film goes to the Trash again");
        return f;
    }
}
