package cc.joycreator.avatar.emu;

import static org.junit.Assert.assertEquals;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.net.Uri;
import android.view.View;

import androidx.exifinterface.media.ExifInterface;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.FaditorEditorActivity;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import cc.joycreator.avatar.AvatarRoomActivity;
import cc.joycreator.avatar.file.CharacterDoc;
import cc.joycreator.avatar.file.CharacterStore;
import cc.joycreator.avatar.file.PartOps;
import cc.joycreator.avatar.ui.RoomEdit;
import cc.joycreator.joybrush.android.JoyBrushActivity;

/**
 * Avatar Studio given pictures as people have them (12-24): a photograph lying on its side, a small drawing on a huge empty canvas, one
 * dot, a thread, an empty page, a file that is no picture, parts too big for the page, a character with parts and pictures missing; then
 * out to JoyBrush and back, and out to Studio and its film. The room from before the fixes builds with this test and fails it.
 */
@RunWith(AndroidJUnit4.class)
public class AvatarOddArtTest extends ImpatientChecks {
    private static final int RED = 0xFFFF0000, MAGENTA = 0xFFFF00FF;
    private AvatarRoomActivity a;
    private final List<String> paths = new ArrayList<>();
    private File photo, corner, sheet;

    @Test
    public void oddArt() throws Exception {
        out = Emu.dir("oddart");
        Emu.turn();
        AvatarSendToStudioTest.chooseFolder(app, out, log);
        makePictures();
        ActivityScenario<AvatarRoomActivity> sc = ActivityScenario.launch(AvatarRoomActivity.class);
        try {
            sc.onActivity(x -> a = x);
            Emu.sleep(3500);
            step("whole drawings", this::whole);
            step("a sheet", this::sheet);
            step("in its hand", this::held);
            step("added to a character", this::added);
            step("parts that are big", this::big);
            step("out to JoyBrush and back", this::joyBrush);
            step("out to Studio", this::studio);
            step("parts missing", this::missing);
        } finally {
            Emu.closeSoon(sc, 15_000);
            for (String p : paths) io(() -> CharacterStore.remove(app, p));
            clean();
        }
        assertEquals("odd art:\n" + log, 0, fails);
    }

    // ---- the pictures --------------------------------------------------------------------------------

    private File file(String name, Bitmap b, Bitmap.CompressFormat f) throws Exception {
        File at = new File(app.getCacheDir(), "TEST " + name);
        try (FileOutputStream o = new FileOutputStream(at)) { b.compress(f, 95, o); }
        b.recycle();
        return at;
    }

    private File png(String name, int w, int h, int colour) throws Exception {
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        b.eraseColor(colour);
        return file(name, b, Bitmap.CompressFormat.PNG);
    }

    /** A drawing of 200 x 260 (stripes two pixels wide in a frame) with its top left here. */
    private static void drawing(Canvas c, int x, int y, int colour) {
        Paint p = new Paint();
        p.setColor(colour);
        c.drawRect(x, y, x + 200, y + 260, p);
        p.setColor(Color.BLACK);
        for (int i = 20; i < 180; i += 4) c.drawRect(x + i, y + 60, x + i + 2, y + 200, p);
    }

    /** How many edges of its fine stripes can still be told, of 80. */
    private static int edges(Bitmap b, int x0, int w, int y) {
        int n = 0;
        boolean dark = true;
        for (int x = x0 + w / 20; x < x0 + w * 19 / 20; x++) {
            int c = b.getPixel(x, y), l = Math.max(Color.red(c), Math.max(Color.green(c), Color.blue(c)));
            if (dark ? l < 70 : l > 185) {
                n++;
                dark = !dark;
            }
        }
        return n;
    }

    private void makePictures() throws Exception {
        Bitmap b = Bitmap.createBitmap(1200, 800, Bitmap.Config.ARGB_8888);        // as the sensor lies: green left, blue right; held upright: green on top
        Canvas c = new Canvas(b);
        c.drawColor(BLUE);
        Paint p = new Paint();
        p.setColor(LIME);
        c.drawRect(0, 0, 600, 800, p);
        photo = file("photo.jpg", b, Bitmap.CompressFormat.JPEG);
        ExifInterface e = new ExifInterface(photo.getPath());
        e.setAttribute(ExifInterface.TAG_ORIENTATION, String.valueOf(ExifInterface.ORIENTATION_ROTATE_90));
        e.saveAttributes();
        b = Bitmap.createBitmap(5000, 5000, Bitmap.Config.ARGB_8888);
        drawing(new Canvas(b), 4600, 300, YELLOW);
        corner = file("corner.png", b, Bitmap.CompressFormat.PNG);
        b = Bitmap.createBitmap(5000, 5000, Bitmap.Config.ARGB_8888);
        drawing(new Canvas(b), 300, 4000, YELLOW);
        drawing(new Canvas(b), 700, 4000, LIME);
        sheet = file("sheet.png", b, Bitmap.CompressFormat.PNG);
    }

    // ---- the doors -----------------------------------------------------------------------------------

    private Bitmap over(String door, File f) throws Exception {
        ui(() -> call(a, door, Uri.fromFile(f)));
        until(40_000, () -> {
            try {
                return get(a, "doorBitmap") != null;
            } catch (Exception x) {
                return false;
            }
        });
        Emu.sleep(1200);
        return (Bitmap) get(a, "doorBitmap");
    }

    private void leave() throws Exception {
        ui(() -> { if (get(a, "doorView") != null) a.onBackPressed(); return null; });
        Emu.sleep(500);
    }

    private void whole() throws Throwable {
        Bitmap b = over("wholeDoor", photo);
        shot("1-photo");
        double[] g = b == null ? null : at(b, LIME), u = b == null ? null : at(b, BLUE);
        check(b != null && b.getHeight() > b.getWidth() && g != null && u != null && g[1] < u[1], "a photograph of a drawing comes in the right way up (" + (b == null ? "nothing" : b.getWidth() + " x " + b.getHeight()) + ", green at " + said(g) + ")");
        leave();
        b = over("wholeDoor", corner);
        shot("1-corner");
        check(b != null && Math.abs(b.getWidth() - 200) < 3 && Math.abs(b.getHeight() - 260) < 3 && edges(b, 0, b.getWidth(), b.getHeight() / 2) >= 76,
                "a small drawing on a huge empty canvas is as sharp as it was drawn (" + (b == null ? "nothing" : b.getWidth() + " x " + b.getHeight() + ", " + edges(b, 0, b.getWidth(), b.getHeight() / 2) + " of 80 edges") + ")");
        leave();
    }

    private void sheet() throws Throwable {
        Bitmap b = over("sheetDoor", sheet);
        shot("2-sheet");
        check(b != null && Math.abs(b.getWidth() - 600) < 5 && edges(b, 0, 200, b.getHeight() / 2) >= 76, "so are the drawings of a sheet (" + (b == null ? "nothing" : b.getWidth() + " x " + b.getHeight()) + ")");
        leave();
    }

    private RoomEdit edit() throws Exception { return (RoomEdit) get(a, "edit"); }

    private JSONObject doc() throws Exception { return edit().doc().json; }

    private int steps() throws Exception { return ((List<?>) get(edit(), "undo")).size(); }

    private void stage(CharacterDoc d) throws Exception {
        ui(() -> call(a, "adopt", d, null, true));
        ui(() -> call(a, "showCharacter"));
        Emu.sleep(2000);
    }

    /** Every drawing of the character. */
    private static List<JSONObject> arts(JSONObject n, List<JSONObject> into) {
        if ("art".equals(n.optString("type"))) into.add(n);
        JSONArray k = n.optJSONArray("kids");
        for (int i = 0; k != null && i < k.length(); i++) if (k.optJSONObject(i) != null) arts(k.optJSONObject(i), into);
        return into;
    }

    private Set<String> ids() throws Exception {
        Set<String> s = new HashSet<>();
        for (JSONObject n : arts(doc().getJSONObject("root"), new ArrayList<>())) s.add(n.getString("id"));
        return s;
    }

    private List<JSONObject> fresh(Set<String> had) throws Exception {
        List<JSONObject> l = new ArrayList<>();
        for (JSONObject n : arts(doc().getJSONObject("root"), new ArrayList<>())) if (!had.contains(n.getString("id"))) l.add(n);
        return l;
    }

    private Bitmap picture(JSONObject art) throws Exception {
        String u = doc().getJSONObject("pictures").getString(art.getString("img"));
        byte[] raw = android.util.Base64.decode(u.substring(u.indexOf(',') + 1), android.util.Base64.DEFAULT);
        return BitmapFactory.decodeByteArray(raw, 0, raw.length);
    }

    /** Where a drawing is on the page: left, top, width, height. */
    private double[] box(JSONObject art) throws Exception {
        JSONObject fine = doc().optJSONObject("fine");
        JSONArray wh = fine == null ? null : fine.optJSONArray(art.getString("img"));
        Bitmap b = picture(art);
        return new double[]{art.optDouble("x"), art.optDouble("y"), wh == null ? b.getWidth() : wh.getDouble(0), wh == null ? b.getHeight() : wh.getDouble(1)};
    }

    private void held() throws Throwable {
        stage(character(fresh("Odd")));
        for (File f : new File[]{corner, photo}) {
            Set<String> had = ids();
            int was = steps();
            ui(() -> {
                field(a.getClass(), "riderFor").set(a, byRole(doc().getJSONObject("root"), f == corner ? "armL" : "armR").getString("id"));
                return call(a, "pictureDoor", Uri.fromFile(f), false);
            });
            until(40_000, () -> { try { return steps() > was; } catch (Exception e) { return false; } });
            JSONObject n = fresh(had).get(0);
            Bitmap b = picture(n);
            if (f == photo) check(b.getHeight() > b.getWidth(), "a photograph put in its hand is the right way up (" + b.getWidth() + " x " + b.getHeight() + ")");
            else check(Math.abs(b.getWidth() - 200) < 3 && Math.abs(b.getHeight() - 260) < 3, "a drawing put in its hand is only the drawing, with no empty canvas round it (" + b.getWidth() + " x " + b.getHeight() + ")");
        }
        Emu.sleep(1200);
        shot("3-held");
    }

    private void added() throws Throwable {
        Set<String> had = ids();
        File junk = new File(app.getCacheDir(), "TEST junk.png");
        try (FileOutputStream o = new FileOutputStream(junk)) { o.write(new byte[]{1, 2, 3, 4, 5, 6, 7, 8, 9}); }
        File empty = png("empty.png", 900, 900, 0), dot = png("dot.png", 1, 1, RED), thread = png("thread.png", 9, 3000, MAGENTA);
        int was = steps();
        ui(() -> call(a, "addPicturesDoor", new ArrayList<>(Arrays.asList(Uri.fromFile(empty), Uri.fromFile(junk)))));
        Emu.sleep(6000);
        shot("4-nothing-to-add");
        check(steps() == was, "an empty page and a file that is no picture add nothing (" + (steps() - was) + " steps)");
        ui(() -> call(a, "addPicturesDoor", new ArrayList<>(Arrays.asList(Uri.fromFile(empty), Uri.fromFile(dot), Uri.fromFile(junk), Uri.fromFile(thread), Uri.fromFile(photo)))));
        int before = steps();
        until(40_000, () -> { try { return steps() > before; } catch (Exception e) { return false; } });
        Emu.sleep(1500);
        shot("4-added");
        List<JSONObject> l = fresh(had);
        check(l.size() == 3, "of five, the three with something on them come in (" + l.size() + ")");
        double w = doc().getDouble("w"), h = doc().getDouble("h");
        boolean in = true;
        StringBuilder where = new StringBuilder();
        for (JSONObject n : l) {
            double[] b = box(n);
            where.append(Math.round(b[2])).append('x').append(Math.round(b[3])).append(' ');
            in &= b[2] >= 1 && b[3] >= 1 && b[2] <= w && b[3] <= h;
        }
        check(in, "none of them bigger than the page (" + where + "on " + w + " x " + h + ")");
        keep("with odd art");
    }

    private void keep(String what) throws Exception {
        ui(() -> { a.saveNow(); return null; });
        until(60_000, () -> {
            try {
                return Boolean.FALSE.equals(get(a, "unsaved")) && get(a, "characterPath") != null;
            } catch (Exception e) {
                return false;
            }
        });
        String path = (String) get(a, "characterPath");
        if (path != null && !paths.contains(path)) paths.add(path);
        CharacterDoc[] file = {null};
        io(() -> file[0] = path == null ? null : CharacterStore.read(app, path));
        check(file[0] != null && tree(file[0].json).equals(tree(doc())), what + ": saved, its file opens as it stands on the stage");
    }

    private JSONObject body;

    private void big() throws Throwable {
        List<Uri> l = new ArrayList<>();
        int[] colours = {LIME, YELLOW, BLUE, MAGENTA};
        for (int i = 0; i < 4; i++) l.add(Uri.fromFile(png("big " + i + ".png", 3000, 1500, colours[i])));
        l.add(Uri.fromFile(png("small.png", 300, 150, RED)));
        String was = doc().optString("uid");
        ui(() -> call(a, "pictureDoor", l));
        until(60_000, () -> { try { return !was.equals(doc().optString("uid")); } catch (Exception e) { return false; } });
        Emu.sleep(3000);
        shot("5-big");
        List<JSONObject> arts = arts(doc().getJSONObject("root"), new ArrayList<>());
        double w = doc().getDouble("w"), h = doc().getDouble("h");
        double[][] b = new double[arts.size()][];
        boolean in = true, apart = true;
        for (int i = 0; i < b.length; i++) {
            b[i] = box(arts.get(i));
            in &= b[i][0] >= 0 && b[i][1] >= 0 && b[i][0] + b[i][2] <= w && b[i][1] + b[i][3] <= h;
            for (int k = 0; k < i; k++) apart &= b[i][0] >= b[k][0] + b[k][2] || b[k][0] >= b[i][0] + b[i][2] || b[i][1] >= b[k][1] + b[k][3] || b[k][1] >= b[i][1] + b[i][3];
        }
        check(b.length == 5 && in, "five big pictures as a new character all lie on its page");
        check(b.length == 5 && apart, "and none over another");
        check(b.length == 5 && Math.abs(b[0][2] / b[4][2] - 10) < 1, "a part drawn a tenth as big stays a tenth as big (" + b[0][2] + " and " + b[4][2] + ")");
        check(b.length == 5 && picture(arts.get(0)).getWidth() >= 512, "their detail is kept (" + picture(arts.get(0)).getWidth() + " wide)");
        ui(() -> edit().apply("name", d -> d.json.put("name", fresh("TEST big parts"))));
        keep("the new character");
        body = arts.get(0);
    }

    private void joyBrush() throws Throwable {
        if (body == null) throw new AssertionError("no big part");
        final String id = body.getString("id"), img = body.getString("img");
        final double[] was = box(body);
        Set<String> had = drawings();
        try {
            ui(() -> { a.editInJoyBrush(id); return null; });
            JoyBrushActivity jb = Emu.resumed(JoyBrushActivity.class, 90_000);
            View canvas = (View) get(jb, "canvas");
            check(until(60_000, () -> { try { return ui(() -> call(canvas, "getBoardDocument")) != null; } catch (Exception e) { return false; } }), "JoyBrush opens the part");
            Emu.sleep(3000);
            shot("6-joybrush");
            Object no = ui(() -> call(jb, "startSendToPart", call(canvas, "getBoardDocument")));
            check(no == null, "and sends it back (" + no + ")");
            a = Emu.resumed(AvatarRoomActivity.class, 90_000);
            boolean back = until(60_000, () -> { try { return !img.equals(PartOps.find(doc().getJSONObject("root"), id).optString("img")); } catch (Exception e) { return false; } });
            Emu.sleep(1500);
            shot("6-back");
            double[] now = box(PartOps.find(doc().getJSONObject("root"), id));
            boolean same = true;
            for (int i = 0; i < 4; i++) same &= Math.abs(now[i] - was[i]) < 3;
            check(back && same, "back from JoyBrush it has its place and its size (" + Arrays.toString(was) + " / " + Arrays.toString(now) + ")");
        } finally {
            android.app.Activity top = Emu.resumed();       // (asked here: on the main thread it throws, and that hid why JoyBrush was still open)
            if (top instanceof JoyBrushActivity) ui(() -> { top.finish(); return null; });
            for (String f : drawings()) if (!had.contains(f)) io(() -> cc.joycreator.joybrush.android.library.DrawingLibrary.delete(app, f));
        }
    }

    private Set<String> drawings() throws Exception {
        Set<String> s = new HashSet<>();
        io(() -> { for (cc.joycreator.joybrush.android.library.DrawingLibrary.Drawing d : cc.joycreator.joybrush.android.library.DrawingLibrary.list(app)) s.add(d.file); });
        return s;
    }

    private void studio() throws Throwable {
        ui(() -> { a.exportNow(); return null; });
        if (Emu.find("Send to Studio", 60_000) == null) throw new AssertionError("no Send to Studio");
        Emu.sleep(500);
        Emu.tapText("Send to Studio", 5000);
        Emu.tapText("A new project", 10_000);
        FaditorEditorActivity st = studio(1);
        shot("7-studio");
        Bitmap f = film(st, 500, "7", null);
        // (four side by side fill an upright film from edge to edge: the two in the middle show)
        check(at(f, YELLOW) != null && at(f, BLUE) != null, "its big parts are in the film: " + said(at(f, YELLOW)) + " " + said(at(f, BLUE)));
        ui(() -> { st.finish(); return null; });
        a = Emu.resumed(AvatarRoomActivity.class, 30_000);
    }

    /** No head, no body and no limb: the loose pictures as they are, through every stage. Then a file one of whose pictures is gone. */
    private void missing() throws Throwable {
        check(byRole(doc().getJSONObject("root"), "head") == null, "the character of loose pictures has no head");
        for (int i = 0; i < 4; i++) {
            final int s = i;
            ui(() -> call(a, "selectStage", s));
            Emu.sleep(2000);
            shot("8-stage-" + i);
        }
        check(Emu.resumed() == a && Emu.notANumber(a).isEmpty(), "the room goes on through all its stages without one (" + Emu.notANumber(a) + ")");
        keep("without a head");

        CharacterDoc d = character(fresh("TEST picture gone"));
        String[] at = {null};
        io(() -> {
            at[0] = CharacterStore.save(app, d, null);
            d.json.getJSONObject("pictures").remove(arts(d.json.getJSONObject("root"), new ArrayList<>()).get(0).getString("img"));
            try (java.io.OutputStream o = folder().fs.create(at[0])) { o.write(d.json.toString().getBytes("UTF-8")); }
        });
        paths.add(at[0]);
        String stage = tree(doc());
        java.lang.reflect.Constructor<?> k = CharacterStore.Entry.class.getDeclaredConstructor(String.class, String.class, long.class);
        k.setAccessible(true);
        ui(() -> { a.openFromFolder((CharacterStore.Entry) k.newInstance(at[0], d.name, 0L)); return null; });
        check(Emu.find("That file is not a character", 8000) != null, "a file with a picture gone: the room says it cannot open it");
        shot("8-picture-gone");
        check(stage.equals(tree(doc())) && Emu.resumed() == a, "and what is on the stage stays");
    }
}
