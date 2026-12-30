package cc.joycreator.avatar.emu;

import static org.junit.Assert.assertEquals;
import static org.junit.Assume.assumeTrue;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.view.View;
import android.widget.TextView;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.joyfolder.JoyFs;
import com.fadcam.joyfolder.Placement;
import com.fadcam.ui.faditor.FaditorEditorActivity;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.InputStream;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

import cc.joycreator.joybrush.android.JoyBrushActivity;

/**
 * A drawing leaves JoyBrush by its other three ways out (12-30; AvatarPartRoundTripTest has "Back to Avatar"): Send to Studio, Share a
 * picture, and an export into the Joy Creator folder. Each writes a file that is not there yet, and each must arrive with its paint.
 */
@RunWith(AndroidJUnit4.class)
public class JoyBrushSendOutTest extends ImpatientChecks {
    private JoyBrushActivity jb;
    private View canvas;

    @Before
    public void onlyWhereNobodyDraws() {
        assumeTrue("SKIPPED: it paints in the drawing that is open, so it runs on the emulator only", emulator());
    }

    /** JoyBrush with a stroke across the middle of its page. */
    private void drawing(String dir) throws Exception {
        out = Emu.dir(dir);
        AvatarSendToStudioTest.chooseFolder(app, out, log);
        jb = open(JoyBrushActivity.class, new Intent());
        canvas = (View) get(jb, "canvas");
        until(10_000, this::hasDocument);                                         // (a page never drawn on has none until one is asked for)
        Emu.sleep(4000);
        int[] at = new int[2];
        ui(() -> { canvas.getLocationOnScreen(at); return null; });
        int y = at[1] + canvas.getHeight() / 2;
        Emu.shell("input -d 0 swipe " + (at[0] + canvas.getWidth() * 3 / 10) + " " + y + " " + (at[0] + canvas.getWidth() * 7 / 10) + " " + (y + 12) + " 400");
        Emu.sleep(3000);
        kotlin.jvm.functions.Function1<Object, kotlin.Unit> ready = doc -> kotlin.Unit.INSTANCE;
        ui(() -> call(canvas, "ensureBoardDocument", ready));                      // as every way out asks for it
        check(until(60_000, this::hasDocument), "JoyBrush has a drawing open");
        shot("1-drawing");
    }

    private boolean hasDocument() {
        try { return ui(() -> call(canvas, "getBoardDocument")) != null; } catch (Exception e) { return false; }
    }

    private void end() {
        ui0(() -> jb.finish());
        clean();
        assertEquals("out of JoyBrush:\n" + log, 0, fails);
    }

    private static void ui0(Runnable r) { Emu.ins().runOnMainSync(r); }

    /** Whether a picture has paint: more than one colour in it. */
    private static boolean painted(Bitmap b) {
        if (b == null) return false;
        int first = b.getPixel(0, 0);
        for (int y = 0; y < b.getHeight(); y += 2) for (int x = 0; x < b.getWidth(); x += 2) if (b.getPixel(x, y) != first) return true;
        return false;
    }

    private static String size(Bitmap b) { return b == null ? "no picture" : b.getWidth() + " x " + b.getHeight(); }

    private Bitmap pictureAt(Uri u) throws Exception {
        try (InputStream in = app.getContentResolver().openInputStream(u)) { return BitmapFactory.decodeStream(in); }
    }

    @Test
    public void sendToStudio() throws Exception {
        drawing("jb-to-studio");
        step("Send to Studio", () -> {
            Object no = ui(() -> call(jb, "startSendToStudio", call(canvas, "getBoardDocument"), null, true));
            check(no == null, "Send to Studio starts (" + no + ")");
            if (Emu.find("=New project", 15_000) != null) Emu.tapText("=New project", 5000);   // (asked only when there are projects)
            FaditorEditorActivity st;
            try {
                st = studio(0);
            } finally {
                shot("2-studio");
            }
            FaditorProject p = (FaditorProject) get(st, "project");
            Clip c = p.getTimeline().getClipCount() == 1 ? p.getTimeline().getClip(0) : null;
            Bitmap b = c == null ? null : pictureAt(c.getSourceUri());
            check(c != null && c.isImageClip() && painted(b), "Studio opens with the drawing in a new project (" + size(b) + ")");
            ui0(st::finish);
        });
        end();
    }

    @Test
    public void shareAPicture() throws Exception {
        drawing("jb-share");
        AtomicReference<Intent> sent = new AtomicReference<>();
        Instrumentation.ActivityMonitor sheet = new Instrumentation.ActivityMonitor() {
            @Override
            public Instrumentation.ActivityResult onStartActivity(Intent i) {      // the share sheet itself stays shut
                if (!Intent.ACTION_CHOOSER.equals(i.getAction())) return null;
                sent.set(i);
                return new Instrumentation.ActivityResult(Activity.RESULT_CANCELED, null);
            }
        };
        Emu.ins().addMonitor(sheet);
        try {
            step("Share a picture", () -> {
                ui(() -> call(jb, "startSharePicture"));
                boolean asked = until(60_000, () -> sent.get() != null);
                shot("2-shared");
                check(asked, "the phone's share sheet is asked for");
                if (!asked) return;
                Intent send = sent.get().getParcelableExtra(Intent.EXTRA_INTENT);
                Uri link = send.getParcelableExtra(Intent.EXTRA_STREAM);
                Bitmap b = pictureAt(link);
                check("image/png".equals(send.getType()) && painted(b), "with the drawing as a picture (" + size(b) + ")");
            });
        } finally {
            Emu.ins().removeMonitor(sheet);
        }
        end();
    }

    private Set<String> exports() throws Exception {
        Set<String> s = new HashSet<>();
        io(() -> {
            String dir = folder().prepareDir(Placement.What.EXPORT, null, null, null);
            for (JoyFs.Entry e : folder().fs.list(dir)) if (!e.dir) s.add(Placement.join(dir, e.name));
        });
        return s;
    }

    @Test
    public void exportIntoTheFolder() throws Exception {
        drawing("jb-export");
        step("Export", () -> {
            Set<String> had = exports(), now = new HashSet<>();
            ui(() -> call(jb, "exportMenu", canvas));
            Emu.sleep(1500);
            shot("2-menu");
            View row = ui(() -> find(jb.getWindow().getDecorView(), v -> v instanceof TextView && ((TextView) v).getText().toString().startsWith("Export as JPEG")));
            if (row == null) throw new AssertionError("no Export as JPEG in the menu");
            ui(() -> row.performClick());
            until(60_000, () -> {
                try {
                    now.clear();
                    now.addAll(exports());
                    now.removeAll(had);
                    return !now.isEmpty();
                } catch (Exception e) {
                    return false;
                }
            });
            Emu.sleep(1000);
            shot("3-exported");
            check(now.size() == 1, "the export is in the Joy Creator folder " + now);
            if (now.isEmpty()) return;
            byte[][] raw = {null};
            String at = now.iterator().next();
            io(() -> raw[0] = folder().readAll(at));
            Bitmap b = BitmapFactory.decodeByteArray(raw[0], 0, raw[0].length);
            check(at.endsWith(".jpg") && painted(b), "and it is the drawing (" + size(b) + ")");
            io(() -> folder().trash(at, System.currentTimeMillis()));
        });
        end();
    }
}
