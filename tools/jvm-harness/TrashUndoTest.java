import com.fadcam.model.TrashItem;
import com.fadcam.ui.library.TrashUndo;
import java.util.*;

/** Library "Undo" after Move to Trash: only what this move added to the Trash is put back. */
public class TrashUndoTest {
    static int fails = 0;
    static void check(String n, boolean ok) { if (!ok) { fails++; System.out.println("FAIL: " + n); } else System.out.println("ok: " + n); }
    static TrashItem t(String file, long at) { return new TrashItem("u", file, file, at, false, 1); }

    public static void main(String[] a) {
        List<TrashItem> before = Arrays.asList(t("old1.mp4", 10), t("joyfolder/old2.png", 20));
        // Nothing new: nothing to undo.
        check("nothing added", TrashUndo.added(before, before).isEmpty());
        // One new item next to older ones: only the new one comes back.
        List<TrashItem> after = new ArrayList<>(before);
        after.add(t("joyfolder/new.joyproject", 30));
        List<TrashItem> got = TrashUndo.added(before, after);
        check("one added", got.size() == 1 && got.get(0).getTrashFileName().equals("joyfolder/new.joyproject"));
        // The same name trashed twice at different moments is two items; the older stays.
        List<TrashItem> b2 = Arrays.asList(t("joyfolder/a.png", 100));
        List<TrashItem> a2 = Arrays.asList(t("joyfolder/a.png", 100), t("joyfolder/a.png", 200));
        got = TrashUndo.added(b2, a2);
        check("same name, new moment", got.size() == 1 && got.get(0).getDateTrashed() == 200);
        // Order of the result follows the Trash's order; a missing 'before' counts as empty.
        got = TrashUndo.added(null, a2);
        check("null before = all", got.size() == 2);
        check("null after = none", TrashUndo.added(before, null).isEmpty());
        // Two moves one after the other, the Trash read again only after both; and a Trash that did not answer the first time.
        TrashItem mine = t("VideoRecordings/mine.mp4", 100), next = t("VideoRecordings/next.mp4", 140), proj = t("joyfolder/p.joyproject", 150);
        List<TrashItem> all = Arrays.asList(t("VideoRecordings/old.mp4", 10), mine, next, proj);
        List<TrashItem> had = Arrays.asList(all.get(0));
        check("not the next move's", TrashUndo.added(had, all, 90, 120, x -> false).equals(Arrays.asList(mine)));
        check("not older trash, when the Trash gave no answer before", TrashUndo.added(null, all, 90, 120, x -> false).equals(Arrays.asList(mine)));
        check("a project's copy may come after the end", TrashUndo.added(had, all, 90, 120, x -> x == proj).equals(Arrays.asList(mine, proj)));
        check("both edges count", TrashUndo.added(null, all, 100, 140, x -> false).equals(Arrays.asList(mine, next)));
        // Recordings split by where they came from (SAF or the app's own folder).
        TrashItem saf = new TrashItem("c", "s.mp4", "s.mp4", 1, true, 1);
        TrashItem own = new TrashItem("f", "o.mp4", "o.mp4", 2, false, 1);
        TrashItem folder = t("joyfolder/x.png", 3);
        List<TrashItem> fo = new ArrayList<>(), sa = new ArrayList<>(), ow = new ArrayList<>();
        TrashUndo.split(Arrays.asList(saf, own, folder), x -> x.getTrashFileName().startsWith("joyfolder/"), fo, sa, ow);
        check("split folder", fo.size() == 1 && fo.get(0) == folder);
        check("split saf", sa.size() == 1 && sa.get(0) == saf);
        check("split own", ow.size() == 1 && ow.get(0) == own);
        System.out.println(fails == 0 ? "ALL PASS" : fails + " FAILED");
        System.exit(fails == 0 ? 0 : 1);
    }
}
