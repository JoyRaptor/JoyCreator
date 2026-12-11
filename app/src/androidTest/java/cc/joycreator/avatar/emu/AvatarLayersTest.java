package cc.joycreator.avatar.emu;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.recyclerview.widget.RecyclerView;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

import cc.joycreator.avatar.AvatarRoomActivity;

/**
 * Checklist item 42 (lane F, 12-05): Layers as the pilot's list: fold arrows, a picture for every layer (groups too), part tags
 * (LEFT ARM, HEAD, BODY), hidden layers dimmed, the pilot's 30 dp rows. On the audited build rows were 44 dp, groups had no
 * picture, there were no tags and no arrows. Topps in Set up with Layers shown; picture: pictures/layers/layers.png.
 */
@RunWith(AndroidJUnit4.class)
public class AvatarLayersTest {
    private AvatarRoomActivity room;
    private final StringBuilder log = new StringBuilder("layers\n");

    @Test
    public void layersRowsAsThePilots() throws Exception {
        Context app = Emu.ins().getTargetContext();
        File out = Emu.dir("layers");
        try {
            app.startActivity(new Intent(app, AvatarRoomActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            Emu.sleep(4000);
            room = Emu.resumed(AvatarRoomActivity.class, 60_000);
            Emu.sleep(5000);
            ui(() -> call("selectStage", 0));
            Emu.sleep(600);
            ui(() -> call("setLayersShown", true));
            Emu.sleep(2000);
            Bitmap s = Emu.screen();
            if (s != null) Emu.save(s, new File(out, "layers.png"));
            RecyclerView list = (RecyclerView) field(room, "layers");
            assertNotNull("the room has its layers list", list);
            float dp = app.getResources().getDisplayMetrics().density;
            List<String> tags = new ArrayList<>();
            int[] counts = new int[4];                       // rows, rows with a picture, rows with an arrow, tall rows
            View[] firstArrow = {null};
            ui(() -> {
                for (int i = 0; i < list.getChildCount(); i++) {
                    View row = list.getChildAt(i);
                    counts[0]++;
                    if (row.getHeight() > Math.round(32 * dp)) counts[3]++;
                    List<View> all = new ArrayList<>();
                    flat(row, all);
                    boolean pic = false;
                    StringBuilder line = new StringBuilder();
                    for (View v : all) {
                        if (v instanceof ImageView && ((ImageView) v).getDrawable() != null) pic = true;
                        if (v instanceof TextView && v.getVisibility() == View.VISIBLE) {
                            String t = ((TextView) v).getText().toString();
                            if (t.equals("chevron_right") || t.equals("expand_more")) {   // (Studio's icon font, look ruling 12-11: was the typed ▸ ▾)
                                counts[2]++;
                                if (firstArrow[0] == null) firstArrow[0] = v;
                            }
                            if (t.length() > 1 && t.equals(t.toUpperCase()) && t.matches(".*[A-Z].*") && !t.startsWith("visibility")) tags.add(t);
                            line.append(t).append(" | ");
                        }
                    }
                    if (pic) counts[1]++;
                    log.append(row.getHeight()).append("px ").append(pic ? "pic " : "nopic ").append(line).append('\n');
                }
            });
            log.append("rows ").append(counts[0]).append(", with a picture ").append(counts[1]).append(", arrows ").append(counts[2])
                    .append(", taller than 32 dp ").append(counts[3]).append(", tags ").append(tags).append('\n');
            assertTrue("the room's card corner is Studio's (RoomLook keeps it as a number for the PC tests)", cc.joycreator.avatar.ui.RoomLook.CARD_RADIUS_DP == com.fadcam.ui.faditor.SheetKit.ROW_RADIUS_DP);
            assertTrue("Layers lists rows", counts[0] > 3);
            // AVA-q: Layers says its own lines, as the pilot's: the pill, and the head under the four-way row instead of the card's shortcuts
            String[] head = new String[3];
            ui(() -> {
                try {
                    head[0] = String.valueOf(((TextView) field(room, "hintPill")).getText());
                    Object map = field(room, "headMap");
                    TextView line = (TextView) field(map, "layersLine");
                    head[1] = line.getVisibility() == View.VISIBLE ? String.valueOf(line.getText()) : "(hidden)";
                    head[2] = String.valueOf(((View) field(map, "jumpScroll")).getVisibility() == View.VISIBLE);
                } catch (Exception e) {
                    throw new RuntimeException(e);
                }
            });
            log.append("pill: ").append(head[0]).append("\nhead line: ").append(head[1]).append("\ncard shortcuts shown: ").append(head[2]).append('\n');
            assertTrue("the pill says Layers' line, not the hidden card's: " + head[0], head[0].startsWith("Layers."));
            assertTrue("the head says what Layers is: " + head[1], head[1].startsWith("Every layer of the file"));
            assertTrue("the hidden card's shortcuts are not under the four-way row", "false".equals(head[2]));
            assertTrue("every row is the pilot's 30 dp, none taller than 32 dp (" + counts[3] + " are)", counts[3] == 0);
            assertTrue("every layer has its picture, groups too (" + counts[1] + " of " + counts[0] + ")", counts[1] == counts[0]);
            assertTrue("layers that hold others have fold arrows", counts[2] > 0);
            assertTrue("rows carry part tags like HEAD or BODY: " + tags, tags.contains("HEAD") || tags.contains("BODY") || tags.contains("LEFT ARM"));
            // a fold arrow folds: the list changes length
            int before = list.getAdapter().getItemCount();
            ui(() -> firstArrow[0].performClick());
            Emu.sleep(600);
            int after = list.getAdapter().getItemCount();
            log.append("fold: ").append(before).append(" rows, then ").append(after).append('\n');
            assertTrue("a fold arrow opens or folds its layer (" + before + " then " + after + ")", before != after);
            ui(() -> firstArrow[0].performClick());
            Emu.sleep(600);
        } finally {
            Log.i(Emu.TAG, log.toString());
            try (java.io.FileWriter w = new java.io.FileWriter(new File(out, "layers.txt"))) {
                w.write(log.toString());
            }
            if (room != null) Emu.ins().runOnMainSync(() -> room.finish());
        }
    }

    private static void flat(View v, List<View> out) {
        out.add(v);
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) flat(((ViewGroup) v).getChildAt(i), out);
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
            throw new AssertionError("no method " + method);
        } catch (ReflectiveOperationException e) {
            throw new RuntimeException(e);
        }
    }

    private static Object field(Object o, String name) throws Exception {
        Field f = o.getClass().getDeclaredField(name);
        f.setAccessible(true);
        return f.get(o);
    }
}
