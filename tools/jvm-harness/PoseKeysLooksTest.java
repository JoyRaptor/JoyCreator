import cc.joycreator.avatar.file.CharacterFile;
import cc.joycreator.avatar.file.FormatCheck;
import cc.joycreator.avatar.file.Looks;
import cc.joycreator.avatar.perform.Inputs;
import cc.joycreator.avatar.perform.PoseKeys;
import cc.joycreator.avatar.perform.Take;
import cc.joycreator.avatar.perform.TakeRecorder;
import cc.joycreator.avatar.studio.TakeClock;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

/**
 * AVA-j: pose keys dropped on a take (insert, remove, saved with the take, played as a hold that melts in and back out on the stance's
 * own spring, a mood key blended over the take's hand-over, Studio's clock easing a stance key itself, a recorded pass and its take
 * back keeping the keys) and saved looks (capture, change, wear back, kept through a save and a reload, the file still passing its
 * checks). Topps from the app's assets. Run: bash tools/jvm-harness/run-avatar-keyslooks.sh
 */
public class PoseKeysLooksTest {
    static int pass, fail;

    static void ok(boolean c, String what) {
        if (c) pass++;
        else {
            fail++;
            System.out.println("FAIL " + what);
        }
    }

    static JSONObject topps() throws Exception {
        String s = new String(Files.readAllBytes(new File("app/src/main/assets/avatar/topps.character.json").toPath()), StandardCharsets.UTF_8);
        return CharacterFile.upgrade(new JSONObject(s)).doc;
    }

    static Inputs rig(JSONObject doc) throws Exception {
        Inputs in = new Inputs();
        in.setSettings(doc.getJSONObject("settings"));
        in.setStances(doc);
        List<String> ids = new ArrayList<>();
        JSONArray tr = doc.getJSONArray("triggers");
        for (int i = 0; i < tr.length(); i++) ids.add(tr.getJSONObject(i).getString("id"));
        in.setButtons(ids);
        return in;
    }

    static double num(Object o) {
        return o instanceof Number ? ((Number) o).doubleValue() : 0;
    }

    /** A plain take of {@code seconds}, recorded with nothing pressed. */
    static Take plainTake(Inputs in, double seconds) {
        in.record();
        long t = 0;
        for (int i = 0; i < Math.round(seconds * 30); i++, t += 33) in.frame(1 / 30.0, t);
        in.recorder.stop();
        return in.recorder.take();
    }

    /** Plays the take from 0 and gives the stance level and the lanes at each asked time (seconds). */
    static Map<String, Object>[] playAt(Inputs in, double... at) {
        @SuppressWarnings("unchecked") Map<String, Object>[] out = new Map[at.length];
        in.recorder.scrubTo(0);
        in.recorder.play();
        long t = 100_000;
        double clock = 0;
        int k = 0;
        while (k < at.length && clock < 30) {
            Map<String, Object> f = in.frame(1 / 30.0, t);
            clock += 1 / 30.0;
            t += 33;
            while (k < at.length && clock >= at[k]) out[k++] = f;
        }
        in.recorder.stop();
        return out;
    }

    public static void main(String[] a) throws Exception {
        JSONObject doc = topps();
        String fours = "z1aom8", foursBtn = "t19tc0", coral = "t1bmb0";
        ok(doc.optJSONArray("poses") != null && "All fours".equals(doc.getJSONArray("poses").getJSONObject(0).optString("name")),
                "Topps has his All fours stance");

        // ── the list: time order, remove ──
        List<PoseKeys.Key> keys = new ArrayList<>();
        PoseKeys.Key k1 = PoseKeys.Key.button(foursBtn, fours, 0.7, "All fours");
        k1.t = 2.0;
        PoseKeys.Key k2 = PoseKeys.Key.mood("Cheery");
        k2.t = 0.5;
        PoseKeys.Key k3 = PoseKeys.Key.button(PoseKeys.STANDING, null, 0, "Standing");
        k3.t = 2.0;
        ok(PoseKeys.insert(keys, k1) == 0 && PoseKeys.insert(keys, k2) == 0 && PoseKeys.insert(keys, k3) == 2, "keys go in time order (a key at the same time goes after)");
        ok(keys.get(0) == k2 && keys.get(1) == k1 && keys.get(2) == k3, "...the order is 0.5, 2.0, 2.0");
        ok(PoseKeys.remove(keys, 2) && keys.size() == 2 && !PoseKeys.remove(keys, 5), "remove takes one key away; a missing index changes nothing");

        // ── saved with the take ──
        Inputs in = rig(doc);
        Take take = plainTake(in, 4.0);
        ok(take != null && take.n >= 115, "a 4 s take is recorded (" + (take == null ? 0 : take.n) + " frames)");
        take.keys.addAll(keys);
        JSONObject tj = take.toJson();
        ok(tj.optJSONArray("keys") != null && tj.getJSONArray("keys").length() == 2, "the take's JSON carries its keys");
        Take back = Take.fromJson(new JSONObject(tj.toString()));
        ok(back.keys.size() == 2 && back.sameAs(take) && "Cheery".equals(back.keys.get(0).id) && fours.equals(back.keys.get(1).pose)
                && Math.abs(back.keys.get(1).melt - 0.7) < 1e-9, "read back: the same keys, kinds, poses and melt (sameAs holds)");
        Take one = back.copy();
        one.keys.remove(0);
        ok(!one.sameAs(back) && back.keys.size() == 2, "a take with a key fewer is not the same take (an undo of a removed key is seen); copy is deep");
        ok(!new Take().toJson().has("keys"), "a take without keys writes no keys list");
        Take odd = take.copy();
        PoseKeys.Key k4 = PoseKeys.Key.mood("Sad");
        k4.t = 1.234567891;                                                   // a clock time, as a tap gives it
        PoseKeys.insert(odd.keys, k4);
        ok(Take.fromJson(new JSONObject(odd.toJson().toString())).sameAs(odd),
                "a key dropped at any clock time reads back as the same take (the room's undo sync does not see a change)");
        JSONObject bad = new JSONObject(tj.toString());
        bad.getJSONArray("keys").put(new JSONObject().put("t", "soon")).put(new JSONObject().put("t", 1).put("kind", "mood").put("id", "Grumpy"));
        ok(Take.fromJson(bad).keys.size() == 2, "damaged keys (no time, an unknown mood) are left out when read");

        // ── playback: the hold, the melt in and back out (the stance's own spring) ──
        in.recorder.setTake(back);
        double holdFrom = back.keys.get(1).t, holdTo = holdFrom + back.keys.get(1).hold;
        Map<String, Object>[] f = playAt(in, 1.0, holdFrom + 0.15, holdTo - 0.05, holdTo + 1.5);
        double before = num(f[0].get("pose:" + fours)), early = num(f[1].get("pose:" + fours)), held = num(f[2].get("pose:" + fours)), after = num(f[3].get("pose:" + fours));
        ok(before < 0.01, "before the key the take's pose shows (All fours " + before + ")");
        ok(early > 0.02 && early < 0.95, "the key's pose melts in, not a snap (" + early + " at +0.15 s)");
        ok(held > 0.9, "through its hold the key's pose shows (" + held + ")");
        ok(after < 0.05, "after the hold it melts back to the performance (" + after + ")");
        ok(num(f[2].get("g:" + foursBtn)) > 0.5, "the key presses the stance's button for its hold");
        double lidMid = num(playAt(in, 1.2)[0].get("lidLow"));
        ok(Math.abs(lidMid - Inputs.MOODS.get("Cheery")[2]) < 0.05, "a mood key holds its mood on the lids (lidLow " + lidMid + ")");
        Map<String, Object>[] g = playAt(in, 0.55);
        double lidIn = num(g[0].get("lidLow"));
        ok(lidIn > 0.01 && lidIn < Inputs.MOODS.get("Cheery")[2] - 0.05, "...and melts in over the take's hand-over (" + lidIn + " at +0.05 s)");
        // the take's own performance is untouched: the keys are a layer, never lanes
        List<Object> lane = back.ch.get("g:" + foursBtn);
        boolean untouched = true;
        for (Object v : lane == null ? Collections.emptyList() : lane) untouched &= num(v) < 0.5;
        ok(untouched, "the take's own lanes are never written by a key");

        // a stance key lets a stance that the performance pressed go; Standing lets every stance go
        Take pressed = back.copy();
        pressed.keys.clear();
        List<Object> on = new ArrayList<>();
        for (int i = 0; i < pressed.n; i++) on.add(1.0);
        pressed.ch.put("g:" + foursBtn, on);
        PoseKeys.Key stand = PoseKeys.Key.button(PoseKeys.STANDING, null, 0, "Standing");
        stand.t = 1.0;
        stand.hold = 1.5;
        pressed.keys.add(stand);
        in.recorder.setTake(pressed);
        Map<String, Object>[] s = playAt(in, 0.9, 2.4, 3.9);
        ok(num(s[0].get("pose:" + fours)) > 0.8 && num(s[1].get("pose:" + fours)) < 0.15 && num(s[2].get("pose:" + fours)) > 0.8,
                "Standing over a pressed All fours: down on all fours, up for the hold, down again (" + num(s[0].get("pose:" + fours)) + ", "
                        + num(s[1].get("pose:" + fours)) + ", " + num(s[2].get("pose:" + fours)) + ")");

        // ── Studio's clock: no springs there, so a stance key eases the stance itself ──
        Map<String, Object> st0 = TakeClock.sample(back, 1000), st1 = TakeClock.sample(back, Math.round((holdTo - 0.1) * 1000)), st2 = TakeClock.sample(back, Math.round((holdTo + 1.0) * 1000));
        ok(num(st0.get("pose:" + fours)) == 0 && num(st1.get("pose:" + fours)) > 0.9 && num(st2.get("pose:" + fours)) == 0,
                "Studio's clock shows the key's stance for its hold only (" + st0.get("pose:" + fours) + ", " + st1.get("pose:" + fours) + ", " + st2.get("pose:" + fours) + ")");
        Take right = TakeClock.sliceFrom(back, 1000);
        ok(right.keys.size() == 2 && right.keys.get(0).t == 0 && Math.abs(right.keys.get(0).hold - 0.5) < 0.04 && Math.abs(right.keys.get(1).t - (holdFrom - 1.0)) < 0.04,
                "a split keeps the right half's keys in place on the picture (one cut across keeps its rest)");

        // ── a pass over a take with keys keeps them; its take back too ──
        in.recorder.setTake(back.copy());
        in.record();
        long t = 200_000;
        for (int i = 0; i < 30; i++, t += 33) {
            in.head(0.5, 0.2);
            in.frame(1 / 30.0, t);
        }
        in.releaseHead();
        in.recorder.stop();
        ok(in.recorder.take().keys.size() == 2, "a pass recorded over the take keeps its keys");
        PoseKeys.Key late = PoseKeys.Key.mood("Sad");
        late.t = 0.4;
        PoseKeys.insert(in.recorder.take().keys, late);
        ok(in.recorder.undoPass() && in.recorder.take().keys.size() == 2, "taking the pass back gives the take as it was, keys and all");

        // ── looks: capture, change, wear back ──
        JSONObject d = topps();
        String hideId = firstArt(d.getJSONObject("root"));
        JSONObject look = Looks.capture(d, Looks.nextName(d, "Look"), Arrays.asList(coral, "nope"), "Sleepy");
        Looks.add(d, look);
        ok("Look 1".equals(look.optString("name")) && Looks.list(d).length() == 1 && "Look 2".equals(Looks.nextName(d, "Look")), "Save this look: named Look 1, the next is Look 2");
        ok(Looks.onButtons(d, look).equals(Collections.singletonList(coral)) && "Sleepy".equals(Looks.mood(look)), "...it keeps the buttons that are on (only the character's own) and the mood");
        ok(Looks.wearing(d, look, Collections.singletonList(coral), "Sleepy"), "...and the character is wearing it now");
        JSONObject mouth = node(d.getJSONObject("root"), "n40zk0");
        String restWas = mouth.getJSONObject("pick").getString("rest");
        node(d.getJSONObject("root"), hideId).put("hidden", true);
        mouth.getJSONObject("pick").put("rest", "n411qe");
        ok(!Looks.wearing(d, look, Collections.singletonList(coral), "Sleepy"), "after hiding a layer and changing a drawing it is not worn");
        Looks.wear(d, look);
        ok(!node(d.getJSONObject("root"), hideId).optBoolean("hidden", false) && restWas.equals(mouth.getJSONObject("pick").getString("rest")),
                "wear: the layer shows again and the set shows its drawing again");
        ok(Looks.wearing(d, look, Collections.singletonList(coral), "Sleepy"), "...worn again");
        node(d.getJSONObject("root"), hideId).put("hidden", true);
        JSONObject hid = Looks.capture(d, "Hidden", Collections.<String>emptyList(), null);
        node(d.getJSONObject("root"), hideId).remove("hidden");
        Looks.wear(d, hid);
        ok(node(d.getJSONObject("root"), hideId).optBoolean("hidden", false) && Looks.mood(hid) == null, "a look with a layer hidden hides it when worn");

        // ── wearing is ONE undo step that takes ALL of it off: the whole character (file and live buttons and mood) compared ──
        {
            JSONObject w = topps();
            Inputs live = rig(w);
            Looks.Ledger ledger = new Looks.Ledger();
            live.setButton(coral, true);
            live.mood("Cheery", 0);
            JSONObject party = Looks.capture(w, "Party", on(w, live), live.moodName());     // coral on, Cheery, everything shown
            Looks.add(w, party);
            node(w.getJSONObject("root"), hideId).put("hidden", true);                     // then a layer hidden, a drawing changed,
            node(w.getJSONObject("root"), "n40zk0").getJSONObject("pick").put("rest", "n411qe");
            live.setButton(coral, false);                                                  // coral off, another button on, Sleepy
            live.setButton(foursBtn, true);
            live.mood("Sleepy", 0);
            String whole0 = state(w, live);
            // the room's wear (KeysLooks.wear): the ledger, then ONE checked step (its tree before kept for Undo), then the live half
            String treeBefore = w.toString();
            Looks.Live was = new Looks.Live(on(w, live), live.moodName());
            Looks.Live wears = new Looks.Live(Looks.onButtons(w, party), Looks.mood(party));
            String prev = Looks.wornStep(w);
            String token = ledger.record(prev, was, wears);
            Looks.wearStep(w, party, token);
            String treeAfter = w.toString();
            putLive(w, live, wears);
            putLive(w, live, ledger.changed(Looks.wornStep(w)));                        // (the room's edited() after the step: nothing)
            String worn = state(w, live);
            ok(!worn.equals(whole0) && live.isOn(coral) && !live.isOn(foursBtn) && "Cheery".equals(live.moodName())
                    && !node(w.getJSONObject("root"), hideId).optBoolean("hidden", false), "wear Party: layer shown, drawing, coral on, the other off, Cheery");
            // one Undo: the tree as it was (RoomEdit restores the step's before), then edited() asks the ledger
            w = new JSONObject(treeBefore);
            putLive(w, live, ledger.changed(Looks.wornStep(w)));
            ok(state(w, live).equals(whole0), "one Undo of the wear gives the WHOLE character back: file, buttons and mood, all of it"
                    + (state(w, live).equals(whole0) ? "" : "\n  before " + brief(whole0) + "\n  after  " + brief(state(w, live))));
            // Redo: worn again, whole
            w = new JSONObject(treeAfter);
            putLive(w, live, ledger.changed(Looks.wornStep(w)));
            ok(state(w, live).equals(worn), "Redo wears it again, whole");
            // two wears undone one by one
            JSONObject calm = Looks.capture(w, "Calm", Collections.<String>emptyList(), "Relaxed");
            String t1 = w.toString(), s1 = state(w, live);
            String tok2 = ledger.record(Looks.wornStep(w), new Looks.Live(on(w, live), live.moodName()), new Looks.Live(Looks.onButtons(w, calm), "Relaxed"));
            Looks.wearStep(w, calm, tok2);
            putLive(w, live, new Looks.Live(Looks.onButtons(w, calm), "Relaxed"));
            ok(!live.isOn(coral) && "Relaxed".equals(live.moodName()), "a second look worn");
            w = new JSONObject(t1);
            putLive(w, live, ledger.changed(Looks.wornStep(w)));
            ok(state(w, live).equals(s1), "Undo of the second wear: back to the first look, whole");
            w = new JSONObject(treeBefore);
            putLive(w, live, ledger.changed(Looks.wornStep(w)));
            ok(state(w, live).equals(whole0), "Undo again: back to before any look, whole");
        }

        // ── save and reload: the keys and the looks stay; the file passes its checks ──
        d.put("take", back.toJson());
        JSONObject reread = CharacterFile.upgrade(new JSONObject(d.toString())).doc;
        ok(Looks.list(reread).length() == 1 && Looks.find(reread, look.getString("id")) != null, "a saved character reads back with its looks");
        Take rt = Take.fromJson(reread.getJSONObject("take"));
        ok(rt.sameAs(back) && rt.keys.size() == 2, "...and its take's keys");
        List<String> problems = new ArrayList<>();
        for (FormatCheck.Problem p : FormatCheck.check(reread)) problems.add(p.code + " " + p.say);
        List<String> before0 = new ArrayList<>();
        for (FormatCheck.Problem p : FormatCheck.check(topps())) before0.add(p.code + " " + p.say);
        problems.removeAll(before0);
        ok(problems.isEmpty(), "the file with keys and looks passes the format's checks " + problems);
        ok(Looks.rename(reread, look.getString("id"), " Party ") && "Party".equals(Looks.find(reread, look.getString("id")).optString("name")), "rename a look");
        ok(Looks.remove(reread, look.getString("id")) && !reread.has("looks") && !Looks.remove(reread, "x"), "remove a look (the list goes with the last one)");

        System.out.println("PoseKeysLooksTest: " + pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }

    /** The character's buttons that are on, in the file's order. */
    static List<String> on(JSONObject doc, Inputs in) {
        List<String> out = new ArrayList<>();
        JSONArray tr = doc.optJSONArray("triggers");
        for (int i = 0; tr != null && i < tr.length(); i++) if (in.isOn(tr.optJSONObject(i).optString("id"))) out.add(tr.optJSONObject(i).optString("id"));
        return out;
    }

    /** As the room's KeysLooks.putLive: the buttons exactly as {@code l} has them, and its mood. */
    static void putLive(JSONObject doc, Inputs in, Looks.Live l) {
        if (l == null) return;
        JSONArray tr = doc.optJSONArray("triggers");
        for (int i = 0; tr != null && i < tr.length(); i++) in.setButton(tr.optJSONObject(i).optString("id"), l.on.contains(tr.optJSONObject(i).optString("id")));
        if (l.mood != null) in.mood(l.mood, 0);
    }

    /** The WHOLE character as it shows: its file (pictures left out only for length), then every button's state and the mood. */
    static String state(JSONObject doc, Inputs in) throws Exception {
        JSONObject d = new JSONObject(doc.toString());
        d.remove("pictures");
        JSONObject pics = doc.optJSONObject("pictures");
        return d.toString() + "|pictures#" + (pics == null ? 0 : pics.toString().hashCode()) + "|on=" + on(doc, in) + "|mood=" + in.moodName();
    }

    static String brief(String state) {
        return state.substring(Math.max(0, state.indexOf("|pictures#")));
    }

    static String firstArt(JSONObject n) {
        if ("art".equals(n.optString("type")) && !n.optBoolean("hidden", false)) return n.optString("id");
        JSONArray k = n.optJSONArray("kids");
        for (int i = 0; k != null && i < k.length(); i++) {
            String f = firstArt(k.optJSONObject(i));
            if (f != null) return f;
        }
        return null;
    }

    static JSONObject node(JSONObject n, String id) {
        if (id.equals(n.optString("id"))) return n;
        JSONArray k = n.optJSONArray("kids");
        for (int i = 0; k != null && i < k.length(); i++) {
            JSONObject f = node(k.optJSONObject(i), id);
            if (f != null) return f;
        }
        return null;
    }
}
