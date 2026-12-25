import com.fadcam.ui.faditor.sprite.ClipPlayback;
import com.fadcam.ui.faditor.sprite.OnionAnchor;
import com.fadcam.ui.faditor.sprite.SpriteSheet;
import com.fadcam.ui.faditor.sprite.UndoFile;
import com.fadcam.ui.faditor.sprite.UndoFileTestDoor;
import com.fadcam.ui.faditor.sprite.UndoStore;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** SpriteLab post-ship ideas P057 (clip preview), P058 (onion anchor), P061 (undo history saved). Pure Java. */
public class SpriteLabPostTest {
    static int fails, checks;
    static void eq(String n, Object a, Object b) {
        checks++;
        if (!a.equals(b)) { fails++; System.out.println("FAIL " + n + ": got " + a + ", wanted " + b); }
    }

    public static void main(String[] x) {
        p057(); p058(); p061();
        if (fails == 0) System.out.println("SpriteLabPostTest: all " + checks + " passed");
        else { System.out.println(fails + " of " + checks + " failed"); System.exit(1); }
    }

    static List<Integer> l(Integer... v) { return new ArrayList<>(Arrays.asList(v)); }

    static void p057() {
        List<Integer> frames = l(5, 6, 7);
        // Holds count: frame 5 is held two ticks, the clip is 4 ticks long, then it loops.
        List<Integer> w = l(2, 1, 1);
        int[] want = {5, 5, 6, 7, 5, 5, 6};
        for (int t = 0; t < want.length; t++) eq("loop tick " + t, ClipPlayback.cellAtTick("loop", frames, w, t, 0), want[t]);
        // Ping-pong turns round without repeating the ends: 5 6 7 6 5 6
        int[] pp = {5, 6, 7, 6, 5, 6};
        for (int t = 0; t < pp.length; t++) eq("pingpong tick " + t, ClipPlayback.cellAtTick("pingpong", frames, l(1, 1, 1), t, 0), pp[t]);
        // A pingpong clip with weights keeps each mirrored frame's own hold.
        eq("pingpong held end", ClipPlayback.cellAtTick("pingpong", frames, l(1, 1, 3), 3, 0), 7);
        // A once clip repeats in a preview (it keeps showing what the clip is).
        eq("once repeats", ClipPlayback.cellAtTick("once", frames, l(1, 1, 1), 3, 0), 5);
        // No frames: the fallback, never a crash.
        eq("empty", ClipPlayback.cellAtTick("loop", new ArrayList<>(), null, 9, 42), 42);
        // A negative tick is tick 0.
        eq("negative tick", ClipPlayback.cellAtTick("loop", frames, null, -3, 0), 5);
        // Speed: the clip's own fps, else the sheet's, clamped to 1..60.
        eq("clip fps", ClipPlayback.tickMs(10f, 8f), 100L);
        eq("sheet fps when clip has none", ClipPlayback.tickMs(0f, 8f), 125L);
        eq("fps clamped high", ClipPlayback.tickMs(500f, 8f), 16L);
        eq("fps clamped low", ClipPlayback.tickMs(0.1f, 8f), 1000L);
        eq("no fps at all", ClipPlayback.tickMs(0f, 0f), 125L);
    }

    static void p058() {
        eq("pin a frame", OnionAnchor.toggle(OnionAnchor.NONE, 3), 3);
        eq("pin moves to another frame", OnionAnchor.toggle(3, 5), 5);
        eq("press again lets go", OnionAnchor.toggle(3, 3), OnionAnchor.NONE);
        eq("no current frame changes nothing", OnionAnchor.toggle(3, -1), 3);
        eq("ghost under another frame", OnionAnchor.ghosts(2, 4, 9), true);
        eq("no ghost of the frame on show", OnionAnchor.ghosts(4, 4, 9), false);
        eq("no ghost when none pinned", OnionAnchor.ghosts(-1, 4, 9), false);
        eq("no ghost when the grid shrank past it", OnionAnchor.ghosts(8, 1, 4), false);
        eq("alpha follows strength", OnionAnchor.alpha(0.4f), 102);
        eq("alpha never invisible", OnionAnchor.alpha(0.05f), 40);
        eq("alpha never solid", OnionAnchor.alpha(1f), 200);

        // It is saved with the sheet and comes back.
        SpriteSheet s = SpriteSheet.create("walk", "file:///walk.png");
        eq("starts unpinned", s.getOnionAnchor(), -1);
        s.setOnionAnchor(4);
        SpriteSheet back = SpriteSheet.fromJson(s.toJson());
        eq("round trip", back.getOnionAnchor(), 4);
        // Additive: a sheet that never pinned writes no key, so old files are byte-identical.
        s.setOnionAnchor(-1);
        eq("unpinned writes nothing", s.toJson().has("onionAnchor"), false);
        // Tolerant: a hand-edited bad value costs the pin, not the sheet.
        JsonObject j = s.toJson();
        j.addProperty("onionAnchor", "banana");
        eq("bad value is no pin", SpriteSheet.fromJson(j).getOnionAnchor(), -1);
        j.addProperty("onionAnchor", -7);
        eq("negative is no pin", SpriteSheet.fromJson(j).getOnionAnchor(), -1);
        // The undo snapshots are this JSON, so pinning is one undoable step.
        String before = s.toJson().toString();
        s.setOnionAnchor(2);
        eq("pin changes the snapshot", before.equals(s.toJson().toString()), false);
    }

    /** A phone with room for so many bytes, then none. */
    static com.fadcam.joyfolder.WholeFile.Opener room(int bytes) {
        return f -> new java.io.FileOutputStream(f) {
            @Override public void write(byte[] b) throws java.io.IOException {
                super.write(b, 0, Math.min(b.length, bytes));
                if (b.length > bytes) throw new java.io.IOException("write failed: ENOSPC (No space left on device)");
            }
        };
    }

    /** The file itself: a full phone, an older version's sheet, a sheet renamed or changed while it was away. */
    static void kept() {
        java.io.File dir = new java.io.File("tools/jvm-harness/out-spritelab-post/kept"), f = new java.io.File(dir, "s.sprite-undo"), tmp = new java.io.File(f.getPath() + ".tmp");
        try {
            SpriteSheet s = SpriteSheet.create("walk", "a.png");
            s.setGrid(4, 2);
            String head = s.toJson().toString();
            List<String> undo = new ArrayList<>(), none = new ArrayList<>();
            StringBuilder pad = new StringBuilder();
            for (int i = 0; i < 100_000; i++) pad.append('x');
            for (int i = 0; i < 20; i++) undo.add(snap("{\"step\":" + i + ",\"p\":\"" + pad + "\"}", "loop|0|"));
            UndoFileTestDoor.write(f, head, undo, none, room(Integer.MAX_VALUE));
            UndoStore.Loaded l = UndoFile.read(f, head, UndoFile::sameSheet);
            eq("written and read: every step", l == null ? -1 : l.undo.size(), 20);
            long before = f.length();
            boolean refused = false;
            try { UndoFileTestDoor.write(f, head, undo, none, room(10)); } catch (java.io.IOException e) { refused = true; }
            eq("no room at all: said to the room", refused, true);
            eq("no room at all: the file before stays", f.length(), before);
            eq("no room at all: no scrap is left holding the last of it", tmp.exists(), false);
            UndoFileTestDoor.write(f, head, undo, none, room(700_000));
            l = UndoFile.read(f, head, UndoFile::sameSheet);
            eq("little room: the newest steps are kept", l != null && l.undo.size() >= 5 && l.undo.get(0).equals(undo.get(0)), true);
            eq("little room: no scrap", tmp.exists(), false);
            com.google.gson.JsonObject old = com.google.gson.JsonParser.parseString(head).getAsJsonObject();
            old.remove("spriteSchemaVersion");
            old.remove("fps");
            UndoFileTestDoor.write(f, old.toString(), undo.subList(0, 3), none, room(Integer.MAX_VALUE));
            String now = SpriteSheet.fromJson(old).toJson().toString();
            eq("(an older version wrote it otherwise)", now.equals(old.toString()), false);
            l = UndoFile.read(f, now, UndoFile::sameSheet);
            eq("kept by an older version: still there", l == null ? -1 : l.undo.size(), 3);
            s.setName("run");
            UndoFileTestDoor.write(f, head, undo.subList(0, 3), none, room(Integer.MAX_VALUE));
            l = UndoFile.read(f, s.toJson().toString(), UndoFile::sameSheet);
            eq("renamed somewhere else: still there", l == null ? -1 : l.undo.size(), 3);
            s.setGrid(5, 2);
            eq("cut otherwise somewhere else: dropped", UndoFile.read(f, s.toJson().toString(), UndoFile::sameSheet) == null, true);
            UndoFileTestDoor.write(f, head, none, none, room(10));
            eq("no steps: no file", f.exists(), false);
        } catch (Exception e) {
            eq("the kept file: " + e, false, true);
        }
    }

    static String snap(String sheetJson, String roll) { return sheetJson + '\0' + roll; }

    static void p061() {
        String head = "{\"id\":\"a\",\"name\":\"walk \\\"1\\\"\"}";
        List<String> undo = new ArrayList<>(Arrays.asList(
                snap("{\"n\":3}", "loop|0|0:1,1:1,"),
                snap("{\"n\":2,\"name\":\"two\\nlines\"}", "loop|1|0:1,"),
                snap("{\"n\":1,\"unicode\":\"é中\\\\\"}", "pingpong|0|")));
        List<String> redo = new ArrayList<>(Arrays.asList(snap("{\"n\":4}", "loop|0|")));
        String text = UndoStore.encode(head, undo, redo);

        UndoStore.Loaded got = UndoStore.decode(text, head);
        eq("history comes back", got != null, true);
        if (got != null) {
            eq("undo steps equal, same order", got.undo, undo);
            eq("redo steps equal", got.redo, redo);
            eq("undo count", got.undo.size(), 3);
        }
        eq("sheet part of a snapshot", UndoStore.headOf(snap("{\"a\":1}", "loop|0|")), "{\"a\":1}");
        // The history belongs to the sheet it ended at: another sheet (changed while closed) drops it.
        eq("changed sheet drops history", UndoStore.decode(text, head + " ") == null, true);
        // Damaged files are no history, never an exception.
        eq("truncated file", UndoStore.decode(text.substring(0, text.length() / 2), head) == null, true);
        int taken = 0;
        for (int cut = 0; cut < text.length(); cut++) if (UndoStore.decode(text.substring(0, cut), head) != null) taken++;
        eq("cut anywhere, inside the last step too: no history (cuts taken for whole)", taken, 0);
        eq("garbage", UndoStore.decode("hello", head) == null, true);
        eq("empty", UndoStore.decode("", head) == null, true);
        eq("null", UndoStore.decode(null, head) == null, true);
        kept();
        // An empty history is legal and reads back empty.
        UndoStore.Loaded none = UndoStore.decode(UndoStore.encode(head, new ArrayList<>(), new ArrayList<>()), head);
        eq("empty history round trip", none != null && none.undo.isEmpty() && none.redo.isEmpty(), true);

        // Size cap: the oldest steps go first, so the newest undo always survives.
        List<String> big = new ArrayList<>();
        StringBuilder pad = new StringBuilder();
        for (int i = 0; i < 1_000_000; i++) pad.append('x');
        for (int i = 0; i < 10; i++) big.add(snap("{\"step\":" + i + "," + pad + "}", "loop|0|"));
        UndoStore.Loaded capped = UndoStore.decode(UndoStore.encode(head, big, new ArrayList<>()), head);
        eq("capped read back", capped != null, true);
        if (capped != null) {
            eq("capped to what fits", capped.undo.size() < 10 && capped.undo.size() >= 5, true);
            eq("newest step kept", capped.undo.get(0), big.get(0));
        }
    }
}
