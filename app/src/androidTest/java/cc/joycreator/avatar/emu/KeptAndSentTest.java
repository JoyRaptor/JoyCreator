package cc.joycreator.avatar.emu;

import static org.junit.Assert.assertEquals;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.net.Uri;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.project.ProjectStorage;
import com.fadcam.ui.faditor.sprite.SpriteSheet;
import com.fadcam.ui.faditor.sprite.SpriteSheetEditorActivity;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

import cc.joycreator.avatar.AvatarRoomActivity;
import cc.joycreator.avatar.file.CharacterDoc;
import cc.joycreator.avatar.file.CharacterSend;

/**
 * What is kept and what is sent (12-25): a sprite sheet's Undo after Joybot changed the sheet and it was closed, or renamed while it
 * was closed (P061); a character file from a newer app, one of which only part arrived, and sending one from a full phone (P054).
 * (It fills the phone: only ever run on an emulator.)
 */
@RunWith(AndroidJUnit4.class)
public class KeptAndSentTest extends ImpatientChecks {
    private static final int REQ_OPEN = 41;                  // (AvatarRoomActivity's own number for the file picker)
    private final List<File> fillers = new ArrayList<>();

    @Test
    public void keptAndSent() throws Exception {
        out = Emu.dir("kept-and-sent");
        Emu.turn();
        AvatarSendToStudioTest.chooseFolder(app, out, log);
        try {
            step("Undo of a sheet, closed and opened again", this::undoKept);
            step("a character file that does not open", this::notOpened);
            if (emulator()) step("sending a character from a full phone", this::sendFull);
        } finally {
            for (File f : fillers) f.delete();
            clean();
        }
        assertEquals("kept and sent:\n" + log, 0, fails);
    }

    // ── P061 ──

    private static int steps(SpriteSheetEditorActivity a) throws Exception { return ((Collection<?>) get(a, "undoStack")).size(); }

    private static SpriteSheet sheet(SpriteSheetEditorActivity a) throws Exception { return (SpriteSheet) get(a, "sheet"); }

    private SpriteSheetEditorActivity open(String project, String sheet) {
        app.startActivity(new Intent(app, SpriteSheetEditorActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .putExtra(SpriteSheetEditorActivity.EXTRA_PROJECT_ID, project).putExtra(SpriteSheetEditorActivity.EXTRA_SHEET_ID, sheet));
        SpriteSheetEditorActivity a = Emu.resumed(SpriteSheetEditorActivity.class, 30_000);
        Emu.sleep(2500);
        return a;
    }

    /** Closed as Home and a swipe away close it: only what the room keeps by itself. */
    private static void close(Activity a) throws Exception {
        ui(() -> { a.finish(); return null; });
        Emu.sleep(2000);
    }

    private static void speed(SpriteSheetEditorActivity a, float fps) throws Exception {
        ui(() -> { sheet(a).setFps(fps); call(a, "noteChange"); call(a, "markDirtyQuiet"); return null; });
        Emu.sleep(1800);                                     // (each one a step of its own)
    }

    private void undoKept() throws Throwable {
        ProjectStorage store = new ProjectStorage(app);
        FaditorProject p = new FaditorProject("TEST kept undo (agent)");
        File assets = new File(store.projectDir(p.getId()), "assets");
        assets.mkdirs();
        File pic = new File(assets, "kept.png");
        Bitmap b = Bitmap.createBitmap(384, 192, Bitmap.Config.ARGB_8888);
        b.eraseColor(Color.RED);
        try (FileOutputStream o = new FileOutputStream(pic)) { b.compress(Bitmap.CompressFormat.PNG, 100, o); }
        SpriteSheet s = SpriteSheet.create("TEST kept", Uri.fromFile(pic).toString());
        s.setGrid(4, 2);
        s.setFps(12);
        p.getSpriteSheets().add(s);
        if (!store.save(p)) throw new IllegalStateException("the TEST project could not be saved");
        try {
            SpriteSheetEditorActivity a = open(p.getId(), s.getId());
            speed(a, 6);
            speed(a, 8);
            int mine = steps(a);
            check(mine == 2, "two steps by hand (" + mine + ")");
            close(a);
            a = open(p.getId(), s.getId());
            check(steps(a) == mine, "closed and opened again: Undo is still there (" + steps(a) + ")");

            // Joybot changes the open sheet, and it is closed with nothing else done to it
            FaditorProject his = store.load(p.getId());
            his.spriteSheetById(s.getId()).setFps(24);
            String json = store.toJson(his);
            SpriteSheetEditorActivity on = a;
            check(Boolean.TRUE.equals(ui(() -> call(on, "adoptFromJoybot", json, "TEST speed", "r1"))) && sheet(a).getFps() == 24f, "Joybot's change is on the sheet");
            close(a);
            a = open(p.getId(), s.getId());
            check(steps(a) == mine + 1, "Joybot changed it, closed, opened again: your steps and his are there (" + steps(a) + " of " + (mine + 1) + ")");
            shot("1-after-joybot");
            SpriteSheetEditorActivity now = a;
            ui(() -> { while (steps(now) > 0) call(now, "undo"); return null; });
            check(sheet(a).getFps() == 12f, "Undo to the first one: the speed it began with (" + sheet(a).getFps() + ")");
            ui(() -> { while (!((Collection<?>) get(now, "redoStack")).isEmpty()) call(now, "redo"); return null; });
            close(a);

            // renamed somewhere else while it was closed
            FaditorProject away = store.load(p.getId());
            check(away.spriteSheetById(s.getId()).getFps() == 24f, "Redo to the last one is what is saved");
            away.spriteSheetById(s.getId()).setName("TEST renamed");
            store.save(away);
            a = open(p.getId(), s.getId());
            check(steps(a) == mine + 1, "renamed while it was closed: Undo is still there (" + steps(a) + ")");
            SpriteSheetEditorActivity again = a;
            ui(() -> { if (steps(again) > 0) call(again, "undo"); return null; });
            check("TEST renamed".equals(sheet(a).getName()), "and an Undo leaves the new name (" + sheet(a).getName() + ")");
            close(a);
        } finally {
            store.delete(p.getId());
        }
    }

    // ── P054 ──

    /** The picker answered with a file holding {@code text}: {@code words} are said, or (null) it opens. */
    private void opens(AvatarRoomActivity a, String text, String words, String what, String picture) throws Exception {
        File f = new File(Emu.dir("kept-and-sent-in"), "TEST sent.character.json");
        try (FileOutputStream o = new FileOutputStream(f)) { o.write(text.getBytes("UTF-8")); }
        Object before = get(a, "character");
        ui(() -> call(a, "onActivityResult", REQ_OPEN, Activity.RESULT_OK, new Intent().setData(Uri.fromFile(f))));
        if (words == null) {
            check(until(30_000, () -> { try { return get(a, "character") != before; } catch (Exception e) { return false; } }), what);
            return;
        }
        check(OddArtFullPhoneTest.told(a, words, 20_000), what);
        shot(picture);
        check(get(a, "character") == before, "and the one on the stage stays");
        Emu.sleep(5000);                                     // (the banner goes)
    }

    private void notOpened() throws Throwable {
        AvatarRoomActivity[] r = {null};
        try (ActivityScenario<AvatarRoomActivity> sc = ActivityScenario.launch(AvatarRoomActivity.class)) {
            sc.onActivity(x -> r[0] = x);
            AvatarRoomActivity a = r[0];
            Emu.sleep(3500);
            String whole = character(fresh("TEST sent")).json.toString().replace("\\/", "/");
            opens(a, whole.replace("joycreator.character/2", "joycreator.character/3"), "That character was made with a newer Joy Creator", "made with a newer app: said", "2-newer");
            opens(a, whole.substring(0, whole.length() / 2), "Only part of that character file arrived", "half a file: said", "3-half");
            opens(a, "a letter", "That file is not a character", "no character at all: said as before", "4-letter");
            opens(a, whole, null, "the whole file opens", null);
        }
    }

    private void sendFull() throws Throwable {
        AvatarRoomActivity[] r = {null};
        File dir = new File(app.getCacheDir(), "avatar-share");
        try (ActivityScenario<AvatarRoomActivity> sc = ActivityScenario.launch(AvatarRoomActivity.class)) {
            sc.onActivity(x -> r[0] = x);
            AvatarRoomActivity a = r[0];
            Emu.sleep(3500);
            CharacterDoc d = character(fresh("TEST full send"));
            byte[] noise = new byte[9 << 20];                // (more than the room that is left)
            new java.util.Random(5).nextBytes(noise);
            d.json.getJSONObject("pictures").put("iTESTnoise", "data:image/png;base64," + android.util.Base64.encodeToString(noise, android.util.Base64.NO_WRAP));
            dir.mkdirs();
            File longAgo = new File(dir, "TEST long ago.character.json");
            try (FileOutputStream o = new FileOutputStream(longAgo)) { o.write(1); }
            longAgo.setLastModified(System.currentTimeMillis() - 48L * 3600 * 1000);
            try {
                OddArtFullPhoneTest.fill(app, fillers);
                ui(() -> { CharacterSend.send(a, () -> d.json, null, "TEST full.character.json"); return null; });
                check(OddArtFullPhoneTest.told(a, "Your phone is full, so the character could not be packed", 60_000), "a full phone is said, not only that it did not work");
                shot("5-full");
                String[] left = dir.list();
                check(left == null || left.length == 0, "no half file is left, nor the copy sent days ago (" + java.util.Arrays.toString(left) + ")");
            } finally {
                for (File f : fillers) f.delete();
                fillers.clear();
            }
        }
    }
}
