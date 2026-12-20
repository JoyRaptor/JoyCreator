import cc.joycreator.avatar.file.CharacterFile;
import cc.joycreator.avatar.perform.Walker;
import cc.joycreator.avatar.solve.CharacterSolver;
import cc.joycreator.avatar.solve.Item;
import cc.joycreator.avatar.solve.Pics;
import cc.joycreator.avatar.solve.Signals;
import cc.joycreator.avatar.solve.SolveOut;
import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * AVA-z: the solver's output, bit for bit, as one hash per scenario, so a change made for speed (scratch reused between
 * frames) can be shown to draw exactly what it drew before. Every frame hashes everything a caller can read: each drawn
 * piece (vertices, texture places, triangles, opacity, order, masks), the picks, the matrices, the handles, the colour sets,
 * and what the solver writes back into the signals (anchors, tips).
 *
 * It also catches a reused array leaking out: each frame's output is hashed again after the NEXT frame has been solved; a
 * caller that keeps a frame (a take, the GL thread's layer list) must still see what it was given.
 *
 * Scenarios: the walk WalkerAllocProbe measures (Topps and Pip, 1200 frames), and every golden case of the pilot's characters,
 * live and still (building), 8 frames each.
 *
 * Usage: java SolverHashCheck write <file>   (baseline)   |   java SolverHashCheck check <file>   (must match)
 */
public class SolverHashCheck {
    static int leaks;

    public static void main(String[] a) throws Exception {
        Map<String, String> got = new LinkedHashMap<>();
        got.put("walk Topps", walk(OldTopps.json()));
        got.put("walk Pip", walk(WalkerTest.read("app/src/main/assets/avatar/pip.character.json")));
        String[][] gold = {
            {null, "tasks/avatar/golden/topps.golden.json", null},
            {"tasks/avatar/golden/squares.character.json", "tasks/avatar/golden/squares.golden.json", null},
            {"tasks/avatar/golden/gadget.character.json", "tasks/avatar/golden/gadget.golden.json", null},
            {"tasks/avatar/golden/pip.character.json", "tasks/avatar/golden/pip.golden.json", null},
            {null, "tasks/avatar/golden/topps-mask.golden.json", "tasks/avatar/golden/topps-mask.patch.json"},
        };
        for (String[] g : gold) {
            String ch = g[0] == null ? OldTopps.text() : read(g[0]);       // null: the Topps the baseline was made on (before TOPPS-1)
            if (g[2] != null) ch = CharacterSolverTest.masked(ch, new JSONObject(read(g[2])));
            for (boolean live : new boolean[] {true, false}) got.put(Paths.get(g[1]).getFileName() + (live ? " live" : " still"), golden(ch, new JSONObject(read(g[1])), live));
        }
        StringBuilder all = new StringBuilder();
        for (Map.Entry<String, String> e : got.entrySet()) all.append(e.getKey()).append(' ').append(e.getValue()).append('\n');
        System.out.print(all);
        System.out.println("reused output seen changed after the next frame: " + leaks);
        if (a.length >= 2 && a[0].equals("write")) { Files.write(Paths.get(a[1]), all.toString().getBytes(StandardCharsets.UTF_8)); System.out.println("baseline written"); }
        else if (a.length >= 2 && a[0].equals("check")) {
            String want = new String(Files.readAllBytes(Paths.get(a[1])), StandardCharsets.UTF_8).replace("\r\n", "\n");      // (a Windows checkout)
            boolean same = want.equals(all.toString());
            System.out.println(same && leaks == 0 ? "PASS: bit-identical to the baseline" : "FAIL: " + (same ? "" : "differs from the baseline; ") + (leaks == 0 ? "" : leaks + " leaks"));
            System.exit(same && leaks == 0 ? 0 : 1);
        }
        System.exit(leaks == 0 ? 0 : 1);
    }

    /** The probe's scenario: walking from rest, pushed right at frame 60. */
    static String walk(JSONObject file) throws Exception {
        JSONObject doc = CharacterFile.upgrade(file).doc;
        Walker w = new Walker(doc, new WalkerTest.Hands());
        CharacterSolver sv = new CharacterSolver(doc, new WalkerTest.PngPics(doc));
        w.reset();
        Map<String, double[]> anchor = new HashMap<>(), tips = new HashMap<>();
        MessageDigest all = MessageDigest.getInstance("SHA-256");
        Kept prev = null;
        for (int i = 0; i < 1200; i++) {
            if (i == 60) w.tx = 1e6;
            Signals S = new Signals();
            w.step(1 / 60.0, S, anchor, tips);
            CharacterSolver.Opt opt = new CharacterSolver.Opt();
            opt.live = true;
            opt.dt = 1 / 60.0;
            SolveOut o = sv.eval(S, opt);
            prev = frame(all, o, S, prev);
            anchor = new HashMap<>(S.anchor);
            tips = new HashMap<>(S.tips);
        }
        return hex(all.digest());
    }

    static String golden(String chText, JSONObject golden, boolean live) throws Exception {
        JSONObject ch = new JSONObject(chText);
        Pics pics = new WalkerTest.PngPics(ch);
        JSONArray cases = golden.getJSONArray("cases");
        int frames = golden.optInt("frames", 8);
        double dt = golden.optDouble("dt", 1 / 30.0);
        MessageDigest all = MessageDigest.getInstance("SHA-256");
        for (int ci = 0; ci < cases.length(); ci++) {
            CharacterSolver sv = new CharacterSolver(new JSONObject(chText), pics);
            CharacterSolver.Opt opt = new CharacterSolver.Opt();
            opt.live = live;
            opt.dt = dt;
            Signals S = Signals.fromJson(cases.getJSONObject(ci).getJSONObject("signals"));
            Kept prev = null;
            for (int i = 0; i < frames; i++) { S.t = i * dt; prev = frame(all, sv.eval(S, opt), S, prev); }
        }
        return hex(all.digest());
    }

    /** A frame's output and the hash it had when it was made. */
    static final class Kept { SolveOut o; Map<String, double[]> anchor, tips; byte[] h; }

    static Kept frame(MessageDigest all, SolveOut o, Signals S, Kept prev) throws Exception {
        if (prev != null && !MessageDigest.isEqual(prev.h, hash(prev.o, prev.anchor, prev.tips))) leaks++;
        Kept k = new Kept();
        k.o = o;
        k.anchor = new LinkedHashMap<>(S.anchor);                    // (the map is the caller's; the arrays in it are what must not change)
        k.tips = new LinkedHashMap<>(S.tips);
        k.h = hash(o, k.anchor, k.tips);
        all.update(k.h);
        return k;
    }

    static byte[] hash(SolveOut o, Map<String, double[]> anchor, Map<String, double[]> tips) throws Exception {
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        DataOutputStream d = new DataOutputStream(bo);
        d.writeInt(o.items.size());
        Map<Item, Integer> at = new HashMap<>();
        for (int i = 0; i < o.items.size(); i++) at.put(o.items.get(i), i);
        for (Item it : o.items) {
            s(d, it.id); s(d, it.img); s(d, it.tag); s(d, it.under);
            fl(d, it.v); fl(d, it.uv);
            if (it.idx == null) d.writeInt(-1); else { d.writeInt(it.idx.length); for (int x : it.idx) d.writeInt(x); }
            d.writeLong(Double.doubleToRawLongBits(it.a));
            d.writeBoolean(it.ghost); d.writeBoolean(it.nc); d.writeInt(it.nx); d.writeInt(it.ny);
            d.writeInt(it.clip == null ? -1 : it.clip.size());
            if (it.mask == null) d.writeInt(-1);
            else {
                s(d, it.mask.key);
                items(d, it.mask.inside);
                d.writeInt(it.mask.cuts == null ? -1 : it.mask.cuts.size());
                if (it.mask.cuts != null) for (List<Item> l : it.mask.cuts) items(d, l);
                d.writeInt(it.mask.more == null ? -1 : it.mask.more.size());
                if (it.mask.more != null) for (List<Item> l : it.mask.more) items(d, l);
            }
        }
        for (Map.Entry<String, String> e : new TreeMap<>(o.picks).entrySet()) { s(d, e.getKey()); s(d, e.getValue()); }
        dm(d, o.m); dm(d, o.before); dm(d, anchor); dm(d, tips);
        for (Map.Entry<String, double[][]> e : new TreeMap<>(o.pins).entrySet()) { s(d, e.getKey()); d.writeInt(e.getValue().length); for (double[] p : e.getValue()) db(d, p); }
        db(d, o.rootM); d.writeBoolean(o.flipped);
        d.writeInt(o.toneStops == null ? -1 : o.toneStops.size());
        if (o.toneStops != null) for (double[] p : o.toneStops) db(d, p);
        db(d, o.toneBox); d.writeLong(Double.doubleToRawLongBits(o.toneDir));
        d.flush();
        return MessageDigest.getInstance("SHA-256").digest(bo.toByteArray());
    }

    static void items(DataOutputStream d, List<Item> l) throws IOException {
        if (l == null) { d.writeInt(-1); return; }
        d.writeInt(l.size());
        for (Item it : l) { s(d, it.id); s(d, it.tag); fl(d, it.v); }
    }

    static void dm(DataOutputStream d, Map<String, double[]> m) throws IOException {
        d.writeInt(m.size());
        for (Map.Entry<String, double[]> e : new TreeMap<>(m).entrySet()) { s(d, e.getKey()); db(d, e.getValue()); }
    }

    static void s(DataOutputStream d, String s) throws IOException { if (s == null) d.writeInt(-1); else { d.writeInt(s.length()); d.writeChars(s); } }

    static void fl(DataOutputStream d, float[] v) throws IOException { if (v == null) { d.writeInt(-1); return; } d.writeInt(v.length); for (float f : v) d.writeInt(Float.floatToRawIntBits(f)); }

    static void db(DataOutputStream d, double[] v) throws IOException { if (v == null) { d.writeInt(-1); return; } d.writeInt(v.length); for (double f : v) d.writeLong(Double.doubleToRawLongBits(f)); }

    static String hex(byte[] b) { StringBuilder s = new StringBuilder(); for (int i = 0; i < 8; i++) s.append(String.format("%02x", b[i])); return s.toString(); }

    static String read(String p) throws Exception { return new String(Files.readAllBytes(Paths.get(p)), StandardCharsets.UTF_8); }
}
