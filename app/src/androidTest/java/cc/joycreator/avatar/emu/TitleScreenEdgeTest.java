package cc.joycreator.avatar.emu;

import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.net.Uri;
import android.view.View;
import android.view.ViewGroup;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

import cc.joycreator.textlab.PackOpenActivity;
import cc.joycreator.textlab.TextLabActivity;
import cc.joycreator.textlab.TextLookShelf;
import cc.joycreator.textlab.TlLookFiles;

/**
 * TitleScreen at its edges (the 12-22 bug hunt), each through the real screen with a Joy Creator folder that answers
 * late: buttons before a look is there, a look file that is gone, saving twice, a font menu asked for twice, leaving
 * before it comes, a shelf look picked for a title and undone, Back with changes, Cancel in the colour pop-up, a rename
 * to its own name, a pack update across a turn; then what is drawn for Hebrew, Arabic, an emoji and 300 joined letters,
 * compared with Android's own drawing of the same words. Pictures: files/avatar-emu/titlescreen-edge/*.png.
 */
@RunWith(AndroidJUnit4.class)
public class TitleScreenEdgeTest extends EdgeChecks {
    private static final String HEBREW = "\u05E9\u05DC\u05D5\u05DD", ARABIC = "\u0633\u0644\u0627\u0645",
            EMOJI = "\uD83D\uDE00", JAPANESE = "\u65E5\u672C";

    private TextLabActivity room(Intent i) {
        return open(TextLabActivity.class, i);
    }

    private TextLabActivity builtIn(String id) throws Exception {
        TextLabActivity a = room(new Intent().putExtra(TextLabActivity.EXTRA_LOOK_ID, id));
        folderDone();
        return a;
    }

    /** The room closed with nothing kept: the next one must not ask about this one's changes. */
    private void leave(TextLabActivity a) throws Exception {
        ui(() -> {
            field(a.getClass(), "dirty").set(a, false);
            a.finish();
            return null;
        });
        Emu.sleep(1200);
    }

    private static String look(TextLabActivity a) throws Exception { return ui(() -> String.valueOf(get(a, "look"))); }

    private static boolean arrived(TextLabActivity a) {
        try {
            return !"null".equals(look(a)) && ui(() -> ((ViewGroup) get(get(a, "panel"), "tabs")).getChildCount() > 0);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static boolean clean(TextLabActivity a, String was) {
        try {
            return look(a).equals(was) && !dirty(a);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    /** Back, once a window of ours can take it: Android throws a key away while none has the focus (a room took 34 s to show on a busy emulator). */
    private static void backHere() {
        until(90_000, () -> {
            try {
                return ui(() -> {
                    for (View w : android.view.inspector.WindowInspector.getGlobalWindowViews()) if (w.hasWindowFocus()) return true;
                    return false;
                });
            } catch (Exception e) {
                return false;
            }
        });
        back();
    }

    /** How many windows are a menu with this title (each is a window of its own). */
    private static int menus(String title) throws Exception {
        return ui(() -> {
            int n = 0;
            for (View w : android.view.inspector.WindowInspector.getGlobalWindowViews()) if (w.isAttachedToWindow() && titled(w, title)) n++;
            return n;
        });
    }

    private static boolean titled(View v, String title) {
        if (v instanceof android.widget.TextView && v.isShown() && title.contentEquals(((android.widget.TextView) v).getText())) return true;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) if (titled(((ViewGroup) v).getChildAt(i), title)) return true;
        return false;
    }

    private int kept(String name) {
        try {
            return files(name, ".text.json").size();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static boolean dirty(TextLabActivity a) throws Exception { return ui(() -> (Boolean) get(a, "dirty")); }

    private static void knob(TextLabActivity a, double v) throws Exception {
        ui(() -> {
            a.beginChange("TEST slider");
            a.knob("bevel", v);
            a.settled();
            return null;
        });
    }

    private static JSONObject shipped(android.content.Context c, String id) {
        for (TextLookShelf.Item it : TextLookShelf.builtIn(c)) if (id.equals(it.look.optString("id"))) return it.look;
        throw new AssertionError("no built-in look " + id);
    }

    @Test
    public void titleScreenEdges() throws Exception {
        out = Emu.dir("titlescreen-edge");
        rests = false;
        // with the sliders open: the row's few pictures leave this emulator time to draw a saved look's own
        app.getSharedPreferences("textlab", Context.MODE_PRIVATE).edit().putBoolean("simple", false).commit();
        AvatarSendToStudioTest.chooseFolder(app, out, log);
        half();
        String own = put("TEST edge.text.json", new JSONObject(shipped(app, "dust").toString())
                .put("id", "test-edge").put("name", "TEST edge").put("sample", "TEST").toString(2));

        step("5: a look file still being read", () -> {
            TextLabActivity a;
            try (Slow s = new Slow()) {
                a = room(new Intent().putExtra(TextLabActivity.EXTRA_LOOK_FILE, own));
                check("null".equals(look(a)), "5: with a slow folder the room waits for the look it was opened for");
                for (String press : new String[]{"more", "doUndo", "doRedo"}) {
                    step("5: " + press + " before the look is there", () -> {
                        ui(() -> call(a, press));
                        check(true, "5: " + press + " before the look is there does no harm");
                    });
                }
                shot("5-opening");
            }
            check(until(40_000, () -> { try { return look(a).contains("test-edge"); } catch (Exception e) { return false; } }), "5: then the look arrives");
            leave(a);
            TextLabActivity b = room(new Intent().putExtra(TextLabActivity.EXTRA_LOOK_FILE, "Supplies/Looks/TEST gone.text.json"));
            check(until(40_000, () -> { try { return !"null".equals(look(b)); } catch (Exception e) { return false; } }), "5: a look file that is gone: the room shows another look, not an empty screen");
            shot("5-gone");
            leave(b);
        });

        step("4: a shelf look picked for a title", () -> {
            TextLabActivity a = room(new Intent().putExtra(TextLabActivity.EXTRA_TITLE_LOOK, shipped(app, "dust").toString())
                    .putExtra(TextLabActivity.EXTRA_WORDS, "TITLE"));
            folderDone();
            knob(a, 0.123);
            String mine = look(a);
            ui(() -> call(a, "askThenChoose", 4));
            String worn = look(a);
            check(!worn.equals(mine), "4: tapping a look puts it on the title");
            check(dirty(a), "4: and that counts as a change");
            ui(() -> ((View) get(a, "undoBtn")).performClick());
            check(look(a).equals(mine), "4: one Undo brings the title's own look back, slider and all");
            check(ui(() -> get(a, "editing")) == null, "4: and the title wears no shelf look again");
            ui(() -> ((View) get(a, "redoBtn")).performClick());
            check(look(a).equals(worn), "4: Redo puts the picked look on again");
            backHere();
            boolean asked = Emu.find(app.getString(com.fadcam.R.string.textlab_title_ask_title), 30_000) != null;
            shot("1-back-with-changes");
            check(asked && !a.isFinishing(), "1: Back with changes on the title asks first");
            if (asked) backHere();
            Emu.sleep(800);
            ui(() -> call(a, "saveNew", "TEST edge title", null));
            until(240_000, () -> kept("TEST edge title") == 1);   // (its picture is drawn first)
            folderDone();
            check(files("TEST edge title", ".text.json").size() == 1, "4: Save as a new look keeps one");
            check(dirty(a), "4: and the title's change still waits for Use on the title");
            leave(a);
        });

        step("8: Save pressed again while saving", () -> {
            TextLabActivity a = builtIn("shag");
            String name = shipped(app, "shag").optString("name");
            int before = files(name, ".text.json").size();
            try (Slow s = new Slow()) {
                knob(a, 0.2);
                ui(() -> call(a, "save", (Object) null));
                ui(() -> call(a, "save", (Object) null));
                ui(() -> call(a, "setWordsFromJoybot", "TEST two"));
                ui(() -> call(a, "save", (Object) null));
            }
            Emu.sleep(1500);
            folderDone();
            folderDone();
            List<String> now = files(name, ".text.json");
            check(now.size() == before + 1, "8: three presses make one file, not " + (now.size() - before));
            boolean last = false;
            for (String f : now) last |= read(f).contains("TEST two");
            check(last, "8: and it holds the newest change");
            check(!dirty(a), "8: with nothing left unsaved");
            leave(a);
            if (before == 0) bin(now);
        });

        step("7: the font menu", () -> {
            TextLabActivity a = builtIn("dark-steel");
            try (Slow s = new Slow()) {
                ui(() -> call(a, "pickFont"));
                ui(() -> call(a, "pickFont"));
            }
            folderDone();
            String title = "=" + app.getString(com.fadcam.R.string.textlab_font);
            check(Emu.find(title, 8000) != null, "7: the font menu comes when the fonts are read");
            Emu.sleep(1500);
            check(menus(title.substring(1)) == 1, "7: two taps open one menu (" + menus(title.substring(1)) + ")");
            for (int i = 0; i < 4 && menus(title.substring(1)) > 0; i++) { backHere(); Emu.sleep(3000); }
            // on older code this closes the app, so it is only tried where the guard is there
            check(has(a, "fontsComing"), "7: the menu knows it is on its way");
            if (has(a, "fontsComing")) {
                try (Slow s = new Slow()) {
                    ui(() -> call(a, "pickFont"));
                    leave(a);
                }
                folderDone();
                check(true, "7: leaving before the font menu comes does no harm");
            } else leave(a);
        });

        step("colour: Cancel leaves the look alone", () -> {
            TextLabActivity a = builtIn("balloon");
            until(60_000, () -> arrived(a));
            String was = look(a);
            ViewGroup panel = (ViewGroup) get(a, "panel"), tabs = (ViewGroup) get(panel, "tabs");
            View[] sw = new View[1];
            for (int i = 0; i < tabs.getChildCount() && sw[0] == null; i++) {
                final int at = i;
                ui(() -> tabs.getChildAt(at).performClick());
                sw[0] = ui(() -> byDesc((View) get(panel, "body"), d -> d.endsWith(": change the colour")));
            }
            check(sw[0] != null, "colour: a look with a colour of its own to change");
            ui(() -> sw[0].performClick());
            check(Emu.find(app.getString(com.fadcam.R.string.textlab_colour_hue), 30_000) != null, "colour: its sliders open");
            shot("c-colour");
            String hue = app.getString(com.fadcam.R.string.textlab_colour_hue);
            boolean open = true;
            for (int i = 0; i < 4 && open; i++) {                // (a tap on a window not drawn yet goes nowhere: again, as a person would)
                Emu.clickText("=" + app.getString(com.fadcam.R.string.textlab_cancel), 10_000);   // (pressed itself: a tap on a window the emulator has not drawn goes nowhere)
                open = !until(8_000, () -> Emu.find(hue, 300) == null);
            }
            check(!open, "colour: Cancel closes it");
            until(20_000, () -> clean(a, was));
            check(clean(a, was), "colour: open and Cancel: the look is as it was, nothing to save");
            check(!ui(() -> (Boolean) call(get(a, "undo"), "canUndo")), "colour: and nothing to undo");
            leave(a);
        });

        step("rename: to its own name", () -> {
            String[] rel = new String[2];
            CountDownLatch l = new CountDownLatch(1);
            com.fadcam.joyfolder.android.JoyFolderHome.io().execute(() -> {
                rel[0] = TlLookFiles.renamePath(app, own, "TEST edge").rel;
                if (rel[0] != null) rel[1] = TlLookFiles.renamePath(app, rel[0], "TEST Edge").rel;
                l.countDown();
            });
            l.await(60, TimeUnit.SECONDS);
            check(own.equals(rel[0]), "rename: a look given the name it has keeps its file (" + rel[0] + ")");
            check(rel[1] != null && rel[1].endsWith("/TEST Edge.text.json") && read(rel[1]).contains("\"TEST Edge\""), "rename: only its capitals changed (" + rel[1] + ")");
            check(files("TEST edge", ".text.json").size() == files("TEST edge title", ".text.json").size() + 1, "rename: still one file");
        });

        step("10: a pack update across a turn", () -> {
            ActivityInfo info = app.getPackageManager().getActivityInfo(new ComponentName(app, PackOpenActivity.class), 0);
            check((info.configChanges & ActivityInfo.CONFIG_ORIENTATION) != 0, "10: turning the phone leaves the pack's screen as it is");
            File bad = new File(out, "TEST not a pack.joypack");
            try (FileOutputStream o = new FileOutputStream(bad)) { o.write("not a pack".getBytes()); }
            Instrumentation.ActivityMonitor picker = new Instrumentation.ActivityMonitor() {
                @Override
                public Instrumentation.ActivityResult onStartActivity(Intent i) {
                    return Intent.ACTION_OPEN_DOCUMENT.equals(i.getAction())
                            ? new Instrumentation.ActivityResult(Activity.RESULT_OK, new Intent().setData(Uri.fromFile(bad))) : null;
                }
            };
            Emu.ins().addMonitor(picker);
            try {
                PackOpenActivity a = open(PackOpenActivity.class, new Intent(PackOpenActivity.ACTION_PICK_UPDATE)
                        .putExtra(PackOpenActivity.EXTRA_PACK_ID, "test.edge"));
                String says = app.getString(com.fadcam.R.string.textlab_pack_not_openable, "").substring(0, 20);
                check(Emu.find(says, 15_000) != null, "10: the picked file is read and answered");
                ui(() -> { a.recreate(); return null; });
                Emu.sleep(2500);
                check(Emu.find(says, 60_000) != null, "10: closed and reopened by Android, it goes on with the picked file");
                shot("10-pack");
                backHere();
            } finally {
                Emu.ins().removeMonitor(picker);
            }
        });

        bin(files("TEST edge", ".text.json"));
        assertTrue(log.toString(), fails == 0);
    }

    /** What the letters look like: TitleScreenLettersTest runs it (a class has 15 minutes on the emulator). */
    void letters() throws Exception {
        out = Emu.dir("titlescreen-letters");
        AvatarSendToStudioTest.chooseFolder(app, out, log);
        half();
        step("tubes: letters a look has not got", () -> {
            TextLabActivity a = room(new Intent().putExtra(TextLabActivity.EXTRA_LOOK_ID, "neon-sign").putExtra(TextLabActivity.EXTRA_WORDS, JAPANESE));
            folderDone();
            Emu.sleep(3000);
            int[] n = onTubes(a, JAPANESE);
            check(n[0] == 0 && n[1] > 0, "9: a glass-tube look draws words it has no letters for in the plain font (" + n[0] + " left out, " + n[1] + " drawn)");
            shot("9-tubes");
            ui(() -> { call(a, "setWordsFromJoybot", "NEON\u65E5"); return null; });
            n = onTubes(a, "NEON\u65E5");
            check(n[0] == 1 && n[1] > 0, "9: one strange letter among its own it leaves out and counts, so the room can say so (" + n[0] + " left out, " + n[1] + " drawn)");
            shot("9-tubes-one-missing");
            leave(a);
        });
        drawn("hebrew", HEBREW, false, 0.75);
        drawn("arabic", ARABIC, false, 0.75);
        drawn("emoji", EMOJI, false, 0.6);
        drawn("emoji-among-hebrew", "\u05E9\u05DC\u05D9 " + EMOJI + " \u05DC\u05D9", false, 0.6);   // (letters with no holes of their own)
        drawn("hebrew-and-latin", "TV " + HEBREW, false, 0.7);
        StringBuilder many = new StringBuilder();
        while (many.length() < 300) many.append("JOYCREATOR");
        if (exists("cc.joycreator.textlab.TlRuns")) {
            drawn("long-joined", many.toString(), true, 0.5);
            drawn("long", many.toString(), false, 0.5);
        } else {
            check(false, "6: 300 joined letters (not tried: on this code they run the phone out of memory and close the app)");
        }

        bin(files("TEST edge", ".text.json"));
        assertTrue(log.toString(), fails == 0);
    }

    private static boolean exists(String cls) {
        try {
            Class.forName(cls, false, TextLabActivity.class.getClassLoader());
            return true;
        } catch (ClassNotFoundException e) {
            return false;
        }
    }

    // ---- find 9 and 6: what is really drawn ---------------------------------------------------------

    private interface OnStage { void run(Object renderer) throws Exception; }

    /** On the picture's own thread, with its renderer. */
    private void onStage(TextLabActivity a, OnStage job) throws Exception {
        CountDownLatch l = new CountDownLatch(1);
        Exception[] bad = new Exception[1];
        Consumer<Object> c = r -> {
            try {
                job.run(r);
            } catch (Exception e) {
                bad[0] = e;
            } finally {
                l.countDown();
            }
        };
        call(get(a, "stage"), "run", c);
        if (!l.await(180, TimeUnit.SECONDS)) throw new AssertionError("the picture has stopped");
        if (bad[0] != null) throw bad[0];
    }

    /** Once {@code words} are laid out on the stage: how many letters were left out, and how many pieces are drawn. */
    private int[] onTubes(TextLabActivity a, String words) throws Exception {
        int[] n = {-1, 0};
        for (int i = 0; i < 60 && n[0] < 0; i++) {
            onStage(a, r -> {
                if (!words.equals(get(r, "text")) || (Boolean) get(r, "dirty")) return;
                n[0] = (Integer) call(r, "missed");
                n[1] = ((List<?>) get(get(r, "lay"), "letters")).size();
            });
            if (n[0] < 0) Emu.sleep(1000);
        }
        return n;
    }

    /** The words in a solid look: a picture for the eye, and the letters' shapes against Android's own drawing of them. */
    private void drawn(String name, String words, boolean joined, double least) {
        step("9: " + name, () -> {
            JSONObject look = new JSONObject(shipped(app, "dark-steel").toString()).put("id", "test-edge-draw").put("name", "TEST edge draw");
            if (joined) look.getJSONObject("font").put("weld", true);
            String rel = put("TEST edge draw.text.json", look.toString(2));
            TextLabActivity a = room(new Intent().putExtra(TextLabActivity.EXTRA_LOOK_FILE, rel).putExtra(TextLabActivity.EXTRA_WORDS, words));
            folderDone();
            ui(() -> { call(a, "setWordsFromJoybot", words); return null; });
            Emu.sleep(4000);
            boolean[] laid = new boolean[1];
            for (int i = 0; i < 60 && !laid[0]; i++) {          // the words asked for, drawn once, however slow the phone
                onStage(a, r -> laid[0] = words.equals(get(r, "text")) && !(Boolean) get(r, "dirty"));
                if (!laid[0]) Emu.sleep(1000);
            }
            check(laid[0], "9: " + name + ": the words are on the stage");
            int[] size = new int[2];
            Bitmap[] both = new Bitmap[2];
            onStage(a, r -> {
                Object lay = get(r, "lay");
                List<?> letters = (List<?>) get(lay, "letters");
                size[0] = letters.size();
                double field = num(lay, "fieldW"), high = num(lay, "fieldH"), s = Math.min(60, 2400 / field);
                Bitmap got = Bitmap.createBitmap((int) (field * s) + 1, (int) (high * s) + 1, Bitmap.Config.ARGB_8888);
                for (Object l : letters) {
                    Object piece = get(l, "piece"), pic = get(piece, "pic");
                    float[] d = (float[]) get(pic, "d");
                    int w = (int) num(pic, "w"), h = (int) num(pic, "h");
                    size[1] = Math.max(size[1], Math.max(w, h));
                    double x0 = num(l, "x"), y0 = num(l, "y"), cw = num(piece, "cellW"), ch = num(piece, "cellH");
                    for (int y = Math.max(0, (int) (y0 * s)); y < Math.min(got.getHeight(), (y0 + ch) * s); y++) {
                        for (int x = Math.max(0, (int) (x0 * s)); x < Math.min(got.getWidth(), (x0 + cw) * s); x++) {
                            int px = (int) ((x / s - x0) / cw * w), py = (int) ((y / s - y0) / ch * h);   // rows from the bottom
                            if (px >= 0 && py >= 0 && px < w && py < h && d[py * w + px] > 0) got.setPixel(x, got.getHeight() - 1 - y, Color.BLACK);
                        }
                    }
                }
                Object font = fontOf(look);
                Paint p = new Paint((Paint) call(get(r, "glyphs"), "paint", font));
                p.setTextSize((float) s);
                String said = look.getJSONObject("font").optBoolean("caps") ? words.toUpperCase(java.util.Locale.ROOT) : words;
                Bitmap want = Bitmap.createBitmap((int) (p.measureText(said) + 3 * s), (int) (3 * s), Bitmap.Config.ARGB_8888);
                new Canvas(want).drawText(said, (float) s, (float) (2 * s), p);
                both[0] = got;
                both[1] = want;
            });
            Emu.save(both[0], new File(out, "9-" + name + "-shape.png"));
            shot("9-" + name);
            double like = alike(both[0], both[1]);
            check(like >= least, "9: " + name + " is drawn as Android writes it (" + Math.round(like * 100) + "% the same, " + size[0] + " pieces)");
            if (words.contains(EMOJI)) {
                int n = holes(both[0]);
                check(n >= 3, "9: " + name + ": the face has its eyes and mouth (" + n + " openings)");
            }
            check(size[1] <= 2048, "6: " + name + ": no piece is larger than a phone's graphics take (" + size[1] + ")");
            check(!a.isFinishing(), "6: " + name + ": the room goes on");
            leave(a);
        });
    }

    /** How many openings a shape has: empty patches shut in by it. */
    private static int holes(Bitmap b) {
        int w = b.getWidth(), h = b.getHeight(), n = 0;
        int[] px = new int[w * h], todo = new int[w * h];
        b.getPixels(px, 0, w, 0, 0, w, h);
        for (int s = 0; s < px.length; s++) {
            if (px[s] != 0) continue;
            int end = 0;
            boolean out = false;
            todo[end++] = s;
            px[s] = 1;
            for (int i = 0; i < end; i++) {
                int x = todo[i] % w, y = todo[i] / w;
                if (x == 0 || y == 0 || x == w - 1 || y == h - 1) out = true;
                for (int k = 0; k < 4; k++) {
                    int x1 = x + (k == 0 ? 1 : k == 1 ? -1 : 0), y1 = y + (k == 2 ? 1 : k == 3 ? -1 : 0);
                    if (x1 < 0 || y1 < 0 || x1 >= w || y1 >= h || px[y1 * w + x1] != 0) continue;
                    px[y1 * w + x1] = 1;
                    todo[end++] = y1 * w + x1;
                }
            }
            if (!out && end > 4) n++;
        }
        return n;
    }

    private static Object fontOf(JSONObject look) throws Exception {
        java.lang.reflect.Method m = Class.forName("cc.joycreator.textlab.TlText$Font").getDeclaredMethod("of", JSONObject.class);
        m.setAccessible(true);
        return m.invoke(null, look.optJSONObject("font"));
    }

    /** How much two shapes overlap once each is cut to its ink and laid over the other: 1 = the same, 0 = nothing. */
    private static double alike(Bitmap a, Bitmap b) {
        int[] p = ink(a), q = ink(b);
        if (p == null || q == null) return 0;
        int w = 800, h = 60, both = 0, any = 0;
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                boolean i = Color.alpha(a.getPixel(p[0] + (p[2] - p[0]) * x / w, p[1] + (p[3] - p[1]) * y / h)) > 127;
                boolean j = Color.alpha(b.getPixel(q[0] + (q[2] - q[0]) * x / w, q[1] + (q[3] - q[1]) * y / h)) > 127;
                if (i && j) both++;
                if (i || j) any++;
            }
        }
        return any == 0 ? 0 : both / (double) any;
    }

    /** left, top, right, bottom of what is drawn, or null for a blank. */
    private static int[] ink(Bitmap b) {
        int w = b.getWidth(), h = b.getHeight(), l = w, t = h, r = -1, m = -1;
        int[] px = new int[w * h];
        b.getPixels(px, 0, w, 0, 0, w, h);
        for (int i = 0; i < px.length; i++) {
            if ((px[i] >>> 24) <= 127) continue;
            l = Math.min(l, i % w);
            r = Math.max(r, i % w);
            t = Math.min(t, i / w);
            m = Math.max(m, i / w);
        }
        return r < 0 ? null : new int[]{l, t, r + 1, m + 1};
    }
}
