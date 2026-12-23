package cc.joycreator.avatar.emu;

import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.lang.reflect.Field;
import java.util.List;
import java.util.function.BooleanSupplier;

import cc.joycreator.avatar.AvatarRoomActivity;
import cc.joycreator.avatar.file.CharacterDoc;
import cc.joycreator.avatar.file.CharacterStore;
import cc.joycreator.avatar.file.ClassicImport;
import cc.joycreator.avatar.file.FirstRunRule;
import cc.joycreator.avatar.file.StarterOps;
import cc.joycreator.avatar.ui.FirstRunDoor;
import cc.joycreator.avatar.ui.GuidedWalkView;
import cc.joycreator.avatar.ui.RoomEdit;

/**
 * AVA-i (owner 12-10, door C + path B) in the REAL room by real taps, started as a person's door starts it (a plain intent):
 * <ol>
 *   <li>first visit (the one-time flag cleared, no character of your own): Topps on the stage in Perform, and the card with Draw it in
 *   JoyBrush, Bring pictures or a PSD, Play with Topps (each with its hover label) and Joybot's line; no Start a blank page card;</li>
 *   <li>Play with Topps closes the card and Topps keeps moving; Draw it in JoyBrush opens a new JoyBrush drawing (the intent is read,
 *   not started); Bring pictures or a PSD opens the room's own Create new avatar doors;</li>
 *   <li>second visit: no card;</li>
 *   <li>Joybot's walk-through from the card: Body (Pip), Face (Topps's face), Colours (Sea), each changes the character and is ONE
 *   undo step with its plain name; one Undo takes the colours back only;</li>
 *   <li>stopping midway (after the body) keeps a character that moves.</li>
 * </ol>
 * Screenshots to files/avatar-emu/firstrun/NN-name.png; PASS/FAIL lines to AvatarEmu. {@code -e fault door} plants the flag as
 * already shown before the first visit: the first-visit checks must FAIL. Run it on its own (tests=AvatarFirstRunDoorTest): a
 * character left in the folder by another test means it is not a first visit.
 */
@RunWith(AndroidJUnit4.class)
public class AvatarFirstRunDoorTest {
    private final StringBuilder log = new StringBuilder();
    private int fails;
    private File out;

    @Test
    public void firstRunDoorAndJoybotsWalk() throws Exception {
        Context app = Emu.ins().getTargetContext();
        out = Emu.dir("firstrun");
        SharedPreferences prefs = app.getSharedPreferences(FirstRunRule.PREFS, Context.MODE_PRIVATE);
        boolean faultDoor = "door".equals(Emu.fault());
        log.append("first-run door, fault=").append(Emu.fault()).append('\n');
        try {
            int own = CharacterStore.list(app).size() + ClassicImport.notCopied(app).size();
            check(own == 0, "fresh app data: no character of your own (" + own + ")");

            // ── 1. the first visit ──
            prefs.edit().putBoolean(FirstRunRule.SHOWN, faultDoor).commit();     // (fault=door: as if it had been shown)
            try (ActivityScenario<AvatarRoomActivity> sc = ActivityScenario.launch(door(app))) {
                AvatarRoomActivity a = Emu.resumed(AvatarRoomActivity.class, 60_000);
                boolean shown = until(() -> FirstRunDoor.showing(a), 10_000);
                View doorCard = layer(a, FirstRunDoor.LAYER_TAG);
                if (doorCard != null) Emu.untilTouchable(doorCard, 15_000);     // (the first frame of a cold start: the shot waits for the screen)
                Emu.sleep(2000);                                                 // (the card's rise)
                final View toppsCard = byDesc(layer(a, FirstRunDoor.LAYER_TAG), a.getString(R.string.avatar_door_topps_hover, a.getString(R.string.avatar_topps)));
                boolean littleTopps = until(() -> toppsCard != null && picIn(toppsCard), 20_000);   // (drawn off the main thread)
                shot("01-first-visit");
                View cardOfDoor = doorCard instanceof android.view.ViewGroup ? ((android.view.ViewGroup) doorCard).getChildAt(0) : null;
                check(cardOfDoor != null && cardOfDoor.getAlpha() == 1f && !(cardOfDoor.getBackground() instanceof android.graphics.drawable.GradientDrawable),
                        "...the room is blurred behind the card: the panel's words do not show through (a plain fill lets them)");
                check(littleTopps, "...Play with Topps shows a little Topps");
                check(shown, "first visit: the door's card is over the room");
                CharacterDoc d = (CharacterDoc) field(a, "character");
                check(d != null && a.getString(R.string.avatar_topps).equals(d.name) && (Integer) field(a, "stageIndex") == 3,
                        "...Topps comes first, in Perform, ready to play");
                View layer = layer(a, FirstRunDoor.LAYER_TAG);
                View jb = byDesc(layer, a.getString(R.string.avatar_door_joybrush_hover));
                View pics = byDesc(layer, a.getString(R.string.avatar_door_pictures_hover));
                View topps = byDesc(layer, a.getString(R.string.avatar_door_topps_hover, a.getString(R.string.avatar_topps)));
                View walk = byDesc(layer, a.getString(R.string.avatar_door_walk_hover));
                View close = byDesc(layer, a.getString(R.string.avatar_door_close_hover, a.getString(R.string.avatar_topps)));
                check(jb != null && pics != null && topps != null, "...three cards: Draw it in JoyBrush, Bring pictures or a PSD, Play with Topps");
                check(hovers(jb, pics, topps, walk, close), "...every card, Joybot's line and the X carry a hover label (tooltip = label)");
                check(byText(layer, a.getString(R.string.avatar_door_joybrush)) != null && byText(layer, a.getString(R.string.avatar_firstrun_pictures)) != null
                        && byText(layer, a.getString(R.string.avatar_door_topps, a.getString(R.string.avatar_topps))) != null && byText(layer, a.getString(R.string.avatar_door_walk)) != null,
                        "...each card shows its name, and Joybot's walk-through line is under them");
                check(layer != null && byText(layer, a.getString(R.string.avatar_new_blank)) == null, "...no Start a blank page card");
                check(fits(byText(layer, a.getString(R.string.avatar_door_joybrush))) && fits(byText(layer, a.getString(R.string.avatar_firstrun_pictures)))
                        && fits(byText(layer, a.getString(R.string.avatar_door_topps, a.getString(R.string.avatar_topps)))), "...every card's name fits whole (none cut off)");
                check(rightOf(jb, pics) && rightOf(pics, topps), "...the three side by side, in the owner's order");
                if (topps != null) {
                    Emu.tap(topps);
                    Emu.sleep(900);
                }
                shot("02-play-with-topps");
                CharacterDoc d2 = (CharacterDoc) field(a, "character");
                check(!FirstRunDoor.showing(a) && d2 != null && a.getString(R.string.avatar_topps).equals(d2.name), "Play with Topps: the card closes, Topps stays");
                check(stageMoves(a), "...and he keeps moving");
            }

            // ── 2. Draw it in JoyBrush ──
            prefs.edit().putBoolean(FirstRunRule.SHOWN, false).commit();
            final Intent[] opened = {null};
            FirstRunDoor.onOpen = i -> opened[0] = i;
            try (ActivityScenario<AvatarRoomActivity> sc = ActivityScenario.launch(door(app))) {
                AvatarRoomActivity a = Emu.resumed(AvatarRoomActivity.class, 60_000);
                until(() -> FirstRunDoor.showing(a), 10_000);
                Emu.sleep(900);
                View jb = byDesc(layer(a, FirstRunDoor.LAYER_TAG), a.getString(R.string.avatar_door_joybrush_hover));
                if (jb != null) Emu.tap(jb);
                until(() -> opened[0] != null, 8000);
                String to = opened[0] == null || opened[0].getComponent() == null ? null : opened[0].getComponent().getClassName();
                check(to != null && to.toLowerCase(java.util.Locale.ROOT).contains("joybrush"), "Draw it in JoyBrush: a new JoyBrush drawing opens (" + to + ")");
                check(!FirstRunDoor.showing(a), "...and the card is gone");
                shot("03-draw-it");
            } finally {
                FirstRunDoor.onOpen = null;
            }

            // ── 3. Bring pictures or a PSD ──
            prefs.edit().putBoolean(FirstRunRule.SHOWN, false).commit();
            try (ActivityScenario<AvatarRoomActivity> sc = ActivityScenario.launch(door(app))) {
                AvatarRoomActivity a = Emu.resumed(AvatarRoomActivity.class, 60_000);
                until(() -> FirstRunDoor.showing(a), 10_000);
                Emu.sleep(900);
                View pics = byDesc(layer(a, FirstRunDoor.LAYER_TAG), a.getString(R.string.avatar_door_pictures_hover));
                if (pics != null) Emu.tap(pics);
                boolean doors = Emu.find(a.getString(R.string.avatar_new_from_psd), 6000) != null
                        && Emu.find(a.getString(R.string.avatar_new_from_pictures), 2000) != null;
                Emu.sleep(600);
                shot("04-bring-pictures");
                check(doors, "Bring pictures or a PSD: the room's own doors open (a layered file, separate pictures, ...)");
                Emu.shell("input keyevent 4");                                    // (back: the doors sheet closes)
                Emu.sleep(800);
            }

            // ── 4. the second visit ──
            try (ActivityScenario<AvatarRoomActivity> sc = ActivityScenario.launch(door(app))) {
                AvatarRoomActivity a = Emu.resumed(AvatarRoomActivity.class, 60_000);
                Emu.sleep(5000);
                shot("05-second-visit");
                check(!FirstRunDoor.showing(a), "second visit: no card, the room as always");
            }

            // ── 5. Joybot's walk-through from the card: body, face, colours, one undo step each ──
            prefs.edit().putBoolean(FirstRunRule.SHOWN, false).commit();
            try (ActivityScenario<AvatarRoomActivity> sc = ActivityScenario.launch(door(app))) {
                AvatarRoomActivity a = Emu.resumed(AvatarRoomActivity.class, 60_000);
                until(() -> FirstRunDoor.showing(a), 10_000);
                Emu.sleep(900);
                View walkLine = byDesc(layer(a, FirstRunDoor.LAYER_TAG), a.getString(R.string.avatar_door_walk_hover));
                if (walkLine != null) Emu.tap(walkLine);
                boolean walking = until(() -> GuidedWalkView.showing(a), 6000);
                Emu.sleep(1200);
                shot("06-walk-body");
                check(walking, "Not sure? Joybot can walk you through it: the walk-through opens on the body");
                CharacterDoc d0 = (CharacterDoc) field(a, "character");
                String toppsRoot = d0.json.getJSONObject("root").optString("id");
                int n0 = undoCount(a);

                String pip = a.getString(R.string.avatar_starter_pip);
                pickCard(a, pip, true);
                boolean bodied = until(() -> a.getString(R.string.avatar_step_walk_body, pip).equals(undoName(a)), 20_000);
                Emu.sleep(1200);
                shot("07-body-pip");
                CharacterDoc d1 = (CharacterDoc) field(a, "character");
                check(bodied && undoCount(a) == n0 + 1, "Body: Pip is ONE undo step named \"" + undoName(a) + "\" (" + (undoCount(a) - n0) + " step)");
                check(!toppsRoot.equals(d1.json.getJSONObject("root").optString("id")) && "pip".equals(starter(d1, "body"))
                        && a.getString(R.string.avatar_walk_name).equals(d1.name), "...the character's body is Pip's, named " + d1.name);
                check(StarterOps.moves(d1.json) && stageMoves(a), "...and it moves");

                String face = a.getString(R.string.avatar_starter_topps_face);
                String firstKidBefore = headKid(d1);
                pickCard(a, face, true);
                boolean faced = until(() -> a.getString(R.string.avatar_step_walk_face, face).equals(undoName(a)), 20_000);
                Emu.sleep(1200);
                shot("08-face-topps");
                CharacterDoc d2 = (CharacterDoc) field(a, "character");
                check(faced && undoCount(a) == n0 + 2, "Face: Topps's face is ONE undo step named \"" + undoName(a) + "\"");
                check(!firstKidBefore.equals(headKid(d2)) && "topps-face".equals(starter(d2, "face")), "...the head's drawings changed (" + firstKidBefore + " -> " + headKid(d2) + ")");

                String sea = a.getString(R.string.avatar_starter_sea);
                pickCard(a, sea);
                boolean coloured = until(() -> a.getString(R.string.avatar_step_walk_colours, sea).equals(undoName(a)), 120_000);
                Emu.sleep(1500);
                shot("09-colours-sea");
                CharacterDoc d3 = (CharacterDoc) field(a, "character");
                check(coloured && undoCount(a) == n0 + 3, "Colours: Sea is ONE undo step named \"" + undoName(a) + "\"");
                check(turned(d3) > 0, "...its drawings show turned pictures (" + turned(d3) + ")");
                check(Emu.find(a.getString(R.string.avatar_walk_done), 3000) != null, "...and Joybot says it is done");

                Emu.tap((View) field(a, "undoButton"));
                Emu.sleep(1500);
                CharacterDoc d4 = (CharacterDoc) field(a, "character");
                check(undoCount(a) == n0 + 2 && turned(d4) == 0 && a.getString(R.string.avatar_step_walk_face, face).equals(undoName(a)),
                        "one Undo takes the colours back and only them (the face is on top again)");
                shot("10-colours-undone");
                View closeChip = byDesc(layer(a, GuidedWalkView.LAYER_TAG), a.getString(R.string.avatar_walk_close_hover));
                if (closeChip != null) Emu.tap(closeChip);
                Emu.sleep(600);
            }

            // ── 6. stop midway (the door is one-time, so the walk is started as the card's line starts it) ──
            try (ActivityScenario<AvatarRoomActivity> sc = ActivityScenario.launch(door(app))) {
                AvatarRoomActivity a = Emu.resumed(AvatarRoomActivity.class, 60_000);
                Emu.sleep(3000);
                final FirstRunDoor.Room room = (FirstRunDoor.Room) field(a, "firstRun");
                Emu.ins().runOnMainSync(() -> GuidedWalkView.start(a, room));
                until(() -> GuidedWalkView.showing(a), 4000);
                Emu.sleep(1000);
                String pip = a.getString(R.string.avatar_starter_pip);
                CharacterDoc before = (CharacterDoc) field(a, "character");
                String rootBefore = before.json.getJSONObject("root").optString("id");
                pickCard(a, pip);
                until(() -> a.getString(R.string.avatar_step_walk_body, pip).equals(undoName(a)), 20_000);
                Emu.sleep(800);
                View stop = byDesc(layer(a, GuidedWalkView.LAYER_TAG), a.getString(R.string.avatar_walk_stop_hover));
                if (stop != null) Emu.tap(stop);
                boolean gone = until(() -> !GuidedWalkView.showing(a), 4000);
                Emu.sleep(800);
                shot("11-stopped-after-body");
                CharacterDoc d = (CharacterDoc) field(a, "character");
                String rootNow = d.json.getJSONObject("root").optString("id");
                check(gone, "Stop here after the body: the walk-through closes");
                check(d != null && "pip".equals(starter(d, "body")) && !rootBefore.equals(rootNow), "...the body that was picked (Pip) stays");
                check(StarterOps.moves(d.json) && stageMoves(a), "...and the character moves");
            }
        } finally {
            Log.i(Emu.TAG, "first-run door\n" + log);
            try (java.io.FileWriter w = new java.io.FileWriter(new File(out, "log.txt"))) {
                w.write(log.toString());
            } catch (Exception ignored) {
            }
        }
        assertTrue("checks failed:\n" + log, fails == 0);
    }

    // ── the way in ──

    /** The room as a person's door opens it: a plain intent (not the launcher-style start of ActivityScenario.launch(Class)). */
    private static Intent door(Context app) {
        return new Intent(app, AvatarRoomActivity.class);
    }

    // ── checks ──

    private void check(boolean ok, String what) {
        if (!ok) fails++;
        String line = (ok ? "PASS  " : "FAIL  ") + what;
        log.append(line).append('\n');
        Log.i(Emu.TAG, line);
    }

    private void shot(String name) {
        try {
            Emu.save(Emu.screen(), new File(out, name + ".png"));
        } catch (Exception e) {
            Log.w(Emu.TAG, "no screenshot " + name, e);
        }
    }

    private static boolean until(BooleanSupplier ok, long ms) {
        long end = System.currentTimeMillis() + ms;
        while (System.currentTimeMillis() < end) {
            final boolean[] r = {false};
            Emu.ins().runOnMainSync(() -> r[0] = ok.getAsBoolean());
            if (r[0]) return true;
            Emu.sleep(200);
        }
        return false;
    }

    /** The character on the stage moves: the stage's pixels differ between screenshots a moment apart. */
    private static boolean stageMoves(Activity a) throws Exception {
        View stage = (View) field(a, "stage");
        int[] at = new int[2];
        Emu.ins().runOnMainSync(() -> stage.getLocationOnScreen(at));
        int w = stage.getWidth(), h = stage.getHeight(), changed = 0;
        Bitmap prev = Emu.screen();
        for (int k = 0; k < 4; k++) {
            Emu.sleep(600);
            Bitmap now = Emu.screen();
            for (int y = Math.max(0, at[1]); y < Math.min(now.getHeight(), at[1] + h); y += 3)
                for (int x = Math.max(0, at[0]); x < Math.min(now.getWidth(), at[0] + w); x += 3) {
                    int p = prev.getPixel(x, y), q = now.getPixel(x, y);
                    if (Math.abs(((p >> 16) & 255) - ((q >> 16) & 255)) + Math.abs(((p >> 8) & 255) - ((q >> 8) & 255)) + Math.abs((p & 255) - (q & 255)) > 30)
                        changed++;
                }
            prev = now;
        }
        Log.i(Emu.TAG, "stage pixels that changed: " + changed);
        return changed > 40;
    }

    private static int undoCount(AvatarRoomActivity a) throws Exception {
        RoomEdit e = (RoomEdit) field(a, "edit");
        return ((List<?>) field(e, "undo")).size();
    }

    private static String undoName(AvatarRoomActivity a) {
        try {
            return ((RoomEdit) field(a, "edit")).undoName();
        } catch (Exception e) {
            return null;
        }
    }

    private static String starter(CharacterDoc d, String key) {
        JSONObject s = d == null ? null : d.json.optJSONObject(StarterOps.STARTER);
        return s == null ? null : s.optString(key, null);
    }

    private static String headKid(CharacterDoc d) {
        JSONObject head = StarterOps.find(d.json.optJSONObject("root"), "head");
        JSONArray k = head == null ? null : head.optJSONArray("kids");
        return k == null || k.length() == 0 ? "" : k.optJSONObject(0).optString("id");
    }

    /** How many drawings show a hue-turned picture. */
    private static int turned(CharacterDoc d) {
        final int[] n = {0};
        d.walk((k, depth, parent) -> { if (k.img != null && k.img.matches(".*_h\\d+$")) n[0]++; });
        return n[0];
    }

    /** Taps the walk-through's card for this choice (found by its hover label). */
    private void pickCard(AvatarRoomActivity a, String name) {
        pickCard(a, name, false);
    }

    /** {@code pictured}: a body or face card, which must show the character's picture (drawn off the main thread). */
    private void pickCard(AvatarRoomActivity a, String name, boolean pictured) {
        final View card = byDesc(layer(a, GuidedWalkView.LAYER_TAG), a.getString(R.string.avatar_walk_pick_hover, name));
        check(card != null, "the walk-through shows a card for " + name + " with its hover label");
        if (card == null) return;
        if (pictured) check(until(() -> picIn(card), 20_000), "...and its card shows " + name + "'s picture");
        // a card past the row's edge (Sea is the fourth colour) is swiped into view first, as a person would
        Emu.ins().runOnMainSync(() -> {
            for (android.view.ViewParent p = card.getParent(); p != null; p = p.getParent())
                if (p instanceof android.widget.HorizontalScrollView) {
                    android.widget.HorizontalScrollView hs = (android.widget.HorizontalScrollView) p;
                    hs.scrollTo(Math.max(0, card.getLeft() - hs.getWidth() / 3), 0);
                    break;
                }
        });
        Emu.sleep(400);
        Emu.tap(card);
    }

    // ── views ──

    /** An ImageView inside {@code v} that shows a picture (call on the main thread: {@link #until} does). */
    private static boolean picIn(View v) {
        if (v instanceof android.widget.ImageView) {
            android.graphics.drawable.Drawable d = ((android.widget.ImageView) v).getDrawable();
            if (d instanceof android.graphics.drawable.BitmapDrawable && v.getWidth() > 0) {
                android.graphics.Bitmap bm = ((android.graphics.drawable.BitmapDrawable) d).getBitmap();
                if (bm != null && FirstRunDoor.opaque(bm) > bm.getWidth() * bm.getHeight() / 20) return true;   // (something drawn, not a see-through square)
            }
        }
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) if (picIn(((ViewGroup) v).getChildAt(i))) return true;
        return false;
    }

    /** All of a label's lines are drawn: none past its line cap or below its bottom edge. */
    private static boolean fits(View v) {
        if (!(v instanceof TextView)) return false;
        final boolean[] ok = {false};
        Emu.ins().runOnMainSync(() -> {
            TextView t = (TextView) v;
            android.text.Layout l = t.getLayout();
            ok[0] = l != null && l.getLineCount() <= t.getMaxLines() && l.getHeight() <= t.getHeight() - t.getPaddingTop() - t.getPaddingBottom() + 1;
        });
        return ok[0];
    }

    private static View layer(Activity a, String tag) {
        final View[] v = {null};
        Emu.ins().runOnMainSync(() -> {
            View content = a.findViewById(android.R.id.content);
            v[0] = content == null ? null : content.findViewWithTag(tag);
        });
        return v[0];
    }

    private static View byDesc(View root, String desc) {
        if (root == null) return null;
        CharSequence d = root.getContentDescription();
        if (d != null && d.toString().equals(desc) && root.isShown()) return root;
        if (root instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) root).getChildCount(); i++) {
            View hit = byDesc(((ViewGroup) root).getChildAt(i), desc);
            if (hit != null) return hit;
        }
        return null;
    }

    private static View byText(View root, String text) {
        if (root == null) return null;
        if (root instanceof TextView && text.contentEquals(((TextView) root).getText()) && root.isShown()) return root;
        if (root instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) root).getChildCount(); i++) {
            View hit = byText(((ViewGroup) root).getChildAt(i), text);
            if (hit != null) return hit;
        }
        return null;
    }

    /** Every view has a hover label: its tooltip says what its description says. */
    private static boolean hovers(View... vs) {
        for (View v : vs) {
            if (v == null || v.getContentDescription() == null || v.getContentDescription().length() == 0) return false;
            if (android.os.Build.VERSION.SDK_INT >= 26 && (v.getTooltipText() == null || !v.getTooltipText().toString().contentEquals(v.getContentDescription())))
                return false;
        }
        return true;
    }

    /** {@code b} sits to the right of {@code a} on the same row. */
    private static boolean rightOf(View a, View b) {
        if (a == null || b == null) return false;
        int[] pa = new int[2], pb = new int[2];
        a.getLocationOnScreen(pa);
        b.getLocationOnScreen(pb);
        return pb[0] > pa[0] && Math.abs(pb[1] - pa[1]) < 4;
    }

    private static Object field(Object o, String name) throws Exception {
        for (Class<?> c = o.getClass(); c != null; c = c.getSuperclass()) {
            try {
                Field f = c.getDeclaredField(name);
                f.setAccessible(true);
                return f.get(o);
            } catch (NoSuchFieldException ignored) {
            }
        }
        throw new NoSuchFieldException(name);
    }
}
