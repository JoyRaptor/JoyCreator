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

        // Supplies: palette, paper and brush tiles show their own look.
        LibraryItem pal = item(LibraryKind.SUPPLIES, FileKind.PALETTE);
        check(LibraryPreviewPlan.styleOf(pal) == LibraryPreviewPlan.Style.GLYPH, "palette without link is glyph");
        pal.uri = "content://x/p";
        check(LibraryPreviewPlan.styleOf(pal) == LibraryPreviewPlan.Style.SWATCHES, "palette is swatches");
        LibraryItem pap = item(LibraryKind.SUPPLIES, FileKind.PAPER); pap.uri = "content://x/q";
        check(LibraryPreviewPlan.styleOf(pap) == LibraryPreviewPlan.Style.PAPER, "paper style");
        LibraryItem br = item(LibraryKind.SUPPLIES, FileKind.BRUSH); br.uri = "content://x/b";
        check(LibraryPreviewPlan.styleOf(br) == LibraryPreviewPlan.Style.BRUSH_STROKE, "brush stroke style");

        int[] cs = SupplySwatch.colours("{\"name\":\"Sunset\",\"colors\":[\"#ff0000\",{\"hex\":\"#0f0\"},\"#FF0000\",\"#80112233\",\"nope\",\"#12\"]}", 8);
        check(cs.length == 3, "colours: dedupe, skip bad: " + Arrays.toString(cs));
        check(cs.length == 3 && cs[0] == 0xFFFF0000 && cs[1] == 0xFF00FF00 && cs[2] == 0x80112233, "colours values");
        check(SupplySwatch.colours("{\"c\":[\"#111111\",\"#222222\",\"#333333\"]}", 2).length == 2, "colours capped");
        check(SupplySwatch.colours(null, 4).length == 0 && SupplySwatch.colours("garbage", 4).length == 0, "colours none");
        check(SupplySwatch.paperColour("{\"color\":\"#101010\"}") == 0xFF101010, "paper colour");
        check(SupplySwatch.paperColour("{}") == SupplySwatch.DEFAULT_PAPER, "paper default");
        check(SupplySwatch.brushWidth("{\"size\": 0.9}") == 0.9f, "brush width read");
        check(SupplySwatch.brushWidth("{\"size\": 40}") == 1f, "brush width capped");
        check(SupplySwatch.brushWidth("{\"size\": 0}") == SupplySwatch.MIN_WIDTH, "brush width floor");
        check(SupplySwatch.brushWidth("{}") == 0.5f, "brush width default");
        float[] st = SupplySwatch.stroke(9);
        boolean in = st.length == 9;
        for (float v : st) in &= v >= 0f && v <= 1f;
        check(in && st[0] != st[2], "stroke curve in range and curved");
        if (fails == 0) System.out.println("LibraryPreviewPlanTest: all passed");
        else System.exit(1);
    }
}
