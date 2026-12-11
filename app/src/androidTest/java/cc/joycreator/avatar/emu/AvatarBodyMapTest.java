package cc.joycreator.avatar.emu;

import static org.junit.Assert.assertEquals;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Intent;
import android.graphics.Bitmap;
import android.util.Log;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.lang.reflect.Field;
import java.util.Set;

import cc.joycreator.avatar.AvatarRoomActivity;
import cc.joycreator.avatar.file.CharacterDoc;
import cc.joycreator.avatar.ui.BodyMap;

/**
 * Every zone of Set up's body map tapped on Topps (parity audit item 1, 12-05): Head, Body, both arms, both legs, the tail, the
 * ground bar, and the plus of every empty zone. On the phone build of 12-05 a tap on Body killed the app (the elbow-flip arrow
 * asked for a limb's pin names on the body, PinsLayer.dots); this test then dies with the process. Each tap must leave the room
 * open, a zone with a part must put that part in hand (and draw its pins for a second), and an empty zone's plus must ask for
 * pictures (the file picker is caught, not shown). Pictures: pictures/bodymap/*.png.
 */
@RunWith(AndroidJUnit4.class)
public class AvatarBodyMapTest {
    private static final String TAG = Emu.TAG;
    private final StringBuilder log = new StringBuilder();
    private final StringBuilder problems = new StringBuilder();
    private AvatarRoomActivity room;
    private File out;

    @Test
    public void everyZoneOfTheBodyMapTaps() throws Exception {
        out = Emu.dir("bodymap");
        Emu.watchMainThread();
        // the file picker is caught and answered "cancelled" (no picker opens); everything else starts as usual. (An IntentFilter
        // monitor also matched the room's own start, which has no action: the first run never saw the room.)
        Instrumentation.ActivityMonitor picker = new Instrumentation.ActivityMonitor() {
            @Override
            public Instrumentation.ActivityResult onStartActivity(Intent intent) {
                return Intent.ACTION_OPEN_DOCUMENT.equals(intent.getAction())
                        ? new Instrumentation.ActivityResult(Activity.RESULT_CANCELED, null) : null;
            }
        };
        Emu.ins().addMonitor(picker);
        Emu.ins().getTargetContext().startActivity(new Intent(Emu.ins().getTargetContext(), AvatarRoomActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        try {
            Emu.sleep(4000);
            room = Emu.resumed(AvatarRoomActivity.class, 60_000);
            Emu.sleep(6000);                                                     // (Topps loads and the stage draws)
            String[] zones = {"head", "body", "armL", "armR", "legL", "legR", "tail", "ground"};
            for (String z : zones) {
                setUp();
                BodyMap map = map();
                if (map == null) {
                    problems.append("no body map before ").append(z).append('\n');
                    continue;
                }
                @SuppressWarnings("unchecked") Set<String> has = (Set<String>) field(map, "has");
                boolean full = has.contains(z) || "ground".equals(z);
                float[] at = point(map, z, false);
                int hitsBefore = picker.getHits();
                tap(map, at);
                Emu.sleep(1500);                                                 // (the stage draws the part's pins: the 12-05 crash)
                Activity now = Emu.resumed();
                if (now != room) problems.append("tapping ").append(z).append(" left the room (").append(now).append(")\n");
                String role = roleInHand();
                int stageIndex = (Integer) get("stageIndex");
                log.append(z).append(full ? " (has a part)" : " (empty)").append(": in hand ").append(role)
                        .append(", stage ").append(stageIndex).append(", picker asked ").append(picker.getHits() - hitsBefore).append('\n');
                shot("tap-" + z);
                if ("ground".equals(z)) {
                    if (stageIndex != 2) problems.append("the ground bar did not open Motion (stage ").append(stageIndex).append(")\n");
                } else if (full) {
                    if ("body".equals(z)) {
                        // 12-06, 8f4faf959: the Body zone opens the whole character's card (the pilot's zoneNode('body')), nothing in hand,
                        // and the map lights Body: the check is that, and that it did not put some other part in hand
                        BodyMap after = map();
                        String lit = after == null ? null : (String) field(after, "chosen");
                        if (role != null) problems.append("tapping body put ").append(role).append(" in hand (the whole character's card has none)\n");
                        if (!"body".equals(lit)) problems.append("tapping body did not light the Body zone (lit: ").append(lit).append(")\n");
                    } else if (!z.equals(role)) {
                        problems.append("tapping ").append(z).append(" put ").append(role).append(" in hand\n");
                    }
                } else if (picker.getHits() == hitsBefore) {
                    problems.append("tapping the empty ").append(z).append(" did not ask for pictures\n");
                }
                if (!full) {                                                     // and its plus, out by its name
                    setUp();
                    map = map();
                    if (map == null) continue;
                    hitsBefore = picker.getHits();
                    tap(map, point(map, z, true));
                    Emu.sleep(1200);
                    if (Emu.resumed() != room) problems.append("the plus of ").append(z).append(" left the room\n");
                    log.append(z).append(" plus: picker asked ").append(picker.getHits() - hitsBefore).append('\n');
                    if (picker.getHits() == hitsBefore) problems.append("the plus of the empty ").append(z).append(" did not ask for pictures\n");
                }
            }
        } finally {
            Emu.ins().removeMonitor(picker);
            Log.i(TAG, "body map:\n" + log + "problems:\n" + problems);
            try (java.io.FileWriter w = new java.io.FileWriter(new File(out, "bodymap.txt"))) {
                w.write(log + "problems:\n" + problems);
            }
            if (room != null) Emu.ins().runOnMainSync(() -> room.finish());
        }
        assertEquals("body map taps:\n" + log, "", problems.toString());
    }

    /** Back to Set up with nothing in hand (the character's own level), where the body map shows. */
    private void setUp() throws Exception {
        ui(() -> {
            try {
                java.lang.reflect.Method m = AvatarRoomActivity.class.getDeclaredMethod("selectStage", int.class);
                m.setAccessible(true);
                m.invoke(room, 0);
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
            String id = (String) get("inHand");
            if (id != null) room.inHand(id);                                     // (inHand toggles: the same id puts it away)
        });
        Emu.sleep(900);
    }

    private BodyMap map() {
        View[] f = {null};
        ui(() -> f[0] = firstOf(room.findViewById(android.R.id.content), BodyMap.class));
        return (BodyMap) f[0];
    }

    /** The zone's middle (or its name and plus) in the map's pixels, from the map's own drawing table. */
    private static float[] point(BodyMap map, String zone, boolean plus) throws Exception {
        boolean four = (Boolean) field(map, "four");
        Field t = BodyMap.class.getDeclaredField(four ? "FOUR" : "TWO");
        t.setAccessible(true);
        for (Object[] z : (Object[][]) t.get(null)) {
            if (!zone.equals(z[0])) continue;
            float[] v = (float[]) z[2];
            float x, y;
            if (plus) {
                x = (Float) z[3];
                y = (Float) z[4];
            } else if ("R".equals(z[1])) {
                x = v[0] + v[2] / 2;
                y = v[1] + v[3] / 2;
            } else if ("C".equals(z[1])) {
                x = v[0];
                y = v[1];
            } else if ("Q".equals(z[1])) {
                x = v[2] * 0.5f + (v[0] + v[4]) * 0.25f;
                y = v[3] * 0.5f + (v[1] + v[5]) * 0.25f;
            } else {
                x = (v[0] + v[2]) / 2;
                y = (v[1] + v[3]) / 2;
            }
            return new float[]{x * map.getWidth() / 104f, y * map.getHeight() / 124f};      // (the pilot's small map: viewBox 0 0 104 124)
        }
        throw new AssertionError("no zone " + zone);
    }

    /** A real tap on the map at its own pixels (down, up). */
    private void tap(View map, float[] p) {
        ui(() -> {
            long t = android.os.SystemClock.uptimeMillis();
            MotionEvent dn = MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, p[0], p[1], 0);
            MotionEvent up = MotionEvent.obtain(t, t + 40, MotionEvent.ACTION_UP, p[0], p[1], 0);
            map.dispatchTouchEvent(dn);
            map.dispatchTouchEvent(up);
            dn.recycle();
            up.recycle();
        });
    }

    private String roleInHand() {
        String[] r = {null};
        ui(() -> {
            CharacterDoc d = (CharacterDoc) get("character");
            String id = (String) get("inHand");
            CharacterDoc.Node h = id == null || d == null ? null : d.find(id);
            r[0] = h == null ? null : h.role;
        });
        return r[0];
    }

    private void shot(String name) throws Exception {
        Bitmap s = Emu.screen();
        if (s == null) return;
        Emu.save(s, new File(out, name + ".png"));
        s.recycle();
    }

    private static View firstOf(View v, Class<?> type) {
        if (type.isInstance(v) && v.isShown()) return v;
        if (v instanceof ViewGroup)
            for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) {
                View f = firstOf(((ViewGroup) v).getChildAt(i), type);
                if (f != null) return f;
            }
        return null;
    }

    private void ui(Runnable r) {
        Emu.ins().runOnMainSync(r);
    }

    private Object get(String name) {
        try {
            return field(room, name);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    private static Object field(Object o, String name) throws Exception {
        Field f = o.getClass().getDeclaredField(name);
        f.setAccessible(true);
        return f.get(o);
    }
}
