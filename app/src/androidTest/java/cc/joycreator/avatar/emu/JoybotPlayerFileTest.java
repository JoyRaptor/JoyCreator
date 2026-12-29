package cc.joycreator.avatar.emu;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.media.MediaMetadataRetriever;
import android.net.Uri;

import androidx.media3.exoplayer.ExoPlayer;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.SharedPreferencesManager;
import com.fadcam.joyfolder.JoyFs;
import com.fadcam.ui.faditor.ai.AIChatState;
import com.fadcam.ui.faditor.ai.AiService;
import com.fadcam.ui.library.LibraryItem;
import com.fadcam.ui.player.PlayerActivity;
import com.fadcam.ui.player.PlayerHands;
import com.fadcam.ui.player.PlayerSubject;

import org.json.JSONObject;
import org.junit.Assert;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * R-LI3: what is playing gets the name, or goes to the folder, that Joybot was told, and the player goes on with it; a frame
 * and the sound he saves are what is on the screen, edits and all. Each is taken back by name. On a phone the edited part is
 * made for real; an emulator has no FFmpeg, and there he must say so and save nothing.
 */
@RunWith(AndroidJUnit4.class)
public class JoybotPlayerFileTest extends JoybotRoomChecks {
    private static final String FILM = "Recordings/TEST trip.mp4";

    private Boolean muted;

    /** Everything in the folder this test put there goes, and sound is as it was. */
    @org.junit.After
    public void asItWas() throws Exception {
        if (muted != null) SharedPreferencesManager.getInstance(app).setPlaybackMuted(muted);
        folderDone();
        for (JoyFs.Entry e : folder().fs.list("Recordings")) if (e.name.startsWith("TEST ")) folder().fs.delete("Recordings/" + e.name);
        if (folder().fs.stat("TEST trips") != null) folder().fs.delete("TEST trips");
        folder().index.scan(folder().fs);
    }

    private boolean there(String rel) throws Exception {
        folderDone();
        return folder().fs.stat(rel) != null;
    }

    private List<String> beside() throws Exception {
        folderDone();
        List<String> l = new ArrayList<>();
        for (JoyFs.Entry e : folder().fs.list("Recordings")) l.add(e.name);
        Collections.sort(l);
        return l;
    }

    private void undo(String what) {
        AIChatState.liveAsk = "undo that";
        String s = he("player_undo", new JSONObject());
        AIChatState.liveAsk = "";
        Emu.sleep(1500);
        check(s.contains(what), "“undo that” names it: " + what + " (" + s + ")");
    }

    private static LibraryItem item(PlayerActivity p) throws Exception { return ui(() -> (LibraryItem) get(p, "item")); }

    private static ExoPlayer player(PlayerActivity p) throws Exception { return (ExoPlayer) get(p, "player"); }

    /** The one new file beside the film, or null. */
    private String fresh(List<String> was) throws Exception {
        List<String> now = beside();
        now.removeAll(was);
        return now.size() == 1 ? now.get(0) : null;
    }

    private void taken(List<String> was, String what) {
        undo(what);
        check(until(15_000, () -> {
            try {
                return beside().equals(was);
            } catch (Exception e) {
                return false;
            }
        }), "and it is gone from beside the film");
    }

    @SuppressWarnings("unchecked")
    private LibraryItem inLibrary(String rel) throws Exception {
        java.lang.reflect.Method m = Class.forName("com.fadcam.ui.faditor.ai.actions.LibraryActions").getDeclaredMethod("readLibrary", Context.class);
        m.setAccessible(true);
        for (LibraryItem x : (List<LibraryItem>) m.invoke(null, app)) if (rel.equals(x.folderPath)) return x;
        return null;
    }

    private JSONObject a(Object... pairs) throws Exception {
        JSONObject o = new JSONObject();
        for (int i = 0; i < pairs.length; i += 2) o.put((String) pairs[i], pairs[i + 1]);
        return o;
    }

    @Test
    public void theFileAndWhatIsSeen() throws Exception {
        out = Emu.dir("joybot-player-file");
        half();
        AiService.standIn("");
        muted = SharedPreferencesManager.getInstance(app).isPlaybackMuted();
        SharedPreferencesManager.getInstance(app).setPlaybackMuted(true);
        AvatarSendToStudioTest.chooseFolder(app, out, new StringBuilder());
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        try (InputStream in = Emu.ins().getContext().getAssets().open("ffmpegplan/film.mp4")) {
            byte[] b = new byte[8192];
            for (int n; (n = in.read(b)) > 0; ) o.write(b, 0, n);
        }
        folder().writeAtomic(FILM, o.toByteArray());
        folder().writeAtomic("TEST trips/TEST list.txt", "sun cream".getBytes("UTF-8"));   // (the Move sheet lists the folders that hold something)
        folderDone();
        folder().index.scan(folder().fs);
        folderDone();
        LibraryItem it = inLibrary(FILM);
        check(it != null, "the Library has the film");
        PlayerSubject.hand(it);
        PlayerActivity p = open(PlayerActivity.class, new android.content.Intent().setData(Uri.parse(it.uri)));
        check(until(30_000, () -> {
            try {
                return ui(() -> player(p).getDuration() > 0);
            } catch (Exception e) {
                return false;
            }
        }), "the film is open");
        he("player_play", a("do", "pause"));
        for (int i = 0; i < 20 && PlayerHands.newest() != null; i++) {
            AIChatState.liveAsk = "undo that";
            he("player_undo", a());
        }

        step("a new name", () -> {
            String r = he("player_rename", a("name", "TEST the beach"));
            check(there("Recordings/TEST the beach.mp4") && !there(FILM), "it has the name he was told (" + r + ")");
            check("Recordings/TEST the beach.mp4".equals(item(p).folderPath), "and the player has the file under it (" + item(p).folderPath + ")");
            Emu.sleep(2000);
            check(ui(() -> player(p).getPlayerError()) == null && ui(() -> player(p).getDuration()) > 0, "it still plays");
            undo("new name");
            check(there(FILM) && !there("Recordings/TEST the beach.mp4") && FILM.equals(item(p).folderPath), "its old name is back, in the player too (" + item(p).folderPath + ")");
        });
        step("another folder", () -> {
            String r = he("player_move", a("folder", "test trips"));
            check(there("TEST trips/TEST trip.mp4") && !there(FILM) && "TEST trips/TEST trip.mp4".equals(item(p).folderPath), "it is in the folder he was told (" + r + ")");
            r = he("player_move", a("folder", "test trips"));
            check(r.contains("already"), "asked again, he says it is there (" + r + ")");
            undo("move");
            check(there(FILM) && !there("TEST trips/TEST trip.mp4") && FILM.equals(item(p).folderPath), "and back where it was");
            r = he("player_move", a("folder", "nowhere at all"));
            check(r.startsWith("Error") && r.contains("TEST trips") && there(FILM), "a folder there isn't: he says which there are (" + r + ")");
        });
        step("a frame of the original", () -> {
            List<String> was = beside();
            String r = he("player_save_frame", a());
            check(fresh(was) != null, "a picture beside it (" + r + ")");
            taken(was, "saved frame");
        });
        // An emulator can't run the phone's FFmpeg at all (SIGILL in its ARM translator, 12-25): the edited copies are proven on a phone.
        if (!cc.joycreator.ScreenSize.emulator()) step("a frame and the sound with the edits", () -> {
            String r = he("player_edit_crop_square", a());
            check(until(60_000, () -> {
                try {
                    return ui(() -> PlayerHands.open().edited());
                } catch (Exception e) {
                    return false;
                }
            }), "cropped (" + r + ")");
            r = he("player_edit_look_bw", a());
            Emu.sleep(3000);
            List<String> was = beside();
            r = he("player_save_frame", a());
            String f = fresh(was);
            if (f == null && r.contains("can't run the video tools")) {
                check(beside().equals(was), "no FFmpeg on this device: he says so and saves nothing (" + r + ")");
            } else {
                check(f != null, "a picture beside it (" + r + ")");
                Bitmap b;
                try (InputStream in = folder().fs.open("Recordings/" + f)) { b = BitmapFactory.decodeStream(in); }
                int off = 0;
                for (int i = 1; i < 20; i++) {
                    int c = b.getPixel(b.getWidth() * i / 20, b.getHeight() * i / 20);
                    off = Math.max(off, Math.max(Math.abs(Color.red(c) - Color.green(c)), Math.abs(Color.green(c) - Color.blue(c))));
                }
                check(b.getWidth() == b.getHeight() && off <= 4, "square and in black and white, as on the screen (" + b.getWidth() + "x" + b.getHeight() + ", colour " + off + ")");
                taken(was, "saved frame");
                long whole = ui(() -> PlayerHands.open().durationMs());
                r = he("player_edit_cut_after", a("at", whole / 2000.0));
                Emu.sleep(4000);
                long seen = ui(() -> PlayerHands.open().durationMs());
                check(seen < whole - 300, "cut shorter (" + whole + " to " + seen + " ms; " + r + ")");
                r = he("player_save_sound", a());
                f = fresh(was);
                check(f != null, "its sound beside it (" + r + ")");
                File t = new File(out, "TEST-sound.m4a");
                try (InputStream in = folder().fs.open("Recordings/" + f)) { java.nio.file.Files.copy(in, t.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING); }
                MediaMetadataRetriever m = new MediaMetadataRetriever();
                m.setDataSource(t.getAbsolutePath());
                long ms = Long.parseLong(m.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION));
                m.release();
                check(Math.abs(ms - seen) < 300, "as long as what plays (" + ms + " of " + seen + " ms)");
                taken(was, "saved sound");
            }
            shot("edited");
            File[] left = new File(app.getCacheDir(), "keep").listFiles((d, n) -> n.startsWith("whole-"));
            check(left == null || left.length == 0, "nothing is left behind in the cache");
        });
        android.util.Log.i(Emu.TAG, fails == 0 ? "all checks passed" : fails + " checks failed");
        Assert.assertEquals(log.toString(), 0, fails);
    }
}
