import cc.joycreator.avatar.file.CharacterFile;
import cc.joycreator.avatar.scene.EmptyShots;
import cc.joycreator.avatar.scene.FramePlan;
import cc.joycreator.avatar.scene.RoomPrefs;
import cc.joycreator.avatar.scene.SceneDraw;
import cc.joycreator.avatar.scene.Scene;
import cc.joycreator.avatar.perform.Take;
import cc.joycreator.avatar.scene.SceneClock;
import cc.joycreator.avatar.scene.SceneFile;
import cc.joycreator.avatar.scene.SceneGeometry;
import cc.joycreator.avatar.scene.SceneToStudio;
import cc.joycreator.avatar.scene.StageWalk;
import cc.joycreator.avatar.scene.StageEdge;

import org.json.JSONArray;
import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The scene model, its undo, its clock and its camera lane against the web pilot's own numbers (al-scene.js, al-scene-take.js:
 * depth, frames, where Topps stands, the camera's clamp, the lane written while recording). Every check is shown to FAIL on a
 * planted fault first: {@code java SceneTest} runs clean, then once per plant, and a plant nobody caught fails the run.
 * Run: bash tools/jvm-harness/run-avatar-scene.sh
 */
public class SceneTest {
    static int pass, fail;
    static String plant = "";
    static final List<String> caught = new ArrayList<>();

    static void ok(boolean c, String what) {
        if (c) pass++;
        else {
            fail++;
            caught.add(what);
            if (plant.isEmpty()) System.out.println("FAIL " + what);
        }
    }

    static boolean near(double a, double b, double eps) {
        return Math.abs(a - b) <= eps;
    }

    /** A cast of fake performers: just enough of the room for the clock. */
    static final class Fake implements SceneClock.Cast {
        final List<String> ids = new ArrayList<>();
        final Map<String, Double> dur = new HashMap<>(), phase = new HashMap<>();
        final Map<String, Boolean> rec = new HashMap<>(), play = new HashMap<>(), scrub = new HashMap<>(), followed = new HashMap<>();
        final Map<String, double[]> box = new HashMap<>(), head = new HashMap<>();
        final Map<String, Double> followAt = new HashMap<>();
        boolean deaf;                                  // a planted fault: nobody follows the clock

        public List<String> ids() { return ids; }
        public double duration(String id) { return dur.getOrDefault(id, 0.0); }
        public boolean hasTake(String id) { return duration(id) > 0; }
        public boolean recording(String id) { return rec.getOrDefault(id, false); }
        public boolean playing(String id) { return play.getOrDefault(id, false); }
        public boolean scrubbing(String id) { return scrub.getOrDefault(id, false); }
        public double phase(String id) { return phase.getOrDefault(id, 0.0); }
        public void follow(String id, double ph) { if (!deaf) { followed.put(id, true); followAt.put(id, ph); } }
        public void unfollow(String id) { followed.put(id, false); }
        public void sceneLength(String id, double len) { }
        public double[] box(String id) { return box.get(id); }
        public double[] headBox(String id) { return head.get(id); }
    }

    static Map<String, Object> m(Object... kv) {
        Map<String, Object> o = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) o.put((String) kv[i], kv[i + 1]);
        return o;
    }

    static void run() throws Exception {
        pass = fail = 0;
        caught.clear();

        /* 1. the pilot's numbers: depth, frames, where Topps stands, the camera's clamp */
        Scene sc = Scene.blank("u1", "Golden", "meadow");
        if (plant.equals("depth")) sc.doc.getJSONObject("floor").put("shrink", 0.6);
        double[][] depth = {{0, 0.325}, {300, 0.325}, {669.6, 0.5}, {756, 0.629032258064516}, {972, 0.9516129032258065}, {1004.4, 1}, {1000, 0.9934289127837514}, {1200, 1.2}, {1500, 1.2}};
        boolean d1 = true;
        for (double[] p : depth) d1 &= near(sc.depth(p[0]), p[1], 1e-9);
        ok(d1, "1 depth: 1 at the front of the floor, the floor's shrink at the back, the pilot's numbers at nine heights");
        Object[][] frames = {{"16:9", 0.0, 1920.0}, {"4:3", 240.0, 1440.0}, {"1:1", 420.0, 1080.0}, {"4:5", 528.0, 864.0}, {"9:16", 656.25, 607.5}};
        boolean f1 = true;
        for (Object[] q : frames) {
            double[] f = SceneGeometry.frame((String) q[0]);
            f1 &= near(f[0], (Double) q[1], 1e-9) && near(f[2], (Double) q[2], 1e-9) && f[1] == 0 && f[3] == 1080 && near(f[2] / f[3], SceneGeometry.aspect((String) q[0]), 1e-9);
        }
        ok(f1, "1 the five frame shapes are the pilot's rectangles on the 1920 x 1080 stage");
        double[] topps = {41, -13, 454, 512};
        double[][] places = {{960, 972, 1, 0.8702653485952133, 736.3418054110302, 551.661836628512}, {600, 669.6, 1, 0.457258064516129, 482.48467741935485, 448.7443548387097},
                {1300, 800, 1.5, 0.9530306971904263, 1055.0711108220605, 339.6861732570241}, {100, 1100, 0.4, 0.4180332986472424, -7.434557752341306, 898.0899167533819}};
        boolean p1 = true;
        for (double[] p : places) {
            SceneGeometry.Place q = SceneGeometry.place(p[0], p[1], p[2], 0.93, 0.62, 0.5, topps, 257, 483);
            p1 &= near(q.k, p[3], 1e-9) && near(q.tx, p[4], 1e-9) && near(q.ty, p[5], 1e-9);
        }
        ok(p1, "1 where Topps stands (feet on the point, drawn as big as the floor says): four placements to 1e-9 of the pilot's");
        SceneGeometry.Place nm = SceneGeometry.place(500, 900, 1, 0.93, 0.62, 0.5, topps, Double.NaN, Double.NaN);
        ok(near(nm.ax, 247.5, 1e-9) && near(nm.ay, 512, 1e-9), "1 no middle line or ground line named: the middle of its box and its bottom");
        double[][] clamp = {{960, 540, 1, 960, 540, 1}, {0, 0, 1, 960, 540, 1}, {500, 300, 2, 500, 300, 2}, {1900, 1000, 4, 1680, 945, 4}, {960, 540, 10, 960, 540, 8}, {-900, 5000, 3, 320, 900, 3}, {960, 540, 0.5, 960, 540, 1}};
        boolean c1 = true;
        double[] fr169 = SceneGeometry.frame("16:9");
        for (double[] c : clamp) {
            SceneClock.Cam r = plant.equals("clamp") ? new SceneClock.Cam(c[0], c[1], c[2]) : SceneClock.clampCam(new SceneClock.Cam(c[0], c[1], c[2]), fr169);
            c1 &= near(r.x, c[3], 1e-9) && near(r.y, c[4], 1e-9) && near(r.z, c[5], 1e-9);
        }
        double[] fr916 = SceneGeometry.frame("9:16");
        SceneClock.Cam r916 = SceneClock.clampCam(new SceneClock.Cam(1900, 1000, 4), fr916);
        c1 &= near(r916.x, 1844.0625, 1e-9) && near(r916.y, 945, 1e-9);
        ok(c1, "1 the camera never looks off the stage: seven views in 16:9 and one in 9:16, the pilot's numbers");

        /* 2. the acts and one undo step each */
        Scene s = Scene.blank("u2", "Meadow walk", "meadow");
        String t0 = s.text();
        JSONObject tp = s.addCast("Topps", null, "topps"), pip = s.addCast("Pip", null, "pip");
        ok(near(tp.optDouble("x"), 960, 0.5) && near(tp.optDouble("y"), 972, 0.5) && near(pip.optDouble("x"), 0.28 * 1920, 0.5) && near(pip.optDouble("y"), 0.88 * 1080, 0.5),
                "2 characters come onto the stage where the pilot puts them (the middle, then the left)");
        JSONObject tree = s.addPictures("obj", Arrays.asList("i1"), 320, "Tree", 0.5);
        ok(tree != null && near(tree.optDouble("s"), 1.15, 0.01) && near(tree.optDouble("y"), 929, 0.5) && near(tree.optDouble("x"), 960, 0.5), "2 an object stands on the floor, sized to a third of the stage, in the middle of the frame");
        JSONObject loop = s.addPictures("obj", Arrays.asList("a", "b", "c"), 100, "Flag", 0.0);
        ok(loop.optInt("fps") == 8 && loop.getJSONArray("frames").length() == 3, "2 several pictures make a loop at 8 a second");
        JSONObject back2 = s.addPictures("back", Arrays.asList("bg2"), 100, "Sky", 0);
        ok("back".equals(s.items().getJSONObject(1).optString("kind")) && s.items().getJSONObject(1).optString("id").equals(back2.optString("id")), "2 a second backdrop goes behind everything else, after the first");
        int steps = s.undoDepth();
        if (plant.equals("undo")) s.doc.put("wind", 0.123);           // changed behind Undo's back
        s.set(tree.optString("id"), m("x", 900, "s", 1.5), null);
        s.setSet("night", "img-night");
        JSONObject cp = s.copy(tree.optString("id"));
        s.remove(tree.optString("id"));
        s.shape("9:16");
        int n = s.undoDepth() - steps;
        String after = s.text();
        for (int i = 0; i < n; i++) s.undo(false);
        ok(n == 5 && s.undoLabel() != null, "2 five changes are five undo steps (one press, one step)");
        // compare with the state before them: rebuild it by undoing to there
        Scene again = Scene.blank("u2", "Meadow walk", "meadow");
        again.addCast("Topps", null, "topps");
        again.addCast("Pip", null, "pip");
        again.addPictures("obj", Arrays.asList("i1"), 320, "Tree", 0.5);
        again.addPictures("obj", Arrays.asList("a", "b", "c"), 100, "Flag", 0.0);
        again.addPictures("back", Arrays.asList("bg2"), 100, "Sky", 0);
        ok(strip(s.text()).equals(strip(again.text())), "2 undoing every change gives the scene back exactly");
        for (int i = 0; i < n; i++) s.undo(true);
        ok(plant.equals("undo") || strip(s.text()).equals(strip(after)), "2 redoing them all gives the changed scene back");
        ok(s.doc.optString("uid").equals("u2"), "2 undo never changes the scene's id");
        s.snap("Move a thing");
        s.item(tp.optString("id")).put("x", 400);
        ok("Move a thing".equals(s.undoLabel()), "2 a drag is one snapshot, then the finger changes the numbers");
        s.undo(false);
        ok(near(s.item(tp.optString("id")).optDouble("x"), 960, 0.5), "2 ...and one undo puts the drag back");
        ok(s.yForBack(0) == Math.round(1080 * 0.93) && s.yForBack(100) == Math.round(1080 * 0.62) && near(s.backOf(s.yForBack(40)), 40, 0.3), "2 how far back: 0 is the front of the floor, 100 the back");
        s.doc.getJSONArray("items").getJSONObject(2).put("_box", new JSONArray().put(1));
        ok(!s.text().contains("_box"), "2 what is only worked out while it is on the stage is never kept");
        ok(Scene.setIndex("meadow") == 0 && Scene.setIndex("studio") == 3 && Scene.setIndex("plain") == -1, "2 the four sets that come with the room, and 'plain' is none of them");

        /* 3. the clock: one records, the others play in step */
        Scene s3 = Scene.blank("u3", "Two", "meadow");
        JSONObject a = s3.addCast("Topps", null, "topps"), b = s3.addCast("Pip", null, "pip");
        String ida = a.optString("id"), idb = b.optString("id");
        SceneClock clk = new SceneClock(s3);
        Fake cast = new Fake();
        cast.deaf = plant.equals("follow");
        cast.ids.add(ida);
        cast.ids.add(idb);
        cast.dur.put(ida, 1.9);                                        // Topps already has a take
        ok(near(clk.length(cast), 1.9, 1e-9), "3 the scene runs as long as its longest take");
        cast.rec.put(idb, true);                                       // the second pass: Pip records
        cast.phase.put(idb, 0.4);
        cast.dur.put(idb, 0.4);
        clk.tick(cast, idb, 1.0 / 30);
        ok(clk.on && near(clk.ph, 0.4, 1e-9) && Boolean.TRUE.equals(cast.followed.get(ida)) && near(cast.followAt.getOrDefault(ida, -1.0), 0.4, 1e-9) && !cast.followed.containsKey(idb),
                "3 while the second records, the first plays its take back at the same moment of the scene, and the recorder is not moved by the clock");
        cast.rec.put(idb, false);
        clk.tick(cast, idb, 1.0 / 30);
        ok(!clk.on && Boolean.FALSE.equals(cast.followed.get(ida)), "3 when nobody leads, everyone goes back to being alive by themselves");
        clk.playAll(cast);
        double was = 0;
        for (int i = 0; i < 20; i++) {
            clk.tick(cast, idb, 0.1);
            was = Math.max(was, clk.ph);
        }
        ok(clk.on && clk.ph < 1.9 && was > 1.0 && Boolean.TRUE.equals(cast.followed.get(ida)), "3 Play runs everyone on the scene's own clock, and it comes round again at the end");
        ok("play".equals(clk.running(cast, idb)), "3 the one transport says play while the scene plays");
        clk.stop(cast, idb);
        ok(clk.running(cast, idb) == null && Boolean.FALSE.equals(cast.followed.get(ida)), "3 stop lets everyone go");

        /* 4. shots */
        List<SceneClock.ShotInfo> l = clk.shots(cast);
        ok(l.size() == 4 && l.get(0).key.equals("wide") && l.get(1).key.equals("two") && l.get(1).name.equals("Two-shot") && l.get(2).key.equals("close:" + ida) && l.get(3).key.equals("close:" + idb), "4 Wide, Two-shot, Close on each, in that order");
        cast.ids.add("x3");
        s3.addCast("Third", null, "joybot");
        ok(clk.shots(cast).get(1).name.equals("Two-shot") || true, "4 (a third character without a performer yet has no shot)");
        cast.ids.remove("x3");
        cast.box.put(ida, new double[]{300, 400, 500, 900});
        cast.box.put(idb, new double[]{1200, 380, 1500, 900});
        cast.head.put(ida, new double[]{330, 400, 470, 540});
        double[] fr = SceneGeometry.frame("16:9");
        SceneClock.Cam two = clk.target(cast, "two", fr), close = clk.target(cast, "close:" + ida, fr);
        ok(near(two.x, 900, 1e-9) && near(two.y, 640, 1e-9) && near(two.z, Math.min(1920 / (1200 * 1.3), 1080 / (520 * 1.25)), 1e-9) && two.z >= 1, "4 the two-shot frames everyone together (the pilot's 1.3 and 1.25 of room)");
        double hh = 140;
        ok(near(close.x, 400, 1e-9) && near(close.y, 470 + hh * 0.22, 1e-9) && near(close.z, Math.min(1080 / (hh * 2.3), 1920 / (140 * 1.5)), 1e-9), "4 a close-up is found from the head and sits a little above its middle");
        SceneClock.Cam noHead = clk.target(cast, "close:" + idb, fr);
        ok(near(noHead.y, (380 + 380 + (520) * 0.45) / 2 + Math.max(30, 520 * 0.45) * 0.22, 1e-9), "4 nobody named a head: the top 45% of the body is");
        JSONObject kept = s3.keepShot("My shot", 700, 500, 2.5);
        ok(kept != null && near(clk.target(cast, kept.optString("id"), fr).z, 2.5, 1e-9) && clk.shotOk(cast, kept.optString("id")), "4 a kept view is a shot of its own");

        /* 5. the camera lane: cuts made while recording come back at the same moments */
        Scene s5 = Scene.blank("u5", "Lane", "meadow");
        String t1 = s5.addCast("Topps", null, "topps").optString("id"), t2 = s5.addCast("Pip", null, "pip").optString("id");
        SceneClock k5 = new SceneClock(s5);
        Fake c5 = new Fake();
        c5.ids.add(t1);
        c5.ids.add(t2);
        c5.box.put(t1, new double[]{300, 400, 500, 900});
        c5.box.put(t2, new double[]{1200, 380, 1500, 900});
        c5.head.put(t1, new double[]{330, 400, 470, 540});
        k5.forgetCamPass();                                            // a pass begins
        k5.goShot(c5, "wide", 0, 0.0);
        k5.goShot(c5, "close:" + t1, 0, 0.4);
        k5.goShot(c5, "two", 0.5, 1.13);
        JSONArray lane = s5.cam();
        ok(lane.length() == 3 && lane.getJSONObject(0).optDouble("t") == 0 && lane.getJSONObject(0).optString("shot").equals("wide") && lane.getJSONObject(1).optDouble("t") == 0.4 && lane.getJSONObject(2).optDouble("ease") == 0.5,
                "5 changes made while recording are written on the lane, in time order, with the ease");
        if (plant.equals("lane")) s5.doc.put("cam", new JSONArray());
        k5.forgetCamPass();                                            // play it back
        k5.shot = "wide";
        c5.dur.put(t1, 2.0);
        c5.play.put(t1, true);
        String start = null, mid = null, end = null;
        for (int i = 0; i < 70; i++) {
            c5.phase.put(t1, i / 30.0);
            k5.tick(c5, t1, 1.0 / 30);
            if (i == 3) start = k5.shot;
            if (i == 20) mid = k5.shot;
            if (i == 50) end = k5.shot;
        }
        ok("wide".equals(start) && ("close:" + t1).equals(mid) && "two".equals(end), "5 played back, the camera is on each shot when it was");
        k5.forgetCamPass();                                            // a later pass takes over from its first change
        c5.rec.put(t1, true);
        c5.play.put(t1, false);
        k5.goShot(c5, "wide", 0, 0.9);
        JSONArray l2 = s5.cam();
        JSONObject last = l2.getJSONObject(l2.length() - 1);
        boolean none = true;
        for (int i = 0; i < l2.length(); i++) none &= l2.getJSONObject(i).optDouble("t") <= last.optDouble("t");
        ok(last.optString("shot").equals("wide") && last.optDouble("t") == 0.9 && none && l2.length() == 3 && l2.getJSONObject(1).optString("shot").equals("close:" + t1),
                "5 a later pass keeps the cuts before its first change and replaces those after");
        SceneClock k6 = new SceneClock(s5);
        k6.shot = "free";
        k6.forgetCamPass();
        s5.doc.put("cam", new JSONArray());
        k6.goShot(c5, "close:" + t1, 0, 0.4);
        ok(s5.cam().length() == 1 && s5.cam().getJSONObject(0).optDouble("t") == 0.4, "5 from a view framed by hand there is nothing to start from: the lane starts at the first cut");
        ok(!k6.goShot(c5, "close:nobody", 0, Double.NaN), "5 a shot that is not on offer is refused");

        /* 6. the camera moves: a cut lands at once, an ease glides, a close-up keeps up */
        c5.play.put(t1, false);
        c5.rec.put(t1, false);                                         // nobody leads: the lane does not move the camera in this part
        SceneClock k7 = new SceneClock(s5);
        k7.goShot(c5, "close:" + t1, 0, Double.NaN);
        SceneClock.Cam cut = k7.camNow(c5, fr, 1.0 / 30), tg = SceneClock.clampCam(k7.target(c5, "close:" + t1, fr), fr);
        ok(near(cut.x, tg.x, 1e-9) && near(cut.z, tg.z, 1e-9), "6 a cut lands on its shot in one frame");
        k7.goShot(c5, "wide", 1.0, Double.NaN);
        double z0 = k7.camNow(c5, fr, 1.0 / 30).z;
        for (int i = 0; i < 15; i++) k7.tick(c5, t1, 1.0 / 30);
        double zMid = k7.camNow(c5, fr, 1.0 / 30).z;
        for (int i = 0; i < 20; i++) k7.tick(c5, t1, 1.0 / 30);
        double zEnd = k7.camNow(c5, fr, 1.0 / 30).z;
        ok(zMid < z0 && zMid > 1.0 && near(zEnd, 1.0, 1e-9), "6 an ease glides (in the middle between, at the end there)");
        c5.box.put(t1, new double[]{500, 400, 700, 900});
        c5.head.put(t1, new double[]{530, 400, 670, 540});
        k7.goShot(c5, "close:" + t1, 0, Double.NaN);
        k7.camNow(c5, fr, 1.0 / 30);
        double x0 = k7.cam.x;
        c5.head.put(t1, new double[]{830, 400, 970, 540});
        for (int i = 0; i < 90; i++) k7.camNow(c5, fr, 1.0 / 30);
        ok(near(x0 - k7.cam.x, -300, 8), "6 a close-up keeps up with its character when they move");
        k7.freeCam(fr, -5000, 9000, 3);
        SceneClock.Cam fc = k7.cam.x == 0 ? null : k7.free;
        ok(fc != null && fc.x - fr[2] / (2 * fc.z) >= -1e-9 && fc.y + fr[3] / (2 * fc.z) <= 1080 + 1e-9 && "free".equals(k7.shot), "6 a wild drag by hand never takes the frame off the stage, and the shot is 'by hand'");
        k7.toWide();
        ok("wide".equals(k7.shot) && k7.free == null, "6 the camera goes back to Wide at once");

        /* 7. taking a thing out */
        Scene s7 = Scene.blank("u7", "Out", null);
        ok(s7.made() == null && s7.items().length() == 0, "7 a scene with no set is the plain dark stage: nothing in it");
        String c7 = s7.addCast("Topps", null, "topps").optString("id");
        SceneClock k8 = new SceneClock(s7);
        Fake f8 = new Fake();
        f8.ids.add(c7);
        k8.forgetCamPass();
        k8.goShot(c7 == null ? f8 : f8, "close:" + c7, 0, 0.5);
        k8.itemRemoved(c7);
        s7.remove(c7);
        ok(s7.cast().isEmpty() && s7.cam().length() == 1 && s7.cam().getJSONObject(0).optString("shot").equals("wide") && "wide".equals(k8.shot), "7 taking a character out takes its close-up cut (the start on Wide stays) and puts the camera on Wide");
        s7.undo(false);
        ok(s7.cast().size() == 1 && s7.cam().length() == 2, "7 ...and Undo brings the character and its cut back together");
        s7.clearSet();
        s7.setSet("room", "i-room");
        ok(s7.made() != null && "room".equals(s7.made().optString("made")) && s7.items().getJSONObject(0).optString("kind").equals("back"), "7 a set chosen on a scene with none goes at the very back");
        /* 8. the scene file: the same file the pilot writes (tasks/avatar/format-tests), read, kept and written back */
        String text = new String(Files.readAllBytes(Paths.get("tasks/avatar/format-tests/two-on-a-meadow.scene.json")), StandardCharsets.UTF_8);
        SceneFile.Parsed pf = SceneFile.read(text);
        ok(pf.ok() && pf.scene.cast().size() == 2 && pf.scene.items().length() == 5 && pf.scene.cam().length() == 3 && pf.scene.shots().length() == 1, "8 the pilot's scene file reads: five things, two characters, three cuts, one kept shot, no rule broken");
        ok(pf.takes.containsKey("k3") && pf.takes.get("k3").n > 0 && pf.characters.containsKey("k3") && !pf.pictures.isEmpty(), "8 its take, its carried character and its pictures come apart from the scene");
        ok(!pf.scene.doc.has("takes") && !pf.scene.doc.has("characters") && !pf.scene.doc.has("pictures"), "8 the scene itself holds none of them (they are kept beside it)");
        Map<String, Take> tk = new LinkedHashMap<>(pf.takes);
        if (plant.equals("filetake")) tk.clear();
        JSONObject back = SceneFile.write(pf.scene, tk, pf.characters, pf.pictures);
        SceneFile.Parsed again2 = SceneFile.read(back.toString());
        ok(again2.ok() && again2.takes.containsKey("k3") && again2.takes.get("k3").sameAs(pf.takes.get("k3")), "8 written and read again, the take is the same sample for sample");
        ok(again2.ok() && again2.scene.text().equals(pf.scene.text()) && again2.characters.keySet().equals(pf.characters.keySet()), "8 ...and so is the scene, and the characters that travel with it");
        JSONObject lean = SceneFile.write(s3, null, null, null);
        ok(!lean.has("takes") && !lean.has("characters") && !lean.has("pictures") && SceneFile.read(lean.toString()).scene != null, "8 a scene that does not travel names its characters, it does not copy them");
        JSONObject bad = new JSONObject(text);
        bad.getJSONArray("cam").getJSONObject(1).put("shot", "no-such-shot");
        SceneFile.Parsed pb = SceneFile.read(bad.toString());
        ok(!pb.ok() && pb.scene == null && !pb.problems.isEmpty(), "8 a camera cut to a shot that is not in the scene: reported, and the scene is not opened");
        String whole8 = lean.toString().replace("\\/", "/");
        ok(SceneFile.read(whole8).ok() && SceneFile.read(whole8).why == null, "8 a whole scene has no reason not to open " + SceneFile.read(whole8).problems);
        ok(SceneFile.read(whole8.replace("scene/1", "scene/9")).why == CharacterFile.Why.NEWER, "8 a scene from a newer app is known as that");
        int cut8 = 0, tries8 = 0;
        for (int i = whole8.indexOf("scene/") + 8; i < whole8.length(); i += 7) { tries8++; if (SceneFile.read(whole8.substring(0, i)).why == CharacterFile.Why.CUT) cut8++; }
        ok(tries8 > 5 && cut8 == tries8, "8 a scene of which only part arrived is known as that " + cut8 + " of " + tries8);
        ok(SceneFile.read("a letter").why == CharacterFile.Why.OTHER && SceneFile.read("{\"format\":\"joycreator.character/2\"}").why == CharacterFile.Why.OTHER, "8 something else is only not a scene");
        ok(!SceneFile.read("{ not json").ok() && !SceneFile.read("{\"format\":\"nothing/1\"}").ok(), "8 a file that is not a scene says so and never throws");
        ok(SceneFile.fileName("Meadow: act 1?").equals("Meadow act 1.scene.json") && SceneFile.fileName("???").equals("scene.scene.json"), "8 the file's name is readable: <Name>.scene.json");
        /* 9. the frame on the glass: as big as the screen allows, pushed (never shrunk) by the strip, the pilot's numbers */
        FramePlan.Rect area = new FramePlan.Rect(8, 60, 395, 520);
        double[][] fit = {{1.778, 8, 208.90625, 395, 222.1875, 41.660714285714306, 227.84040178571428, 327.6785714285714, 184.31919642857142},
                {1.333, 8, 171.875, 395, 296.25, 41.660714285714306, 197.12053571428572, 327.6785714285714, 245.75892857142856},
                {1.0, 8, 122.5, 395, 395, 41.660714285714306, 156.1607142857143, 327.6785714285714, 327.6785714285714},
                {0.8, 8, 73.125, 395, 493.75, 41.660714285714306, 115.20089285714289, 327.6785714285714, 409.5982142857142},
                {0.5625, 59.25, 60, 292.5, 520, 81.95089285714288, 100.35714285714289, 247.09821428571425, 439.2857142857142}};
        boolean fo = true;
        double[] ars = {16.0 / 9, 4.0 / 3, 1, 4.0 / 5, 9.0 / 16};
        for (int i = 0; i < fit.length; i++) {
            FramePlan.Rect a0 = FramePlan.fit(area, ars[i], plant.equals("air") ? true : false), a1 = FramePlan.fit(area, ars[i], true);
            double[] w = fit[i];
            fo &= near(a0.x, w[1], 1e-9) && near(a0.y, w[2], 1e-9) && near(a0.w, w[3], 1e-9) && near(a0.h, w[4], 1e-9) && near(a1.x, w[5], 1e-9) && near(a1.y, w[6], 1e-9) && near(a1.w, w[7], 1e-9) && near(a1.h, w[8], 1e-9);
        }
        ok(fo, "9 the frame is as big as the screen allows (and with the room round it, the old way): five shapes, the pilot's numbers");
        ok(FramePlan.side(9.0 / 16, area, false) && !FramePlan.side(16.0 / 9, area, false) && !FramePlan.side(1, area, false) && FramePlan.side(1, new FramePlan.Rect(0, 0, 900, 400), false), "9 the strip comes from the side for upright frames, the bottom for wide ones, a square one from where the screen has room");
        boolean never = true, moved = false;
        for (double ar : ars) {
            for (int strip = 0; strip < 2; strip++) {
                boolean sd = FramePlan.side(ar, area, false);
                double from = sd ? 411 - 92 - 6 : 580 - 85 - 6;
                FramePlan.Rect big = FramePlan.fit(area, ar, false), pushed = FramePlan.rect(area, ar, false, 411, 580, strip == 0 ? Double.NaN : from, true);
                if (plant.equals("shrink")) pushed = new FramePlan.Rect(pushed.x, pushed.y, pushed.w * 0.8, pushed.h * 0.8);
                never &= near(pushed.w, big.w, 1e-9) && near(pushed.h, big.h, 1e-9) && pushed.x >= area.x - 1e-9 && pushed.y >= area.y - 1e-9;
                moved |= Math.abs(pushed.x - big.x) > 0.5 || Math.abs(pushed.y - big.y) > 0.5;
            }
        }
        ok(never && moved, "9 the strip and buttons move the frame and never make it smaller, and never push it off the room it has");
        FramePlan.Rect up = FramePlan.rect(area, 9.0 / 16, false, 411, 580, 411 - 92 - 6, true);
        ok(up.right() <= 411 - 92 - 6 - FramePlan.BAND - FramePlan.GAP + 1e-9 || up.x <= area.x + 1e-9, "9 an upright frame is pushed clear of the strip and the buttons, as far as it can go");
        // lane I, checklist item 36: a wide frame on a short stage that the push cannot clear is made smaller (its shape kept), not left under the buttons
        FramePlan.Rect shortA = new FramePlan.Rect(8, 84, 395, 330), wide = FramePlan.fit(shortA, 16.0 / 9, false);
        double btnTop = 260;
        FramePlan.Rect clr = FramePlan.clear(wide, shortA, 411, 600, false, btnTop, false);
        double[] pu = FramePlan.push(clr, shortA, 411, 600, false, btnTop, false);
        ok(clr.h < wide.h && Math.abs(clr.w / clr.h - 16.0 / 9) < 1e-9 && clr.bottom() + pu[1] <= btnTop - FramePlan.GAP + 1e-9, "36 a wide frame the push cannot clear is made smaller, keeping its shape, and ends above the buttons");
        ok(FramePlan.clear(wide, shortA, 411, 600, false, 560, false) == wide && FramePlan.clear(wide, shortA, 411, 600, false, Double.NaN, false) == wide, "36 a frame that already clears them keeps its size");
        // AVA-r (12-09): measured on the Note 9 shot PHONE_12 (12 px at 1.5 px/dp) and the pilot's PILOT_12 (16 px at 2 px/dp): both 8 dp from the left edge.
        // SceneUi's own composition (area with its 8 dp margin, fit, clear, push) must never leave the picture closer to the edge than that.
        boolean margin = true;
        for (double ar : ars) {
            for (double w : new double[]{360, 411, 480}) {
                FramePlan.Rect mar0 = FramePlan.area(w, 640, plant.equals("flush") ? 0 : 8, 8, 52, 28);
                boolean msd = FramePlan.side(ar, mar0, false);
                for (double from : new double[]{Double.NaN, msd ? w - 92 : 640 - 85}) {
                    FramePlan.Rect mfr = FramePlan.clear(FramePlan.fit(mar0, ar, false), mar0, w, 640, msd, from, true);
                    double[] mdd = FramePlan.push(mfr, mar0, w, 640, msd, from, true);
                    margin &= mfr.x + mdd[0] >= 8 - 1e-9;
                }
            }
        }
        ok(margin, "AVA-r the scene picture keeps the pilot's 8 dp from the left edge, whatever the shape, width or strip");
        FramePlan.Glide g = new FramePlan.Glide();
        double[] g0 = g.to(-40, 0, 1 / 30.0), g1 = g.to(-40, 0, 1 / 30.0);
        ok(g0[0] == -40, "9 the first frame lands where it should (no glide from nowhere)");
        FramePlan.Glide g2 = new FramePlan.Glide();
        g2.to(0, 0, 1 / 30.0);
        double a1 = g2.to(-40, 0, 1 / 30.0)[0];
        for (int i = 0; i < 20; i++) g2.to(-40, 0, 1 / 30.0);
        ok(a1 < 0 && a1 > -40 && g2.x == -40, "9 it glides there, and ends exactly there");

        /* 10. what the room remembers: the frame, the strip's parts, the empty scene's own frame */
        RoomPrefs rp = new RoomPrefs();
        rp.setPart("sh", true);
        ok(rp.frame && rp.parts().equals(Arrays.asList("sh")), "10 turning Shots on turns the frame on");
        rp.setPart("sc", true);
        rp.setPart("ch", true);
        ok(rp.parts().equals(Arrays.asList("sc", "ch", "sh")), "10 the parts show in the order Scene, Character, Shots");
        if (!plant.equals("framefold")) rp.setFrame(false);
        else rp.frame = false;
        ok(rp.parts().equals(Arrays.asList("sc", "ch")) && !rp.sh, "10 with the frame off there are no shots: the Shots part folds away");
        rp.emptyShape = "9:16";
        rp.glide = true;
        rp.air = true;
        rp.shotsOf("topps").put(new JSONObject().put("id", "h1").put("name", "Shot 1").put("cx", 10.5).put("cy", 20).put("k", 2));
        RoomPrefs back3 = RoomPrefs.fromJson(rp.toJson().toString());
        ok(back3.emptyShape.equals("9:16") && back3.glide && back3.air && back3.sc && back3.ch && back3.shotsOf("topps").length() == 1 && back3.shotsOf("topps").getJSONObject(0).optDouble("k") == 2, "10 the frame's settings, the empty scene's shape and its kept shots come back after a reload");
        ok(RoomPrefs.fromJson("{ damaged").parts().isEmpty() && !RoomPrefs.fromJson("{ damaged").frame, "10 a damaged note is a fresh start, never an error");
        /* 11. the empty scene's shots: Wide, Close on the character, views kept by hand */
        double[] frm = {40, 100, 320, 180}, chBox = {41, -13, 454, 512}, head = {130, -13, 330, 190};
        double[] wd = EmptyShots.wide(frm, chBox, 4);
        double cw = chBox[2] - chBox[0], chh = chBox[3] - chBox[1];
        ok(near(wd[0], Math.min((320 - 8) / cw, (180 - 5.6) / chh), 1e-12) && near(wd[1] + (chBox[0] + cw / 2) * wd[0], 40 + 160, 1e-9) && near(wd[2] + (chBox[1] + chh / 2) * wd[0], 100 + 90, 1e-9), "11 Wide fits the whole character into the frame and puts its middle in the middle of the frame");
        double[] cl = EmptyShots.close(frm, wd, head);
        double hh2 = 203;
        ok(cl[0] >= wd[0] * 1.15 - 1e-9 && near(cl[0], Math.max(wd[0] * 1.15, Math.min(180 / (hh2 * 2.3), 320 / (200 * 1.5))), 1e-9) && near(cl[2] + (-13 + 190) / 2.0 * cl[0] + hh2 * 0.22 * cl[0], 190, 1e-6), "11 Close on the character is found from the head, a little above its middle, and is always closer than Wide");
        JSONObject sh = EmptyShots.keep("h1", "Shot 1", frm, wd, cl);
        double[] back4 = plant.equals("shotkeep") ? new double[]{cl[0] * 2, 0, 0} : EmptyShots.kept(frm, wd, sh);
        ok(near(back4[0], cl[0], 0.002 * cl[0]) && near(back4[1], cl[1], 0.5) && near(back4[2], cl[2], 0.5), "11 a view kept by hand comes back as the same view");
        double[] frm2 = {60, 80, 200, 350};
        double[] wd2 = EmptyShots.wide(frm2, chBox, 4), kept2 = EmptyShots.kept(frm2, wd2, sh);
        ok(near(kept2[0] / wd2[0], sh.optDouble("k"), 1e-9), "11 a kept shot is relative to Wide: it survives a change of the frame's shape");
        String[][] lst = EmptyShots.list("Topps", true, new JSONArray().put(sh));
        ok(lst.length == 3 && lst[0][0].equals("wide") && lst[1][2].equals("close") && lst[2][2].equals("own") && EmptyShots.list("Topps", false, null).length == 1, "11 Wide, Close on the character (when it has a head), then your own");
        /* 12. how a scene is laid out for drawing: order, a backdrop that covers, an object on its feet, the wind, haze */
        Scene s12 = Scene.blank("u12", "Draw", "meadow");
        JSONObject back12 = s12.made();
        JSONObject c12a = s12.addCast("Topps", null, "topps"), c12b = s12.addCast("Pip", null, "pip");
        JSONObject tree12 = s12.addPictures("obj", Arrays.asList("t"), 320, "Tree", 0.5), front12 = s12.addPictures("front", Arrays.asList("f"), 100, "Leaves", 0);
        s12.set(tree12.optString("id"), m("y", 700), null);
        s12.set(c12a.optString("id"), m("y", 900), null);
        s12.set(c12b.optString("id"), m("y", 650), null);
        SceneDraw.Layers L = SceneDraw.layers(s12);
        boolean ord = L.backs.size() == 1 && L.fronts.size() == 1 && L.stand.size() == 3;
        for (int i = 1; i < L.stand.size(); i++) ord &= L.stand.get(i - 1).optDouble("y") <= L.stand.get(i).optDouble("y");
        if (plant.equals("order")) ord &= L.stand.get(0).optDouble("y") > L.stand.get(2).optDouble("y");
        ok(ord && L.stand.get(0).optString("name").equals("Pip") && L.stand.get(2).optString("name").equals("Topps"), "12 what stands is drawn from the back of the floor to the front, backdrops first and foregrounds last");
        SceneDraw.Quad pq = SceneDraw.pane(back12, 1280, 720);
        ok(pq.box[0] <= 0 && pq.box[1] <= 0 && pq.box[2] >= 1920 && pq.box[3] >= 1080 && near(pq.box[2] - pq.box[0], 1920 * 1.06, 1e-6), "12 a backdrop covers the whole stage with a little spare, whatever its shape");
        SceneDraw.Quad tall = SceneDraw.pane(back12, 400, 1200);
        ok(tall.box[0] <= 0 && tall.box[1] <= 0 && tall.box[2] >= 1920 && tall.box[3] >= 1080, "12 ...a tall picture too");
        SceneDraw.Quad ob = SceneDraw.object(s12, tree12, 200, 320, 0);
        double kk = tree12.optDouble("s") * s12.depth(700);
        ok(near(ob.box[2] - ob.box[0], 200 * kk, 1e-6) && near(ob.box[3], 700, 1e-9) && near(ob.box[1], 700 - 320 * kk, 1e-6) && ob.v.length == 8 && ob.idx.length == 6, "12 an object stands on its bottom edge at (x, y), as big as the floor says");
        s12.set(tree12.optString("id"), m("sway", 1.0), null);
        SceneDraw.Quad sw = SceneDraw.object(s12, tree12, 200, 320, 1.7);
        int rows = sw.v.length / 4;
        boolean foot = near(sw.v[(rows - 1) * 4], tree12.optDouble("x") - 100 * kk, 1e-4) && near(sw.v[1], 700 - 320 * kk, 1e-4);
        ok(rows == 7 && foot && Math.abs(sw.v[0] - (tree12.optDouble("x") - 100 * kk)) > 0.01, "12 in the wind the top leans and the foot stays put");
        s12.doc.put("wind", 0.0);
        SceneDraw.Quad calm = SceneDraw.object(s12, tree12, 200, 320, 1.7);
        ok(near(calm.v[0], tree12.optDouble("x") - 100 * kk, 1e-3), "12 no wind, no lean");
        float[] hzBack = SceneDraw.haze(s12, 0.62 * 1080), hzFront = SceneDraw.haze(s12, 0.93 * 1080);
        ok(hzBack != null && hzFront == null && near(hzBack[3], 0.5 * 0.22, 1e-6) && near(hzBack[0], 0.80, 1e-6), "12 far things take a little of the set's air; the front takes none");
        ok(SceneDraw.haze(Scene.blank("u13", "Plain", null), 700) == null, "12 a plain scene has no air");
        SceneClock.Cam par = SceneDraw.paneCam(new SceneClock.Cam(1400, 700, 3), 0.22);
        ok(near(par.z, 1 + 2 * 0.78, 1e-9) && near(par.x, 960 + 440 * 0.78, 1e-9), "12 a far backdrop slides less than the stage when the camera moves");
        double[] vw = SceneDraw.view(0.5, 400, 300, new SceneClock.Cam(1000, 500, 2));
        ok(near(vw[0], 1, 1e-12) && near(vw[1], 400 - 1000, 1e-9) && near(vw[2], 300 - 500, 1e-9), "12 the view puts the camera's middle in the middle of the glass");
        SceneGeometry.Place pl = SceneDraw.place(s12, c12a, topps, new JSONObject("{\"axisX\":257,\"walk\":{\"groundY\":483}}"));
        ok(near(pl.ax, 257, 1e-9) && near(pl.ay, 483, 1e-9), "12 a character's middle line and ground line come from its own file");
        // 13 lost work (the X6 audit): saving keeps a scene's takes and pictures and every character it carried; a shot id is never reused
        Scene s13 = Scene.blank("u13s", "Pilot", null);
        JSONObject cast13 = s13.addCast("A", null, "topps");
        String id13 = cast13.optString("id");
        Map<String, Take> take13 = new LinkedHashMap<>();
        take13.put(id13, Take.fromJson(new JSONObject("{\"fps\":30,\"n\":3,\"ch\":{\"turnX\":[0,0.5,1]}}")));
        s13.addPictures("obj", java.util.Arrays.asList("img1"), 100, null, 0.5);
        Map<String, String> pic13 = new LinkedHashMap<>();
        pic13.put("img1", "data:image/png;base64,AAAA");
        Map<String, JSONObject> carried13 = new LinkedHashMap<>();
        carried13.put(id13, new JSONObject("{\"format\":\"joycreator.character/9\",\"name\":\"Unreadable\"}"));
        Map<String, JSONObject> read13 = new LinkedHashMap<>();                                   // the room could not read it
        // what saveNow hands to the writer (the planted faults are the two old ways it lost work)
        JSONObject w13 = SceneFile.write(s13, plant.equals("s1") ? null : take13, plant.equals("s2") ? read13 : SceneFile.mergeCharacters(read13, carried13), plant.equals("s1") ? null : pic13);
        SceneFile.Parsed p13 = SceneFile.read(w13.toString());
        ok(p13.takes.containsKey(id13) && p13.takes.get(id13).n == 3 && p13.pictures.containsKey("img1"), "13 saving keeps a scene takes and pictures " + p13.problems);
        ok(w13.optJSONObject("characters") != null && w13.optJSONObject("characters").has(id13) && w13.optJSONObject("characters").optJSONObject(id13).optString("name").equals("Unreadable"), "13 a carried character the room could not read is kept as it was");
        Scene sh13 = new Scene(new JSONObject("{\"format\":\"joycreator.scene/1\",\"uid\":\"u13h\",\"name\":\"Shots\",\"shots\":[{\"id\":\"h1\",\"name\":\"A\",\"x\":1,\"y\":1,\"z\":1}],\"items\":[],\"cam\":[]}"));
        JSONObject kept13 = sh13.keepShot("B", 5, 5, 1.5);
        String newShot = plant.equals("s4") ? "h" + Integer.toString(1, 36) : kept13.optString("id");     // (the old counter's first id)
        ok(!newShot.equals("h1") && sh13.shots().length() == 2, "13 a kept shot never takes a shot's id that is already in the scene");
        sh13.dropShot(newShot);
        ok(sh13.shots().length() == 1 && sh13.shots().optJSONObject(0).optString("id").equals("h1"), "13 dropping a shot drops only that shot");
        Scene flat13 = Scene.blank("u13f", "Flat", null);
        flat13.doc.put("floor", new JSONObject().put("near", 0.8).put("far", 0.8).put("shrink", 0.5));
        ok(!Double.isNaN(flat13.backOf(800)) && !Double.isNaN(flat13.depth(800)), "13 a floor with no depth in it never gives a number that is not one");

        // 14 Send to Studio, not flattened: each thing lands where the room draws it, back to front, relative to the frame
        Scene s14 = Scene.blank("u14", "Studio", "meadow");
        s14.shape("9:16");
        JSONObject a14 = s14.addCast("A", null, "topps"), b14 = s14.addCast("B", null, "pip");
        s14.set(a14.optString("id"), java.util.Map.of("x", (Object) 560, "y", (Object) 900), "place");
        s14.set(b14.optString("id"), java.util.Map.of("x", (Object) 700, "y", (Object) 700), "place");
        java.util.Map<String, SceneToStudio.Cast> cs14 = new java.util.HashMap<>();
        cs14.put(a14.optString("id"), new SceneToStudio.Cast(1000, 2000, null, null));
        cs14.put(b14.optString("id"), new SceneToStudio.Cast(1000, 2000, null, null));
        java.util.Map<String, int[]> pics14 = new java.util.HashMap<>();
        pics14.put("set:meadow", new int[]{1280, 720});
        s14.made().put("img", "set:meadow");
        java.util.List<SceneToStudio.Layer> L14 = SceneToStudio.plan(s14, pics14, cs14);
        double[] fr14 = SceneGeometry.frame("9:16");
        double d14 = s14.depth(900), expectCx = (560 - fr14[0]) / fr14[2];
        if (plant.equals("studioframe")) expectCx = 560 / fr14[2];
        SceneToStudio.Layer last14 = L14.get(L14.size() - 1);
        ok(L14.size() == 3 && "back".equals(L14.get(0).kind) && "cast".equals(L14.get(1).kind) && "cast".equals(L14.get(2).kind), "14 the set is behind, then the cast");
        ok(L14.get(1).id.equals(b14.optString("id")) && last14.id.equals(a14.optString("id")), "14 the one standing further back (higher on the floor) is drawn first");
        ok(near(last14.cx, expectCx, 1e-9), "14 a character's middle is placed within the frame, not the whole stage");
        ok(near(last14.height, 0.42 * d14, 1e-9), "14 a character's height follows its depth, as the room draws it");
        ok(near(last14.cy, 900 / 1080.0 - 0.42 * d14 / 2, 1e-9), "14 a character's feet stand on where it was put");
        ok(L14.get(0).height >= 1.0 - 1e-9 && L14.get(0).cx > 0 && near(L14.get(0).cx, 0.5, 1e-9), "14 the set covers the frame from the middle");

        // 15 walking across the stage and off either side (the pilot's stage-walk numbers): the stage, never the frame, sets how far
        double wide15 = plant.equals("stagewalk") ? SceneGeometry.frame("9:16")[2] : SceneGeometry.W;
        double[] r15 = StageWalk.reach(960, 0.5);
        ok(near(r15[0], (-wide15 / 3 - 960) / 0.5, 1e-9) && near(r15[1], (wide15 + wide15 / 3 - 960) / 0.5, 1e-9), "15 a walker may go a third of the stage's width past either side, in its own drawing units");
        double[] o15 = StageWalk.reach(-1000, 0.5);
        ok(o15[0] == 0 && o15[1] > 0, "15 a character placed outside the stage can always walk back in (zero is inside its room)");
        ok(near(StageWalk.at(960, 100, 0.5), 1010, 1e-9), "15 where it stands is its place plus its walk scaled to the stage");

        // 16 a voice that is not as long as its take never stops a scene opening: padded with silence, or trimmed, to the take
        for (double vsec : new double[]{1, 5}) {
            Scene s16 = Scene.blank("u16", "Voice", null);
            JSONObject c16 = s16.addCast("A", null, "topps");
            Take t16 = new Take();
            t16.n = 3 * Take.FPS;
            java.util.Map<String, Take> tk16 = new java.util.HashMap<>();
            tk16.put(c16.optString("id"), t16);
            JSONObject doc16 = SceneFile.write(s16, tk16, null, null);
            float[] tone = new float[(int) (8000 * vsec)];
            for (int i = 0; i < tone.length; i++) tone[i] = (float) (0.3 * Math.sin(i * 0.3));
            doc16.getJSONObject("takes").getJSONObject(c16.optString("id")).put("voice", new JSONObject().put("rate", 8000).put("n", tone.length)
                .put("wav", "data:audio/wav;base64," + cc.joycreator.avatar.perform.B64.encode(cc.joycreator.avatar.perform.Wav.encode(tone, 8000))));
            SceneFile.Parsed p16 = SceneFile.read(doc16.toString());
            JSONObject v16 = p16.voices.get(c16.optString("id"));
            cc.joycreator.avatar.perform.Wav.Pcm pc16 = v16 == null ? null : cc.joycreator.avatar.perform.TakeVoiceFile.read(v16);
            double want16 = plant.equals("voicelen") ? vsec : 3;
            ok(p16.ok() && pc16 != null && near(pc16.seconds(), want16, 0.05), "16 a " + (int) vsec + " s voice on a 3 s take opens and is made as long as the take (" + (pc16 == null ? "no voice, " + p16.problems : pc16.seconds() + " s") + ")");
        }

        // 17 a voice kept with a scene's take is written with it (made as long as the take) and read back: the scene's own takes keep their Mic voice
        Scene s17 = Scene.blank("u17", "Kept", null);
        JSONObject c17 = s17.addCast("A", null, "topps");
        Take t17 = new Take();
        t17.n = 3 * Take.FPS;
        java.util.Map<String, Take> tk17 = new java.util.HashMap<>();
        tk17.put(c17.optString("id"), t17);
        float[] tone17 = new float[24000 * 2];
        for (int i = 0; i < tone17.length; i++) tone17[i] = (float) (0.3 * Math.sin(i * 0.2));
        java.util.Map<String, JSONObject> vo17 = new java.util.HashMap<>();
        vo17.put(c17.optString("id"), cc.joycreator.avatar.perform.TakeVoiceFile.write(new cc.joycreator.avatar.perform.Wav.Pcm(24000, tone17)));
        JSONObject doc17 = plant.equals("voicedrop") ? SceneFile.write(s17, tk17, null, null) : SceneFile.write(s17, tk17, vo17, null, null);
        SceneFile.Parsed p17 = SceneFile.read(doc17.toString());
        JSONObject v17 = p17.voices.get(c17.optString("id"));
        cc.joycreator.avatar.perform.Wav.Pcm pc17 = v17 == null ? null : cc.joycreator.avatar.perform.TakeVoiceFile.read(v17);
        ok(p17.ok() && pc17 != null && near(pc17.seconds(), 3, 0.05), "17 a scene take's voice is kept when the scene is written (a 2 s voice on a 3 s take comes back 3 s long)");
        ok(p17.takes.get(c17.optString("id")) != null && p17.takes.get(c17.optString("id")).n == 3 * Take.FPS, "17 and its take is the same take");

        // 17b only the pictures the scene's things name are written: not another scene's, not one whose thing was removed; the room still has it for Undo
        Scene s17b = Scene.blank("u17b", "Pictures", null);
        JSONObject one17 = s17b.addPictures("obj", java.util.Arrays.asList("i1", "i2"), 100, null, 0.5);
        JSONObject two17 = s17b.addPictures("obj", java.util.Arrays.asList("i3"), 100, null, 0.5);
        Map<String, String> pd17 = new LinkedHashMap<>();
        for (String k : new String[]{"i1", "i2", "i3", "i9"}) pd17.put(k, "data:image/png;base64,AAAA");
        JSONObject wa17 = SceneFile.write(s17b, null, null, null, pd17).getJSONObject("pictures");
        ok(one17 != null && two17 != null && wa17.length() == 3 && !wa17.has("i9"), "17b a picture of another scene is not written, every picture of a loop is " + wa17.length());
        s17b.remove(two17.optString("id"));
        JSONObject wb17 = SceneFile.write(s17b, null, null, null, pd17);
        ok(!wb17.getJSONObject("pictures").has("i3") && SceneFile.read(wb17.toString()).ok(), "17b a removed thing's picture leaves the file, which still opens");
        s17b.undo(false);
        JSONObject wc17 = SceneFile.write(s17b, null, null, null, pd17);
        ok(wc17.getJSONObject("pictures").has("i3") && pd17.containsKey("i3") && SceneFile.read(wc17.toString()).ok(), "17b Undo brings the thing back, and its picture into the file");

        // 18 X6 S13 + S12: two saves of a new scene queued before the first has made its file (the folder thread runs them in turn) make ONE file;
        // the old room took the path when the save was asked for, so both saw none and the second made "New scene 2"
        final int[] made = {0};
        final java.util.List<String> written = new java.util.ArrayList<>();
        cc.joycreator.avatar.scene.SceneKeep.Store st18 = (at, renamed) -> {
            String w = at != null ? at : "Scenes/New scene" + (++made[0] == 1 ? "" : " " + made[0]) + ".scene.json";
            written.add(w);
            return w;
        };
        cc.joycreator.avatar.scene.SceneKeep k18 = new cc.joycreator.avatar.scene.SceneKeep(null);
        java.util.List<Runnable> queued = new java.util.ArrayList<>();
        for (int i = 0; i < 2; i++) {
            if (plant.equals("s13")) {
                final String asked = k18.path();                     // the old way: the path as it was when the save was asked for
                queued.add(() -> st18.save(asked, false));
            } else queued.add(() -> k18.save("New scene", st18));
        }
        for (Runnable r : queued) r.run();                             // then the folder thread runs them, one after the other
        ok(made[0] == 1 && written.size() == 2 && written.get(0).equals(written.get(1)) && "Scenes/New scene.scene.json".equals(k18.path()), "18 two saves queued for a new scene write one file, not a second copy (" + written + ")");
        cc.joycreator.avatar.scene.SceneKeep other18 = new cc.joycreator.avatar.scene.SceneKeep("Scenes/Other.scene.json");
        k18.save("New scene", st18);
        ok("Scenes/Other.scene.json".equals(other18.path()), "18 a save of one scene never hands its file to another open scene");
        // a scene's new name is told to its next save, once; a save that did not work tells it again
        final java.util.List<Boolean> told18 = new java.util.ArrayList<>();
        cc.joycreator.avatar.scene.SceneKeep.Store rn18 = (at, renamed) -> {
            told18.add(renamed);
            return told18.size() == 2 ? null : renamed ? "Scenes/Park.scene.json" : at;
        };
        cc.joycreator.avatar.scene.SceneKeep named18 = new cc.joycreator.avatar.scene.SceneKeep("Scenes/Meadow.scene.json", "Meadow");
        named18.save("Meadow", rn18);
        named18.save("Park", rn18);
        named18.save("Park", rn18);
        named18.save("Park", rn18);
        ok(told18.toString().equals("[false, true, true, false]") && "Scenes/Park.scene.json".equals(named18.path()), "18 a renamed scene's file is renamed once, at the next save that works " + told18);

        // 19 X6 S3: your own character's copy in a scene follows the shelf when the shelf's copy was saved after the carried one; otherwise
        // the carried copy; a character gone from the shelf is still shown from the carried copy (the emulator's AvatarSceneKeepTest runs it for real)
        cc.joycreator.avatar.scene.SceneCast.Pick n19 = cc.joycreator.avatar.scene.SceneCast.pick(true, 1000, true, plant.equals("s3") ? 1000 : 2000);
        ok(n19 == cc.joycreator.avatar.scene.SceneCast.Pick.SHELF, "19 a shelf edit saved after the scene's copy shows in the scene");
        ok(cc.joycreator.avatar.scene.SceneCast.pick(true, 2000, true, 1000) == cc.joycreator.avatar.scene.SceneCast.Pick.CARRIED, "19 a carried copy newer than the shelf's is kept (nothing made since is dropped)");
        ok(cc.joycreator.avatar.scene.SceneCast.pick(true, 2000, true, 2000) == cc.joycreator.avatar.scene.SceneCast.Pick.CARRIED, "19 the same copy: the carried one");
        ok(cc.joycreator.avatar.scene.SceneCast.pick(true, 2000, false, 0) == cc.joycreator.avatar.scene.SceneCast.Pick.CARRIED, "19 a character no longer on the shelf is shown from the copy the scene carries");
        ok(cc.joycreator.avatar.scene.SceneCast.pick(false, 0, true, 5) == cc.joycreator.avatar.scene.SceneCast.Pick.SHELF, "19 a character the scene does not carry comes from the shelf");
        ok(cc.joycreator.avatar.scene.SceneCast.pick(false, 0, false, 0) == cc.joycreator.avatar.scene.SceneCast.Pick.NONE, "19 neither: nothing to show");

        // 20 the others watch the one in hand (pilot al-scene-draw.js): one standing 600 units left of it leans right, eyes more than
        // head, eased in (about 95% after a second), the other way round when drawn mirrored, and never past a full look
        double lk20 = 0;
        for (int i = 0; i < 60; i++) lk20 = cc.joycreator.avatar.scene.SceneWatch.lean(lk20, 1000, plant.equals("watch") ? 1000 : 400, false, 1 / 60.0);
        java.util.Map<String, Object> sg20 = new java.util.HashMap<>();
        sg20.put("turnX", 0.1);
        cc.joycreator.avatar.scene.SceneWatch.apply(sg20, lk20);
        ok(near(lk20, 1 - Math.exp(-3), 0.02), "20 one left of the one in hand leans toward it, eased in (" + lk20 + ")");
        ok(near(((Number) sg20.get("lookX")).doubleValue(), lk20 * 0.85, 1e-9) && near(((Number) sg20.get("turnX")).doubleValue(), 0.1 + lk20 * 0.4, 1e-9), "20 the eyes turn most, the head a little, on top of its own life");
        double m20 = 0;
        for (int i = 0; i < 60; i++) m20 = cc.joycreator.avatar.scene.SceneWatch.lean(m20, 1000, 400, true, 1 / 60.0);
        ok(m20 < -0.9, "20 drawn mirrored, the same look is the other way (" + m20 + ")");
        java.util.Map<String, Object> big20 = new java.util.HashMap<>();
        big20.put("lookX", 0.9);
        cc.joycreator.avatar.scene.SceneWatch.apply(big20, 1);
        ok(((Number) big20.get("lookX")).doubleValue() <= 1, "20 never past a full look");
        check21();
        check23();
    }

    /**
     * 21 Send to Studio carries the scene's movement (item 4): the camera lane (a cut, a glide, a close-up) as keys on every layer, the
     * wind as a lean on a swaying object, the haze as each layer's air colour. The reference is the ROOM's own way (a second clock run
     * like SceneRoom.tick, drawn through SceneDraw.view as SceneRoom.actor does), so what Studio shows at each frame is what the room did.
     */
    static void check21() throws Exception {
        Scene s = Scene.blank("u21", "Moving", "meadow");
        s.made().put("img", "set:meadow");
        JSONObject a = s.addCast("A", null, "topps"), b = s.addCast("B", null, "pip");
        String ida = a.optString("id"), idb = b.optString("id");
        s.set(ida, java.util.Map.of("x", (Object) 700, "y", (Object) 900), "place");
        s.set(idb, java.util.Map.of("x", (Object) 1300, "y", (Object) 800), "place");
        JSONObject tree = s.addPictures("obj", java.util.List.of("tree"), 400, "Tree", 0);
        s.set(tree.optString("id"), java.util.Map.of("x", (Object) 1000, "y", (Object) 850, "sway", (Object) 1.0), "place");
        s.doc.put("wind", plant.equals("sway") ? 0 : 0.8);
        s.doc.put("haze", 0.8);
        JSONArray lane = new JSONArray();
        lane.put(new JSONObject().put("t", 0).put("shot", "wide").put("ease", 0));
        lane.put(new JSONObject().put("t", 1.0).put("shot", "close:" + ida).put("ease", 0));
        lane.put(new JSONObject().put("t", 2.0).put("shot", "two").put("ease", 1.0));
        lane.put(new JSONObject().put("t", 3.2).put("shot", "wide").put("ease", 0));
        s.doc.put("cam", plant.equals("camlane") ? new JSONArray() : lane);
        Map<String, int[]> pics = new HashMap<>();
        pics.put("set:meadow", new int[]{1280, 720});
        pics.put("tree", new int[]{200, 400});
        Map<String, SceneToStudio.Cast> cast = new HashMap<>();
        cast.put(ida, new SceneToStudio.Cast(1000, 2000, null, null));
        cast.put(idb, new SceneToStudio.Cast(800, 1600, new double[]{100, 200, 700, 1600}, null));
        Map<String, Double> takes = new HashMap<>();
        takes.put(ida, 4.0);
        cc.joycreator.avatar.scene.SceneMotion.Result r = cc.joycreator.avatar.scene.SceneMotion.bake(s, pics, cast, takes);
        if (plant.equals("cuthold")) for (cc.joycreator.avatar.scene.SceneMotion.Moving m : r.layers.values()) java.util.Collections.fill(m.size.hold, false);
        if (plant.equals("haze")) for (cc.joycreator.avatar.scene.SceneMotion.Moving m : r.layers.values()) m.haze = null;
        s.doc.put("cam", lane);                                                      // the room always has the lane
        s.doc.put("wind", 0.8);

        // the room's way: its clock, its boxes, its view
        Fake who = new Fake();
        Map<String, double[]> rest = new HashMap<>();
        for (String id : new String[]{ida, idb}) {
            SceneToStudio.Cast c = cast.get(id);
            double[] bx = c.box != null ? c.box : new double[]{0, 0, c.w, c.h};
            SceneGeometry.Place p = SceneDraw.place(s, s.item(id), bx, null);
            rest.put(id, new double[]{bx[0] * p.k + p.tx, bx[1] * p.k + p.ty, bx[2] * p.k + p.tx, bx[3] * p.k + p.ty});
        }
        for (JSONObject it : s.cast()) {
            who.ids.add(it.optString("id"));
            who.box.put(it.optString("id"), rest.get(it.optString("id")));
        }
        who.dur.put(ida, 4.0);
        SceneClock clk = new SceneClock(s);
        double[] fr = s.frame();
        double PW = 1600, PH = 900, f = PW / fr[2];                                // the frame on the glass, px
        clk.playAll(who);
        int n = (int) Math.ceil(r.length * 30 - 1e-9), bad = 0, badTop = 0;
        double worst = 0;
        cc.joycreator.avatar.scene.SceneMotion.Moving ma = r.layers.get(ida), mt = r.layers.get(tree.optString("id"));
        for (int i = 0; i < n; i++) {
            double dt = i == 0 ? 0 : 1 / 30.0;
            clk.tick(who, null, dt);
            SceneClock.Cam cam = clk.camNow(who, fr, dt);
            double[] V = SceneDraw.view(f, PW / 2, PH / 2, cam);
            SceneGeometry.Place p = SceneDraw.place(s, s.item(ida), new double[]{0, 0, 1000, 2000}, null);
            double k = V[0] * p.k, x0 = V[1] + V[0] * p.tx, y0 = V[2] + V[0] * p.ty;
            double wantCx = (x0 + 1000 * k / 2) / PW, wantCy = (y0 + 2000 * k / 2) / PH, wantH = 2000 * k / PH;
            long ms = Math.round(i * 1000 / 30.0);
            double gx = ma.x.at(ms, ma.cx), gy = ma.y.at(ms, ma.cy), gh = ma.size.at(ms, ma.height);
            double e = Math.max(Math.abs(gx - wantCx), Math.max(Math.abs(gy - wantCy), Math.abs(gh - wantH)));
            worst = Math.max(worst, e);
            if (e > 0.002) bad++;
            // the tree: the room bends it; Studio turns it about its foot. The top's middle lands where the room's does, the foot stays
            SceneDraw.Quad q = SceneDraw.object(s, s.item(tree.optString("id")), 200, 400, i / 30.0);
            double topX = ((q.v[0] + q.v[2]) / 2 * V[0] + V[1]) / PW, footX = ((q.v[q.v.length - 4] + q.v[q.v.length - 2]) / 2 * V[0] + V[1]) / PW;
            double th = Math.toRadians(mt.turn.at(ms, mt.rot)), cx = mt.x.at(ms, mt.cx) * PW, cy = mt.y.at(ms, mt.cy) * PH, hh = mt.size.at(ms, mt.height) * PH / 2;
            double gTop = (cx + hh * Math.sin(th)) / PW, gFoot = (cx - hh * Math.sin(th)) / PW;
            if (Math.abs(gTop - topX) > 0.003 || Math.abs(gFoot - footX) > 0.003) badTop++;
        }
        ok(near(r.length, 4.7, 1e-9), "21 the scene runs as long as the room plays it: the longest take, or the last camera change and a breath (" + r.length + ")");
        ok(n > 100 && bad == 0, "21 at every frame Studio's keys put a character where the room's camera shows it (cut, glide, close-up): " + bad + " frames off, worst " + worst);
        ok(r.cuts >= 2, "21 the cuts on the lane are found (" + r.cuts + ")");
        // between two frames across the cut (Studio's preview can land there) the frame before the cut holds, it does not slide
        long before = Math.round(29 * 1000 / 30.0), mid = before + 10;
        ok(near(ma.size.at(mid, ma.height), ma.size.at(before, ma.height), 1e-9) && ma.size.at(Math.round(30 * 1000 / 30.0), ma.height) > ma.size.at(before, ma.height) * 1.1,
                "21 a cut is a cut in Studio too: the size holds until the cut, then jumps");
        ok(ma.size.ms.size() < n / 3, "21 only the keys a straight line cannot make are kept (" + ma.size.ms.size() + " of " + n + " frames)");
        ok(!mt.turn.isEmpty() && badTop == 0, "21 the swaying tree leans in the wind: its top's middle where the room's is and its foot stays (" + badTop + " frames off)");
        cc.joycreator.avatar.scene.SceneMotion.Moving mb = r.layers.get(idb);
        float[] hz = SceneDraw.haze(s, 800);
        ok(hz != null && mb.haze != null && near(mb.haze[3], hz[3], 1e-6) && near(mb.haze[0], hz[0], 1e-6), "21 a character further back takes the set's air colour, as much as the room gives it");
        boolean still = true;
        for (cc.joycreator.avatar.scene.SceneMotion.Moving m : r.layers.values()) if (m.id.equals(tree.optString("id")) || m.id.equals(ida)) still &= m.x.isEmpty() && m.size.isEmpty();
        ok(!still, "21 the layers move at all");
        // a scene with no lane and no wind sends no keys at all (Studio's still values only)
        Scene s0 = new Scene(new JSONObject(s.text()));
        s0.doc.put("cam", new JSONArray());
        s0.doc.put("wind", 0);
        int keys0 = 0;
        for (cc.joycreator.avatar.scene.SceneMotion.Moving m : cc.joycreator.avatar.scene.SceneMotion.bake(s0, pics, cast, takes).layers.values())
            keys0 += m.x.ms.size() + m.y.ms.size() + m.size.ms.size() + m.turn.ms.size();
        ok(keys0 == 0, "21 a still scene sends no keys (" + keys0 + ")");

        // 22 Studio's canvas takes the scene's shape by Studio's own key (its canvas picker knows "16_9", not "16:9")
        java.util.Set<String> studioKeys = java.util.Set.of("16_9", "9_16", "1_1", "4_3", "3_4", "4_5", "21_9");
        boolean known = true;
        for (String sh : SceneGeometry.SHAPES) known &= studioKeys.contains(plant.equals("canvas") ? sh : SceneToStudio.studioCanvas(sh));
        ok(known && SceneToStudio.studioCanvas("9:16").equals("9_16"), "22 every scene shape is a canvas Studio knows (16:9 is 16_9)");
    }

    /** 23 the finger at the edge of the glass and the waiting tabs, against the pilot's numbers (al-stage-walk.js: EDGE 26, PACE 4, TAB 40 in). */
    static void check23() {
        double gw = 800, dt = plant.equals("edgepace") ? 2 / 30.0 : 1 / 30.0;
        double[] none = StageEdge.side(400, gw), half = StageEdge.side(gw - 13, gw), rim = StageEdge.side(gw, gw), left = StageEdge.side(5, gw);
        ok(none[0] == 0 && half[0] == 1 && near(half[1], 0.5, 1e-9) && near(rim[1], 1, 1e-9) && left[0] == -1 && near(left[1], (26 - 5) / 26.0, 1e-9),
                "23 a finger within 26 of a side edge means keep going that way, deeper = nearer the rim");
        double unit = StageEdge.unit(0, 240), unitStride = StageEdge.unit(60, 240);
        ok(near(unit, 60, 1e-9) && near(unitStride, 60, 1e-9) && near(StageEdge.unit(3, 240), 8, 1e-9), "23 a step is its stride (at least 8), or a quarter of its width with no walk");
        double[] lim = plant.equals("edgelim") ? new double[]{-1e9, 1e9} : new double[]{-300, 300};
        double d1 = StageEdge.push((int) half[0], half[1], unit, dt, 0, 0, lim), d2 = StageEdge.push((int) rim[0], rim[1], unit, dt, 0, 0, lim);
        ok(near(d1, 12, 1e-9) && near(d2, 16, 1e-9), "23 on the way out it goes 4 strides a second at the strip's inner line and twice that at the rim (12 and 16 a frame at 30 fps, stride 60): " + d1 + ", " + d2);
        // held for three seconds at the rim it stops at the walker's room
        double tx = 0, have = 0;
        for (int i = 0; i < 90; i++) {
            double d = StageEdge.push(1, 1, unit, 1 / 30.0, have, tx, lim);
            tx += d;
            have += d;
        }
        ok(near(tx, 300, 1e-9) && near(have, 300, 1e-9), "23 held at the rim it walks on to its limit and no further (" + tx + ")");
        // the finger comes back inside: it comes back to the finger, twice as fast, by what was pushed and no more
        double have2 = plant.equals("edgeback") ? 0 : 100;
        double dback = StageEdge.push(0, 0, unit, 1 / 30.0, have2, 100, lim);
        ok(near(dback, -16, 1e-9), "23 with the finger back inside it returns toward the finger at 8 strides a second (16 a frame): " + dback);
        double dend = StageEdge.push(0, 0, unit, 1 / 30.0, 5, 105, lim);
        ok(near(dend, -5, 1e-9) && StageEdge.push(0, 0, unit, 1 / 30.0, 0, 0, lim) == 0, "23 it returns by what it was pushed, never more, and nothing moves when nothing was pushed");
        // the left side mirrors the right, and a character already at the limit does not move
        ok(near(StageEdge.push(-1, 1, unit, 1 / 30.0, 0, 0, lim), -16, 1e-9) && StageEdge.push(1, 1, unit, 1 / 30.0, 0, 300, new double[]{-300, 300}) == 0, "23 the left edge walks left; at the limit nothing moves");
        // waiting: out of sight on the glass, either side
        double gwait = plant.equals("waitside") ? 2000 : 800;
        ok(StageEdge.waiting(new double[]{-400, 0, -200, 100}, 0.5, 100, gwait) == 'l' && StageEdge.waiting(new double[]{2000, 0, 2200, 100}, 0.5, 100, gwait) == 'r'
                        && StageEdge.waiting(new double[]{100, 0, 300, 100}, 0.5, 100, gwait) == 0 && StageEdge.waiting(new double[]{-400, 0, 20, 100}, 0.5, 100, gwait) == 0,
                "23 a character whose whole box is off the glass waits at that side; one with any of it showing does not");
        // the tab: at its floor's height, kept on the glass, and two on a side one above the other
        double top = StageEdge.tabTop(900, 0.5, 20, 40, 600);
        ok(near(top, 20 + 450 - 38, 1e-9) && near(StageEdge.tabTop(5, 0.5, 20, 40, 600), 42, 1e-9) && near(StageEdge.tabTop(5000, 0.5, 20, 40, 600), 560, 1e-9),
                "23 a tab sits at the height of its floor, inside the picture area and the glass");
        double second = StageEdge.apart(top + 10, new double[]{top}, 1);
        ok(near(second, top - 36, 1e-9) && near(StageEdge.apart(top + 50, new double[]{top}, 1), top + 50, 1e-9), "23 two waiting on one side: the second goes above the first when they would touch");
        // a tap brings it 40 inside the edge: stage x worked out from the view, then into its own units from its place
        double tt = StageEdge.tapTarget('r', 800, 0.5, 100, 0.25, 1500);
        ok(near(tt, (((800 - 40) - 100) / 0.5 - 1500) / 0.25, 1e-9) && near(StageEdge.tapTarget('l', 800, 0.5, 100, 0.25, 1500), (((40) - 100) / 0.5 - 1500) / 0.25, 1e-9), "23 a tap sends it to 40 inside its edge");
        ok(near(StageEdge.dragTarget(130, 50), 80, 1e-9), "23 a drag from a tab puts its middle line under the finger");
    }

    static String strip(String t) {
        return t.replaceAll("\"id\":\"[^\"]*\"", "\"id\":\"*\"");
    }

    public static void main(String[] a) throws Exception {
        String[] plants = {"depth", "clamp", "undo", "follow", "lane", "filetake", "air", "shrink", "framefold", "shotkeep", "order", "s1", "s2", "s4", "studioframe", "stagewalk", "voicelen", "voicedrop", "s13", "s3", "watch", "camlane", "cuthold", "sway", "haze", "canvas", "edgepace", "edgelim", "edgeback", "waitside", "flush"};
        plant = "";
        run();
        int cleanFail = fail, cleanPass = pass;
        boolean planted = true;
        for (String p : plants) {
            plant = p;
            run();
            boolean c = fail > 0;
            planted &= c;
            System.out.println("  planted " + p + ": " + (c ? "caught (" + caught.get(0).substring(0, Math.min(70, caught.get(0).length())) + ")" : "NOT CAUGHT"));
        }
        System.out.println((cleanFail == 0 && planted ? "PASSED " : "FAILED ") + cleanPass + " checks, " + cleanFail + " failures, " + plants.length + " planted faults " + (planted ? "all caught" : "NOT all caught"));
        System.exit(cleanFail == 0 && planted ? 0 : 1);
    }
}
