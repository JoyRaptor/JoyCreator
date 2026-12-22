package com.fadcam.vislab.room;

import com.fadcam.vislab.model.VisScene;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** The folder's looks joining the ones made and changed while it was being read ({@link LooksTakeIn}), on the JVM. */
public final class LooksTakeInTest {

    private static int bad;

    private static void check(boolean ok, String what) {
        System.out.println((ok ? "ok   " : "FAIL ") + what);
        if (!ok) bad++;
    }

    private static VisScene look(String id, String name, String mark) {
        return VisScene.parse("{\"format\":\"joy.vis/1\",\"id\":\"" + id + "\",\"name\":\"" + name + "\",\"mark\":\"" + mark + "\",\"layers\":[]}");
    }

    private static String mark(VisScene s) {
        return s.json().get("mark").getAsString();
    }

    private static String all(LooksTakeIn t) {
        StringBuilder b = new StringBuilder();
        for (VisScene s : t.looks) b.append(s.id()).append('=').append(s.name()).append(':').append(mark(s)).append(' ');
        return b.toString().trim();
    }

    private static Map<String, VisScene> files(VisScene... s) {
        Map<String, VisScene> m = new LinkedHashMap<>();
        for (VisScene x : s) m.put(x.id(), x);
        return m;
    }

    private static Map<String, String> rels(VisScene... s) {
        Map<String, String> m = new LinkedHashMap<>();
        for (VisScene x : s) m.put(x.id(), "Supplies/Looks/" + x.name() + ".vis.json");
        return m;
    }

    public static void main(String[] args) {
        VisScene a = look("a", "A", "ship"), b = look("b", "B", "ship");
        Map<String, String> factory = new LinkedHashMap<>();
        factory.put("a", LooksTakeIn.text(a));
        factory.put("b", LooksTakeIn.text(b));
        Map<String, LooksTakeIn.Ahead> none = Collections.emptyMap();
        Map<String, VisScene> noPacks = Collections.emptyMap();

        // nothing touched: the files' versions, then the person's own
        VisScene fa = look("a", "A", "file"), sea = look("sea", "Sea", "file");
        LooksTakeIn t = new LooksTakeIn(Arrays.asList(a.copy(), b.copy()), 1, factory, none, files(fa, sea), rels(fa, sea), noPacks);
        check(all(t).equals("a=A:file b=B:ship sea=Sea:file"), "nothing touched: the folder's looks (" + all(t) + ")");
        check(t.stay == -1 && t.replaced[0] && !t.replaced[1], "nothing touched: nothing held on screen");

        // find 2: a new look made while the folder was read, and the folder has a "My look" of its own
        VisScene mine = look("my-look", "My look", "old"), made = look("my-look", "My look", "new");
        t = new LooksTakeIn(Arrays.asList(a.copy(), b.copy(), made), 2, factory, none, files(sea, mine), rels(sea, mine), noPacks);
        check(all(t).equals("a=A:ship b=B:ship sea=Sea:file my-look=My look:old my-look-2=My look 2:new"), "a new look is never dropped: it takes the next name (" + all(t) + ")");
        check(t.stay == 4 && t.looks.get(4) == made, "and it stays on screen");
        check(t.tailKept(2) && t.where[2] == 4, "an undo of making it still fits");
        String step = t.follow("{\"id\":\"my-look\",\"name\":\"My look\",\"mark\":\"step\",\"layers\":[]}");
        check(VisScene.parse(step).id().equals("my-look-2") && VisScene.parse(step).name().equals("My look 2"), "its undo steps follow its new name");

        // same name, other id: still told apart by name
        VisScene odd = look("x1", "my look", "old");
        t = new LooksTakeIn(Arrays.asList(a.copy(), look("my-look", "My look", "new")), 1, factory, none, files(odd), rels(odd), noPacks);
        check(t.looks.get(2).name().equals("My look 2"), "two looks never share a name");

        // a built-in changed here while the person's own copy of it was in the folder
        VisScene changed = look("a", "A", "now");
        t = new LooksTakeIn(Arrays.asList(changed, b.copy()), 0, factory, none, files(fa), rels(fa), noPacks);
        check(all(t).equals("a=A:now b=B:ship a-2=A 2:file"), "a built-in changed here wins, and the older copy stays beside it (" + all(t) + ")");
        check(t.stay == 0, "and stays on screen");
        check(VisScene.parse(t.follow(LooksTakeIn.text(a))).id().equals("a"), "its undo steps go on meaning it, not the older copy");
        VisScene shipped = look("a", "A", "ship");
        t = new LooksTakeIn(Arrays.asList(look("a", "A", "now"), b.copy()), 0, factory, none, files(shipped), rels(shipped), noPacks);
        check(t.looks.size() == 2, "an untouched copy in the folder is not kept as an extra look");

        // find 3: a look opened ahead of the read
        VisScene early = look("sea", "Sea", "file");
        Map<String, LooksTakeIn.Ahead> ahead = new LinkedHashMap<>();
        ahead.put("sea", new LooksTakeIn.Ahead("Supplies/Looks/Sea.vis.json", LooksTakeIn.text(early)));
        VisScene fresh = look("sea", "Sea", "file");
        t = new LooksTakeIn(Arrays.asList(a.copy(), b.copy(), early), 2, factory, ahead, files(fresh, mine), rels(fresh, mine), noPacks);
        check(all(t).equals("a=A:ship b=B:ship sea=Sea:file my-look=My look:old") && t.looks.get(2) == fresh, "untouched: the file's look, once");
        check(t.where[2] == 2 && t.stay == -1, "and the room knows where it went");
        early.json().addProperty("mark", "edited");
        t = new LooksTakeIn(Arrays.asList(a.copy(), b.copy(), early), 2, factory, ahead, files(mine, fresh), rels(mine, fresh), noPacks);
        check(all(t).equals("a=A:ship b=B:ship my-look=My look:old sea=Sea:edited"), "edited before the read ended: the edit wins, in its file's place (" + all(t) + ")");
        check(t.stay == 3 && !t.replaced[2], "and stays on screen");
        VisScene renamed = look("sea", "Ocean", "file");
        t = new LooksTakeIn(Arrays.asList(a.copy(), renamed), 1, factory, ahead, files(fresh), rels(fresh), noPacks);
        check(all(t).equals("a=A:ship sea=Ocean:file"), "renamed before the read ended: the new name");
        t = new LooksTakeIn(Arrays.asList(a.copy(), b.copy()), 0, factory, ahead, files(fresh), rels(fresh), noPacks);
        check(t.looks.size() == 2 && t.gone.equals(Arrays.asList("sea")), "deleted before the read ended: it stays deleted");
        t = new LooksTakeIn(Arrays.asList(a.copy(), early), 1, factory, ahead, files(), rels(), noPacks);
        check(all(t).equals("a=A:ship sea=Sea:edited"), "its file gone meanwhile: the look on screen is kept");
        // two files with one id: the one opened is the second
        VisScene first = look("sea", "Sea", "first"), second = look("sea-2", "Sea", "file");
        Map<String, String> two = new LinkedHashMap<>();
        two.put("sea", "Supplies/Looks/Other.vis.json");
        two.put("sea-2", "supplies/looks/sea.vis.json");
        t = new LooksTakeIn(Arrays.asList(a.copy(), early), 1, factory, ahead, files(first, second), two, noPacks);
        check(all(t).equals("a=A:ship sea=Sea:first sea-2=Sea:edited"), "a copied file with the same id: the edit goes to the file it was opened from (" + all(t) + ")");

        // packs: the person's copy wins, and keeps the pack's place
        VisScene pack = look("p", "P", "pack"), own = look("p", "P", "own");
        t = new LooksTakeIn(Arrays.asList(a.copy(), look("p", "P", "made")), 1, factory, none, files(sea, own), rels(sea, own), files(pack));
        check(all(t).equals("a=A:ship p=P:own sea=Sea:file p-2=P 2:made"), "packs, the person's copies, then what was made here (" + all(t) + ")");

        List<String> taken = new ArrayList<>(Arrays.asList("dust", "dust 2", "my look 9"));
        check(LooksTakeIn.freeName("Dust", new java.util.HashSet<>(taken)).equals("Dust 3"), "the next free number");
        check(LooksTakeIn.freeName("My look 9", new java.util.HashSet<>(taken)).equals("My look 10"), "and on from a number");
        check(LooksTakeIn.freeName("Area 51", new java.util.HashSet<>(taken)).equals("Area 51"), "a free name stays as it is");

        System.out.println(bad == 0 ? "LooksTakeInTest: all good" : "LooksTakeInTest: " + bad + " FAILED");
        if (bad > 0) System.exit(1);
    }
}
