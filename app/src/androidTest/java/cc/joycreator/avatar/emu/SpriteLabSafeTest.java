package cc.joycreator.avatar.emu;

import android.accessibilityservice.AccessibilityService;
import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.net.Uri;
import android.util.Log;
import android.widget.EditText;
import android.widget.TextView;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.project.ProjectStorage;
import com.fadcam.ui.faditor.sprite.SpriteSheet;
import com.fadcam.ui.faditor.sprite.SpriteSheetEditorActivity;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;

import static org.junit.Assert.assertTrue;

/**
 * SAFE-a, SpriteLab's owed phone checks from the work-loss report (tasks/audits/work_loss_20261110.md, SP1 to SP4), on a
 * TEST project this test makes ("TEST SpriteLab SAFE-a (agent)", three sheets; it stays for deleting by hand):
 * (1) a sidecar imported over the open sheet is one Undo step; imported again then Home, it is on disk and a reopened
 * SpriteLab shows it. (2) Two sheets removed: both "Put ... back" chips show, and one puts its sheet back. (3) A save that
 * cannot reach the disk (the project folder made read-only: the write fails the way it does on a full phone): Back asks
 * "Could not save this sheet", Stay keeps the screen and the edit, and once the folder can be written Back saves it.
 * (4) A new sheet's picture (the system picker is answered by the test with a picture it made), then Home: the new sheet
 * is on disk. The sidecar import and the picker are reached through SpriteLab's own code (its import method; the picker's
 * answer), since the system file picker cannot be driven. Pictures: files/avatar-emu/spritelab-safe/*.png.
 */
@RunWith(AndroidJUnit4.class)
public class SpriteLabSafeTest {
    private final StringBuilder log = new StringBuilder();
    private int fails;
    private File out;

    private void check(boolean ok, String what) {
        String line = (ok ? "PASS  " : "FAIL  ") + what;
        Log.i(Emu.TAG, line);
        log.append(line).append('\n');
        if (!ok) fails++;
    }

    private static Object field(Object o, String name) throws Exception {
        Field f = SpriteSheetEditorActivity.class.getDeclaredField(name);
        f.setAccessible(true);
        return f.get(o);
    }

    private static void call(SpriteSheetEditorActivity a, String name, Class<?> type, Object arg) {
        Emu.ins().runOnMainSync(() -> {
            try {
                Method m = SpriteSheetEditorActivity.class.getDeclaredMethod(name, type);
                m.setAccessible(true);
                m.invoke(a, arg);
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });
    }

    private static SpriteSheet openSheet(SpriteSheetEditorActivity a) throws Exception { return (SpriteSheet) field(a, "sheet"); }

    private static File picture(File dir, String name, int cols, int rows, float hue) throws Exception {
        int cell = 96;
        Bitmap b = Bitmap.createBitmap(cols * cell, rows * cell, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        for (int i = 0; i < cols * rows; i++) {
            p.setColor(Color.HSVToColor(new float[]{(hue + i * 40f) % 360f, .8f, .9f}));
            float x = (i % cols) * cell, y = (i / cols) * cell;
            c.drawRect(x + 4, y + 4, x + cell - 4, y + cell - 4, p);
        }
        File f = new File(dir, name);
        try (FileOutputStream o = new FileOutputStream(f)) { b.compress(Bitmap.CompressFormat.PNG, 100, o); }
        b.recycle();
        return f;
    }

    private SpriteSheetEditorActivity open(Context app, String projectId, String sheetId) {
        Intent i = new Intent(app, SpriteSheetEditorActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .putExtra(SpriteSheetEditorActivity.EXTRA_PROJECT_ID, projectId);
        if (sheetId != null) i.putExtra(SpriteSheetEditorActivity.EXTRA_SHEET_ID, sheetId);
        app.startActivity(i);
        SpriteSheetEditorActivity a = Emu.resumed(SpriteSheetEditorActivity.class, 30_000);
        Emu.sleep(2500);
        return a;
    }

    private static SpriteSheet onDisk(Context app, String projectId, String sheetId) {
        FaditorProject p = new ProjectStorage(app).load(projectId);
        return p == null ? null : p.spriteSheetById(sheetId);
    }

    private void shot(String name) throws Exception { Emu.save(Emu.screen(), new File(out, name + ".png")); }

    private static void home() { Emu.ins().getUiAutomation().performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME); }

    private static void back() { Emu.ins().getUiAutomation().performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK); }

    @Test
    public void spriteLabKeepsTheWork() throws Exception {
        out = Emu.dir("spritelab-safe");
        Context app = Emu.ins().getTargetContext();
        ProjectStorage storage = new ProjectStorage(app);
        FaditorProject p = new FaditorProject("TEST SpriteLab SAFE-a (agent)");
        File assets = new File(storage.projectDir(p.getId()), "assets");
        assets.mkdirs();
        String[] names = {"TEST A", "TEST B", "TEST C"};
        SpriteSheet[] sheets = new SpriteSheet[3];
        for (int i = 0; i < 3; i++) {
            File png = picture(assets, "safe-" + i + ".png", 4, 2, i * 120f);
            sheets[i] = SpriteSheet.create(names[i], Uri.fromFile(png).toString());
            sheets[i].setGrid(4, 2);
            p.getSpriteSheets().add(sheets[i]);
        }
        check(storage.save(p), "a TEST project with three 4 x 2 sheets is made (" + p.getId() + ")");
        String pid = p.getId(), aId = sheets[0].getId();

        // the sidecar: sheet A described as 2 x 2 with a named clip
        SpriteSheet side = SpriteSheet.create("TEST A", "");
        side.setGrid(2, 2);
        SpriteSheet.Preset clip = new SpriteSheet.Preset("safe-clip", "TEST sidecar clip");
        clip.frames.add(0);
        clip.frames.add(3);
        side.getPresets().add(clip);
        File sidecar = new File(Emu.dir("spritelab-safe-in"), "TEST A.sprite.json");
        try (FileOutputStream o = new FileOutputStream(sidecar)) { o.write(side.toJson().toString().getBytes(StandardCharsets.UTF_8)); }
        Uri sideUri = Uri.fromFile(sidecar);

        // (1) sidecar import, Undo; import, Home, reopen
        SpriteSheetEditorActivity a = open(app, pid, aId);
        call(a, "importSidecar", Uri.class, sideUri);
        Emu.sleep(800);
        SpriteSheet s = openSheet(a);
        check(s.getCols() == 2 && s.getRows() == 2, "(1) the sidecar is applied: the sheet is " + s.getCols() + " x " + s.getRows());
        Emu.sleep(2500);                                    // the change settles into its own step, as after a real import
        shot("1a-imported");
        Emu.tap((TextView) field(a, "undoBtn"));
        Emu.sleep(1200);
        s = openSheet(a);
        check(s.getCols() == 4 && s.getRows() == 2, "(1) one Undo brings the sheet back: " + s.getCols() + " x " + s.getRows());
        shot("1b-after-undo");
        call(a, "importSidecar", Uri.class, sideUri);
        Emu.sleep(300);                                     // Home well before the 1.5 s autosave: the pause must save it
        home();
        Emu.sleep(2500);
        SpriteSheet disk = onDisk(app, pid, aId);
        check(disk != null && disk.getCols() == 2 && disk.getRows() == 2,
                "(1) imported, then Home: on disk the sheet is " + (disk == null ? "missing" : disk.getCols() + " x " + disk.getRows()));
        boolean hasClip = false;
        if (disk != null) for (SpriteSheet.Preset pr : disk.getPresets()) hasClip |= "TEST sidecar clip".equals(pr.name);
        check(hasClip, "(1) ...with the sidecar's clip");
        final SpriteSheetEditorActivity old = a;
        Emu.ins().runOnMainSync(old::finish);
        Emu.sleep(1500);
        a = open(app, pid, aId);
        s = openSheet(a);
        check(s.getCols() == 2 && s.getRows() == 2, "(1) SpriteLab opened again shows the import: " + s.getCols() + " x " + s.getRows());

        // (2) two sheets removed, two Put back chips
        FaditorProject live = (FaditorProject) field(a, "project");
        SpriteSheet b = live.spriteSheetById(sheets[1].getId()), c = live.spriteSheetById(sheets[2].getId());
        call(a, "confirmRemoveSheet", SpriteSheet.class, b);
        Emu.tapText("=Remove", 8000);
        Emu.sleep(1200);
        call(a, "confirmRemoveSheet", SpriteSheet.class, c);
        Emu.tapText("=Remove", 8000);
        Emu.sleep(1500);
        if (Emu.find("Put \u201cTEST B\u201d back", 1500) == null) {   // the chips sit in the folded Sheets in this project
            Emu.tapText("Sheets in this project", 4000);
            Emu.sleep(1200);
        }
        boolean chipB = Emu.find("Put \u201cTEST B\u201d back", 4000) != null, chipC = Emu.find("Put \u201cTEST C\u201d back", 4000) != null;
        check(live.getSpriteSheets().size() == 1, "(2) both sheets left the list (" + live.getSpriteSheets().size() + " left)");
        check(chipB && chipC, "(2) both Put back chips show (TEST B " + chipB + ", TEST C " + chipC + ")");
        shot("2-two-put-back-chips");
        if (chipB) {
            Emu.tapText("Put \u201cTEST B\u201d back", 4000);
            Emu.sleep(1500);
            check(live.spriteSheetById(sheets[1].getId()) != null, "(2) Put back returns TEST B to the list");
            check(Emu.find("Put \u201cTEST C\u201d back", 3000) != null, "(2) ...and TEST C's chip is still there");
        }

        // (3) a save that cannot reach the disk: Back asks, Stay keeps the edit
        File dir = storage.projectDir(pid);
        EditText name = (EditText) field(a, "nameField");
        check(dir.setWritable(false, false), "(3) the project folder is made read-only (the save's write fails, as on a full phone)");
        Emu.ins().runOnMainSync(() -> name.setText("TEST A renamed"));
        Emu.sleep(500);
        back();
        boolean asked = Emu.find("Could not save this sheet", 6000) != null;
        check(asked, "(3) Back on a failed save asks \"Could not save this sheet\"");
        shot("3-could-not-save");
        if (asked) {
            Emu.tapText("=Stay", 4000);
            Emu.sleep(1200);
            final SpriteSheetEditorActivity cur = a;
            boolean[] alive = new boolean[1];
            Emu.ins().runOnMainSync(() -> alive[0] = !cur.isFinishing() && !cur.isDestroyed());
            check(alive[0], "(3) Stay keeps SpriteLab open");
            check("TEST A renamed".equals(name.getText().toString()), "(3) ...with the edit (\"" + name.getText() + "\")");
        }
        disk = onDisk(app, pid, aId);
        check(disk != null && !"TEST A renamed".equals(disk.getName()), "(3) nothing reached the disk while it could not be written");
        dir.setWritable(true, false);
        back();
        Emu.sleep(2500);
        disk = onDisk(app, pid, aId);
        check(disk != null && "TEST A renamed".equals(disk.getName()),
                "(3) with the folder writable again, Back saves the edit (" + (disk == null ? "missing" : disk.getName()) + ")");

        // (4) a new sheet's picture, then Home
        File pick = picture(Emu.dir("spritelab-safe-in"), "TEST new sheet.png", 3, 3, 200f);
        Intent answer = new Intent().setData(Uri.fromFile(pick));
        Instrumentation.ActivityMonitor picker = new Instrumentation.ActivityMonitor() {
            @Override
            public Instrumentation.ActivityResult onStartActivity(Intent intent) {
                return Intent.ACTION_OPEN_DOCUMENT.equals(intent.getAction())
                        ? new Instrumentation.ActivityResult(Activity.RESULT_OK, answer) : null;
            }
        };
        Emu.ins().addMonitor(picker);
        int before = new ProjectStorage(app).load(pid).getSpriteSheets().size();
        SpriteSheetEditorActivity n;
        try {
            n = open(app, pid, null);
        } finally {
            Emu.ins().removeMonitor(picker);
        }
        SpriteSheet fresh = openSheet(n);
        check(!fresh.getSheetUri().isEmpty(), "(4) the picked picture is the new sheet's (" + fresh.getSheetUri() + ")");
        shot("4-new-sheet");
        home();
        Emu.sleep(2500);
        FaditorProject after = new ProjectStorage(app).load(pid);
        SpriteSheet saved = after == null ? null : after.spriteSheetById(fresh.getId());
        check(saved != null && saved.getSheetUri().contains("sheet-"),
                "(4) after Home the new sheet is on disk with its picture (" + before + " sheets before, "
                        + (after == null ? "?" : after.getSpriteSheets().size()) + " after)");
        Emu.ins().runOnMainSync(n::finish);
        Emu.sleep(800);

        try (FileOutputStream o = new FileOutputStream(new File(out, "log.txt"))) { o.write(log.toString().getBytes(StandardCharsets.UTF_8)); }
        assertTrue(log.toString(), fails == 0);
    }
    /**
     * W1-P062: a file the web SpriteLab downloads (assets/spritelab-web/grid.sprite.json, written by the page's own export
     * code: node tools/spritelab/sidecar_fixture.mjs) picked up on the phone through SpriteLab's Import .sprite.json: the
     * grid, margins, names, mouth shapes and clips arrive, and Home keeps them. Picture: spritelab-safe/5-web-file.png.
     */
    @Test
    public void webSpriteLabFileOpensOnThePhone() throws Exception {
        out = Emu.dir("spritelab-safe");
        Context app = Emu.ins().getTargetContext();
        ProjectStorage storage = new ProjectStorage(app);
        FaditorProject p = new FaditorProject("TEST SpriteLab web file (agent)");
        File assets = new File(storage.projectDir(p.getId()), "assets");
        assets.mkdirs();
        File png = picture(assets, "web-hero.png", 4, 3, 30f);
        SpriteSheet sheet = SpriteSheet.create("TEST hero", Uri.fromFile(png).toString());
        sheet.setGrid(2, 2);
        p.getSpriteSheets().add(sheet);
        check(storage.save(p), "a TEST project with one 2 x 2 sheet is made (" + p.getId() + ")");
        File web = new File(Emu.dir("spritelab-safe-in"), "grid.sprite.json");
        try (java.io.InputStream in = Emu.ins().getContext().getAssets().open("spritelab-web/grid.sprite.json");
             FileOutputStream o = new FileOutputStream(web)) {
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) > 0) o.write(buf, 0, n);
        }
        SpriteSheetEditorActivity a = open(app, p.getId(), sheet.getId());
        call(a, "importSidecar", Uri.class, Uri.fromFile(web));
        Emu.sleep(1000);
        shot("5-web-file");
        SpriteSheet s = openSheet(a);
        check(s.getCols() == 4 && s.getRows() == 3, "the web file's grid arrives: " + s.getCols() + " x " + s.getRows());
        check(s.getMarginX() == 8, "...its margin (" + s.getMarginX() + ")");
        check("idle".equals(s.getCellNames().get(1)) && "blink".equals(s.getCellNames().get(5)), "...its cell names " + s.getCellNames());
        check(Integer.valueOf(3).equals(s.getVisemeMap().get("OO")), "...its mouth shapes " + s.getVisemeMap());
        SpriteSheet.Preset walk = null;
        for (SpriteSheet.Preset pr : s.getPresets()) if ("walk".equals(pr.name)) walk = pr;
        check(walk != null && "pingpong".equals(walk.type) && walk.frames.size() == 3, "...its walk clip (" + (walk == null ? "missing" : walk.type + " " + walk.frames) + ")");
        Emu.sleep(300);
        home();
        Emu.sleep(2500);
        SpriteSheet disk = onDisk(app, p.getId(), sheet.getId());
        check(disk != null && disk.getCols() == 4 && disk.getRows() == 3 && disk.getPresets().size() == s.getPresets().size(),
                "Home keeps the picked-up file on disk (" + (disk == null ? "missing" : disk.getCols() + " x " + disk.getRows() + ", " + disk.getPresets().size() + " clips") + ")");
        Emu.ins().runOnMainSync(a::finish);
        Emu.sleep(800);
        try (FileOutputStream o = new FileOutputStream(new File(out, "log-web.txt"))) { o.write(log.toString().getBytes(StandardCharsets.UTF_8)); }
        assertTrue(log.toString(), fails == 0);
    }
}
