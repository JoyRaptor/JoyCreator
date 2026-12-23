package cc.joycreator.avatar.emu;

import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Rect;
import android.view.Surface;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.joyfolder.Placement;

import org.json.JSONObject;
import org.junit.Assert;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import cc.joycreator.textlab.LookExport;
import cc.joycreator.textlab.TextLabActivity;

/**
 * TitleScreen with awkward words (12-23): one letter, emoji, Hebrew, Arabic and a very long title as finished pictures; the
 * names those files get; and Export with the phone on its side, and turned while it works. (It turns the emulator: never run
 * it on somebody's phone.)
 */
@RunWith(AndroidJUnit4.class)
public class AwkwardWordsTest extends EdgeChecks {
    private static final String HEBREW = "\u05E9\u05DC\u05D5\u05DD \u05E2\u05D5\u05DC\u05DD", ARABIC = "\u0645\u0631\u062D\u0628\u0627 \u0628\u0627\u0644\u0639\u0627\u0644\u0645",
            FACE = "\uD83D\uDE00", FAMILY = "\uD83D\uDC68\u200D\uD83D\uDC69\u200D\uD83D\uDC67\u200D\uD83D\uDC66";

    private static String times(String s, int n) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < n; i++) b.append(s);
        return b.toString();
    }

    private static String base(String words, String look) throws Exception {
        Method m = LookExport.class.getDeclaredMethod("baseName", String.class, JSONObject.class);
        m.setAccessible(true);
        return (String) m.invoke(null, words, new JSONObject().put("name", look));
    }

    private static boolean whole(String s) {
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (Character.isHighSurrogate(c) && i + 1 < s.length() && Character.isLowSurrogate(s.charAt(i + 1))) i++;
            else if (Character.isSurrogate(c)) return false;
        }
        return !s.endsWith("\u200D");
    }

    /** A finished picture of {@code words}, as Export makes it. */
    private Bitmap picture(JSONObject look, String words, String name) throws Exception {
        String[] got = new String[2];
        CountDownLatch done = new CountDownLatch(1);
        ui(() -> LookExport.start(app, new LookExport.Job(look, words, LookExport.Kind.PICTURE, 640, 360, false, 0), new LookExport.Listener() {
            @Override public void progress(float f) { }

            @Override public void done(String where, String problem) {
                got[0] = where;
                got[1] = problem;
                done.countDown();
            }
        }));
        boolean came = done.await(240, TimeUnit.SECONDS);
        check(came && got[0] != null, name + ": the picture is made (" + got[0] + ", " + got[1] + ")");
        if (got[0] == null) return null;
        byte[] b = folder().readAll(got[0]);
        try (FileOutputStream o = new FileOutputStream(new File(out, name.replace(' ', '-') + ".png"))) { o.write(b); }
        folder().trash(got[0], System.currentTimeMillis());
        return BitmapFactory.decodeByteArray(b, 0, b.length);
    }

    /** How much the picture's middle differs from its corner, 0 to 1: nothing drawn is 0. */
    private static double drawn(Bitmap b) {
        int bg = b.getPixel(2, 2), n = 0, all = 0;
        for (int y = 0; y < b.getHeight(); y += 3) for (int x = 0; x < b.getWidth(); x += 3) {
            int p = b.getPixel(x, y);
            int d = Math.abs((p & 255) - (bg & 255)) + Math.abs((p >> 8 & 255) - (bg >> 8 & 255)) + Math.abs((p >> 16 & 255) - (bg >> 16 & 255));
            if (d > 90) n++;
            all++;
        }
        return n / (double) all;
    }

    private void turn(int rotation) {
        Emu.ins().getUiAutomation().setRotation(rotation);
        Emu.sleep(4000);
    }

    /** The thing saying {@code s} is on the screen, whole. */
    private boolean whole(int s) {
        android.view.accessibility.AccessibilityNodeInfo n = Emu.find("=" + app.getString(s), 4000);
        if (n == null) return false;
        Rect r = new Rect();
        n.getBoundsInScreen(r);
        android.graphics.Point p = new android.graphics.Point();
        ((android.view.WindowManager) app.getSystemService(android.content.Context.WINDOW_SERVICE)).getDefaultDisplay().getRealSize(p);
        log.append("INFO  ").append(app.getString(s)).append(' ').append(r.toShortString()).append(" on ").append(p.x).append('x').append(p.y).append('\n');
        return r.width() > 20 && r.height() > 20 && r.top >= 0 && r.bottom <= p.y && r.right <= p.x;
    }

    private List<String> exports() throws Exception {
        List<String> l = new ArrayList<>();
        String dir = folder().prepareDir(Placement.What.EXPORT, null, null, null);
        for (com.fadcam.joyfolder.JoyFs.Entry e : folder().fs.list(dir)) l.add(Placement.join(dir, e.name));
        return l;
    }

    @Test
    public void awkwardWords() throws Exception {
        out = Emu.dir("awkward-words");
        AvatarSendToStudioTest.chooseFolder(app, out, log);
        half();

        step("1: file names", () -> {
            for (String w : new String[]{times(FACE, 60), "x" + times(FACE, 60), times(FAMILY, 20), times(HEBREW + " ", 30), times("W", 300)}) {
                for (String l : new String[]{"Dark Steel", times(FACE, 80), "x" + times(HEBREW, 30)}) {
                    String b = base(w, l);
                    int bytes = (b + " 2.5x4.sprite.png").getBytes("UTF-8").length;
                    check(whole(b) && bytes <= 230, "1: a name of whole letters that a folder takes (" + bytes + " bytes: " + b.substring(0, Math.min(12, b.length())) + "...)");
                }
            }
        });

        TextLabActivity a = open(TextLabActivity.class, new Intent());
        until(60_000, () -> {
            try {
                return ui(() -> get(a, "look") != null && get(a, "editing") != null);
            } catch (Exception e) {
                return false;
            }
        });
        ui(() -> { call(get(a, "stage"), "setHeld", true); return null; });
        JSONObject worn = ui(() -> new JSONObject(get(a, "look").toString()));
        step("3: Export with the phone on its side", () -> {
            try {
                ui(() -> { a.getSharedPreferences("textlab_export", 0).edit().putInt("type", 2).apply(); return null; });
                turn(Surface.ROTATION_90);
                List<String> before = exports();
                JSONObject look = ui(() -> new JSONObject(get(a, "look").toString()));
                ui(() -> { LookExport.ask(a, look, "TEST turned"); return null; });
                Emu.sleep(2500);
                shot("3-side");
                check(whole(R.string.textlab_export_go_hover) || scrolled(R.string.textlab_export_go_hover), "3: on its side, the Export button can be reached");
                Emu.clickText("=" + app.getString(R.string.textlab_export_go_hover), 5000);
                Emu.sleep(700);
                check(whole(R.string.textlab_export_stop_hover), "3: while it works, Stop is on the screen");
                turn(Surface.ROTATION_0);
                shot("3-turned");
                turn(Surface.ROTATION_90);
                check(until(240_000, () -> Emu.find("=" + app.getString(R.string.textlab_export_stop_hover), 200) == null), "3: turned twice, it finishes");
                Emu.sleep(2500);
                List<String> made = exports();
                made.removeAll(before);
                check(made.size() == 1 && made.get(0).contains("TEST turned"), "3: and there is one file (" + made + ")");
                shot("3-done");
                bin(made);
            } finally {
                turn(Surface.ROTATION_0);
                Emu.ins().getUiAutomation().setRotation(android.app.UiAutomation.ROTATION_UNFREEZE);
            }
        });
        ui(() -> {
            field(a.getClass(), "dirty").set(a, false);
            a.finish();
            return null;
        });
        // (the room closed first: its moving look and the shelf's little pictures took the emulator's graphics, one export waited 4 minutes)
        String[][] words = {{ARABIC, "2 Arabic"}, {"HI " + FACE + " " + HEBREW, "2 mixed"}, {times("A very long title ", 17).trim(), "2 a very long title"},
                {"I", "2 one letter"}, {FAMILY, "2 a family emoji"}, {"\u05D0", "2 one Hebrew letter"}, {".", "2 a full stop"}};
        for (String[] w : words) step(w[1], () -> {
            Bitmap b = picture(worn, w[0], w[1]);
            if (b != null) check(drawn(b) > 0.0005, w[1] + ": there is something on it (" + Math.round(drawn(b) * 10000) / 100.0 + "%)");
        });
        Assert.assertFalse(log.toString(), log.toString().contains("FAIL"));
    }

    /** Dragged up, the button comes. */
    private boolean scrolled(int s) throws Exception {
        android.graphics.Point p = new android.graphics.Point();
        ((android.view.WindowManager) app.getSystemService(android.content.Context.WINDOW_SERVICE)).getDefaultDisplay().getRealSize(p);
        for (int i = 0; i < 3; i++) Emu.drag(p.x / 2f, p.y * 0.75f, p.x / 2f, p.y * 0.25f, 300, 50);
        Emu.sleep(800);
        shot("3-side-scrolled");
        return whole(s);
    }
}
