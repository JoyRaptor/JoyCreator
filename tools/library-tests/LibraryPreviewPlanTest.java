import com.fadcam.ui.library.*;
import com.fadcam.joyfolder.FileKind;
import java.util.*;

public class LibraryPreviewPlanTest {
    static int fails;
    static void check(boolean ok, String what) { if (!ok) { fails++; System.out.println("FAIL " + what); } }

    static LibraryItem item(LibraryKind k, FileKind fk) {
        LibraryItem it = new LibraryItem("k", k, "n", 5, 10, false);
        it.fileKind = fk;
        return it;
    }

    public static void main(String[] a) {
        LibraryItem au = item(LibraryKind.AUDIO, FileKind.AUDIO);
        check(LibraryPreviewPlan.styleOf(au) == LibraryPreviewPlan.Style.GLYPH, "audio without link is glyph");
        au.uri = "content://x/1";
        check(LibraryPreviewPlan.styleOf(au) == LibraryPreviewPlan.Style.WAVEFORM, "audio is waveform");
        LibraryItem f = item(LibraryKind.SUPPLIES, FileKind.FONT); f.fontPath = "/f.ttf";
        check(LibraryPreviewPlan.styleOf(f) == LibraryPreviewPlan.Style.FONT_SPECIMEN, "font specimen");
        LibraryItem img = item(LibraryKind.IMAGES, FileKind.IMAGE); img.thumb = "/a.png";
        check(LibraryPreviewPlan.styleOf(img) == LibraryPreviewPlan.Style.STILL, "image still");
        img.thumbSheet = "Dust.5x4.sprite.png";
        check(LibraryPreviewPlan.styleOf(img) == LibraryPreviewPlan.Style.SHEET_LOOP, "sheet loops");

        String k1 = LibraryPreviewPlan.cacheKey("/a", 100, 5, 28);
        check(k1.equals(LibraryPreviewPlan.cacheKey("/a", 100, 5, 28)), "key stable");
        check(!k1.equals(LibraryPreviewPlan.cacheKey("/a", 101, 5, 28)), "key changes with time");
        check(!k1.equals(LibraryPreviewPlan.cacheKey("/b", 100, 5, 28)), "key changes with path");
        check(LibraryPreviewPlan.sourcePart(k1).equals(LibraryPreviewPlan.sourcePart(LibraryPreviewPlan.cacheKey("/a", 100, 5, 40))), "source part");

        check(LibraryPreviewPlan.frameDelayMs(10, false, false) == 100, "normal delay");
        check(LibraryPreviewPlan.frameDelayMs(10, true, false) == 300, "reduced motion slower, not stopped");

        List<LibraryPreviewPlan.Entry> es = Arrays.asList(
                new LibraryPreviewPlan.Entry("old", 10, 0),
                new LibraryPreviewPlan.Entry("a", 50, 900),
                new LibraryPreviewPlan.Entry("b", 50, 950),
                new LibraryPreviewPlan.Entry("c", 50, 990));
        List<String> g = LibraryPreviewPlan.evict(es, 100, 500, 1000);
        check(g.equals(Arrays.asList("old", "a")), "evicts old then LRU: " + g);
        check(LibraryPreviewPlan.evict(es, 1000, 5000, 1000).isEmpty(), "nothing to evict");

        float[] b = LibraryPreviewPlan.bars(new int[]{0, 10, 20, 40, 0, 0, 255, 5}, 4);
        check(b.length == 4 && b[3] == 1f && b[0] == 10 / 255f, "bars reduce " + Arrays.toString(b));
        check(LibraryPreviewPlan.bars(new int[0], 3).length == 3, "empty wave gives flat bars");
        if (fails == 0) System.out.println("LibraryPreviewPlanTest: all passed");
        else System.exit(1);
    }
}
