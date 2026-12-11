package cc.joycreator.avatar.emu;

import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.Base64;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import cc.joycreator.avatar.AvatarRoomActivity;
import cc.joycreator.avatar.file.CharacterDoc;
import cc.joycreator.avatar.file.CharacterStore;
import cc.joycreator.avatar.file.ClassicCharacter;
import cc.joycreator.avatar.file.LooseCharacter;

/**
 * W1-P056 and W1-P056b, the phone look owed: a classic character (built by {@link ClassicCharacter}, as the classic room's
 * characters and SpriteLab's Build a rig are copied) comes into the new room with its poses as stance buttons and a mouth with one
 * drawing per sound. A TEST character ("TEST classic look", never saved by the test; if an autosave wrote it, it is removed at the
 * end) with two poses, Wave and Lean; on Perform Hold to talk babbles, a take is recorded while it talks and played back, then each
 * stance button drops its pose on the take and the stage is photographed (it must change: Perform's poses go on a take). Each mouth drawing is painted one pure colour, so a
 * photograph says which drawing shows: several different ones must show while it talks. No microphone, no person.
 * Pictures: files/avatar-emu/classic-look/NN-name.png; PASS/FAIL lines under the AvatarEmu tag.
 */
@RunWith(AndroidJUnit4.class)
public class AvatarClassicLookTest {
    private static final String NAME = "TEST classic look";
    /** The mouth drawings' colours: resting, then one per sound. */
    private static final String[] SHAPES = {"REST", "Aa", "Ee", "Oh", "M", "S"};
    private static final int[] COLOURS = {0xFFFF8000, 0xFFFF0000, 0xFF00FF00, 0xFF0000FF, 0xFFFFFF00, 0xFFFF00FF};

    private AvatarRoomActivity room;
    private File out;
    private final StringBuilder problems = new StringBuilder();

    @Test
    public void aClassicCharactersPosesAndMouthWorkInTheNewRoom() throws Exception {
        out = Emu.dir("classic-look");
        Emu.watchMainThread();
        Emu.turn();
        Context app = Emu.ins().getTargetContext().getApplicationContext();
        app.startActivity(new Intent(app, AvatarRoomActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        try {
            room = Emu.resumed(AvatarRoomActivity.class, 60_000);
            Emu.sleep(4000);
            Emu.closeFirstRunDoor(room);
            final CharacterDoc test = CharacterDoc.parse(classic().toString());
            ui(() -> {
                invoke("adopt", new Class<?>[]{CharacterDoc.class, String.class, boolean.class}, test, null, true);
                invoke("showCharacter", new Class<?>[0]);
            });
            Emu.sleep(2500);
            CharacterDoc on = (CharacterDoc) get("character");
            line(NAME.equals(on.name), "the classic TEST character is on the stage", on.name);
            ui(() -> invoke("selectStage", new Class<?>[]{int.class}, 3));          // Perform
            Emu.sleep(2000);
            Bitmap rest = shot("01-perform-rest");
            line(mouthShown(rest) == 0, "at rest the resting mouth shows", "mouth " + name(mouthShown(rest)));
            int n = 2;

            Object inputs = get("inputs");
            Set<String> live = new LinkedHashSet<>();
            ui(() -> call(inputs, "talk", true));
            for (int i = 0; i < 12; i++) {
                Emu.sleep(220);
                Bitmap f = Emu.screen();
                int m = mouthShown(f);
                live.add(name(m));
                if (i % 4 == 0) Emu.save(f, new File(out, String.format(Locale.US, "%02d-talking-%d.png", n++, i)));
            }
            ui(() -> call(inputs, "talk", false));
            line(live.size() >= 3, "Hold to talk shows several mouth drawings, not one open mouth", live.toString());

            ui(() -> room.toggleRecord());                                       // a take recorded while it talks, then played
            Emu.sleep(500);
            ui(() -> call(inputs, "talk", true));
            Emu.sleep(2500);
            ui(() -> call(inputs, "talk", false));
            Emu.sleep(400);
            ui(() -> room.toggleRecord());
            Emu.sleep(1200);
            Set<String> played = new LinkedHashSet<>();
            ui(() -> room.togglePlay());
            for (int i = 0; i < 12; i++) {
                Emu.sleep(220);
                Bitmap f = Emu.screen();
                played.add(name(mouthShown(f)));
                if (i % 4 == 1) Emu.save(f, new File(out, String.format(Locale.US, "%02d-take-playing-%d.png", n++, i)));
            }
            ui(() -> room.togglePlay());
            line(played.size() >= 3, "the recorded take plays the mouth back through several drawings", played.toString());
            Emu.sleep(800);
            Bitmap rest2 = shot(String.format(Locale.US, "%02d-take-stopped", n++));
            Bitmap before = rest2;
            for (String stance : new String[]{"Wave", "Lean"}) {
                TextView b = text(stance);
                line(b != null, "Perform has a button for the classic pose “" + stance + "”", null);
                if (b == null) continue;
                Emu.tap(b);
                Emu.sleep(1800);
                Bitmap after = shot(String.format(Locale.US, "%02d-stance-%s", n++, stance.toLowerCase(Locale.US)));
                int moved = changed(before, after);
                line(moved > 1500, "the stance “" + stance + "” moves the character (" + moved + " stage pixels changed)", null);
                before = after;
                Emu.tap(b);                                                      // (Perform drops a pose on the take; a second tap, if it holds)
                Emu.sleep(1200);
            }


            shot(String.format(Locale.US, "%02d-after", n));
            Log.i(Emu.TAG, "CLASSIC done");
            assertTrue(problems.toString(), problems.length() == 0);
        } finally {
            if (room != null) {
                Object path = get("characterPath");
                if (path instanceof String && NAME.equals(((CharacterDoc) get("character")).name)) {
                    boolean gone = CharacterStore.remove(room, (String) path);
                    Log.i(Emu.TAG, "INFO an autosave wrote the TEST character; removed " + gone);
                }
                ui(() -> room.finish());
            }
        }
    }

    // ── the TEST character: a body, a head, a left arm with pins, a mouth drawn once per sound; poses Wave and Lean ──

    private static JSONObject classic() throws Exception {
        List<ClassicCharacter.Part> parts = new ArrayList<>();
        parts.add(new ClassicCharacter.Part("body", 0, pic("body", 80, 110, 0xFF2F6F73, false)));
        parts.add(new ClassicCharacter.Part("armL", 1, pic("armL", 26, 80, 0xFF4F9A8F, false),
                Arrays.asList(new float[]{0.5f, 0.08f}, new float[]{0.5f, 0.5f}, new float[]{0.5f, 0.92f})));
        parts.add(new ClassicCharacter.Part("head", 2, pic("head", 80, 70, 0xFF7FB8A4, true)));
        ClassicCharacter.Part mouth = new ClassicCharacter.Part("mouth", 3, mouthPic(0),
                Arrays.asList(new float[]{0f, 0.5f}, new float[]{1f, 0.5f}));
        for (int i = 1; i < SHAPES.length; i++) mouth.shapes.put(SHAPES[i], mouthPic(i));
        parts.add(mouth);
        ClassicCharacter.Pose wave = new ClassicCharacter.Pose("Wave");
        wave.parts.put("armL", new float[]{-0.05f, -0.12f, 1f, -120f});
        ClassicCharacter.Pose lean = new ClassicCharacter.Pose("Lean");
        lean.parts.put("head", new float[]{0.08f, 0.02f, 1f, 18f});
        lean.parts.put("mouth", new float[]{0.08f, 0.02f, 1f, 18f});
        JSONObject doc = ClassicCharacter.build(NAME, "test:classic-look", parts, Arrays.asList(wave, lean));
        if (doc == null) throw new AssertionError("ClassicCharacter.build made nothing");
        return doc;
    }

    private static LooseCharacter.Pic pic(String name, int w, int h, int colour, boolean round) {
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(colour);
        RectF r = new RectF(2, 2, w - 2, h - 2);
        if (round) c.drawOval(r, p);
        else c.drawRoundRect(r, 18, 18, p);
        return new LooseCharacter.Pic(name, w, h, dataUrl(b));
    }

    /** Each mouth drawing a different shape in its own pure colour (filled, so a photograph finds it). */
    private static LooseCharacter.Pic mouthPic(int i) {
        int w = 70, h = 44;
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(COLOURS[i]);
        switch (i) {
            case 0: c.drawRoundRect(new RectF(6, 17, w - 6, 27), 5, 5, p); break;          // resting: a closed line
            case 1: c.drawOval(new RectF(10, 2, w - 10, h - 2), p); break;                 // Aa: tall open
            case 2: c.drawRoundRect(new RectF(2, 12, w - 2, h - 12), 10, 10, p); break;    // Ee: wide
            case 3: c.drawOval(new RectF(20, 6, w - 20, h - 6), p); break;                 // Oh: round
            case 4: c.drawRoundRect(new RectF(8, 15, w - 8, 29), 7, 7, p); break;          // M: lips pressed
            default: c.drawRoundRect(new RectF(6, 13, w - 6, 31), 4, 4, p); break;         // S: teeth
        }
        return new LooseCharacter.Pic("mouth " + SHAPES[i], w, h, dataUrl(b));
    }

    private static String dataUrl(Bitmap b) {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        b.compress(Bitmap.CompressFormat.PNG, 100, o);
        return "data:image/png;base64," + Base64.encodeToString(o.toByteArray(), Base64.NO_WRAP);
    }

    // ── reading the photographs ──

    /** Which mouth drawing shows: the index of the pure colour with the most pixels on the stage, or -1 when none shows. */
    private int mouthShown(Bitmap s) {
        int[] r = stageRect();
        int[] count = new int[COLOURS.length];
        for (int y = r[1]; y < r[3]; y += 2)
            for (int x = r[0]; x < r[2]; x += 2) {
                int c = s.getPixel(x, y);
                for (int k = 0; k < COLOURS.length; k++)
                    if (near(c, COLOURS[k])) { count[k]++; break; }
            }
        int best = -1;
        for (int k = 0; k < count.length; k++) if (count[k] > 12 && (best < 0 || count[k] > count[best])) best = k;
        return best;
    }

    private static boolean near(int a, int b) {
        return Math.abs(Color.red(a) - Color.red(b)) < 40 && Math.abs(Color.green(a) - Color.green(b)) < 40 && Math.abs(Color.blue(a) - Color.blue(b)) < 40;
    }

    private static String name(int k) {
        return k < 0 ? "none" : SHAPES[k];
    }

    private int changed(Bitmap a, Bitmap b) {
        int[] r = stageRect();
        int n = 0;
        for (int y = r[1]; y < r[3]; y += 2)
            for (int x = r[0]; x < r[2]; x += 2) {
                int p = a.getPixel(x, y), q = b.getPixel(x, y);
                if (Math.abs(Color.red(p) - Color.red(q)) + Math.abs(Color.green(p) - Color.green(q)) + Math.abs(Color.blue(p) - Color.blue(q)) > 60) n++;
            }
        return n;
    }

    private int[] stageRect() {
        int[] r = new int[4];
        ui(() -> {
            View gl = (View) get("glStage");
            int[] at = new int[2];
            gl.getLocationOnScreen(at);
            r[0] = Math.max(0, at[0]);
            r[1] = Math.max(0, at[1]);
            r[2] = at[0] + gl.getWidth();
            r[3] = at[1] + gl.getHeight();
        });
        return r;
    }

    private Bitmap shot(String name) throws Exception {
        Bitmap b = Emu.screen();
        Emu.save(b, new File(out, name + ".png"));
        return b;
    }

    private void line(boolean ok, String what, String detail) {
        String s = (ok ? "PASS  " : "FAIL  ") + what + (detail == null ? "" : " (" + detail + ")");
        Log.i(Emu.TAG, s);
        if (!ok) problems.append(s).append('\n');
    }

    /** A shown TextView whose text is exactly {@code label}, or null. */
    private TextView text(String label) {
        TextView[] found = new TextView[1];
        ui(() -> find(room.getWindow().getDecorView(), label, found));
        return found[0];
    }

    private static void find(View v, String label, TextView[] found) {
        if (found[0] != null) return;
        if (v instanceof TextView && v.isShown() && label.equalsIgnoreCase(String.valueOf(((TextView) v).getText()).trim())) { found[0] = (TextView) v; return; }
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) find(((ViewGroup) v).getChildAt(i), label, found);
    }

    // ── the room's own fields and methods, by name (no test hooks in the app) ──

    private void ui(Runnable r) {
        Emu.ins().runOnMainSync(r);
    }

    private Object get(String name) {
        try {
            for (Class<?> c = room.getClass(); c != null; c = c.getSuperclass()) {
                try {
                    Field f = c.getDeclaredField(name);
                    f.setAccessible(true);
                    return f.get(room);
                } catch (NoSuchFieldException ignored) {
                }
            }
            throw new NoSuchFieldException(name);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    private void invoke(String name, Class<?>[] types, Object... args) {
        try {
            Method m = AvatarRoomActivity.class.getDeclaredMethod(name, types);
            m.setAccessible(true);
            m.invoke(room, args);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    private static void call(Object o, String name, boolean arg) {
        try {
            o.getClass().getMethod(name, boolean.class).invoke(o, arg);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }
}
