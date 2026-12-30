package cc.joycreator.avatar.emu;

import static org.junit.Assert.assertEquals;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.net.Uri;
import android.system.Os;
import android.widget.EditText;

import androidx.exifinterface.media.ExifInterface;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.joyfolder.JoyFolder;
import com.fadcam.joyfolder.JoyFs;
import com.fadcam.joyfolder.Placement;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.project.ProjectStorage;
import com.fadcam.ui.faditor.sprite.SequencePacker;
import com.fadcam.ui.faditor.sprite.SpriteSheet;
import com.fadcam.ui.faditor.sprite.SpriteSheetEditorActivity;
import com.fadcam.ui.faditor.sprite.SpriteSheetRenderer;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.io.RandomAccessFile;
import java.util.ArrayList;
import java.util.List;

import cc.joycreator.avatar.AvatarRoomActivity;
import cc.joycreator.avatar.file.CharacterDoc;
import cc.joycreator.avatar.file.CharacterStore;
import cc.joycreator.avatar.ui.RoomEdit;

/**
 * Sprite Lab given pictures as people have them (12-24): a photographed sheet lying on its side, photographs as frames, one dot, a strip
 * far wider than the phone draws, an empty page, a file that is no picture. Then both rooms on a phone that is full, and a character
 * whose save was cut off half way. (It fills the phone: only ever run on an emulator.)
 */
@RunWith(AndroidJUnit4.class)
public class OddArtFullPhoneTest extends ImpatientChecks {
    private File in;
    private final List<File> fillers = new ArrayList<>();

    @Test
    public void oddArtAndAFullPhone() throws Exception {
        out = Emu.dir("oddsprites");
        in = Emu.dir("oddsprites-in");
        Emu.turn();
        AvatarSendToStudioTest.chooseFolder(app, out, log);
        try {
            step("a photographed sheet", this::photographed);
            step("photographs as frames", this::frames);
            step("one dot", () -> small("dot.png", 1, 1, Color.RED));
            step("a strip of 12000 x 60", () -> small("strip.png", 12000, 60, Color.BLUE));
            step("an empty page", () -> small("empty.png", 700, 500, 0));
            step("no picture at all", this::junk);
            step("Sprite Lab cannot save", this::spriteLabFull);
            step("a save cut off half way", this::cutOff);
            if (emulator()) step("Avatar on a full phone", this::avatarFull);
            if (emulator()) step("a talking take and pins on a full phone, left and come back to", this::workFull);
        } finally {
            roomAgain();
            clean();
        }
        assertEquals("odd art:\n" + log, 0, fails);
    }

    private File file(String name, Bitmap b, Bitmap.CompressFormat f, int turn) throws Exception {
        File at = new File(in, "TEST " + name);
        try (FileOutputStream o = new FileOutputStream(at)) { b.compress(f, 95, o); }
        b.recycle();
        if (turn != 0) {
            ExifInterface e = new ExifInterface(at.getPath());
            e.setAttribute(ExifInterface.TAG_ORIENTATION, String.valueOf(turn));
            e.saveAttributes();
        }
        return at;
    }

    private static SpriteSheet sheet(SpriteSheetEditorActivity a) throws Exception { return (SpriteSheet) get(a, "sheet"); }

    private void done(SpriteSheetEditorActivity a) throws Exception {
        String id = ((FaditorProject) get(a, "project")).getId();
        ui(() -> { a.finish(); return null; });
        Emu.sleep(1500);
        new ProjectStorage(app).delete(id);
    }

    /** Four across and two down, once the photograph is held as it was taken; the cells' colours tell which is which. */
    private void photographed() throws Throwable {
        Bitmap b = Bitmap.createBitmap(400, 800, Bitmap.Config.ARGB_8888);        // as the sensor lies: two across, four down
        Canvas c = new Canvas(b);
        c.drawColor(BLUE);
        Paint p = new Paint();
        p.setColor(Color.RED);
        c.drawRect(0, 600, 200, 800, p);                                         // (turned a quarter to the right, bottom left comes to the top left)
        SpriteSheetEditorActivity a = SpriteLabEdgeTest.newOne(app, file("photographed.4x2.sprite.jpg", b, Bitmap.CompressFormat.JPEG, ExifInterface.ORIENTATION_ROTATE_90));
        shot("1-photographed");
        SpriteSheetRenderer r = (SpriteSheetRenderer) get(a, "renderer");
        check(r.sourceWidth() == 800 && r.sourceHeight() == 400, "a photographed sheet comes in the right way up (" + r.sourceWidth() + " x " + r.sourceHeight() + ")");
        int first = r.getBitmap().getPixel(r.getBitmap().getWidth() / 16, r.getBitmap().getHeight() / 8);
        check(Color.red(first) > 180 && Color.blue(first) < 90, "its first cell is the first one");
        done(a);
    }

    private void frames() throws Throwable {
        List<String> uris = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            Bitmap b = Bitmap.createBitmap(400, 300, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(b);
            c.drawColor(BLUE);
            Paint p = new Paint();
            p.setColor(Color.RED);
            c.drawRect(0, 0, 200, 300, p);                                       // (red left; held upright, red on top)
            uris.add(Uri.fromFile(file("frame " + i + ".jpg", b, Bitmap.CompressFormat.JPEG, ExifInterface.ORIENTATION_ROTATE_90)).toString());
        }
        SpriteSheet s = SpriteSheet.create("TEST frames", "");
        s.setSequenceFrames(uris);
        SpriteSheetRenderer r = SpriteSheetRenderer.load(app, s);
        Bitmap f = r.getBitmap();
        check(f.getWidth() == 300 && f.getHeight() == 400 && Color.red(f.getPixel(150, 60)) > 180, "photographs as frames play the right way up (" + f.getWidth() + " x " + f.getHeight() + ")");
        SpriteSheet packed = SequencePacker.pack(app, s, in);
        Bitmap one = packed == null ? null : android.graphics.BitmapFactory.decodeFile(Uri.parse(packed.getSheetUri()).getPath());
        check(one != null && one.getWidth() == 600 && one.getHeight() == 800 && Color.red(one.getPixel(150, 60)) > 180 && Color.blue(one.getPixel(150, 340)) > 180,
                "and stay so as one sheet (" + (one == null ? "none" : one.getWidth() + " x " + one.getHeight()) + ")");
    }

    private void small(String name, int w, int h, int colour) throws Throwable {
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        b.eraseColor(colour);
        SpriteSheetEditorActivity a = SpriteLabEdgeTest.newOne(app, file(name, b, Bitmap.CompressFormat.PNG, 0));
        shot("2-" + name.replace(".png", ""));
        check(Emu.resumed() == a && get(a, "renderer") != null, name + ": Sprite Lab opens it (" + sheet(a).getCols() + " x " + sheet(a).getRows() + ")");
        ui(() -> { call(a, "showSection", "out"); return null; });
        Emu.sleep(700);
        ui(() -> { call(a, "showSection", "play"); return null; });
        Emu.sleep(700);
        check(Emu.resumed() == a, name + ": and goes on");
        done(a);
    }

    private void junk() throws Throwable {
        ProjectStorage store = new ProjectStorage(app);
        int before = store.listProjects().size();
        File f = new File(in, "TEST junk.png");
        byte[] raw = new byte[5000];
        new java.util.Random(4).nextBytes(raw);
        try (FileOutputStream o = new FileOutputStream(f)) { o.write(raw); }
        SpriteSheetEditorActivity a;
        try {
            a = SpriteLabEdgeTest.newOne(app, f);
        } catch (Throwable closed) {
            a = null;                                                            // (it said so and closed before it was looked at)
        }
        Emu.sleep(1500);
        shot("3-junk");
        boolean gone = a == null || a.isFinishing() || a.isDestroyed();
        check(gone, "a file that is no picture makes no sheet of nothing");
        if (!gone) done(a);
        else check(store.listProjects().size() == before, "and leaves no project behind (" + (store.listProjects().size() - before) + ")");
    }

    /** Its project folder made read-only: the write fails as on a full phone. */
    private void spriteLabFull() throws Throwable {
        Bitmap b = Bitmap.createBitmap(400, 200, Bitmap.Config.ARGB_8888);
        b.eraseColor(Color.RED);
        SpriteSheetEditorActivity a = SpriteLabEdgeTest.newOne(app, file("full.2x1.sprite.png", b, Bitmap.CompressFormat.PNG, 0));
        ProjectStorage store = new ProjectStorage(app);
        String id = ((FaditorProject) get(a, "project")).getId();
        Emu.sleep(3000);
        File dir = store.projectDir(id);
        try {
            check(dir.setWritable(false, false), "the project's folder cannot be written");
            ui(() -> { ((EditText) get(a, "nameField")).setText("TEST named on a full phone"); return null; });
            check(told(a, "This sheet could not be saved just now", 12_000), "a save by itself that does not work is said");
            shot("4-not-saved");
        } finally {
            dir.setWritable(true, false);
        }
        boolean saved = until(25_000, () -> {
            FaditorProject p = store.load(id);
            return p != null && !p.getSpriteSheets().isEmpty() && "TEST named on a full phone".equals(p.getSpriteSheets().get(0).getName());
        });
        check(saved, "and it is saved by itself once it can be");
        done(a);
    }

    /** What a save leaves behind when the app is killed in the middle of it, both ways round. */
    private void cutOff() throws Throwable {
        CharacterDoc d = character(fresh("TEST cut off"));
        String[] at = {null};
        io(() -> at[0] = CharacterStore.save(app, d, null));
        String rel = at[0], dir = Placement.parentOf(rel), name = Placement.nameOf(rel);
        try {
            io(() -> {
                JoyFolder f = folder();
                byte[] good = f.readAll(rel);
                try (java.io.OutputStream o = f.fs.create(rel + ".joytmp")) { o.write(good, 0, good.length / 3); }          // killed while it was written
                JoyFolder.open(f.fs);
                CharacterDoc back = CharacterStore.read(app, rel);
                check(back != null && tree(back.json).equals(tree(d.json)), "killed while the file was written: the character is as it was saved before");
                check(f.fs.stat(rel + ".joytmp") == null, "and nothing half written is left");
                d.json.put("name", "TEST newer");
                byte[] newer = d.json.toString().getBytes("UTF-8");
                try (java.io.OutputStream o = f.fs.create(rel + ".joytmp")) { o.write(newer); }
                check(f.fs.rename(rel, name + ".joyold"), "(the old one set aside)");                                        // killed between the two renames
                JoyFolder.open(f.fs);
                back = CharacterStore.read(app, rel);
                check(back != null && "TEST newer".equals(back.name), "killed between the two: the character is there, as it was last (" + (back == null ? "gone" : back.name) + ")");
                int left = 0;
                for (JoyFs.Entry e : f.fs.list(dir)) if (e.name.endsWith(".joytmp") || e.name.endsWith(".joyold")) left++;
                check(left == 0, "and nothing is left beside it (" + left + ")");
            });
        } finally {
            io(() -> CharacterStore.remove(app, rel));
        }
    }

    // ---- a phone with no room at all -------------------------------------------------------------------

    private void fill() throws Exception { fill(app, fillers); }

    static void fill(Context app, List<File> fillers) throws Exception {
        File dir = app.getExternalFilesDir(null);
        for (long piece = 512L << 20; piece >= 64 << 10; ) {
            File f = new File(dir, "TEST_fill_" + fillers.size() + ".bin");
            fillers.add(f);
            try (RandomAccessFile r = new RandomAccessFile(f, "rw")) {
                Os.posix_fallocate(r.getFD(), 0, piece);
            } catch (Exception full) {
                f.delete();
                piece /= 2;
            }
        }
    }

    /** The folder's own last room: the phone keeps some for its media writer when an app has none left. */
    static void fillFolder(StringBuilder log) {
        String[] df = Emu.shell("df -k /data").trim().split("\\s+");       // (… all, used, free, share, where)
        int n = df.length;
        long kept = Long.parseLong(df[n - 5]) - Long.parseLong(df[n - 4]) - Long.parseLong(df[n - 3]), mb = Math.max(0, kept / 1024 - 6);
        if (mb > 0) Emu.shell("dd if=/dev/zero of=/sdcard/TEST_fill.bin bs=1048576 count=" + mb);
        log.append("INFO  the phone kept ").append(kept / 1024).append(" MB to itself, ").append(mb).append(" of them filled\n");
    }

    /** Whether the room says so, on a banner over it. */
    static boolean told(android.app.Activity a, String words, long ms) {
        return until(ms, () -> {
            try {
                return ui(() -> find(a.getWindow().getDecorView(), v -> v instanceof android.widget.TextView && v.isShown() && ((android.widget.TextView) v).getText().toString().startsWith(words))) != null;
            } catch (Exception e) {
                return false;
            }
        });
    }

    static void folderRoomAgain() {
        Emu.shell("rm -f /sdcard/TEST_fill.bin");
    }

    private void roomAgain() {
        for (File f : fillers) f.delete();
        fillers.clear();
    }

    private void avatarFull() throws Throwable {
        AvatarRoomActivity[] room = {null};
        String[] path = {null};
        String word = fresh("TEST full phone");
        try (ActivityScenario<AvatarRoomActivity> sc = ActivityScenario.launch(AvatarRoomActivity.class)) {
            sc.onActivity(x -> room[0] = x);
            AvatarRoomActivity a = room[0];
            Emu.sleep(3500);
            CharacterDoc d = character(word);
            ui(() -> call(a, "adopt", d, null, true));
            ui(() -> call(a, "showCharacter"));
            ui(() -> { a.saveNow(); return null; });
            check(until(60_000, () -> { try { return get(a, "characterPath") != null && Boolean.FALSE.equals(get(a, "unsaved")); } catch (Exception e) { return false; } }), "a character is saved");
            path[0] = (String) get(a, "characterPath");
            try {
                fill();
                fillFolder(log);
                log.append("INFO  ").append(app.getExternalFilesDir(null).getUsableSpace() / 1024).append(" KB left\n");
                ui(() -> ((RoomEdit) get(a, "edit")).apply("a change", x -> {
                    hold(x.json, "armL", LIME, 60);
                    byte[] noise = new byte[9 << 20];                             // (more than the room that is left)
                    new java.util.Random(3).nextBytes(noise);
                    x.json.getJSONObject("pictures").put("iTESTnoise", "data:image/png;base64," + android.util.Base64.encodeToString(noise, android.util.Base64.NO_WRAP));
                }));
                check(told(a, "Your phone is full, so \u201c" + word + "\u201d could not be saved", 40_000), "the room says the phone is full, and what is not saved");
                shot("5-full");
                check(Boolean.TRUE.equals(get(a, "unsaved")) && Emu.resumed() == a, "the change stays on the stage, and the room goes on");
                CharacterDoc[] file = {null};
                io(() -> file[0] = CharacterStore.read(app, path[0]));
                check(file[0] != null && byName(file[0]) == null, "the file is whole, as it was saved before (" + (file[0] == null ? "gone" : "opens") + ")");
            } finally {
                roomAgain();
                folderRoomAgain();
            }
            check(until(90_000, () -> { try { return Boolean.FALSE.equals(get(a, "unsaved")); } catch (Exception e) { return false; } }), "with room again, it is saved by itself");
            CharacterDoc[] file = {null};
            int[] many = {0, 0};
            io(() -> {
                file[0] = CharacterStore.read(app, path[0]);
                for (JoyFs.Entry e : folder().fs.list(Placement.parentOf(path[0]))) {
                    if (e.name.startsWith(word)) many[0]++;
                    if (e.name.endsWith(".joytmp") || e.name.endsWith(".joyold")) many[1]++;
                }
            });
            check(file[0] != null && byName(file[0]) != null, "with the change in it");
            check(many[0] == 1 && many[1] == 0, "in one file, with nothing left beside it (" + many[0] + ", " + many[1] + ")");
        } finally {
            roomAgain();
            folderRoomAgain();
            if (path[0] != null) io(() -> CharacterStore.remove(app, path[0]));
        }
    }

    private static CharacterDoc stage(AvatarRoomActivity a) throws Exception { return (CharacterDoc) get(a, "character"); }

    private static boolean kept(AvatarRoomActivity a, long ms) {
        return until(ms, () -> { try { return get(a, "characterPath") != null && Boolean.FALSE.equals(get(a, "unsaved")); } catch (Exception e) { return false; } });
    }

    private static CharacterDoc inFile(Context app, String path) throws Exception {
        CharacterDoc[] d = {null};
        io(() -> d[0] = CharacterStore.read(app, path));
        return d[0];
    }

    private static boolean has(CharacterDoc d, String key) { return d != null && d.json.has(key); }

    /** A 7 MB take that talks (more than the room that is left) and a pin wired to a shoulder. */
    private static void work(AvatarRoomActivity a, String mark) throws Exception {
        byte[] noise = new byte[7 << 20];
        new java.util.Random(5).nextBytes(noise);
        final String wav = "data:audio/wav;base64," + android.util.Base64.encodeToString(noise, android.util.Base64.NO_WRAP);
        ui(() -> ((RoomEdit) get(a, "edit")).apply(mark, d -> {
            d.json.put(mark, true);
            d.json.put("take", new org.json.JSONObject().put("fps", 30).put("n", 0).put("ch", new org.json.JSONObject()).put("TESTvoice", wav));
            org.json.JSONObject body = byRole(d.json.getJSONObject("root"), "torso");
            cc.joycreator.avatar.file.Reshape.on(body, null);
            org.json.JSONObject pin = new org.json.JSONObject().put("id", "TESTpin").put("name", mark).put("x", 10).put("y", 10).put("home", "fix");
            body.getJSONObject("mesh").getJSONArray("pins").put(pin);
        }));
    }

    private static boolean whole(CharacterDoc d, String mark) throws Exception {
        if (!has(d, mark) || d.json.optJSONObject("take") == null || d.json.getJSONObject("take").optString("TESTvoice").length() < (9 << 20)) return false;
        org.json.JSONObject body = byRole(d.json.getJSONObject("root"), "torso");
        return body.has("mesh") && body.getJSONObject("mesh").toString().contains("TESTpin");
    }

    /** Work done while the phone is full: another character comes on and it is opened again; the room is left and come back to; Undo; Delete. */
    private void workFull() throws Throwable {
        AvatarRoomActivity[] room = {null};
        String[] path = {null};
        String word = fresh("TEST full work");
        try (ActivityScenario<AvatarRoomActivity> sc = ActivityScenario.launch(AvatarRoomActivity.class)) {
            sc.onActivity(x -> room[0] = x);
            AvatarRoomActivity a = room[0];
            Emu.sleep(3500);
            CharacterDoc d = character(word);
            ui(() -> call(a, "adopt", d, null, true));
            ui(() -> call(a, "showCharacter"));
            ui(() -> { a.saveNow(); return null; });
            check(kept(a, 60_000), "a character is saved");
            path[0] = (String) get(a, "characterPath");
            CharacterStore.Entry[] e = {null};
            String uid = d.json.getString("uid");
            io(() -> e[0] = CharacterStore.byUid(app, uid));
            try {
                fill();
                fillFolder(log);
                work(a, "TESTone");
                check(told(a, "Your phone is full, so \u201c" + word, 40_000), "the room says the phone is full");
                shot("6-full-take");
                ui(() -> { a.saveNow(); return null; });
                check(told(a, "Your phone is full, so it could not be saved. Nothing was lost", 40_000), "so does a Save asked for");
                ui(() -> { a.openFromFolder(e[0]); return null; });
                Emu.sleep(6000);
                check(whole(stage(a), "TESTone"), "opened again from its card, it is as it was last: the take and the pin are there");
                // opened again, and another one tapped before it has come: the later one stays (the late one brought the old file, and the work was lost)
                ui(() -> { a.openFromFolder(e[0]); a.openBuiltIn(cc.joycreator.avatar.file.CharacterAssets.PIP); return null; });
                Emu.sleep(15_000);
                check(!word.equals(stage(a).name), "a slow one does not take the place of the one tapped after it");
                ui(() -> { a.openFromFolder(e[0]); return null; });
                check(until(60_000, () -> { try { return word.equals(stage(a).name) && whole(stage(a), "TESTone"); } catch (Exception x) { return false; } }), "and after another character was on the stage");
            } finally {
                roomAgain();
                folderRoomAgain();
            }
            check(kept(a, 90_000), "with room again, it is saved by itself");
            check(whole(inFile(app, path[0]), "TESTone"), "with the take and the pin in it");

            // undone after the room was left: the undone change must not come back into the file
            try {
                fill();
                fillFolder(log);
                work(a, "TESTtwo");
                Emu.sleep(500);
                sc.moveToState(androidx.lifecycle.Lifecycle.State.CREATED);
                Emu.sleep(8000);
                sc.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED);
                Emu.sleep(2500);
                check(whole(stage(a), "TESTtwo"), "the room left and come back to: the work is on the stage");
                ui(() -> ((RoomEdit) get(a, "edit")).undo());
                check(!has(stage(a), "TESTtwo") && has(stage(a), "TESTone"), "Undo takes it back");
            } finally {
                roomAgain();
                folderRoomAgain();
            }
            Emu.sleep(25_000);
            check(until(90_000, () -> { try { CharacterDoc f = inFile(app, path[0]); return has(f, "TESTone") && !has(f, "TESTtwo"); } catch (Exception x) { return false; } }), "with room again the file is as the stage is, without what was undone");

            // deleted while its last change waited for room
            try {
                fill();
                fillFolder(log);
                work(a, "TESTthree");
                Emu.sleep(3000);
                ui(() -> { a.openBuiltIn(cc.joycreator.avatar.file.CharacterAssets.PIP); return null; });
                Emu.sleep(8000);
                ui(() -> { a.characterAction(e[0], "delete", null); return null; });
                Emu.sleep(8000);
            } finally {
                roomAgain();
                folderRoomAgain();
            }
            Emu.sleep(25_000);
            CharacterStore.Entry[] back = {null};
            io(() -> back[0] = CharacterStore.byUid(app, uid));
            check(back[0] == null, "a deleted character does not come back once there is room");
            if (back[0] != null) io(() -> CharacterStore.remove(app, back[0].path));
        } finally {
            roomAgain();
            folderRoomAgain();
            if (path[0] != null) io(() -> CharacterStore.remove(app, path[0]));
        }
    }

    private static org.json.JSONObject byName(CharacterDoc d) {
        cc.joycreator.avatar.file.CharacterDoc.Node[] hit = {null};
        d.walk((n, depth, p) -> { if ("Square armL".equals(n.name)) hit[0] = n; });
        return hit[0] == null ? null : d.json;
    }
}
