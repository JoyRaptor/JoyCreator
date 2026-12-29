package cc.joycreator.avatar.emu;

import static org.junit.Assert.assertEquals;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.os.SystemClock;
import android.util.Log;
import android.util.LruCache;
import android.view.KeyEvent;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import cc.joycreator.avatar.AvatarRoomActivity;
import cc.joycreator.avatar.file.CharacterAssets;
import cc.joycreator.avatar.file.CharacterDoc;
import cc.joycreator.avatar.file.CharacterOpen;
import cc.joycreator.avatar.file.CharacterStore;

/**
 * AVA-g1 (owner 12-27, on their own phone: "tops is not showing in the character preview and no characters are showing in
 * the open character preview"; 12-29: the Menu's row of character cards). With one character of one's own the cards
 * fill in a moment; with many they do not: each picture is drawn by reading the whole character, one at a time, and was
 * forgotten when the app closed (and past the sixteenth even while it ran). Here twelve of the person's own stand in the
 * folder beside the six that come with the app. The first visit may take its time; every later visit must show every
 * card's picture at once, also after the app was closed.
 */
@RunWith(AndroidJUnit4.class)
public class AvatarMenuCardsTest {

    private static final int OWN = 12;

    private final StringBuilder log = new StringBuilder();
    private int fails;
    private File out;
    private AvatarRoomActivity room;
    private LruCache<?, ?> pics;

    private void check(boolean ok, String what) {
        log.append(ok ? "PASS  " : "FAIL  ").append(what).append('\n');
        Log.i(Emu.TAG, (ok ? "PASS  " : "FAIL  ") + what);
        if (!ok) fails++;
    }

    private void note(String what) {
        log.append("      ").append(what).append('\n');
        Log.i(Emu.TAG, what);
    }

    private static Field fieldOf(Class<?> c, String name) throws Exception {
        Field f = c.getDeclaredField(name);
        f.setAccessible(true);
        return f;
    }

    private void openMenu() {
        Emu.ins().runOnMainSync(() -> {
            try {
                java.lang.reflect.Method m = AvatarRoomActivity.class.getDeclaredMethod("openMenu");
                m.setAccessible(true);
                m.invoke(room);
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        });
    }

    private void back() {
        Emu.ins().sendKeyDownUpSync(KeyEvent.KEYCODE_BACK);
        Emu.sleep(1200);
    }

    /** Which of the wanted cards have had a picture, {@code ms} after the Menu was asked for; stops early when all have. */
    private Set<String> picturesWithin(Set<String> wanted, long ms, long[] took) {
        Set<String> seen = new HashSet<>();
        long asked = SystemClock.uptimeMillis();
        while (SystemClock.uptimeMillis() - asked < ms && seen.size() < wanted.size()) {
            Emu.sleep(150);
            for (Map.Entry<?, ?> e : pics.snapshot().entrySet()) {
                String k = String.valueOf(e.getKey());
                for (String w : wanted) if (k.contains(w) && inked((Bitmap) e.getValue())) seen.add(w);
            }
        }
        took[0] = SystemClock.uptimeMillis() - asked;
        return seen;
    }

    private static boolean inked(Bitmap b) {
        if (b == null) return false;
        int n = 0, all = 0;
        for (int y = 0; y < b.getHeight(); y += 4) for (int x = 0; x < b.getWidth(); x += 4) { all++; if ((b.getPixel(x, y) >>> 24) > 40) n++; }
        return n * 50 > all;
    }

    /**
     * What the person sees: the first two character cards on the screen carry a picture (coloured pixels where the card
     * would otherwise be plain grey). Saves the screenshot.
     */
    private boolean cardsShowPictures(String shot) throws Exception {
        Bitmap b = Emu.screen();
        Emu.save(b, new File(out, shot));
        if (b.getConfig() != Bitmap.Config.ARGB_8888) b = b.copy(Bitmap.Config.ARGB_8888, false);
        int w = b.getWidth(), h = b.getHeight(), ok = 0;
        float[][] cards = {{0.31f, 0.53f}, {0.575f, 0.795f}};
        for (float[] c : cards) {
            int col = 0, all = 0;
            for (int y = (int) (h * 0.19f); y < (int) (h * 0.295f); y += 3) for (int x = (int) (w * c[0]); x < (int) (w * c[1]); x += 3) {
                int px = b.getPixel(x, y), r = (px >> 16) & 255, g = (px >> 8) & 255, bl = px & 255;
                all++;
                if (Math.max(r, Math.max(g, bl)) - Math.min(r, Math.min(g, bl)) > 50) col++;
            }
            if (col * 12 > all) ok++;
        }
        return ok == cards.length;
    }

    private static void deleteKept(Context app) {
        File d = new File(app.getCacheDir(), "avatar-cards");
        File[] all = d.listFiles();
        if (all != null) for (File f : all) f.delete();
    }

    @Test
    public void everyCardHasItsPictureOnALaterVisit() throws Exception {
        out = Emu.dir("menu-cards");
        Context app = Emu.ins().getTargetContext();
        List<String> saved = new ArrayList<>();
        try {
            AvatarSendToStudioTest.chooseFolder(app, out, log);
            CharacterDoc d = CharacterAssets.load(app, CharacterAssets.TOPPS);
            Set<String> wanted = new HashSet<>();
            for (int i = 1; i <= OWN; i++) {
                JSONObject j = new JSONObject(d.json.toString());
                String name = "TEST card " + (i < 10 ? "0" : "") + i;
                j.put("name", name);
                if (i % 2 == 0) j.optJSONObject("settings").optJSONObject("walk").put("on", false);       // (hand edits on half of them)
                String path = CharacterStore.save(app, CharacterOpen.read(j.toString()), null);
                if (path != null) { saved.add(path); wanted.add(name + "."); }
            }
            check(saved.size() == OWN, OWN + " characters of the person's own are in the folder (" + saved.size() + ")");
            for (cc.joycreator.avatar.file.StarterSet.Entry e : CharacterAssets.set(app).characters()) wanted.add("asset:" + e.asset);
            note("cards wanted: " + wanted.size());

            app.startActivity(new Intent(app, AvatarRoomActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            Emu.sleep(4000);
            room = Emu.resumed(AvatarRoomActivity.class, 60_000);
            Emu.sleep(5000);
            Emu.closeFirstRunDoor(room);
            pics = (LruCache<?, ?>) fieldOf(Class.forName("cc.joycreator.avatar.ui.MenuShelf"), "PICS").get(null);
            pics.evictAll();
            deleteKept(app);

            // the first visit: every picture is drawn from its character (this may take its time)
            long[] took = {0};
            openMenu();
            Set<String> first = picturesWithin(wanted, 180_000, took);
            note("first visit: " + first.size() + " of " + wanted.size() + " pictures after " + took[0] + " ms");
            Emu.sleep(1000);
            check(cardsShowPictures("1-first-visit-all-drawn.png"), "and the cards on the screen show them");
            check(first.size() == wanted.size(), "the first visit draws every card's picture (" + first.size() + " of " + wanted.size() + ")");
            Emu.sleep(2500);                                                    // (the last pictures are kept)
            back();

            // a visit later in the same session: all at once
            openMenu();
            Set<String> again = picturesWithin(wanted, 2500, took);
            Emu.sleep(Math.max(0, 2500 - took[0]));
            check(cardsShowPictures("2-same-session-after-2s.png"), "a later visit in the same session: the cards on the screen show their pictures 2.5 s after the Menu was asked for");
            note("same session: " + again.size() + " of " + wanted.size() + " pictures after " + took[0] + " ms");
            check(again.size() == wanted.size(), "a later visit in the same session shows every card's picture within 2.5 s (" + again.size() + " of " + wanted.size() + ")");
            back();

            // after the app was closed: what it remembered in memory is gone
            pics.evictAll();
            openMenu();
            Set<String> cold = picturesWithin(wanted, 4000, took);
            Emu.sleep(Math.max(0, 4000 - took[0]));
            check(cardsShowPictures("3-after-a-restart-after-4s.png"), "after the app was closed: the cards on the screen show their pictures 4 s after the Menu was asked for");
            note("after a restart: " + cold.size() + " of " + wanted.size() + " pictures after " + took[0] + " ms");
            check(cold.size() == wanted.size(), "after the app was closed, the next visit shows every card's picture within 4 s (" + cold.size() + " of " + wanted.size() + ")");
            back();

            // a character that changed gets a new picture, not the kept one
            CharacterDoc one = CharacterStore.read(app, saved.get(0));
            one.json.optJSONObject("settings").put("facing", "right");
            SystemClock.sleep(1100);
            String path = CharacterStore.save(app, CharacterOpen.read(one.json.toString()), saved.get(0));
            check(path != null, "one of them is changed and saved again");
            pics.evictAll();
            openMenu();
            Set<String> changed = picturesWithin(wanted, 30_000, took);
            note("after one changed: " + changed.size() + " of " + wanted.size() + " pictures after " + took[0] + " ms");
            check(changed.size() == wanted.size(), "after one character changed every card has a picture again (" + changed.size() + " of " + wanted.size() + ")");
            int keys = 0;
            for (Object k : pics.snapshot().keySet()) if (String.valueOf(k).contains("TEST card 01.")) keys++;
            check(keys == 1, "and the changed one has one picture, under its new date (" + keys + ")");
            back();
        } finally {
            for (String p : saved) CharacterStore.remove(app, p);              // the TEST copies go to the folder's trash
            if (room != null) Emu.ins().runOnMainSync(() -> room.finish());
            java.nio.file.Files.write(new File(out, "log.txt").toPath(), log.toString().getBytes(StandardCharsets.UTF_8));
        }
        assertEquals(log.toString(), 0, fails);
    }
}
