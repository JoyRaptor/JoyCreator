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
        // LF-b: a MusicScape look draws itself, unless its own preview sheet is there to play.
        LibraryItem lk = item(LibraryKind.SUPPLIES, FileKind.LOOK); lk.uri = "file:/x/Ocean.vis.json"; lk.folderPath = "Supplies/Looks/Ocean.vis.json";
        check(LibraryPreviewPlan.styleOf(lk) == LibraryPreviewPlan.Style.LOOK_STILL, "a look draws itself");
        lk.thumb = "/s.png"; lk.thumbSheet = "Ocean_grid5x4_20f_12fps.png";
        check(LibraryPreviewPlan.styleOf(lk) != LibraryPreviewPlan.Style.LOOK_STILL, "a look with a preview of its own plays that");
        LibraryItem gr = item(LibraryKind.SUPPLIES, FileKind.LOOK); gr.uri = "file:/x/Warm.grade.json"; gr.folderPath = "Supplies/Looks/Warm.grade.json";
        check(LibraryPreviewPlan.styleOf(gr) == LibraryPreviewPlan.Style.GLYPH, "other looks keep their glyph");
        // Sprite clips (a sequence of pictures) loop on their card.
        LibraryItem clip = item(LibraryKind.SPRITE_SHEETS, FileKind.SPRITE_SHEET); clip.thumb = "/f0.png";
        check(LibraryPreviewPlan.styleOf(clip) == LibraryPreviewPlan.Style.STILL, "one-frame clip is still");
        clip.clipFrames = Arrays.asList("/f0.png");
        check(LibraryPreviewPlan.styleOf(clip) == LibraryPreviewPlan.Style.STILL, "single frame stays still");
        clip.clipFrames = Arrays.asList("/f0.png", "/f1.png", "/f2.png");
        check(LibraryPreviewPlan.styleOf(clip) == LibraryPreviewPlan.Style.CLIP_LOOP, "clip loops");
        LibraryItem clip2 = item(LibraryKind.SPRITE_SHEETS, FileKind.SPRITE_SHEET); clip2.thumb = "/f0.png";
        clip2.clipFrames = Arrays.asList("/f0.png", "/f1.png", "/f2.png");
        check(clip.sameShown(clip2), "same clip same card");
        clip2.clipFrames = Arrays.asList("/f0.png", "/f2.png", "/f1.png");
        check(!clip.sameShown(clip2), "reordered clip rebinds the card");
        check(LibraryPreviewPlan.pickFrames(3, 8).equals(Arrays.asList(0, 1, 2)), "few frames all kept");
        List<Integer> pk = LibraryPreviewPlan.pickFrames(100, 8);
        check(pk.size() == 8 && pk.get(0) == 0 && pk.get(7) == 99, "long clip spread over 8: " + pk);
        for (int i = 1; i < pk.size(); i++) check(pk.get(i) > pk.get(i - 1), "picks increase");
        check(LibraryPreviewPlan.pickFrames(0, 8).isEmpty(), "no frames");
        check(LibraryPreviewPlan.clipFps(8f) == 8 && LibraryPreviewPlan.clipFps(0f) == 8 && LibraryPreviewPlan.clipFps(60f) == 12,
                "tile fps is clamped (8 default, 12 top)");
        if (fails == 0) System.out.println("LibraryPreviewPlanTest: all passed");
        else System.exit(1);
    }
}
