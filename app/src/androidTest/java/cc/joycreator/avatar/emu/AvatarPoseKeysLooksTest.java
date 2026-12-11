package cc.joycreator.avatar.emu;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.os.SystemClock;
import android.util.Log;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.joyfolder.android.JoyFolderHome;

import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.lang.reflect.Field;

import cc.joycreator.avatar.AvatarRoomActivity;
import cc.joycreator.avatar.file.CharacterDoc;
import cc.joycreator.avatar.file.CharacterStore;
import cc.joycreator.avatar.file.Looks;
import cc.joycreator.avatar.perform.Inputs;
import cc.joycreator.avatar.perform.Take;
import cc.joycreator.avatar.ui.LooksShelf;
import cc.joycreator.avatar.ui.PoseKeyBar;
import cc.joycreator.avatar.ui.RoomEdit;

/**
 * AVA-j in the REAL room by real taps on Topps: the pose chips sit in the take bar beside the red dot, each with its hover label; a pass is
 * recorded with All fours tapped in the middle, and a diamond appears in the take card's top line; playing the take shows All fours at
 * that time (his stance level, and the stage's pixels against the moment before); a diamond tapped is picked and Remove takes it off as
 * one undo step (one Undo brings it back); a pose dropped while stopped is one step. Looks: the stage's folded shelf twirls open with its
 * caret, Save this look, a layer hidden, the look worn back (one step, one Undo hides it again), the Menu shows the same shelf. Saved
 * and opened again from the Joy Creator folder: the keys and the look are still there. Screenshots: files/avatar-emu/keyslooks/.
 *
 * <p>Planted fault: {@code -e fault keys} leaves the pose chip untapped during the pass, so no diamond appears and the checks fail.</p>
 */
@RunWith(AndroidJUnit4.class)
public class AvatarPoseKeysLooksTest {
    private static final String FOURS_POSE = "z1aom8";      // Topps's All fours stance
    private final StringBuilder log = new StringBuilder();
    private int fails;

    @Test
    public void poseKeysAndLooksByRealTaps() throws Exception {
        Context app = Emu.ins().getTargetContext();
        File out = Emu.dir("keyslooks");
        try {
            AvatarSendToStudioTest.chooseFolder(app, out, log);
            try (ActivityScenario<AvatarRoomActivity> sc = ActivityScenario.launch(AvatarRoomActivity.class)) {
                Emu.sleep(4000);
                AvatarRoomActivity a = Emu.resumed(AvatarRoomActivity.class, 60_000);
                TextView[] tabs = (TextView[]) field(a, "stageTabs");
                Emu.tap(tabs[3]);                                            // Perform
                Emu.sleep(1800);
                Object panel = field(a, "performPanel");
                PoseKeyBar bar = (PoseKeyBar) field(panel, "keyBar");
                assertNotNull("Perform has the pose chips", bar);
                Inputs in = (Inputs) field(a, "inputs");

                // 1. the chips beside Record, each with a hover label
                View rec = (View) field(panel, "rec");
                View fours = byDesc(a, a.getString(R.string.avatar_kl_hover_drop, "All fours"));
                View coral = byDesc(a, a.getString(R.string.avatar_kl_hover_drop, "Coral"));
                View stand = byDesc(a, a.getString(R.string.avatar_kl_hover_drop, a.getString(R.string.avatar_kl_standing)));
                check(fours != null && coral != null && stand != null, "the pose chips: All fours, Coral and Standing are offered");
                assertNotNull("the All fours chip", fours);
                int[] rAt = new int[2], fAt = new int[2];
                View barBox = (View) field(panel, "barBox");
                boolean inBar = false;
                for (View v = fours; v != null && v.getParent() instanceof View; v = (View) v.getParent()) inBar |= v.getParent() == barBox;
                final View ff = fours;
                Emu.ins().runOnMainSync(() -> { rec.getLocationOnScreen(rAt); ff.getLocationOnScreen(fAt); });
                float dpx = a.getResources().getDisplayMetrics().density;
                check(inBar && fAt[1] > rAt[1] && fAt[1] - (rAt[1] + rec.getHeight()) < 24 * dpx,
                        "...in the take bar, right under the red dot (" + (fAt[1] - rAt[1] - rec.getHeight()) / dpx + " dp below it)");
                boolean hovers = true;
                for (View v : new View[]{fours, coral, stand}) hovers &= v != null && v.getContentDescription() != null && v.getContentDescription().length() > 10;
                check(hovers, "...every chip has its hover label");
                shot(out, "01-chips-beside-record");

                // 2. a pass with All fours tapped in the middle: a diamond in the take card's top line
                Emu.tap(rec);
                Emu.sleep(1300);
                if (!"keys".equals(Emu.fault())) Emu.tap(fours);              // (the planted fault: the chip is not tapped)
                Emu.sleep(2600);
                shot(out, "02-recording-with-pose");
                Emu.tap(rec);
                Emu.sleep(1500);
                Take take = in.recorder.take();
                int keys = take == null ? 0 : take.keys.size();
                double kt = keys > 0 ? take.keys.get(0).t : -1, hold = keys > 0 ? take.keys.get(0).hold : 0;
                check(keys == 1 && "All fours".equals(take.keys.get(0).name) && kt > 0.6 && kt < 2.6,
                        "the pass keeps All fours dropped at the moment it was tapped (" + keys + " key, at " + kt + " s)");
                check(a.getString(R.string.avatar_step_record).equals(undoName(a)), "...the pass and its key are one undo step (\"" + undoName(a) + "\")");
                float[] dot = diamond(bar, 0);
                check(dot != null, "...and a diamond is drawn in the take card's top line");
                shot(out, "03-diamond-inline");

                // 3. playback shows the pose at that time
                if (keys == 1) {
                    double[] seen = playAndWatch(a, in, kt, hold, out);
                    check(seen[0] < 0.2 && seen[1] > 0.85, "playing the take: standing before the key (" + seen[0] + "), All fours through its hold (" + seen[1] + ")");
                    check(seen[2] > 0.02, "...and the stage's picture changes with it (" + Math.round(seen[2] * 1000) / 10.0 + "% of its pixels)");
                }

                // 4. tap the diamond: picked, Remove = one undo step, Undo brings it back
                if (dot != null) {
                    tapOnStrip(panel, dot);
                    Emu.sleep(900);
                    check(bar.selected() == 0, "a tap on the diamond picks it");
                    View pickedName = byDesc(a, a.getString(R.string.avatar_kl_hover_key, "All fours", String.format(java.util.Locale.US, "%.1f", kt)));
                    check(pickedName != null && pickedName.isShown(), "...the row says which pose it is and when");
                    shot(out, "04-diamond-picked");
                    View remove = byDesc(a, a.getString(R.string.avatar_kl_hover_remove_key, "All fours"));
                    assertNotNull("the picked diamond has Remove", remove);
                    Emu.tap(remove);
                    Emu.sleep(1200);
                    check(in.recorder.take() != null && in.recorder.take().keys.isEmpty()
                            && a.getString(R.string.avatar_kl_step_remove, "All fours").equals(undoName(a)), "Remove takes the pose off the take, one undo step");
                    Emu.tap((View) field(a, "undoButton"));
                    Emu.sleep(1500);
                    check(in.recorder.take() != null && in.recorder.take().keys.size() == 1, "one Undo puts the diamond back");
                    shot(out, "05-diamond-back");
                }

                // 5. a pose dropped while stopped: at the playhead, one step
                int before = in.recorder.take() == null ? 0 : in.recorder.take().keys.size();
                View coralNow = byDesc(a, a.getString(R.string.avatar_kl_hover_drop, "Coral"));   // (found again: the panel may have been rebuilt)
                assertNotNull("the Coral chip", coralNow);
                Emu.tap(coralNow);
                Emu.sleep(1200);
                check(in.recorder.take() != null && in.recorder.take().keys.size() == before + 1
                        && a.getString(R.string.avatar_kl_step_drop, "Coral").equals(undoName(a)), "Coral dropped while stopped: on the take at the playhead, one undo step");

                // 6. looks: the stage's folded shelf twirls open with its caret
                LooksShelf shelf = (LooksShelf) field(field(a, "keysLooks"), "stageShelf");
                View caret = byDesc(a, a.getString(R.string.avatar_kl_hover_open_looks));
                check(shelf != null && !shelf.isOpen() && caret != null, "on the stage the looks are folded behind a caret");
                shot(out, "06-looks-folded");
                if (caret != null) Emu.tap(caret);
                Emu.sleep(1200);
                check(shelf != null && shelf.isOpen() && byDesc(a, a.getString(R.string.avatar_kl_hover_save_look)) != null, "...the caret twirls it open: Save this look first");
                // the look will keep Coral on and the Cheery mood (real taps on the Buttons and Mood chips where Topps has them)
                setButton(a, in, "Coral", true);
                setMood(a, in, "Cheery");
                View save = byDesc(a, a.getString(R.string.avatar_kl_hover_save_look));
                assertNotNull("Save this look", save);
                Emu.tap(save);
                Emu.sleep(1500);
                CharacterDoc doc = (CharacterDoc) field(a, "character");
                check(Looks.list(doc.json).length() == 1 && a.getString(R.string.avatar_kl_step_save_look, "Look 1").equals(undoName(a)), "Save this look: Look 1, one undo step");
                shot(out, "07-look-saved");
                // AVA-j2: Look 1's card shows Coral (Topps's greens turned coral), not his plain colours
                int[] gr = {0, 0};
                for (int k = 0; k < 20 && gr[0] == 0; k++) {
                    gr = greenOf(byDesc(a, a.getString(R.string.avatar_kl_hover_wear, "Look 1")));
                    if (gr[0] == 0) Emu.sleep(500);
                }
                check(gr[0] > 50 && gr[1] * 10 < gr[0], "Look 1's card shows its Coral colours (" + gr[1] + " green of " + gr[0] + " coloured pixels)");
                shot(out, "07b-look-card-coral");
                // change the character (a layer's eye shut, the room's own step), then wear the look back
                CharacterDoc.Node layer = firstShown(doc);
                assertNotNull("Topps has a layer to hide", layer);
                Emu.ins().runOnMainSync(() -> a.eye(layer));
                setButton(a, in, "Coral", false);                                  // and the live half changed too
                setMood(a, in, "Sleepy");
                Emu.sleep(1200);
                check(node(a, layer.id).hidden, "a layer hidden: the character no longer wears Look 1");
                String whole0 = whole(a, in);                                     // the WHOLE character before the wear: file, buttons, mood
                shot(out, "08-changed");
                View wear = byDesc(a, a.getString(R.string.avatar_kl_hover_wear, "Look 1"));
                assertNotNull("the Look 1 card", wear);
                Emu.tap(wear);
                Emu.sleep(1500);
                check(!node(a, layer.id).hidden && a.getString(R.string.avatar_kl_step_wear, "Look 1").equals(undoName(a)), "tap Look 1: worn back (the layer shows), one undo step");
                check(in.isOn(coralId(a)) && "Cheery".equals(in.moodName()), "...its buttons and mood too (Coral on, Cheery)");
                shot(out, "09-look-worn");
                Emu.tap((View) field(a, "undoButton"));
                Emu.sleep(1500);
                check(node(a, layer.id).hidden, "one Undo takes the look off again");
                String whole1 = whole(a, in);
                check(whole1.equals(whole0), "...ALL of it: the whole character (file, buttons on, mood) is as before the wear"
                        + (whole1.equals(whole0) ? "" : " (before " + tail(whole0) + ", after " + tail(whole1) + ")"));
                Emu.tap((View) field(a, "redoButton"));
                Emu.sleep(1200);
                View shut = byDesc(a, a.getString(R.string.avatar_kl_hover_close_looks));
                if (shut != null) Emu.tap(shut);
                Emu.sleep(900);
                check(shelf != null && !shelf.isOpen(), "the caret folds the shelf away again");

                // 7. the Menu's shelf is the same component, open
                Emu.tap((View) field(a, "menuButton"));
                Emu.sleep(2000);
                check(Emu.find(a.getString(R.string.avatar_kl_save_look), 4000) != null && Emu.find("Look 1", 4000) != null, "the Menu shows the looks shelf: Save this look, Look 1");
                shot(out, "10-menu-looks");
                // AVA-u: the built-in Topps card shows his picture soon after the Menu opens (it waited ~40 s behind the room's file work)
                int toppsColours = 0;
                for (int k = 0; k < 20 && toppsColours < 40; k++) {
                    toppsColours = cardColours(a.getString(R.string.avatar_hover_open_one, a.getString(R.string.avatar_topps)));
                    if (toppsColours < 40) Emu.sleep(500);
                }
                check(toppsColours >= 40, "the Menu's Topps card shows his picture within 10 s (" + toppsColours + " colours in its top half)");
                shot(out, "10b-menu-topps-card");
                Emu.shell("input keyevent 4");
                Emu.sleep(1500);

                // 8. saved and opened again: the keys and the look stay
                int keysNow = in.recorder.take() == null ? 0 : in.recorder.take().keys.size();
                Emu.ins().runOnMainSync(a::saveNow);
                Emu.sleep(4000);
                String path = (String) field(a, "characterPath");
                check(path != null, "saved into the Joy Creator folder (" + path + ")");
                if (path != null) {
                    CharacterDoc file = JoyFolderHome.io().submit(() -> CharacterStore.read(app, path)).get();
                    JSONObject tj = file == null ? null : file.json.optJSONObject("take");
                    check(file != null && Looks.list(file.json).length() == 1 && tj != null && Take.fromJson(tj).keys.size() == keysNow,
                            "the file keeps the look and the take's " + keysNow + " keys");
                    CharacterStore.Entry entry = null;
                    for (CharacterStore.Entry e : JoyFolderHome.io().submit(() -> CharacterStore.list(app)).get()) if (path.equals(e.path)) entry = e;
                    final CharacterStore.Entry fe = entry;
                    check(fe != null, "...and lists it");
                    if (fe != null) {
                        Emu.ins().runOnMainSync(() -> a.openBuiltIn(cc.joycreator.avatar.file.CharacterAssets.PIP));
                        Emu.sleep(3000);
                        Emu.ins().runOnMainSync(() -> a.openFromFolder(fe));
                        Emu.sleep(4000);
                        CharacterDoc back = (CharacterDoc) field(a, "character");
                        Take bt = in.recorder.take();
                        check(Looks.list(back.json).length() == 1 && bt != null && bt.keys.size() == keysNow,
                                "opened again: Look 1 and the " + keysNow + " diamonds are back (" + (bt == null ? 0 : bt.keys.size()) + ")");
                        shot(out, "11-reopened");
                    }
                }
                assertTrue("the room is still open", !a.isFinishing());
            }
        } finally {
            Log.i(Emu.TAG, "pose keys and looks\n" + log);
        }
        assertTrue("checks failed:\n" + log, fails == 0);
    }

    /**
     * Plays the take from the start and watches: {stance level just before the key, the highest through its hold, the share of stage
     * pixels that differ between those two moments}.
     */
    private double[] playAndWatch(AvatarRoomActivity a, Inputs in, double kt, double hold, File out) throws Exception {
        double[] res = {0, 0, 0};
        View stage = (View) field(a, "glStage");
        Bitmap pre = null, during = null;
        Emu.ins().runOnMainSync(() -> { in.recorder.scrubTo(0); a.togglePlay(); });
        long until = SystemClock.uptimeMillis() + (long) ((kt + hold + 2) * 1000);
        while (SystemClock.uptimeMillis() < until) {
            double[] now = new double[2];
            Emu.ins().runOnMainSync(() -> {
                now[0] = in.recorder.clock();
                try {
                    cc.joycreator.avatar.solve.Signals s = (cc.joycreator.avatar.solve.Signals) field(a, "lastLive");
                    Double p = s == null ? null : s.pose.get(FOURS_POSE);
                    now[1] = p == null ? 0 : p;
                } catch (Exception e) {
                    now[1] = -1;
                }
            });
            if (now[0] > kt - 0.45 && now[0] < kt - 0.1 && pre == null) {
                res[0] = now[1];
                pre = Emu.screen();
            }
            if (now[0] > kt + Math.min(0.75, hold * 0.75) && now[0] < kt + hold) {
                if (now[1] > res[1]) res[1] = now[1];
                if (during == null && now[1] > 0.85) {
                    during = Emu.screen();
                    shot(out, "03b-playing-the-pose");
                }
            }
            if (now[0] > kt + hold + 0.5) break;
            Emu.sleep(40);
        }
        Emu.ins().runOnMainSync(() -> { if (in.recorder.playing()) a.togglePlay(); });
        if (pre != null && during != null) res[2] = differ(pre, during, stage);
        return res;
    }

    /** The share of pixels inside {@code v}'s box that differ clearly between two screenshots. */
    private static double differ(Bitmap x, Bitmap y, View v) {
        int[] at = new int[2];
        Emu.ins().runOnMainSync(() -> v.getLocationOnScreen(at));
        int x0 = Math.max(0, at[0]), y0 = Math.max(0, at[1]);
        int x1 = Math.min(Math.min(x.getWidth(), y.getWidth()), at[0] + v.getWidth()), y1 = Math.min(Math.min(x.getHeight(), y.getHeight()), at[1] + v.getHeight());
        long n = 0, d = 0;
        for (int j = y0; j < y1; j += 3)
            for (int i = x0; i < x1; i += 3) {
                int p = x.getPixel(i, j), q = y.getPixel(i, j);
                int dd = Math.abs(((p >> 16) & 255) - ((q >> 16) & 255)) + Math.abs(((p >> 8) & 255) - ((q >> 8) & 255)) + Math.abs((p & 255) - (q & 255));
                n++;
                if (dd > 60) d++;
            }
        return n == 0 ? 0 : d / (double) n;
    }

    private static float[] diamond(PoseKeyBar bar, int i) {
        float[][] p = new float[1][];
        Emu.ins().runOnMainSync(() -> p[0] = bar.diamondPoint(i));
        return p[0];
    }

    /** A real tap on the take card at its own pixels {@code p}. */
    private static void tapOnStrip(Object panel, float[] p) throws Exception {
        View strip = (View) field(panel, "strip");
        int[] at = new int[2];
        Emu.ins().runOnMainSync(() -> strip.getLocationOnScreen(at));
        float x = at[0] + p[0], y = at[1] + p[1];
        long t = SystemClock.uptimeMillis();
        Emu.touch(t, t, MotionEvent.ACTION_DOWN, x, y);
        Emu.touch(t, t + 60, MotionEvent.ACTION_UP, x, y);
    }

    /** The whole character as it shows: its file without the pictures (their size instead), every button on, the mood. */
    private static String whole(AvatarRoomActivity a, Inputs in) throws Exception {
        String[] out = new String[1];
        CharacterDoc d = (CharacterDoc) field(a, "character");
        Emu.ins().runOnMainSync(() -> {
            try {
                JSONObject j = new JSONObject(d.json.toString());
                Object pics = j.remove("pictures");
                j.remove(cc.joycreator.avatar.file.FreshMark.KEY);       // (the save's own mark: an autosave may set it at any moment)
                StringBuilder on = new StringBuilder();
                org.json.JSONArray tr = j.optJSONArray("triggers");
                for (int i = 0; tr != null && i < tr.length(); i++) if (in.isOn(tr.optJSONObject(i).optString("id"))) on.append(tr.optJSONObject(i).optString("id")).append(',');
                out[0] = j.toString() + "|pictures#" + String.valueOf(pics).length() + "|on=" + on + "|mood=" + in.moodName();
            } catch (Exception e) {
                out[0] = "unreadable " + e;
            }
        });
        return out[0];
    }

    private static String tail(String whole) {
        int i = whole.indexOf("|pictures#");
        return i < 0 ? whole : whole.substring(i);
    }

    private static String coralId(AvatarRoomActivity a) throws Exception {
        return idOf(a, "Coral");
    }

    /** The id of the character's button called {@code name}. */
    private static String idOf(AvatarRoomActivity a, String name) throws Exception {
        org.json.JSONArray tr = ((CharacterDoc) field(a, "character")).json.optJSONArray("triggers");
        for (int i = 0; tr != null && i < tr.length(); i++) if (name.equals(tr.optJSONObject(i).optString("name"))) return tr.optJSONObject(i).optString("id");
        return "";
    }

    /** A button on or off by a real tap on its chip in Perform's Buttons row. */
    private void setButton(AvatarRoomActivity a, Inputs in, String name, boolean on) throws Exception {
        if (in.isOn(idOf(a, name)) == on) return;
        View chip = byDesc(a, a.getString(R.string.avatar_hover_button, name));
        assertNotNull("the " + name + " button chip", chip);
        Emu.tap(chip);
        Emu.sleep(600);
        check(in.isOn(idOf(a, name)) == on, name + (on ? " on" : " off") + " by its chip");
    }

    /** A mood by a real tap on its chip; Topps without eyelids has no Mood row, then the room's own setter. */
    private static void setMood(AvatarRoomActivity a, Inputs in, String mood) {
        View chip = byDesc(a, a.getString(R.string.avatar_hover_mood, mood.toLowerCase(java.util.Locale.ROOT)));
        if (chip != null) Emu.tap(chip);
        else Emu.ins().runOnMainSync(() -> in.mood(mood, System.currentTimeMillis()));
        Emu.sleep(900);
    }

    private void check(boolean ok, String what) {
        if (!ok) fails++;
        log.append(ok ? "PASS  " : "FAIL  ").append(what).append('\n');
    }

    private static CharacterDoc.Node firstShown(CharacterDoc d) {
        CharacterDoc.Node[] hit = {null};
        d.walk((n, depth, p) -> {
            if (hit[0] == null && p != null && "art".equals(n.type) && !n.hidden) hit[0] = n;
        });
        return hit[0];
    }

    private static CharacterDoc.Node node(AvatarRoomActivity a, String id) throws Exception {
        return ((CharacterDoc) field(a, "character")).find(id);
    }

    private static String undoName(AvatarRoomActivity a) throws Exception {
        RoomEdit ed = (RoomEdit) field(a, "edit");
        String[] top = new String[1];
        Emu.ins().runOnMainSync(() -> top[0] = ed.undoName());
        return top[0];
    }

    private static void shot(File out, String name) {
        try { Emu.save(Emu.screen(), new File(out, name + ".png")); } catch (Exception e) { Log.w(Emu.TAG, "no screenshot " + name, e); }
    }

    /** The shown view whose hover label is {@code hover}, brought into sight, or null. */
    /** {coloured pixels, of them green} in the picture on a card (0, 0 while it has none). */
    private static int[] greenOf(View card) {
        final int[] r = {0, 0};
        if (card == null) return r;
        Emu.ins().runOnMainSync(() -> {
            android.graphics.Bitmap b = pictureIn(card);
            if (b == null) return;
            for (int y = 0; y < b.getHeight(); y++) for (int x = 0; x < b.getWidth(); x++) {
                int c = b.getPixel(x, y);
                if ((c >>> 24) < 128) continue;
                double[] h = cc.joycreator.avatar.file.Tone.hsv(c);
                if (h[1] < 0.25 || h[2] < 0.2) continue;
                r[0]++;
                if (h[0] >= 120 && h[0] < 175) r[1]++;
            }
        });
        return r;
    }

    private static android.graphics.Bitmap pictureIn(View v) {
        if (v instanceof android.widget.ImageView) {
            android.graphics.drawable.Drawable d = ((android.widget.ImageView) v).getDrawable();
            if (d instanceof android.graphics.drawable.BitmapDrawable) return ((android.graphics.drawable.BitmapDrawable) d).getBitmap();
        }
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) {
            android.graphics.Bitmap b = pictureIn(((ViewGroup) v).getChildAt(i));
            if (b != null) return b;
        }
        return null;
    }

    /** How many distinct colours the top half of a Menu card (found by its hover label, in whatever window is in front) shows. */
    private static int cardColours(String hover) {
        android.view.accessibility.AccessibilityNodeInfo n = Emu.find(hover, 1000);
        if (n == null) return 0;
        android.graphics.Rect r = new android.graphics.Rect();
        n.getBoundsInScreen(r);
        android.graphics.Bitmap sc = Emu.screen();
        java.util.Set<Integer> seen = new java.util.HashSet<>();
        for (int y = r.top + 4; y < r.top + r.height() / 2 && y < sc.getHeight(); y += 2)
            for (int x = r.left + 4; x < r.right - 4 && x < sc.getWidth(); x += 2) seen.add(sc.getPixel(x, y) & 0xF0F0F0);
        return seen.size();
    }

    private static View byDesc(AvatarRoomActivity a, String hover) {
        View[] hit = new View[1];
        Emu.ins().runOnMainSync(() -> hit[0] = findDesc(a.getWindow().getDecorView(), hover));
        if (hit[0] != null) {
            View v = hit[0];
            Emu.ins().runOnMainSync(() -> v.requestRectangleOnScreen(new Rect(0, 0, v.getWidth(), v.getHeight()), true));
            Emu.sleep(300);
        }
        return hit[0];
    }

    private static View findDesc(View v, String hover) {
        if (v.isShown() && v.getContentDescription() != null && hover.contentEquals(v.getContentDescription())) return v;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) {
            View r = findDesc(((ViewGroup) v).getChildAt(i), hover);
            if (r != null) return r;
        }
        return null;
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
