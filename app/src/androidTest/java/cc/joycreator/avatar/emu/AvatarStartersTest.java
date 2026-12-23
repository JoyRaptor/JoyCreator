package cc.joycreator.avatar.emu;

import static org.junit.Assert.assertEquals;

import android.content.Context;
import android.content.Intent;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.lang.reflect.Field;
import java.util.function.BooleanSupplier;

import cc.joycreator.avatar.AvatarRoomActivity;
import cc.joycreator.avatar.file.CharacterAssets;
import cc.joycreator.avatar.file.CharacterDoc;
import cc.joycreator.avatar.file.GuidedWalk;
import cc.joycreator.avatar.file.StarterOps;
import cc.joycreator.avatar.file.StarterSet;
import cc.joycreator.avatar.studio.CharacterLoader;
import cc.joycreator.avatar.studio.StudioCharacter;
import cc.joycreator.avatar.ui.FirstRunDoor;
import cc.joycreator.avatar.ui.GuidedWalkView;
import cc.joycreator.avatar.ui.RoomEdit;

/**
 * AVA-i2: the characters that come with the app are data. The room opens on the first of the set; each one opens, stands and is
 * pictured; the walk-through offers them all, asks about hair only when there is some, and dyes it apart from the clothes; Studio
 * takes them. Uses whatever is in assets/avatar/mine, so the same test proves a character the owner has dropped in.
 */
@RunWith(AndroidJUnit4.class)
public class AvatarStartersTest {
    private final StringBuilder log = new StringBuilder();
    private int fails;
    private File out;

    private static boolean says(View v, String words) {
        if (v instanceof android.widget.TextView && words.contentEquals(((android.widget.TextView) v).getText())) return true;
        if (v instanceof android.view.ViewGroup) for (int i = 0; i < ((android.view.ViewGroup) v).getChildCount(); i++) if (says(((android.view.ViewGroup) v).getChildAt(i), words)) return true;
        return false;
    }

    @Test
    public void startersInTheRoomTheWalkAndStudio() throws Exception {
        Context app = Emu.ins().getTargetContext();
        out = Emu.dir("starters");
        StarterSet set = CharacterAssets.set(app);
        StarterSet.Entry def = set.characters().get(0);
        log.append("default ").append(def.id).append(", ").append(set.mine()).append(" of the owner's, ").append(set.characters().size()).append(" in all\n");
        try (ActivityScenario<AvatarRoomActivity> sc = ActivityScenario.launch(new Intent(app, AvatarRoomActivity.class))) {
            AvatarRoomActivity a = Emu.resumed(AvatarRoomActivity.class, 60_000);
            until(() -> FirstRunDoor.showing(a), 10_000);
            Emu.sleep(3000);
            shot("00-first-visit");
            check(def.id.equals(doc(a).json.optString("demo")), "the room opens on the default character, " + def.name + " (" + doc(a).json.optString("demo") + ")");
            Emu.closeFirstRunDoor(a);
            Emu.sleep(800);
            for (StarterSet.Entry e : set.characters()) {
                Emu.ins().runOnMainSync(() -> a.openBuiltIn(e.asset));
                Emu.sleep(2500);
                check(e.id.equals(doc(a).json.optString("demo")) && StarterOps.moves(doc(a).json), e.name + " opens and moves");
                shot("01-" + e.id);
            }
            Emu.tap((View) field(a, "menuButton"));
            Emu.sleep(9000);
            shot("02-menu");
            String puddle = CharacterAssets.name(app, set.character("puddle"));     // in the shelf, though a full folder puts it off the edge
            boolean[] there = {false};
            for (int i = 0; i < 30 && !there[0]; i++) {
                Emu.ins().runOnMainSync(() -> { for (View w : android.view.inspector.WindowInspector.getGlobalWindowViews()) there[0] |= says(w, puddle); });
                if (!there[0]) Emu.sleep(1000);
            }
            check(there[0], "the Menu's shelf has the starters");
            Emu.shell("input keyevent 4");
            Emu.sleep(1000);

            // the walk: a body with hair, a face, its hair, its colours
            walk(a, "10", "puddle", "nan-face", "hair-pink", "sea");
            check(eyeWhite("puddle") > 20, "Puddle's little picture has her eyes on it, in front of her face (" + eyeWhite("puddle") + " white pixels)");
            walk(a, "20", "bramble", "otis-face", "hair-blonde", "moss");
            walk(a, "30", "stripes", "mae-face", "hair-natural", "plum");
            walk(a, "40", "topps", "pixel-face", null, "sunny");               // (a robot has no hair: its question is not asked)
        }
        for (String id : new String[]{"puddle", "bolt"}) {
            StudioCharacter.Prepared p = StudioCharacter.prepareNow(app, CharacterLoader.assetRef(set.character(id).asset), new File(app.getCacheDir(), "starters"));
            check(p != null && p.pictureW > 0, "Studio takes " + id);
        }
        Log.i(Emu.TAG, log.toString());
        try (java.io.FileWriter w = new java.io.FileWriter(new File(out, "log.txt"))) {
            w.write(log.toString());
        }
        assertEquals(log.toString(), 0, fails);
    }

    private void walk(AvatarRoomActivity a, String n, String body, String face, String hair, String colour) throws Exception {
        FirstRunDoor.Room room = (FirstRunDoor.Room) field(a, "firstRun");
        Emu.ins().runOnMainSync(() -> GuidedWalkView.start(a, room));
        until(() -> GuidedWalkView.showing(a), 5000);
        long t0 = System.currentTimeMillis();                                  // (how long the cards stand without their pictures: a line, not a check)
        final int bodies = CharacterAssets.set(a).of(GuidedWalk.Step.BODY).size();
        until(() -> thumbs() >= bodies, 60_000);
        note("walk " + n + ": the " + bodies + " bodies' pictures were there after " + (System.currentTimeMillis() - t0) + " ms");
        Emu.sleep(600);
        shot(n + "-1-body");
        pick(a, body, R.string.avatar_step_walk_body);
        shot(n + "-2-face");
        pick(a, face, R.string.avatar_step_walk_face);
        shot(n + "-3-next");
        boolean asked = Emu.find(a.getString(R.string.avatar_walk_hair_ask), 1500) != null;
        check(asked == (hair != null), body + " with " + face + ": hair is " + (hair == null ? "not " : "") + "asked about");
        if (hair != null) pick(a, hair, R.string.avatar_step_walk_hair);
        pick(a, colour, R.string.avatar_step_walk_colours);
        shot(n + "-4-done");
        final int[] hairTurned = {0}, turned = {0};
        doc(a).walk((k, depth, parent) -> {
            boolean t = k.img != null && k.img.matches(".*_h[0-9]+");
            if (t) turned[0]++;
            if (t && k.json.has(StarterOps.HAIR)) hairTurned[0]++;
        });
        check(turned[0] > 0 && hairTurned[0] == 0, "...the colours turned the clothes (" + turned[0] + ") and no hair");
        View close = byDesc(a.findViewById(android.R.id.content), a.getString(R.string.avatar_walk_close_hover));
        if (close != null) Emu.tap(close);
        until(() -> !GuidedWalkView.showing(a), 5000);
        Emu.sleep(700);
        shot(n + "-5-made");
    }

    private void pick(AvatarRoomActivity a, String id, int step) throws Exception {
        StarterSet.Entry e = null;
        for (GuidedWalk.Step s : GuidedWalk.Step.values())
            for (StarterSet.Entry x : CharacterAssets.set(a).of(s)) if (x.id.equals(id)) e = x;
        final String name = CharacterAssets.name(a, e);
        final View card = byDesc(a.findViewById(android.R.id.content), a.getString(R.string.avatar_walk_pick_hover, name));
        check(card != null, "a card for " + name);
        if (card == null) return;
        Emu.ins().runOnMainSync(() -> card.requestRectangleOnScreen(new android.graphics.Rect(0, 0, card.getWidth(), card.getHeight()), true));
        Emu.sleep(400);
        Emu.tap(card);
        long t0 = System.currentTimeMillis();
        check(until(() -> a.getString(step, name).equals(((RoomEdit) get(a, "edit")).undoName()), 120_000), "..." + a.getString(step, name) + " is one undo step");
        note(name + " was on after " + (System.currentTimeMillis() - t0) + " ms");
        Emu.sleep(2500);
        ownButtons(a, name);
    }

    /** Perform's buttons are the character's on the stage, not the ones of who stood there before the pick. */
    private void ownButtons(AvatarRoomActivity a, String after) throws Exception {
        final java.util.List<String> want = new java.util.ArrayList<>(), shown = new java.util.ArrayList<>();
        Emu.ins().runOnMainSync(() -> {
            org.json.JSONArray tr = ((CharacterDoc) get(a, "character")).json.optJSONArray("triggers");
            for (int i = 0; tr != null && i < tr.length(); i++) want.add(tr.optJSONObject(i).optString("id"));
            for (Object id : (java.util.List<?>) get(get(a, "performPanel"), "buttonIds")) if (!shown.contains(String.valueOf(id))) shown.add(String.valueOf(id));
        });
        java.util.List<String> strange = new java.util.ArrayList<>(shown);
        strange.removeAll(want);
        check(!shown.isEmpty() || want.isEmpty(), "..." + after + ": Perform has buttons (" + shown.size() + ")");
        check(strange.isEmpty(), "..." + after + ": every button is this character's own" + (strange.isEmpty() ? "" : " (not " + strange + ", it has " + want + ")"));
    }

    private static int thumbs() {
        try {
            java.lang.reflect.Field f = Class.forName("cc.joycreator.avatar.ui.GuidedWalkView").getDeclaredField("THUMBS");
            f.setAccessible(true);
            java.util.Set<?> have = ((android.util.LruCache<?, ?>) f.get(null)).snapshot().keySet();
            int k = 0;
            for (StarterSet.Entry e : CharacterAssets.set(Emu.ins().getTargetContext()).of(GuidedWalk.Step.BODY)) if (have.contains(e.id)) k++;
            return k;
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private void note(String what) {
        log.append("TIME  ").append(what).append('\n');
        Log.i(Emu.TAG, "TIME  " + what);
    }

    private static CharacterDoc doc(AvatarRoomActivity a) throws Exception {
        return (CharacterDoc) field(a, "character");
    }

    private static View byDesc(View v, String desc) {
        if (v == null) return null;
        if (desc.contentEquals(String.valueOf(v.getContentDescription()))) return v;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) {
            View hit = byDesc(((ViewGroup) v).getChildAt(i), desc);
            if (hit != null) return hit;
        }
        return null;
    }

    private static boolean until(BooleanSupplier ok, long ms) {
        long end = System.currentTimeMillis() + ms;
        final boolean[] r = {false};
        while (System.currentTimeMillis() < end) {
            Emu.ins().runOnMainSync(() -> r[0] = ok.getAsBoolean());
            if (r[0]) return true;
            Emu.sleep(200);
        }
        return false;
    }

    private void check(boolean ok, String what) {
        if (!ok) fails++;
        log.append(ok ? "PASS  " : "FAIL  ").append(what).append('\n');
        Log.i(Emu.TAG, (ok ? "PASS  " : "FAIL  ") + what);
    }

    private void shot(String name) throws Exception {
        Emu.save(Emu.screen(), new File(out, name + ".png"));
    }

    private static Object get(Object o, String name) {
        try {
            return field(o, name);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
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

    /** How many white pixels the walk's little picture of a body has: on Puddle only her eyes are white. */
    private static int eyeWhite(String id) throws Exception {
        java.lang.reflect.Field f = Class.forName("cc.joycreator.avatar.ui.GuidedWalkView").getDeclaredField("THUMBS");
        f.setAccessible(true);
        android.graphics.Bitmap b = (android.graphics.Bitmap) ((android.util.LruCache<?, ?>) f.get(null)).snapshot().get(id);
        int n = 0;
        if (b != null) for (int y = 0; y < b.getHeight(); y++) for (int x = 0; x < b.getWidth(); x++) {
            int c = b.getPixel(x, y);
            if ((c >>> 24) > 200 && (c >> 16 & 255) > 225 && (c >> 8 & 255) > 225 && (c & 255) > 225) n++;
        }
        return n;
    }
}
