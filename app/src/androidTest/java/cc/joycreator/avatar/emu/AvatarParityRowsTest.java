package cc.joycreator.avatar.emu;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.util.Log;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;

import cc.joycreator.avatar.AvatarRoomActivity;
import cc.joycreator.avatar.file.CharacterAssets;
import cc.joycreator.avatar.file.CharacterDoc;

/**
 * AVA-b, the built-not-phone-tried parity rows (12-17), on the built-in Topps with real taps where a tap is the point: the eye's
 * lids (PARITY 2), the mouth (4/5), the head's angles (6), named shapes (16), named pins (26), Onion skin (29), Round shape (21),
 * the stance row's "+ New" sheet (25), Hold this pose (28), the Show-off loop (35) and the Menu. Body angles (33) and the body
 * map (24) have their own tests. Nothing is changed in the character: lids, mouth, angles, shapes and pins are looked at; the
 * onion and a held pose are view aids, a fold is a view choice, the stance sheet is cancelled, the loop and the hold let go.
 * Pictures: files/avatar-emu/parity-rows/*.png, notes in rows.txt.
 */
@RunWith(AndroidJUnit4.class)
public class AvatarParityRowsTest {
    private final StringBuilder log = new StringBuilder();
    private int fails;
    private AvatarRoomActivity room;
    private File out;

    private void check(boolean ok, String what) {
        log.append(ok ? "PASS  " : "FAIL  ").append(what).append('\n');
        Log.i(Emu.TAG, (ok ? "PASS  " : "FAIL  ") + what);
        if (!ok) fails++;
    }

    @Test
    public void onionRoundStancesShowOff() throws Exception {
        out = Emu.dir("parity-rows");
        Context app = Emu.ins().getTargetContext();
        try {
            AvatarSendToStudioTest.chooseFolder(app, out, log);
        } catch (Throwable t) {
            log.append("(no Joy folder: ").append(t).append(")\n");
        }
        app.startActivity(new Intent(app, AvatarRoomActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        try {
            Emu.sleep(4000);
            room = Emu.resumed(AvatarRoomActivity.class, 60_000);
            Emu.sleep(5000);
            Emu.closeFirstRunDoor(room);
            ui(() -> room.openBuiltIn(CharacterAssets.TOPPS));
            Emu.sleep(3500);
            cards();
            onion();
            round();
            stances();
            hold();
            showOff();
            menu();
        } finally {
            Log.i(Emu.TAG, "parity rows:\n" + log);
            try (java.io.FileWriter w = new java.io.FileWriter(new File(out, "rows.txt"))) {
                w.write(log.toString());
            }
            if (room != null) Emu.ins().runOnMainSync(() -> room.finish());
            Emu.sleep(2000);
        }
        org.junit.Assert.assertEquals("parity rows (see the AvatarEmu log):\n" + log, 0, fails);
    }

    // ── PARITY 2, 4/5, 6, 16, 26: the cards of an eye, the mouth, the head and the body show their tools ──
    private void cards() throws Exception {
        ui(() -> call("selectStage", 0));
        Emu.sleep(1000);
        String eye = idOf("eyeR") != null ? idOf("eyeR") : idOf("eyeL");
        ui(() -> call("openPart", eye));
        Emu.sleep(2500);
        save(Emu.screen(), "02-eye-card");
        boolean lids = onMain(() -> sectionTitle(root(), "Eyelids") != null || byText(root(), "Add eyelids") != null);
        check(lids, "2 an eye's card has Eyelids (or Add eyelids)");
        String mouth = idOf("mouth");
        check(mouth != null, "4/5 Topps has a mouth");
        if (mouth != null) {
            ui(() -> call("openPart", mouth));
            Emu.sleep(2500);
            save(Emu.screen(), "04-mouth-card");
            boolean talks = onMain(() -> sectionTitle(root(), "How it talks") != null || sectionTitle(root(), "Jaw") != null);
            check(talks, "4/5 the mouth's card has How it talks / Jaw");
        }
        String head = idOf("head");
        ui(() -> call("openPart", head));
        Emu.sleep(2500);
        save(Emu.screen(), "06-head-angles");
        String anglesLabel = room.getString(com.fadcam.R.string.avatar_angles_label);
        boolean angles = onMain(() -> sectionTitle(root(), anglesLabel) != null);
        check(angles, "6 the head's card has " + anglesLabel);
        String torso = idOf("torso") != null ? idOf("torso") : idOf("body");
        ui(() -> call("openPart", torso));
        Emu.sleep(2500);
        save(Emu.screen(), "26-body-pins-named");                              // LOOK: the pins carry their names on dark pills
        log.append("(26: pins with names, judged by eye in 26-body-pins-named)\n");
    }

    // ── PARITY 28: Hold this pose in Motion keeps the pose and goes to Set up with the Held pose chip ──
    private void hold() throws Exception {
        ui(() -> call("selectStage", 2));
        Emu.sleep(2000);
        TextView tool = (TextView) get("holdTool");
        boolean shown = onMain(() -> tool != null && tool.isShown());
        check(shown, "28 Motion has Hold this pose");
        if (!shown) return;
        Emu.tap(tool);
        Emu.sleep(2000);
        save(Emu.screen(), "28-pose-held");
        int stage = (Integer) get("stageIndex");
        boolean held = get("heldPose") != null;
        View chip = (View) get("heldChip");
        boolean chipShown = onMain(() -> chip != null && chip.isShown());
        check(held && stage == 0 && chipShown, "28 the pose is held, Set up opens, the Held pose chip shows (held " + held + ", stage " + stage + ", chip " + chipShown + ")");
        if (chipShown) Emu.tap(chip);                                         // let go
        Emu.sleep(800);
        check(get("heldPose") == null, "28 a tap on Held pose lets it go");
    }

    // ── the Menu opens over the room ──
    private void menu() throws Exception {
        ui(() -> call("openMenu"));
        Emu.sleep(2500);
        save(Emu.screen(), "menu");
        boolean open = Emu.find("Topps", 3000) != null;
        check(open, "menu opens and lists the built-in characters");
        Emu.ins().sendKeyDownUpSync(KeyEvent.KEYCODE_BACK);
        Emu.sleep(1000);
    }

    // ── PARITY 29: Onion skin ghosts the other drawings of the set in hand (Set up) ──
    private void onion() throws Exception {
        ui(() -> call("selectStage", 0));
        Emu.sleep(1000);
        String head = idOf("head");
        ui(() -> call("openPart", head));
        Emu.sleep(2500);
        Bitmap off = Emu.screen();
        save(off, "29-onion-off");
        TextView tool = (TextView) get("onionTool");
        boolean shown = onMain(() -> tool != null && tool.isShown());
        check(shown, "29 the Onion skin button is on Set up");
        if (!shown) return;
        Emu.tap(tool);
        Emu.sleep(1500);
        Bitmap on = Emu.screen();
        save(on, "29-onion-on");
        boolean flag = (Boolean) get("onionOn");
        int changed = differ(off, on);
        log.append("(onion: ").append(changed).append(" pixels changed)\n");
        check(flag, "29 a tap turns Onion skin on");
        check(changed > 2000, "29 the other drawings of the head show ghosted (" + changed + " pixels changed)");
        Emu.tap(tool);                                                         // off again
        Emu.sleep(800);
        check(!(Boolean) get("onionOn"), "29 a second tap turns it off");
    }

    // ── PARITY 21: Round shape on a part that holds drawings (Set up) ──
    private void round() throws Exception {
        String folder = firstFolder();
        log.append("(round shape on ").append(folder).append(")\n");
        check(folder != null, "21 Topps has a part with drawings inside (not the head)");
        if (folder == null) return;
        ui(() -> call("openPart", folder));
        Emu.sleep(2500);
        String shapesLabel = room.getString(com.fadcam.R.string.avatar_shapes_label);
        boolean shapes = onMain(() -> sectionTitle(root(), shapesLabel) != null);
        check(shapes, "16 its card has " + shapesLabel);
        View lab = onMain(() -> sectionTitle(root(), "Round shape"));         // (the title, not the header's shortcut chip)
        check(lab != null, "21 its card has the section Round shape");
        if (lab == null) return;
        boolean wasShut = onMain(() -> !cc.joycreator.avatar.ui.CardFolds.isOpen((TextView) lab));
        if (wasShut) {
            ui(() -> scrollTo(lab));
            Emu.sleep(600);
            Emu.tap(onMain(() -> sectionTitle(root(), "Round shape")));
            Emu.sleep(900);
        }
        View tick = onMain(() -> byText(root(), "It turns like a round thing"));
        if (tick != null) ui(() -> scrollTo(tick));
        Emu.sleep(600);
        save(Emu.screen(), "21-round-shape");
        check(tick != null, "21 Round shape offers It turns like a round thing (folded first: " + wasShut + ")");
    }

    // ── PARITY 25: the stance row's "+ New" opens A new stance with its starting points (Arrange) ──
    private void stances() throws Exception {
        ui(() -> call("selectStage", 1));
        Emu.sleep(1500);
        View plus = onMain(() -> byText(root(), "+ New"));
        if (plus != null) ui(() -> scrollTo(plus));
        Emu.sleep(600);
        save(Emu.screen(), "25-stance-row");
        check(plus != null, "25 Arrange's stance row has + New");
        if (plus == null) return;
        Emu.tap(onMain(() -> byText(root(), "+ New")));
        Emu.sleep(1500);
        save(Emu.screen(), "25-new-stance-sheet");
        boolean sitting = Emu.find("Sitting", 4000) != null, crouch = Emu.find("Crouch", 1000) != null,
            lying = Emu.find("Lying down", 1000) != null;
        check(sitting && crouch && lying, "25 A new stance offers Sitting, Crouch, Lying down (" + sitting + ", " + crouch + ", " + lying + ")");
        Emu.ins().sendKeyDownUpSync(KeyEvent.KEYCODE_BACK);                    // cancelled: no stance made
        Emu.sleep(1000);
    }

    // ── PARITY 35: the Show-off loop makes Topps perform by itself (Perform) ──
    private void showOff() throws Exception {
        ui(() -> call("selectStage", 3));
        Emu.sleep(2500);
        Bitmap still1 = Emu.screen();
        Emu.sleep(1200);
        Bitmap still2 = Emu.screen();
        int idle = differ(still1, still2);
        View chip = onMain(() -> byText(root(), "Show-off loop"));
        check(chip != null, "35 Perform has Show-off loop");
        if (chip == null) return;
        ui(() -> scrollTo(chip));
        Emu.sleep(500);
        Emu.tap(onMain(() -> byText(root(), "Show-off loop")));
        Emu.sleep(1500);
        Bitmap a = Emu.screen();
        save(a, "35-show-off-a");
        Emu.sleep(1200);
        Bitmap b = Emu.screen();
        save(b, "35-show-off-b");
        int moving = differ(a, b);
        log.append("(show-off: ").append(moving).append(" pixels changed in 1.2 s, ").append(idle).append(" before it)\n");
        check(moving > Math.max(3000, idle * 3 / 2), "35 with the loop on Topps moves by itself (" + moving + " pixels vs " + idle + " idle)");
        Emu.tap(onMain(() -> byText(root(), "Show-off loop")));                // off again
        Emu.sleep(800);
    }

    // ── helpers ──

    private static int differ(Bitmap x, Bitmap y) {
        if (x == null || y == null || x.getWidth() != y.getWidth() || x.getHeight() != y.getHeight()) return -1;
        int n = 0, w = x.getWidth(), h = x.getHeight();
        int[] rx = new int[w], ry = new int[w];
        for (int j = 0; j < h; j += 2) {
            x.getPixels(rx, 0, w, 0, j, w, 1);
            y.getPixels(ry, 0, w, 0, j, w, 1);
            for (int i = 0; i < w; i += 2) {
                int p = rx[i], q = ry[i];
                int d = Math.abs(((p >> 16) & 255) - ((q >> 16) & 255)) + Math.abs(((p >> 8) & 255) - ((q >> 8) & 255)) + Math.abs((p & 255) - (q & 255));
                if (d > 24) n++;
            }
        }
        return n;
    }

    private void save(Bitmap b, String name) throws Exception {
        log.append(name).append(b == null ? " (no picture)" : "").append('\n');
        if (b != null) Emu.save(b, new File(out, name + ".png"));
    }

    private String firstFolder() {
        String[] got = {null};
        ui(() -> {
            CharacterDoc ch = (CharacterDoc) get("character");
            if (ch != null) ch.walk((n, depth, p) -> {
                if (got[0] == null && depth > 0 && !"head".equals(n.role) && !"art".equals(n.type) && !n.kids.isEmpty()) got[0] = n.id;
            });
        });
        return got[0];
    }

    private String idOf(String role) {
        String[] got = {null};
        ui(() -> {
            CharacterDoc ch = (CharacterDoc) get("character");
            if (ch != null) ch.walk((n, depth, p) -> {
                if (got[0] == null && role.equals(n.role)) got[0] = n.id;
            });
        });
        return got[0];
    }

    private View root() {
        return room.getWindow().getDecorView();
    }

    private static View byText(View v, String text) {
        if (v.isShown() && v instanceof TextView && text.contentEquals(((TextView) v).getText())) return v;
        if (v instanceof ViewGroup)
            for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) {
                View f = byText(((ViewGroup) v).getChildAt(i), text);
                if (f != null) return f;
            }
        return null;
    }

    /** A card section's title (RoomType.label tags it), shown or folded. */
    private static View sectionTitle(View v, String text) {
        if (v instanceof TextView && Boolean.TRUE.equals(v.getTag(com.fadcam.R.id.avatar_section_start))
                && text.contentEquals(((TextView) v).getText()) && v.isShown()) return v;
        if (v instanceof ViewGroup)
            for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) {
                View f = sectionTitle(((ViewGroup) v).getChildAt(i), text);
                if (f != null) return f;
            }
        return null;
    }

    /** Brings a view into the middle of the scroll view around it, as a finger would. */
    private static void scrollTo(View v) {
        for (View a = v; a != null && a.getParent() instanceof View; a = (View) a.getParent()) {
            View p = (View) a.getParent();
            if (p instanceof android.widget.ScrollView || p instanceof androidx.core.widget.NestedScrollView) {
                android.graphics.Rect r = new android.graphics.Rect();
                v.getDrawingRect(r);
                ((ViewGroup) p).offsetDescendantRectToMyCoords(v, r);
                p.scrollTo(0, Math.max(0, r.centerY() - p.getHeight() / 2));
            }
        }
    }

    private interface Get<T> { T get(); }

    private static <T> T onMain(Get<T> g) {
        Object[] r = {null};
        Emu.ins().runOnMainSync(() -> r[0] = g.get());
        @SuppressWarnings("unchecked") T t = (T) r[0];
        return t;
    }

    private void ui(Runnable r) {
        Emu.ins().runOnMainSync(r);
    }

    private void call(String method, Object... args) {
        try {
            for (Method m : AvatarRoomActivity.class.getDeclaredMethods()) {
                if (m.getName().equals(method) && m.getParameterTypes().length == args.length) {
                    m.setAccessible(true);
                    m.invoke(room, args);
                    return;
                }
            }
            log.append("no method ").append(method).append('\n');
        } catch (Exception e) {
            log.append(method).append(" threw ").append(e.getCause() != null ? e.getCause() : e).append('\n');
        }
    }

    /** A field of the room, read on the main thread (directly when already there: a nested runOnMainSync would hang). */
    private Object get(String name) {
        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) return fieldNow(name);
        Object[] r = {null};
        Emu.ins().runOnMainSync(() -> r[0] = fieldNow(name));
        return r[0];
    }

    private Object fieldNow(String name) {
        try {
            Field f = AvatarRoomActivity.class.getDeclaredField(name);
            f.setAccessible(true);
            return f.get(room);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }
}
